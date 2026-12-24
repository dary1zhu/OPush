package com.coloros.mcs;

import static org.junit.Assert.*;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import java.net.ProtocolException;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 32, shadows = {NotificationPublisherTest.Platform.class, NotificationPublisherTest.Enhancement.class},
        instrumentedPackages = {"com.coloros.mcs.NotificationPublisher"})
public class NotificationPublisherTest {
    private static final String TARGET = "synthetic.client", CHANNEL = "synthetic_push";
    private static boolean delegated, revoke;
    private static int enhanced, enhancedCalls, delegatedCalls, cancelledCalls;
    private static Notification lastTargetNotification;
    private static final List<NotificationChannel> targetChannels = new ArrayList<>();
    private Context context;

    @Before public void prepare() {
        delegated = revoke = false;
        enhanced = enhancedCalls = delegatedCalls = cancelledCalls = 0;
        lastTargetNotification = null;
        targetChannels.clear();
        context = RuntimeEnvironment.getApplication();
        PackageInfo target = new PackageInfo();
        target.packageName = TARGET;
        target.applicationInfo = new ApplicationInfo();
        target.applicationInfo.packageName = TARGET;
        target.applicationInfo.uid = 12345;
        target.applicationInfo.targetSdkVersion = 32;
        target.requestedPermissions = new String[]{android.Manifest.permission.POST_NOTIFICATIONS};
        target.requestedPermissionsFlags = new int[]{PackageInfo.REQUESTED_PERMISSION_GRANTED};
        Shadows.shadowOf(context.getPackageManager()).installPackage(target);
    }

    @Test public void ordinaryAppFallsBackWithoutXposedAndRecordsRealOwner() throws Exception {
        var result = post();
        assertEquals(context.getPackageName(), result.ownerPackage());
        assertEquals("local", result.mode());
        var active = context.getSystemService(NotificationManager.class).getActiveNotifications();
        assertEquals(1, active.length);
        assertEquals(context.getPackageName(), active[0].getPackageName());
    }

    @Test public void realDelegateWinsOverEnabledEnhancement() throws Exception {
        delegated = true; enhanced = 1;
        targetChannels.add(channel(CHANNEL));
        var result = post();
        assertEquals("system_delegate", result.mode());
        assertEquals(TARGET, result.ownerPackage());
        assertEquals(1, delegatedCalls); assertEquals(0, enhancedCalls);
        assertEquals(CHANNEL, lastTargetNotification.getChannelId());
        ApplicationInfo builderApp = lastTargetNotification.extras.getParcelable("android.appInfo");
        assertEquals(TARGET, builderApp.packageName);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
        assertNull(context.getSystemService(NotificationManager.class).getNotificationChannel(CHANNEL));
        var diagnostic = context.getSharedPreferences(NotificationPublisher.DIAGNOSTIC_STATE, 0);
        assertEquals("DELEGATE_NOTIFY", diagnostic.getString("stage", ""));
        assertTrue(diagnostic.getBoolean("delegate_query", false));
        assertTrue(diagnostic.getBoolean("target_channel_exists", false));
        assertTrue(diagnostic.getBoolean("notify_started", false));
        assertEquals("delegate", diagnostic.getString("notify_result", ""));
        assertEquals("none", diagnostic.getString("exception_class", ""));
    }

    @Test public void singleExistingTargetChannelCanBeUsedWithoutCreatingOne() throws Exception {
        delegated = true;
        targetChannels.add(channel("existing"));
        assertEquals("system_delegate", post().mode());
        assertEquals("existing", lastTargetNotification.getChannelId());
        assertEquals(1, targetChannels.size());
    }

    @Test public void missingServerChannelUsesExactManagedDelegateChannel() throws Exception {
        delegated = true;
        String managed = "cn_downlink_research_synthetic_custom";
        targetChannels.add(channel(managed));
        var result = NotificationPublisher.post(context, TARGET, "server_custom", "Synthetic", "42", 2,
                (renderContext, channel) -> new Notification.Builder(renderContext, channel)
                        .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle("Synthetic").build(),
                managed);
        assertEquals("system_delegate", result.mode());
        assertEquals(managed, lastTargetNotification.getChannelId());
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void ambiguousTargetCategoriesAreNotSelectedArbitrarily() throws Exception {
        delegated = true; enhanced = 1;
        targetChannels.add(channel("first")); targetChannels.add(channel("second"));
        assertEquals("lsposed", post().mode());
        assertEquals(0, delegatedCalls); assertEquals(1, enhancedCalls);
    }

    @Test public void missingTargetChannelUsesEnhancementBeforeLocalFallback() throws Exception {
        delegated = true; enhanced = 1;
        var result = post();
        assertEquals("lsposed", result.mode()); assertEquals(TARGET, result.ownerPackage());
        assertEquals(0, delegatedCalls); assertEquals(1, enhancedCalls);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void delegationRevocationUsesEnhancement() throws Exception {
        delegated = true; revoke = true; enhanced = 1;
        targetChannels.add(channel(CHANNEL));
        assertEquals("lsposed", post().mode());
        assertEquals(1, delegatedCalls); assertEquals(1, enhancedCalls);
        var diagnostic = context.getSharedPreferences(NotificationPublisher.DIAGNOSTIC_STATE, 0);
        assertEquals("DELEGATE_NOTIFY", diagnostic.getString("stage", ""));
        assertTrue(diagnostic.getBoolean("notify_started", false));
        assertEquals("lsposed", diagnostic.getString("notify_result", ""));
        assertEquals("SecurityException", diagnostic.getString("exception_class", ""));
    }

    @Test public void disabledTargetChannelCannotBeBypassedThroughLocalFallback() {
        delegated = true; enhanced = 1;
        targetChannels.add(new NotificationChannel(CHANNEL, "Synthetic", NotificationManager.IMPORTANCE_NONE));
        assertEquals("NOTIFICATION_CHANNEL_DISABLED", assertThrows(ProtocolException.class, this::post).getMessage());
        assertEquals(0, enhancedCalls);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void enhancementRespectsDisabledTarget() {
        enhanced = -1;
        assertThrows(ProtocolException.class, this::post);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test @Config(sdk = 35) public void deniedTargetStopsAllRoutes() throws Exception {
        var target = context.getPackageManager().getPackageInfo(TARGET, android.content.pm.PackageManager.GET_PERMISSIONS);
        target.requestedPermissionsFlags = new int[]{0};
        Shadows.shadowOf(context.getPackageManager()).installPackage(target);
        delegated = true;
        enhanced = 1;
        targetChannels.add(channel(CHANNEL));
        assertEquals("NOTIFICATIONS_DISABLED", assertThrows(ProtocolException.class, this::post).getMessage());
        assertEquals(0, delegatedCalls);
        assertEquals(0, enhancedCalls);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test @Config(sdk = 35) public void delegateDoesNotRequireProvidersOwnNotificationPermission() throws Exception {
        delegated = true;
        targetChannels.add(channel(CHANNEL));
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertEquals("system_delegate", post().mode());
    }

    @Test @Config(sdk = 35) public void localFallbackStillRequiresProvidersNotificationPermission() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        assertEquals("NOTIFICATION_PERMISSION_REQUIRED", assertThrows(ProtocolException.class, this::post).getMessage());
    }

    @Test public void mixedBatchOwnersAndModesRemainExplicit() {
        assertEquals(TARGET, NotificationPublisher.merge("none", TARGET));
        assertEquals(TARGET, NotificationPublisher.merge(TARGET, "none"));
        assertEquals("mixed", NotificationPublisher.merge(TARGET, context.getPackageName()));
    }

    @Test public void delegateAndEnhancedCancellationUseOnlyTheRecordedOwner() {
        delegated = true;
        NotificationPublisher.cancel(context, TARGET, "system_delegate", "42", 2);
        assertEquals(1, cancelledCalls);
        delegated = false;
        assertThrows(SecurityException.class, () -> NotificationPublisher.cancel(context, TARGET, "system_delegate", "42", 2));
        enhanced = 1;
        NotificationPublisher.cancel(context, TARGET, "lsposed", "42", 2);
        assertEquals(2, cancelledCalls);
        enhanced = 0;
        assertThrows(SecurityException.class, () -> NotificationPublisher.cancel(context, TARGET, "lsposed", "42", 2));
    }

    private NotificationPublisher.Result exactPost(String requested) throws ProtocolException {
        return NotificationPublisher.post(context, TARGET, requested, NotificationPublisher.PUSH_CHANNEL_NAME, "42", 2,
                (c, channel) -> new Notification.Builder(c, channel).setSmallIcon(android.R.drawable.stat_notify_chat).build(),
                NotificationPublisher.localPushChannel(TARGET, requested));
    }

    @Test public void messageChannelIsUsedExactlyWithoutRenamingClientsExistingCategory() throws Exception {
        delegated = true;
        var custom = new NotificationChannel("messages", "私信", NotificationManager.IMPORTANCE_LOW);
        custom.setSound(null, null); targetChannels.add(custom); targetChannels.add(channel("other"));
        assertEquals("system_delegate", exactPost("messages").mode());
        assertEquals("messages", lastTargetNotification.getChannelId());
        assertEquals("私信", custom.getName()); assertEquals(NotificationManager.IMPORTANCE_LOW, custom.getImportance());
    }

    @Test public void missingExplicitChannelDoesNotFallIntoMiscellaneousOrAnUnrelatedCategory() throws Exception {
        delegated = true;
        targetChannels.add(channel("miscellaneous")); targetChannels.add(channel("only_other"));
        assertEquals("local", exactPost("messages").mode());
        assertEquals(0, delegatedCalls);
        var own = context.getSystemService(NotificationManager.class);
        String local = NotificationPublisher.localPushChannel(TARGET, "messages");
        assertEquals(local, own.getActiveNotifications()[0].getNotification().getChannelId());
        assertEquals("普通通知", own.getNotificationChannel(local).getName());
        assertNotEquals(local, NotificationPublisher.localPushChannel("other.client", "messages"));
        assertNotEquals(local, NotificationPublisher.localPushChannel(TARGET, "other"));
    }

    @Test public void explicitDisabledChannelIsNotBypassedOrReenabled() {
        delegated = true; enhanced = 1;
        targetChannels.add(new NotificationChannel("messages", "私信", NotificationManager.IMPORTANCE_NONE));
        assertThrows(ProtocolException.class, () -> exactPost("messages"));
        assertEquals(0, enhancedCalls);
        assertEquals(NotificationManager.IMPORTANCE_NONE, targetChannels.get(0).getImportance());
    }

    @Test public void ownedChannelNameMigrationRetainsDisabledAndQuietSettingsAndOtherCategories() throws Exception {
        var nm = context.getSystemService(NotificationManager.class);
        var blocked = new NotificationChannel(NotificationPublisher.defaultPushChannel(TARGET), "Push · client", NotificationManager.IMPORTANCE_NONE);
        blocked.setSound(null, null); blocked.enableVibration(false); nm.createNotificationChannel(blocked);
        var other = new NotificationChannel("service", "连接服务", NotificationManager.IMPORTANCE_LOW); nm.createNotificationChannel(other);
        NotificationPublisher.renameOwnedPushChannels(context);
        var migrated = nm.getNotificationChannel(blocked.getId());
        assertEquals("普通通知", migrated.getName()); assertEquals(0, migrated.getImportance());
        assertNull(migrated.getSound()); assertFalse(migrated.shouldVibrate());
        assertEquals(NotificationPublisher.PUSH_CHANNEL_GROUP_ID, migrated.getGroup());
        assertEquals(NotificationPublisher.PUSH_CHANNEL_GROUP_NAME, nm.getNotificationChannelGroup(migrated.getGroup()).getName());
        assertEquals("连接服务", nm.getNotificationChannel("service").getName());
        assertNull(nm.getNotificationChannel("service").getGroup());
        NotificationPublisher.renameOwnedPushChannels(context);
        assertEquals(2, nm.getNotificationChannels().size());
    }

    @Test public void newLocalPushChannelIsInOPlusPushGroup() throws Exception {
        String id = NotificationPublisher.defaultPushChannel(TARGET);
        assertEquals("local", NotificationPublisher.post(context, TARGET, id, "普通通知", "new", 5,
                (render, channel) -> new Notification.Builder(render, channel)
                        .setSmallIcon(android.R.drawable.stat_notify_chat).build()).mode());
        var manager = context.getSystemService(NotificationManager.class);
        assertEquals(NotificationPublisher.PUSH_CHANNEL_GROUP_ID, manager.getNotificationChannel(id).getGroup());
    }

    private NotificationPublisher.Result post() throws ProtocolException {
        return NotificationPublisher.post(context, TARGET, CHANNEL, "Synthetic", "42", 2,
                (renderContext, channel) -> new Notification.Builder(renderContext, channel)
                        .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle("Synthetic").build());
    }

    private NotificationPublisher.Result replace(NotificationPublisher.Result previous) throws ProtocolException {
        return NotificationPublisher.post(context, TARGET, CHANNEL, "Synthetic", "42", 2,
                (renderContext, channel) -> new Notification.Builder(renderContext, channel)
                        .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle("Replacement").build(),
                CHANNEL, previous);
    }

    @Test public void occupiedLocalSlotMovesToRealDelegateWithoutLeavingProviderCopy() throws Exception {
        post();
        enhancedCalls = 0;
        delegated = true; enhanced = 1; targetChannels.add(channel(CHANNEL));
        assertEquals("system_delegate", replace(new NotificationPublisher.Result(context.getPackageName(), "local")).mode());
        assertEquals(1, delegatedCalls); assertEquals(0, enhancedCalls);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void revokedDelegateDuringLocalMoveRestoresExactlyOneProviderCopy() throws Exception {
        post();
        delegated = revoke = true; enhanced = 1; targetChannels.add(channel(CHANNEL));
        assertEquals("local", replace(new NotificationPublisher.Result(context.getPackageName(), "local")).mode());
        var active = context.getSystemService(NotificationManager.class).getActiveNotifications();
        assertEquals(1, active.length);
        assertEquals("Replacement", active[0].getNotification().extras.getString("android.title"));
    }

    @Test public void localMovePreservesBlockedProviderChannel() throws Exception {
        var nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Blocked", NotificationManager.IMPORTANCE_NONE));
        delegated = true; targetChannels.add(channel(CHANNEL));
        assertThrows(ProtocolException.class, () -> replace(new NotificationPublisher.Result(context.getPackageName(), "local")));
        assertEquals(0, delegatedCalls);
    }

    @Test public void occupiedDelegateSlotDoesNotFallBackAndLeaveTwoCopiesAfterRevocation() throws Exception {
        delegated = true; revoke = true; enhanced = 1; targetChannels.add(channel(CHANNEL));
        assertThrows(ProtocolException.class, () -> replace(new NotificationPublisher.Result(TARGET, "system_delegate")));
        assertEquals(1, delegatedCalls); assertEquals(0, enhancedCalls);
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void occupiedEnhancedSlotKeepsOwnerAndFailsClosedWhenHookIsUnavailable() throws Exception {
        delegated = true; enhanced = 1; targetChannels.add(channel(CHANNEL));
        var prior = new NotificationPublisher.Result(TARGET, "lsposed");
        assertEquals("lsposed", replace(prior).mode()); assertEquals(0, delegatedCalls);
        enhanced = 0;
        assertThrows(ProtocolException.class, () -> replace(prior));
        assertEquals(0, context.getSystemService(NotificationManager.class).getActiveNotifications().length);
    }

    @Test public void occupiedDelegateSlotUpdatesThroughExistingDelegate() throws Exception {
        delegated = true; targetChannels.add(channel(CHANNEL));
        assertEquals("system_delegate", replace(new NotificationPublisher.Result(TARGET, "system_delegate")).mode());
        assertEquals(1, delegatedCalls); assertEquals("Replacement", lastTargetNotification.extras.getString("android.title"));
    }

    private static NotificationChannel channel(String id) {
        return new NotificationChannel(id, "Synthetic", NotificationManager.IMPORTANCE_DEFAULT);
    }

    @Implements(NotificationManager.class)
    public static class Platform extends ShadowNotificationManager {
        @RealObject private NotificationManager manager;
        private boolean targetContext() {
            Context owner = ReflectionHelpers.getField(manager, "mContext");
            return TARGET.equals(owner.getPackageName());
        }
        @Implementation(minSdk = 29) protected boolean canNotifyAsPackage(String pkg) { return delegated; }
        @Implementation(minSdk = 30) protected void cancelAsPackage(String pkg, String tag, int id) {
            assertEquals(TARGET, pkg); assertEquals("42", tag); assertEquals(2, id); cancelledCalls++;
        }
        @Implementation(minSdk = 26) protected NotificationChannel getNotificationChannel(String id) {
            if (!targetContext()) return super.getNotificationChannel(id);
            return targetChannels.stream().filter(c -> c.getId().equals(id)).findFirst().orElse(null);
        }
        @Implementation(minSdk = 26) public List<NotificationChannel> getNotificationChannels() {
            return targetContext() ? targetChannels : super.getNotificationChannels();
        }
        @Implementation(minSdk = 29) protected void notifyAsPackage(String pkg, String tag, int id, Notification notification) {
            delegatedCalls++;
            if (revoke) throw new SecurityException("synthetic revocation");
            assertEquals(TARGET, pkg);
            lastTargetNotification = notification;
        }
    }

    @Implements(value = NotificationPublisher.class, isInAndroidSdk = false)
    public static class Enhancement {
        @Implementation protected static int cancelEnhanced(Context context, String target, String tag, int id) {
            assertEquals(TARGET, target); if (enhanced > 0) cancelledCalls++; return enhanced;
        }
        @Implementation protected static int publishEnhanced(Context context, String target, String channel,
                String name, String tag, int id, Notification notification) {
            enhancedCalls++;
            return enhanced;
        }
    }
}
