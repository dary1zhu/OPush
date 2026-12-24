package com.coloros.mcs.notification;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Build;
import com.coloros.mcs.BuildConfig;
import com.coloros.mcs.NotificationPublisher;
import com.coloros.mcs.PushNotificationClassification;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import java.lang.reflect.InvocationTargetException;
import java.util.Collections;

/** Optional entry point. No Xposed class is referenced by the ordinary application flow. */
public final class NotificationIdentityHook implements IXposedHookLoadPackage {
    private static final String PROVIDER = BuildConfig.APPLICATION_ID;
    private static boolean permissionHooksInstalled;

    @Override public void handleLoadPackage(XC_LoadPackage.LoadPackageParam load) {
        if (Build.VERSION.SDK_INT < 29) return;
        try {
            if (PROVIDER.equals(load.packageName)) {
                XposedHelpers.findAndHookMethod("com.coloros.mcs.NotificationPublisher", load.classLoader,
                        "cancelEnhanced", Context.class, String.class, String.class, int.class, new XC_MethodReplacement() {
                            @Override protected Object replaceHookedMethod(MethodHookParam param) {
                                if (Build.VERSION.SDK_INT < 30) return 0;
                                try {
                                    Context c = (Context) param.args[0];
                                    String target = (String) param.args[1];
                                    if (!PROVIDER.equals(c.getPackageName()) || packageUid(c, target, android.os.Process.myUid() / 100000) < 10000) return 0;
                                    c.getSystemService(NotificationManager.class).cancelAsPackage(target, (String) param.args[2], (Integer) param.args[3]);
                                    return 1;
                                } catch (RuntimeException denied) {
                                    NotificationPublisher.recordEnhancementFailure((Context) param.args[0],
                                            "ENHANCED_CANCEL", denied);
                                    return 0;
                                }
                            }
                        });
                XposedHelpers.findAndHookMethod("com.coloros.mcs.NotificationPublisher", load.classLoader,
                        "publishEnhanced", Context.class, String.class, String.class, String.class,
                        String.class, int.class, Notification.class, new XC_MethodReplacement() {
                            @Override protected Object replaceHookedMethod(MethodHookParam param) {
                                try { return publish(param.args); }
                                catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError unavailable) {
                                    NotificationPublisher.recordEnhancementFailure((Context) param.args[0],
                                            "ENHANCED_NOTIFY", unavailable);
                                    return 0;
                                }
                            }
                        });
            } else if ("android".equals(load.packageName)) {
                installSystemHooks(load.classLoader);
            }
        } catch (Throwable unavailable) {
            XposedBridge.log("OPlus notification identity hooks unavailable: "
                    + unavailable.getClass().getSimpleName());
        }
    }

    private static void installSystemHooks(ClassLoader loader) {
        Class<?> nms = XposedHelpers.findClass(
                "com.android.server.notification.NotificationManagerService", loader);
        XposedHelpers.findAndHookMethod(nms, "resolveNotificationUid", String.class, String.class,
                int.class, int.class, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        Context context = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                        int callingUid = (Integer) param.args[2], userId = (Integer) param.args[3];
                        if (Binder.getCallingUid() != callingUid
                                || !permitted(context, (String) param.args[0], callingUid, userId)) return;
                        int targetUid = packageUid(context, (String) param.args[1], userId);
                        if (targetUid >= 10000) param.setResult(targetUid);
                    }
                });
        XposedHelpers.findAndHookMethod(nms, "onStart", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Context context = (Context) XposedHelpers.getObjectField(param.thisObject, "mContext");
                installPermissionHooks(XposedHelpers.getObjectField(param.thisObject, "mService").getClass(), loader, context);
            }
        });
        Object running = XposedHelpers.callStaticMethod(NotificationManager.class, "getService");
        if (running != null && running.getClass().getName().contains("NotificationManagerService")) {
            Object thread = XposedHelpers.callStaticMethod(XposedHelpers.findClass(
                    "android.app.ActivityThread", loader), "currentActivityThread");
            if (thread != null) installPermissionHooks(running.getClass(), loader,
                    (Context) XposedHelpers.callMethod(thread, "getSystemContext"));
        }
    }

    private static synchronized void installPermissionHooks(Class<?> service, ClassLoader loader, Context context) {
        if (permissionHooksInstalled) return;
        XC_MethodReplacement scopedPermission = new XC_MethodReplacement() {
            @Override protected Object replaceHookedMethod(MethodHookParam param) throws Throwable {
                int callingUid = Binder.getCallingUid(), userId = callingUid / 100000;
                int targetUid = (Integer) param.args[1];
                boolean allowed = targetUid >= 10000 && permitted(context, PROVIDER, callingUid, userId)
                        && targetUid == packageUid(context, (String) param.args[0], userId);
                long token = allowed ? Binder.clearCallingIdentity() : 0;
                try {
                    return XposedBridge.invokeOriginalMethod(param.method, param.thisObject, param.args);
                } catch (InvocationTargetException e) {
                    throw e.getTargetException();
                } finally {
                    if (allowed) Binder.restoreCallingIdentity(token);
                }
            }
        };
        XposedHelpers.findAndHookMethod(service, "createNotificationChannelsForPackage", String.class,
                int.class, XposedHelpers.findClass("android.content.pm.ParceledListSlice", loader), scopedPermission);
        XposedHelpers.findAndHookMethod(service, "areNotificationsEnabledForPackage", String.class,
                int.class, scopedPermission);
        if (Build.VERSION.SDK_INT >= 30) {
            XposedHelpers.findAndHookMethod(service, "getNotificationChannelForPackage", String.class,
                    int.class, String.class, String.class, boolean.class, scopedPermission);
        } else {
            XposedHelpers.findAndHookMethod(service, "getNotificationChannelForPackage", String.class,
                    int.class, String.class, boolean.class, scopedPermission);
        }
        permissionHooksInstalled = true;
    }

    private static int packageUid(Context context, String packageName, int userId) {
        try {
            return (Integer) XposedHelpers.callMethod(context.getPackageManager(), "getPackageUidAsUser",
                    packageName, userId);
        } catch (RuntimeException missing) { return -1; }
    }

    private static boolean permitted(Context context, String operationPackage, int callingUid, int userId) {
        return NotificationHookPolicy.permits(PROVIDER, operationPackage, callingUid,
                packageUid(context, PROVIDER, userId), userId);
    }

    @android.annotation.TargetApi(29)
    @android.annotation.SuppressLint("UseRequiresApi")
    private static int publish(Object[] args) throws PackageManager.NameNotFoundException {
        Context context = (Context) args[0];
        if (!PROVIDER.equals(context.getPackageName())) return 0;
        String target = (String) args[1], channelId = (String) args[2];
        int uid = context.getPackageManager().getApplicationInfo(target, 0).uid;
        if (uid / 100000 != android.os.Process.myUid() / 100000) return 0;
        Object service = XposedHelpers.callStaticMethod(NotificationManager.class, "getService");
        if (!(Boolean) XposedHelpers.callMethod(service, "areNotificationsEnabledForPackage", target, uid)) return -1;
        NotificationChannel channel = targetChannel(service, target, uid, channelId);
        if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return -2;
        String managedName = PushNotificationClassification.managedName(channelId);
        boolean rename = channel != null && managedName != null && !managedName.contentEquals(channel.getName());
        if (channel == null || rename) {
            if (channel == null) channel = new NotificationChannel(channelId, (String) args[3], NotificationManager.IMPORTANCE_DEFAULT);
            else channel.setName(managedName);
            Object channels = XposedHelpers.newInstance(XposedHelpers.findClass(
                    "android.content.pm.ParceledListSlice", null), Collections.singletonList(channel));
            XposedHelpers.callMethod(service, "createNotificationChannelsForPackage", target, uid, channels);
            channel = targetChannel(service, target, uid, channelId);
            if (channel == null) return 0;
            if (channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return -2;
        }
        context.getSystemService(NotificationManager.class).notifyAsPackage(target, (String) args[4],
                (Integer) args[5], (Notification) args[6]);
        return 1;
    }

    private static NotificationChannel targetChannel(Object service, String target, int uid, String channelId) {
        return (NotificationChannel) (Build.VERSION.SDK_INT >= 30
                ? XposedHelpers.callMethod(service, "getNotificationChannelForPackage", target, uid, channelId, null, false)
                : XposedHelpers.callMethod(service, "getNotificationChannelForPackage", target, uid, channelId, false));
    }
}
