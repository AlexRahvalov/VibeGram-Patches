import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Keeps Telegram's pushService ("Restart on close"), pushConnection ("Background connection"),
 * and VibeGramKeepAliveService enabled for patched APKs without Google FCM, and guides the
 * user step-by-step after login through POST_NOTIFICATIONS, battery, autostart, and system
 * notification channel settings (including HyperOS Silent Mode).
 *
 * Verified against Telegram Android 13.4.6 (build 74211).
 */
public final class VibeGramBackgroundNotifications implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.ReloadListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String PREF_KEY = "background_notifications_enabled";
    private static final String KEY_TG_PREFS_APPLIED = "bg_notif_tg_prefs_applied";
    private static final String KEY_POST_NOTIF_PROMPTED = "bg_notif_post_notif_prompted";
    private static final String KEY_BATTERY_PROMPTED = "bg_notif_startup_prompted";
    private static final String KEY_AUTOSTART_PROMPTED = "bg_notif_autostart_prompted";
    private static final String KEY_CHANNEL_CONFIRMED = "bg_notif_channel_confirmed";
    private static final String KEY_CONFIRMED_CHANNEL_IDS = "bg_notif_confirmed_channel_ids";
    private static final String ACTION_BATTERY_KEY = "bg_notif_battery";
    private static final String ACTION_AUTOSTART_KEY = "bg_notif_autostart";
    private static final String ACTION_SYS_NOTIF_KEY = "bg_notif_system_settings";
    private static final String ACTION_TEST_NOTIF_KEY = "bg_notif_test";
    private static final String TEST_CHANNEL_ID = "vibegram_test_notifications";
    private static final int TEST_NOTIFICATION_ID = 915010;
    private static final int REQ_POST_NOTIFICATIONS = 91501;
    private static final boolean DEFAULT_ENABLED = true;

    private static final int STEP_NONE = 0;
    private static final int STEP_POST_NOTIF = 1;
    private static final int STEP_BATTERY = 2;
    private static final int STEP_AUTOSTART = 3;
    private static final int STEP_CHANNEL = 4;

    private static final VibeGramBackgroundNotifications INSTANCE =
            new VibeGramBackgroundNotifications();

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;
    private static volatile boolean promptedThisSession;
    private static volatile boolean lifecycleHookRegistered;
    private static volatile int pendingReturnStep = STEP_NONE;
    private static volatile String pendingChannelId;

    private VibeGramBackgroundNotifications() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        if (enabled && !VibeGramSettingsStore.getBoolean(context, KEY_TG_PREFS_APPLIED, false)) {
            setTelegramBackgroundPrefs(true);
            VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
        }
        VibeGramKeepAliveService.sync(context);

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
                        "Включает фоновую службу и встроенные настройки Telegram для работы уведомлений без Google FCM. Для стабильной доставки на Xiaomi/HyperOS настройте батарею, автозапуск и звук/вибрацию.",
                        "Enables the background service and Telegram's built-in background settings for notifications without Google FCM. On Xiaomi/HyperOS, also configure battery, autostart, and sound/vibration."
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
                                if (findFirstMutedMessageChannelId(ctx) != null) {
                                    return VibeGramStrings.pick("Без звука", "Muted");
                                }
                                return VibeGramStrings.pick("Открыть", "Open");
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                String mutedId = findFirstMutedMessageChannelId(ctx);
                                openNotificationSettings(ctx, mutedId);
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
                        ACTION_TEST_NOTIF_KEY,
                        VibeGramStrings.text(
                                "Проверить уведомления",
                                "Test notification"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return VibeGramStrings.pick("Тест", "Test");
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                runTestNotification(ctx);
                            }
                        }
                )
        );
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Called from LaunchActivity.onCreate(). Runs a step-by-step setup wizard after
     * account login, prompting one permission/setting at a time and re-checking on return.
     */
    public static void maybePromptOnLaunch(final Activity activity) {
        if (!enabled || activity == null || promptedThisSession) {
            return;
        }
        try {
            registerReturnLifecycleHook(activity.getApplication());
            if (!isAnyAccountLoggedIn()) {
                scheduleWizardWhenLoggedIn(activity);
                return;
            }
            startWizardIfNeeded(activity);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.maybePrompt", t);
        }
    }

    private static void scheduleWizardWhenLoggedIn(final Activity activity) {
        if (activity == null || activity.isFinishing() || promptedThisSession) {
            return;
        }
        Window window = activity.getWindow();
        View decor = window != null ? window.getDecorView() : null;
        if (decor == null) {
            return;
        }
        decor.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!enabled || activity.isFinishing() || promptedThisSession) {
                    return;
                }
                if (isAnyAccountLoggedIn()) {
                    startWizardIfNeeded(activity);
                } else {
                    scheduleWizardWhenLoggedIn(activity);
                }
            }
        }, 2500L);
    }

    private static void startWizardIfNeeded(final Activity activity) {
        if (!enabled || activity == null || activity.isFinishing() || promptedThisSession) {
            return;
        }
        promptedThisSession = true;
        final int nextStep = determineNextWizardStep(activity);
        if (nextStep == STEP_NONE) {
            return;
        }
        Window window = activity.getWindow();
        View decor = window != null ? window.getDecorView() : null;
        if (decor == null) {
            return;
        }
        decor.postDelayed(new Runnable() {
            @Override
            public void run() {
                showWizardStep(activity, nextStep);
            }
        }, 1200L);
    }

    private static int determineNextWizardStep(Context context) {
        if (!hasPostNotificationsPermission(context)
                && !VibeGramSettingsStore.getBoolean(context, KEY_POST_NOTIF_PROMPTED, false)) {
            return STEP_POST_NOTIF;
        }
        if (!isIgnoringBatteryOptimizations(context)
                && !VibeGramSettingsStore.getBoolean(context, KEY_BATTERY_PROMPTED, false)) {
            return STEP_BATTERY;
        }
        if (isXiaomiDevice()
                && !VibeGramSettingsStore.getBoolean(context, KEY_AUTOSTART_PROMPTED, false)) {
            return STEP_AUTOSTART;
        }
        String mutedId = findFirstMutedMessageChannelId(context);
        if (mutedId != null && !isChannelConfirmed(context, mutedId)) {
            pendingChannelId = mutedId;
            return STEP_CHANNEL;
        }
        if ((!areNotificationsEnabled(context) || isXiaomiDevice())
                && !VibeGramSettingsStore.getBoolean(context, KEY_CHANNEL_CONFIRMED, false)) {
            pendingChannelId = null;
            return STEP_CHANNEL;
        }
        return STEP_NONE;
    }

    private static void showWizardStep(final Activity activity, final int step) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        try {
            VibeGramLocale.install();
            if (step == STEP_POST_NOTIF) {
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Разрешение на уведомления", "Notification permission"),
                        VibeGramStrings.pick(
                                "Разрешите Telegram отправку уведомлений, чтобы вы получали сообщения в шторке.",
                                "Allow Telegram to send notifications so incoming messages appear in the shade."
                        ),
                        VibeGramStrings.pick("Разрешить", "Allow"),
                        VibeGramStrings.pick("Позже", "Later"),
                        new Runnable() {
                            @Override
                            public void run() {
                                VibeGramSettingsStore.setBoolean(activity, KEY_POST_NOTIF_PROMPTED, true);
                                pendingReturnStep = STEP_POST_NOTIF;
                                requestPostNotifications(activity);
                            }
                        }
                );
            } else if (step == STEP_BATTERY) {
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Работа в фоне", "Background battery"),
                        VibeGramStrings.pick(
                                "Разрешите «Батарея: Без ограничений», чтобы система не останавливала Telegram в фоне.",
                                "Allow 'Unrestricted' battery usage so the system does not stop Telegram in the background."
                        ),
                        VibeGramStrings.pick("Настроить", "Configure"),
                        VibeGramStrings.pick("Позже", "Later"),
                        new Runnable() {
                            @Override
                            public void run() {
                                VibeGramSettingsStore.setBoolean(activity, KEY_BATTERY_PROMPTED, true);
                                pendingReturnStep = STEP_BATTERY;
                                requestUnrestrictedBattery(activity);
                            }
                        }
                );
            } else if (step == STEP_AUTOSTART) {
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Автозапуск", "Autostart"),
                        VibeGramStrings.pick(
                                "На Xiaomi/HyperOS включите «Автозапуск» для Telegram, чтобы уведомления приходили после перезагрузки и выгрузки приложения.",
                                "On Xiaomi/HyperOS, enable 'Autostart' for Telegram so notifications arrive after reboot or closing the app."
                        ),
                        VibeGramStrings.pick("Настроить", "Configure"),
                        VibeGramStrings.pick("Позже", "Later"),
                        new Runnable() {
                            @Override
                            public void run() {
                                VibeGramSettingsStore.setBoolean(activity, KEY_AUTOSTART_PROMPTED, true);
                                pendingReturnStep = STEP_AUTOSTART;
                                openAutostartSettings(activity);
                            }
                        }
                );
            } else if (step == STEP_CHANNEL) {
                final String targetChannelId = pendingChannelId;
                String msg = isXiaomiDevice()
                        ? VibeGramStrings.pick(
                                "Проверьте системные настройки уведомлений Telegram: отключите «Тихий режим» и включите звук, вибрацию и всплывающие уведомления.",
                                "Check Telegram's system Notification settings: disable 'Silent mode' and enable sound, vibration, and pop-up notifications."
                        )
                        : VibeGramStrings.pick(
                                "В системных настройках Telegram отключены звук, вибрация или уведомления. Включите их в разделе «Уведомления».",
                                "System notification sound, vibration, or alerts are disabled for Telegram. Enable them in Notification settings."
                        );
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Звук, вибрация и всплытие", "Sound, vibration & pop-up"),
                        msg,
                        VibeGramStrings.pick("Настроить", "Configure"),
                        VibeGramStrings.pick("Позже", "Later"),
                        new Runnable() {
                            @Override
                            public void run() {
                                pendingReturnStep = STEP_CHANNEL;
                                openNotificationSettings(activity, targetChannelId);
                            }
                        }
                );
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.wizardStep", t);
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
                if (pendingReturnStep == STEP_NONE || a == null || a.isFinishing()) {
                    return;
                }
                if (!a.getClass().getName().endsWith("LaunchActivity")) {
                    return;
                }
                final int finishedStep = pendingReturnStep;
                pendingReturnStep = STEP_NONE;
                Window w = a.getWindow();
                View d = w != null ? w.getDecorView() : null;
                if (d == null) {
                    return;
                }
                d.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        handleWizardReturn(a, finishedStep);
                    }
                }, 600L);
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

    private static void handleWizardReturn(Activity activity, int finishedStep) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (finishedStep == STEP_CHANNEL) {
            String stillMuted = findFirstMutedMessageChannelId(activity);
            if (stillMuted == null && areNotificationsEnabled(activity)) {
                VibeGramSettingsStore.setBoolean(activity, KEY_CHANNEL_CONFIRMED, true);
                if (pendingChannelId != null) {
                    markChannelConfirmed(activity, pendingChannelId);
                }
                pendingChannelId = null;
                return;
            }
            if (stillMuted != null) {
                pendingChannelId = stillMuted;
                showWizardStep(activity, STEP_CHANNEL);
                return;
            }
            VibeGramSettingsStore.setBoolean(activity, KEY_CHANNEL_CONFIRMED, true);
            pendingChannelId = null;
            return;
        }
        int next = determineNextWizardStep(activity);
        if (next != STEP_NONE) {
            showWizardStep(activity, next);
        }
    }

    private static void runTestNotification(Context context) {
        final Activity activity = VibeGramSettingsRegistry.getHostActivity();
        final Context target = activity != null ? activity : context;
        if (target == null) {
            return;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) target.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            Uri soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = nm.getNotificationChannel(TEST_CHANNEL_ID);
                if (ch == null) {
                    ch = new NotificationChannel(
                            TEST_CHANNEL_ID,
                            VibeGramStrings.pick("Проверка уведомлений", "Notification test"),
                            NotificationManager.IMPORTANCE_HIGH
                    );
                    ch.enableVibration(true);
                    ch.setVibrationPattern(new long[] {0L, 250L, 120L, 250L});
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    ch.setSound(soundUri, attrs);
                    nm.createNotificationChannel(ch);
                }
            }
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(target, TEST_CHANNEL_ID)
                    : new Notification.Builder(target);
            builder.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("VibeGram")
                    .setContentText(VibeGramStrings.pick(
                            "Тестовое уведомление: проверка звука и вибрации",
                            "Test notification: sound and vibration check"
                    ))
                    .setAutoCancel(true);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                builder.setSound(soundUri)
                        .setDefaults(Notification.DEFAULT_VIBRATE | Notification.DEFAULT_LIGHTS)
                        .setPriority(Notification.PRIORITY_HIGH);
            }
            nm.notify(TEST_NOTIFICATION_ID, builder.build());

            if (activity != null && !activity.isFinishing()) {
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Проверка уведомлений", "Notification check"),
                        VibeGramStrings.pick(
                                "Тестовое уведомление отправлено. Был ли звук и вибрация? Если нет — откройте системные настройки и выключите «Тихий режим».",
                                "Test notification sent. Did you get sound and vibration? If not, open system settings and disable Silent mode."
                        ),
                        VibeGramStrings.pick("Открыть настройки", "Open settings"),
                        VibeGramStrings.pick("Всё работает", "It works"),
                        new Runnable() {
                            @Override
                            public void run() {
                                String muted = findFirstMutedMessageChannelId(activity);
                                openNotificationSettings(activity, muted);
                            }
                        }
                );
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.testNotification", t);
        }
    }

    private static boolean isAnyAccountLoggedIn() {
        try {
            Class<?> uc = Class.forName("a6c");
            Method countMethod = uc.getMethod("k");
            Object res = countMethod.invoke(null);
            if (res instanceof Integer) {
                return ((Integer) res) > 0;
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.accountCheck", t);
        }
        return true;
    }

    private static void setTelegramBackgroundPrefs(boolean enable) {
        try {
            Class<?> mc = Class.forName("x87");
            Method getGlobal = mc.getMethod("f1");
            Object res = getGlobal.invoke(null);
            if (res instanceof SharedPreferences) {
                SharedPreferences sp = (SharedPreferences) res;
                sp.edit()
                        .putBoolean("pushService", enable)
                        .putBoolean("pushConnection", enable)
                        .apply();
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.setTgPrefs", t);
        }
    }

    private static boolean hasPostNotificationsPermission(Context context) {
        if (context == null || Build.VERSION.SDK_INT < 33) {
            return true;
        }
        try {
            return context.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.postNotifCheck", t);
            return true;
        }
    }

    private static void requestPostNotifications(Activity activity) {
        if (activity == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                activity.requestPermissions(
                        new String[] {"android.permission.POST_NOTIFICATIONS"},
                        REQ_POST_NOTIFICATIONS
                );
                return;
            } catch (Throwable t) {
                VibeGramLog.warn("bgnotif.requestPostNotif", t);
            }
        }
        openNotificationSettings(activity, null);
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
        for (int i = 0; i < candidates.length; i++) {
            Intent intent = candidates[i];
            try {
                if (!(target instanceof Activity)) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                target.startActivity(intent);
                return;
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

    private static String findFirstMutedMessageChannelId(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return null;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return null;
            }
            List<NotificationChannel> channels = nm.getNotificationChannels();
            if (channels == null) {
                return null;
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
                    return id;
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.channelCheck", t);
        }
        return null;
    }

    private static boolean isChannelConfirmed(Context context, String channelId) {
        String raw = VibeGramSettingsStore.getString(context, KEY_CONFIRMED_CHANNEL_IDS, "");
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        String[] parts = raw.split("\\|");
        for (int i = 0; i < parts.length; i++) {
            if (channelId.equals(parts[i])) {
                return true;
            }
        }
        return false;
    }

    private static void markChannelConfirmed(Context context, String channelId) {
        if (channelId == null || channelId.isEmpty() || isChannelConfirmed(context, channelId)) {
            return;
        }
        String raw = VibeGramSettingsStore.getString(context, KEY_CONFIRMED_CHANNEL_IDS, "");
        List<String> ids = new ArrayList<String>();
        if (raw != null && !raw.isEmpty()) {
            String[] parts = raw.split("\\|");
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].isEmpty()) {
                    ids.add(parts[i]);
                }
            }
        }
        ids.add(channelId);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append('|');
            }
            sb.append(ids.get(i));
        }
        VibeGramSettingsStore.setString(context, KEY_CONFIRMED_CHANNEL_IDS, sb.toString());
    }

    private static void openNotificationSettings(Context context, String channelId) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        Context target = activity != null ? activity : context;
        if (target == null) {
            return;
        }
        String pkg = target.getPackageName();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (channelId != null && !channelId.isEmpty()) {
                try {
                    Intent chIntent = new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS);
                    chIntent.putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                    chIntent.putExtra(Settings.EXTRA_CHANNEL_ID, channelId);
                    if (!(target instanceof Activity)) {
                        chIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    }
                    target.startActivity(chIntent);
                    return;
                } catch (Throwable t) {
                    VibeGramLog.warn("bgnotif.openChannelSettings", t);
                }
            }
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
        setTelegramBackgroundPrefs(newValue);
        if (newValue) {
            VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
        }
        VibeGramKeepAliveService.sync(context);
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, false);
        setTelegramBackgroundPrefs(true);
        VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
        VibeGramKeepAliveService.sync(context);
    }

    @Override
    public void onSettingsImported(Context context) {
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        setTelegramBackgroundPrefs(enabled);
        VibeGramKeepAliveService.sync(context);
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        boolean val = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        sb.append('\n').append("background_notifications: ").append(VibeGramDiagnostics.onOff(val));
    }
}
