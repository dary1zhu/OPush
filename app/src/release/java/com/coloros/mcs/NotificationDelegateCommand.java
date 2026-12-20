package com.coloros.mcs;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Process;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;

/** Standalone entry loaded from this APK, under the registered client's actual UID. */
public final class NotificationDelegateCommand {
    // Root helper executes under the verified target UID; ActivityThread is unavailable as public API.
    @android.annotation.SuppressLint("PrivateApi")
    public static void main(String[] args) {
        String[] stage = {"VALIDATE_ARGUMENTS"};
        NotificationDelegationResult result;
        try {
            if (Build.VERSION.SDK_INT < 29) {
                System.out.println(NotificationDelegationResult.of("UNSUPPORTED", stage[0]).encode());
                return;
            }
            if (args.length != 4 && args.length != 5 && args.length != 6) throw new IllegalArgumentException();
            String target = args[0];
            ClientRegistrationStore.key(target);
            int targetUid = Integer.parseInt(args[1]), providerUid = Integer.parseInt(args[2]);
            boolean revoking = args.length == 5 && "REVOKE".equals(args[4]);
            PushNotificationClassification kind = args.length == 6 ? PushNotificationClassification.valueOf(args[5])
                    : args.length == 5 && !revoking ? PushNotificationClassification.valueOf(args[4]) : null;
            String channel = args.length == 6 ? args[4] : kind == null ? null : kind.channelId(target);
            stage[0] = "CHECK_UID";
            if (Process.myUid() != targetUid || targetUid < 10000
                    || targetUid / 100000 != providerUid / 100000) {
                System.out.println(NotificationDelegationResult.of("UID_MISMATCH", stage[0]).encode());
                return;
            }
            stage[0] = "INIT_CONTEXT";
            android.os.Looper.prepareMainLooper();
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Object thread = threadClass.getMethod("systemMain").invoke(null);
            Context system = (Context) threadClass.getMethod("getSystemContext").invoke(thread);
            Context client = system.createPackageContext(target, 0);
            setOperationPackage(client, target);
            String status = revoking
                    ? revoke(client, target, targetUid, providerUid, args[3], value -> stage[0] = value)
                    : configure(client, target, targetUid, providerUid, args[3], kind, channel, value -> stage[0] = value);
            result = NotificationDelegationResult.of(status, stage[0]);
        } catch (Exception | LinkageError failure) {
            result = NotificationDelegationResult.failure(stage[0], failure);
        }
        System.out.println(result.encode());
    }

    static String configure(Context client, String target, int targetUid, int providerUid, String expectedSigner)
            throws Exception {
        return configure(client, target, targetUid, providerUid, expectedSigner, null);
    }
    static String configure(Context client, String target, int targetUid, int providerUid, String expectedSigner,
            PushNotificationClassification kind) throws Exception {
        return configure(client, target, targetUid, providerUid, expectedSigner, kind,
                kind == null ? null : kind.channelId(target));
    }

    @android.annotation.TargetApi(29)
    static String configure(Context client, String target, int targetUid, int providerUid, String expectedSigner,
            PushNotificationClassification kind, String requestedChannel) throws Exception {
        return configure(client, target, targetUid, providerUid, expectedSigner, kind, requestedChannel, stage -> {});
    }

    @android.annotation.TargetApi(29)
    private static String configure(Context client, String target, int targetUid, int providerUid, String expectedSigner,
            PushNotificationClassification kind, String requestedChannel, java.util.function.Consumer<String> stage)
            throws Exception {
        String identity = verifyIdentity(client, target, targetUid, providerUid, expectedSigner, stage);
        if (identity != null) return identity;
        NotificationManager manager = client.getSystemService(NotificationManager.class);
        stage.accept("QUERY_DELEGATE");
        String delegate = manager.getNotificationDelegate();
        if (delegate != null && !delegate.equals(BuildConfig.APPLICATION_ID)) return "OTHER_DELEGATE";
        stage.accept("CHECK_SETTINGS");
        if (!manager.areNotificationsEnabled()) return "TARGET_DISABLED";
        if (kind != null && (requestedChannel == null || !requestedChannel.startsWith(NotificationPublisher.PUSH_CHANNEL_PREFIX)
                || !requestedChannel.matches("[A-Za-z0-9_.:-]{1,160}"))) return "ERROR";
        stage.accept("CONFIGURE_CHANNEL");
        NotificationPublisher.ensurePushChannelGroup(manager);
        for (NotificationChannel existing : manager.getNotificationChannels()) {
            if (!NotificationPublisher.ownsPushChannel(target, existing.getId()) || existing.getGroup() != null) continue;
            existing.setGroup(NotificationPublisher.PUSH_CHANNEL_GROUP_ID);
            manager.createNotificationChannel(existing);
        }
        String id = kind == null ? channelId(target) : requestedChannel;
        NotificationChannel channel = manager.getNotificationChannel(id);
        if (kind != null && channel != null && !kind.channelName.contentEquals(channel.getName())) {
            channel.setName(kind.channelName);
            manager.createNotificationChannel(channel);
        }
        if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE)
            return "TARGET_DISABLED";
        if (kind != null && channel == null) {
            var legacy = manager.getNotificationChannel(channelId(target));
            int importance = legacy != null && legacy.getImportance() == NotificationManager.IMPORTANCE_NONE
                    ? NotificationManager.IMPORTANCE_NONE : NotificationManager.IMPORTANCE_DEFAULT;
            var managed = new NotificationChannel(id, kind.channelName, importance);
            managed.setGroup(NotificationPublisher.PUSH_CHANNEL_GROUP_ID);
            manager.createNotificationChannel(managed);
            if (importance == NotificationManager.IMPORTANCE_NONE) return "TARGET_DISABLED";
        }
        stage.accept("SET_DELEGATE");
        manager.setNotificationDelegate(BuildConfig.APPLICATION_ID);
        stage.accept("VERIFY_DELEGATE");
        return BuildConfig.APPLICATION_ID.equals(manager.getNotificationDelegate()) ? "CONFIGURED" : "VERIFY_FAILED";
    }

    @android.annotation.TargetApi(29)
    static String revoke(Context client, String target, int targetUid, int providerUid, String expectedSigner)
            throws Exception {
        return revoke(client, target, targetUid, providerUid, expectedSigner, stage -> {});
    }

    @android.annotation.TargetApi(29)
    private static String revoke(Context client, String target, int targetUid, int providerUid, String expectedSigner,
            java.util.function.Consumer<String> stage) throws Exception {
        String identity = verifyIdentity(client, target, targetUid, providerUid, expectedSigner, stage);
        if (identity != null) return identity;
        NotificationManager manager = client.getSystemService(NotificationManager.class);
        stage.accept("QUERY_DELEGATE");
        String delegate = manager.getNotificationDelegate();
        if (delegate == null) return "NOT_DELEGATED";
        if (!BuildConfig.APPLICATION_ID.equals(delegate)) return "OTHER_DELEGATE";
        stage.accept("REVOKE_DELEGATE");
        manager.setNotificationDelegate(null);
        stage.accept("VERIFY_REVOKE");
        return manager.getNotificationDelegate() == null ? "REVOKED" : "VERIFY_FAILED";
    }

    private static String verifyIdentity(Context client, String target, int targetUid, int providerUid,
            String expectedSigner, java.util.function.Consumer<String> stage) throws Exception {
        stage.accept("VERIFY_TARGET_UID");
        if (Build.VERSION.SDK_INT < 29) return "UNSUPPORTED";
        if (client.getPackageManager().getApplicationInfo(target, 0).uid != targetUid
                || targetUid < 10000 || providerUid < 10000 || target.equals(BuildConfig.APPLICATION_ID)
                || targetUid / 100000 != providerUid / 100000) return "UID_MISMATCH";
        stage.accept("VERIFY_TARGET_SIGNER");
        return signer(client, target).equals(expectedSigner) ? null : "SIGNER_CHANGED";
    }

    static String channelId(String target) {
        return NotificationPublisher.defaultPushChannel(target);
    }

    static String signer(Context context, String target) throws Exception {
        if (Build.VERSION.SDK_INT < 28) throw new IllegalStateException();
        var info = context.getPackageManager().getPackageInfo(target, PackageManager.GET_SIGNING_CERTIFICATES);
        if (info.signingInfo == null) throw new SecurityException();
        var certificates = new ArrayList<String>();
        for (var signature : info.signingInfo.getApkContentsSigners())
            certificates.add(McsSessionMaterial.hex(MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray()), false));
        if (certificates.isEmpty()) throw new SecurityException();
        Collections.sort(certificates);
        return String.join(",", certificates);
    }

    private static void setOperationPackage(Context client, String target) throws Exception {
        Field op = client.getClass().getDeclaredField("mOpPackageName");
        op.setAccessible(true); op.set(client, target);
        if (Build.VERSION.SDK_INT >= 31) {
            Field attribution = client.getClass().getDeclaredField("mAttributionSource");
            attribution.setAccessible(true);
            attribution.set(client, new android.content.AttributionSource.Builder(Process.myUid())
                    .setPackageName(target).build());
        }
    }
}
