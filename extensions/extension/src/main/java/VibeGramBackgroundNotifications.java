import android.app.Activity;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import app.vibegram.extension.settings.VibeGramDiagnostics;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/**
 * Keeps Telegram's built-in pushService ("Restart on close") and pushConnection
 * ("Background connection") enabled for patched APKs without Google FCM, and
 * prompts once on startup to grant unrestricted battery & OEM Autostart permissions.
 *
 * Verified against Telegram Android 13.4.6 (build 74211).
 */
public final class VibeGramBackgroundNotifications implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.ReloadListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String PREF_KEY = "background_notifications_enabled";
    private static final String KEY_STARTUP_PROMPTED = "bg_notif_startup_prompted";
    private static final String KEY_NOTIF_CHANNEL_PROMPTED = "bg_notif_channel_prompted";
    private static final String ACTION_BATTERY_KEY = "bg_notif_battery";
    private static final String ACTION_AUTOSTART_KEY = "bg_notif_autostart";
    private static final String ACTION_SYS_NOTIF_KEY = "bg_notif_system_settings";
    private static final boolean DEFAULT_ENABLED = true;

    private static final VibeGramBackgroundNotifications INSTANCE =
            new VibeGramBackgroundNotifications();

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;
    private static volatile boolean promptedThisSession;
    private static volatile boolean pendingChannelPromptAfterReturn;
    private static volatile boolean lifecycleHookRegistered;

    private VibeGramBackgroundNotifications() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        if (enabled) {
            enableTelegramBackgroundPrefs();
        }

        VibeGramSettingsRegistry.registerPatchModule("background_notifications");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.registerReloadListener(INSTANCE);
        VibeGramSettingsRegistry.registerDiagnosticProvider(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_notifications",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                VibeGramStrings.text(
                        "Включает встроенные в Telegram «Перезапуск при закрытии» и «Фоновое соединение» для работы уведомлений без Google FCM. Для стабильной работы на Xiaomi/HyperOS также включите «Автозапуск» и «Батарея: Без ограничений».",
                        "Enables Telegram's built-in 'Restart on close' and 'Background connection' for notifications without Google FCM. On Xiaomi/HyperOS, also enable Autostart and Unrestricted battery."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text(
                                "Фоновые уведомления (без FCM)",
                                "Background notifications (no FCM)"
                        ),
                        DEFAULT_ENABLED,
                        INSTANCE
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_notifications",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.action(
                        ACTION_BATTERY_KEY,
                        VibeGramStrings.text(
                                "Батарея: Без ограничений",
                                "Battery: Unrestricted"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return isIgnoringBatteryOptimizations(ctx)
                                        ? VibeGramStrings.pick("Вкл", "On")
                                        : VibeGramStrings.pick("Выкл", "Off");
                            }
                        },
                        new VibeGramSettingItem.VisibilityProvider() {
                            @Override
                            public boolean isVisible(Context ctx) {
                                return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                requestUnrestrictedBattery(ctx);
                                if (refreshList != null) {
                                    refreshList.run();
                                }
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_notifications",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.action(
                        ACTION_AUTOSTART_KEY,
                        VibeGramStrings.text(
                                "Автозапуск (HyperOS / MIUI / OEM)",
                                "Autostart (HyperOS / MIUI / OEM)"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return VibeGramStrings.pick("Открыть", "Open");
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                openAutostartSettings(ctx);
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_notifications",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.action(
                        ACTION_SYS_NOTIF_KEY,
                        VibeGramStrings.text(
                                "Системные уведомления (звук и вибрация)",
                                "System notifications (sound & vibration)"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                if (!areNotificationsEnabled(ctx)) {
                                    return VibeGramStrings.pick("Выкл", "Off");
                                }
                                if (hasMutedMessageChannels(ctx)) {
                                    return VibeGramStrings.pick("Без звука", "Muted");
                                }
                                return VibeGramStrings.pick("Открыть", "Open");
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                openAppNotificationSettings(ctx);
                            }
                        }
                )
        );
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Called from LaunchActivity.onCreate(). Prompts once on startup when battery
     * optimization is restricting Telegram, or when system notification channels
     * for messages are disabled or muted (no sound/vibration).
     */
    public static void maybePromptOnLaunch(final Activity activity) {
        if (!enabled || activity == null || promptedThisSession) {
            return;
        }
        promptedThisSession = true;
        try {
            Window window = activity.getWindow();
            View decor = window != null ? window.getDecorView() : null;
            if (decor == null) {
                return;
            }
            final boolean needBatteryPrompt = !isIgnoringBatteryOptimizations(activity)
                    && !VibeGramSettingsStore.getBoolean(activity, KEY_STARTUP_PROMPTED, false);
            final boolean needChannelPrompt = (!areNotificationsEnabled(activity)
                    || hasMutedMessageChannels(activity)
                    || isXiaomiDevice())
                    && !VibeGramSettingsStore.getBoolean(activity, KEY_NOTIF_CHANNEL_PROMPTED, false);
            if (!needBatteryPrompt && !needChannelPrompt) {
                return;
            }
            if (needBatteryPrompt && needChannelPrompt) {
                registerReturnLifecycleHook(activity.getApplication());
            }
            decor.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (needBatteryPrompt) {
                        showStartupPermissionDialog(activity, needChannelPrompt);
                    } else {
                        showNotificationChannelDialog(activity);
                    }
                }
            }, 1200L);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.maybePrompt", t);
        }
    }

    private static void registerReturnLifecycleHook(Application app) {
        if (app == null || lifecycleHookRegistered) {
            return;
        }
        lifecycleHookRegistered = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity a, Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityResumed(final Activity a) {
                if (!pendingChannelPromptAfterReturn || a == null || a.isFinishing()) {
                    return;
                }
                if (!a.getClass().getName().endsWith("LaunchActivity")) {
                    return;
                }
                pendingChannelPromptAfterReturn = false;
                Window w = a.getWindow();
                View d = w != null ? w.getDecorView() : null;
                if (d != null) {
                    d.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            showNotificationChannelDialog(a);
                        }
                    }, 600L);
                }
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    private static void showNotificationChannelDialog(final Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        try {
            VibeGramLocale.install();
            VibeGramSettingsStore.setBoolean(activity, KEY_NOTIF_CHANNEL_PROMPTED, true);
            String title = VibeGramStrings.pick(
                    "Звук и вибрация уведомлений",
                    "Notification sound & vibration"
            );
            String message = isXiaomiDevice()
                    ? VibeGramStrings.pick(
                            "На Xiaomi/HyperOS после установки в разделе «Уведомления» часто включён «Тихий режим» (без звука и вибрации). Откройте настройки и включите звук и вибрацию.",
                            "On Xiaomi/HyperOS, newly installed apps often have 'Silent mode' enabled (no sound or vibration). Open Notification settings and enable sound and vibration."
                    )
                    : VibeGramStrings.pick(
                            "В системных настройках Telegram отключены звук, вибрация или уведомления. Включите их в разделе «Уведомления».",
                            "System notification sound, vibration, or alerts are disabled for Telegram. Enable them in Notification settings."
                    );
            VibeGramDialogs.showConfirm(
                    activity,
                    title,
                    message,
                    VibeGramStrings.pick("Настроить", "Configure"),
                    VibeGramStrings.pick("Позже", "Later"),
                    new Runnable() {
                        @Override
                        public void run() {
                            openAppNotificationSettings(activity);
                        }
                    }
            );
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.channelDialog", t);
        }
    }

    private static void showStartupPermissionDialog(
            final Activity activity,
            final boolean promptChannelOnReturn
    ) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        try {
            VibeGramLocale.install();
            VibeGramSettingsStore.setBoolean(activity, KEY_STARTUP_PROMPTED, true);
            String title = VibeGramStrings.pick(
                    "Фоновые уведомления",
                    "Background notifications"
            );
            String message = isXiaomiDevice()
                    ? VibeGramStrings.pick(
                            "Для получения уведомлений, когда Telegram закрыт, разрешите «Батарея: Без ограничений» и включите «Автозапуск».",
                            "To receive notifications while Telegram is closed, allow 'Unrestricted' battery usage and enable 'Autostart'."
                    )
                    : VibeGramStrings.pick(
                            "Для получения уведомлений, когда Telegram закрыт, разрешите работу в фоне без ограничений батареи.",
                            "To receive notifications while Telegram is closed, allow unrestricted background battery usage."
                    );
            VibeGramDialogs.showConfirm(
                    activity,
                    title,
                    message,
                    VibeGramStrings.pick("Настроить", "Configure"),
                    VibeGramStrings.pick("Позже", "Later"),
                    new Runnable() {
                        @Override
                        public void run() {
                            if (promptChannelOnReturn) {
                                pendingChannelPromptAfterReturn = true;
                            }
                            if (isXiaomiDevice()) {
                                openAutostartSettings(activity);
                            }
                            requestUnrestrictedBattery(activity);
                        }
                    }
            );
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.startupDialog", t);
        }
    }

    private static void enableTelegramBackgroundPrefs() {
        try {
            Class<?> mc = Class.forName("x87");
            Method getGlobal = mc.getMethod("f1");
            Object res = getGlobal.invoke(null);
            if (res instanceof SharedPreferences) {
                SharedPreferences sp = (SharedPreferences) res;
                if (!sp.getBoolean("pushService", false)
                        || !sp.getBoolean("pushConnection", false)) {
                    sp.edit()
                            .putBoolean("pushService", true)
                            .putBoolean("pushConnection", true)
                            .apply();
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.enableTgPrefs", t);
        }
    }

    private static boolean isIgnoringBatteryOptimizations(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || context == null) {
            return true;
        }
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.batteryCheck", t);
            return false;
        }
    }

    private static void requestUnrestrictedBattery(Context context) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        Context target = activity != null ? activity : context;
        if (target == null) {
            return;
        }
        String pkg = target.getPackageName();
        boolean ignoring = isIgnoringBatteryOptimizations(target);

        if (!ignoring && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + pkg));
                if (!(target instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                target.startActivity(intent);
                return;
            } catch (Throwable t) {
                VibeGramLog.warn("bgnotif.batteryRequest", t);
            }
        }

        try {
            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            details.setData(Uri.parse("package:" + pkg));
            if (!(target instanceof Activity)) {
                details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            target.startActivity(details);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.appDetails", t);
        }
    }

    private static void openAutostartSettings(Context context) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        Context target = activity != null ? activity : context;
        if (target == null) {
            return;
        }
        Intent[] candidates = new Intent[] {
                new Intent().setComponent(new ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )),
                new Intent().setComponent(new ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                )),
                new Intent().setComponent(new ComponentName(
                        "com.oplus.safecenter",
                        "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                )),
                new Intent().setComponent(new ComponentName(
                        "com.huawei.systemmanager",
                        "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                )),
                new Intent().setComponent(new ComponentName(
                        "com.samsung.android.lool",
                        "com.samsung.android.sm.ui.battery.BatteryActivity"
                ))
        };
        PackageManager pm = target.getPackageManager();
        for (int i = 0; i < candidates.length; i++) {
            Intent intent = candidates[i];
            try {
                if (pm != null && pm.resolveActivity(intent, 0) != null) {
                    if (!(target instanceof Activity)) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    }
                    target.startActivity(intent);
                    return;
                }
            } catch (Throwable t) {
                VibeGramLog.warn("bgnotif.autostartCandidate", t);
            }
        }
        try {
            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            details.setData(Uri.parse("package:" + target.getPackageName()));
            if (!(target instanceof Activity)) {
                details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            target.startActivity(details);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.autostartFallback", t);
        }
    }

    private static boolean areNotificationsEnabled(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return true;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm == null || nm.areNotificationsEnabled();
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.notifEnabledCheck", t);
            return true;
        }
    }

    private static boolean hasMutedMessageChannels(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return false;
            }
            List<NotificationChannel> channels = nm.getNotificationChannels();
            if (channels == null) {
                return false;
            }
            for (int i = 0; i < channels.size(); i++) {
                NotificationChannel ch = channels.get(i);
                if (ch == null) {
                    continue;
                }
                String id = ch.getId();
                if (id == null || id.startsWith("vibegram_")) {
                    continue;
                }
                if (!id.contains("_private_") && !id.contains("_groups_")) {
                    continue;
                }
                if (ch.getImportance() < NotificationManager.IMPORTANCE_DEFAULT
                        || ch.getSound() == null
                        || !ch.shouldVibrate()) {
                    return true;
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.channelCheck", t);
        }
        return false;
    }

    private static void openAppNotificationSettings(Context context) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        Context target = activity != null ? activity : context;
        if (target == null) {
            return;
        }
        String pkg = target.getPackageName();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                if (!(target instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                target.startActivity(intent);
                return;
            } catch (Throwable t) {
                VibeGramLog.warn("bgnotif.openNotifSettings", t);
            }
        }
        try {
            Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            details.setData(Uri.parse("package:" + pkg));
            if (!(target instanceof Activity)) {
                details.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            target.startActivity(details);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.openNotifFallback", t);
        }
    }

    private static boolean isXiaomiDevice() {
        String m = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase(Locale.ROOT) : "";
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
        if (newValue) {
            enableTelegramBackgroundPrefs();
        }
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        enableTelegramBackgroundPrefs();
    }

    @Override
    public void onSettingsImported(Context context) {
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        if (enabled) {
            enableTelegramBackgroundPrefs();
        }
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        boolean val = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        sb.append('\n').append("background_notifications: ").append(VibeGramDiagnostics.onOff(val));
    }
}
