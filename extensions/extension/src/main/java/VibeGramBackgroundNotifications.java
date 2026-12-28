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
import app.vibegram.extension.settings.VibeGramSettingsCategory;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.telegram.ui.ActionBar.e;

/**
 * Dedicated top-level "Уведомления" / "Notifications" controller:
 * 1. Keeps pushService, pushConnection, and VibeGramKeepAliveService active without FCM.
 * 2. Ensures out-of-the-box IMPORTANCE_HIGH (heads-up pop-up), sound, and vibration when
 *    Telegram creates non-muted message channels (Lsm7.e0 -> tuneChannelBeforeCreate) and
 *    rotates legacy muted global channels once after login.
 * 3. Runs a reliable post-login setup wizard (verified via La6c.h(i).o()) for Android 13+
 *    POST_NOTIFICATIONS, Unrestricted Battery, OEM Autostart, and HyperOS Silent Mode.
 *
 * Verified against Telegram Android 13.4.6 (build 74211).
 */
public final class VibeGramBackgroundNotifications implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingItem.ValueProvider,
        VibeGramSettingsCategory.ScreenFactory,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.ReloadListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String CATEGORY_NOTIFICATIONS = "vibegram_notifications";
    public static final String PREF_KEY = "background_notifications_enabled";
    public static final String PREF_HIGH_PRIORITY_KEY = "background_notifications_high_priority";

    private static final String KEY_TG_PREFS_APPLIED = "bg_notif_tg_prefs_applied";
    private static final String KEY_ALERT_DEFAULTS_MIGRATED = "bg_notif_alert_defaults_v1";
    private static final String KEY_POST_NOTIF_PROMPTED = "bg_notif_post_notif_prompted";
    private static final String KEY_BATTERY_PROMPTED = "bg_notif_battery_v2_prompted";
    private static final String KEY_AUTOSTART_PROMPTED = "bg_notif_autostart_v2_prompted";
    private static final String KEY_CHANNEL_CONFIRMED = "bg_notif_channel_v2_confirmed";
    private static final String KEY_CONFIRMED_CHANNEL_IDS = "bg_notif_confirmed_channel_ids";

    private static final String ACTION_WIZARD_KEY = "bg_notif_wizard";
    private static final String ACTION_BATTERY_KEY = "bg_notif_battery";
    private static final String ACTION_AUTOSTART_KEY = "bg_notif_autostart";
    private static final String ACTION_SYS_NOTIF_KEY = "bg_notif_system_settings";
    private static final String ACTION_TEST_NOTIF_KEY = "bg_notif_test";

    private static final String TEST_CHANNEL_ID = "vibegram_test_notifications_v2";
    private static final int TEST_NOTIFICATION_ID = 915010;
    private static final int REQ_POST_NOTIFICATIONS = 91501;

    // Verified in Lh7a->b0 (@0876..@0882) of Telegram 13.4.6 (build 74211): Notifications and Sounds row.
    private static final int ICON_SETTINGS_NOTIFICATIONS = 0x7f0807e5;
    private static final int NOTIF_COLOR_TOP = 0xFFF45255;
    private static final int NOTIF_COLOR_BOTTOM = 0xFFDF3955;

    private static final boolean DEFAULT_ENABLED = true;
    private static final boolean DEFAULT_HIGH_PRIORITY = true;

    private static final int STEP_NONE = 0;
    private static final int STEP_POST_NOTIF = 1;
    private static final int STEP_BATTERY = 2;
    private static final int STEP_AUTOSTART = 3;
    private static final int STEP_CHANNEL = 4;

    private static final VibeGramBackgroundNotifications INSTANCE =
            new VibeGramBackgroundNotifications();

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;
    private static volatile boolean highPriorityAlerts = DEFAULT_HIGH_PRIORITY;
    private static volatile boolean wizardCheckedThisSession;
    private static volatile boolean lifecycleHookRegistered;
    private static volatile int pendingReturnStep = STEP_NONE;
    private static volatile String pendingChannelId;

    private VibeGramBackgroundNotifications() {
    }

    public static boolean isModuleInitialized() {
        return initialized;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        highPriorityAlerts = VibeGramSettingsStore.getBoolean(
                context,
                PREF_HIGH_PRIORITY_KEY,
                DEFAULT_HIGH_PRIORITY
        );

        if (enabled && !VibeGramSettingsStore.getBoolean(context, KEY_TG_PREFS_APPLIED, false)) {
            setTelegramBackgroundPrefs(true);
            VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
        }
        VibeGramKeepAliveController.sync(context);

        if (context instanceof Application) {
            registerLifecycleHook((Application) context);
        }

        VibeGramSettingsRegistry.registerPatchModule("background_notifications");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.registerReloadListener(INSTANCE);
        VibeGramSettingsRegistry.registerDiagnosticProvider(INSTANCE);

        VibeGramSettingsRegistry.registerCategory(
                CATEGORY_NOTIFICATIONS,
                VibeGramStrings.text("Уведомления", "Notifications"),
                INSTANCE,
                "settings_sounds",
                ICON_SETTINGS_NOTIFICATIONS,
                NOTIF_COLOR_TOP,
                NOTIF_COLOR_BOTTOM,
                INSTANCE
        );

        VibeGramSettingItem.VisibilityProvider whenEnabled =
                new VibeGramSettingItem.VisibilityProvider() {
                    @Override
                    public boolean isVisible(Context ctx) {
                        return enabled;
                    }
                };

        VibeGramSettingsRegistry.registerSectionItem(
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_delivery",
                10,
                VibeGramStrings.text("Доставка и оповещения", "Delivery & alerts"),
                VibeGramStrings.text(
                        "Держит фоновое соединение без Google FCM и создаёт каналы сообщений со звуком, вибрацией и всплывающими уведомлениями по умолчанию.",
                        "Maintains a background connection without Google FCM and creates message channels with sound, vibration, and pop-up alerts by default."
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
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_delivery",
                10,
                VibeGramStrings.text("Доставка и оповещения", "Delivery & alerts"),
                null,
                VibeGramSettingItem.toggle(
                        PREF_HIGH_PRIORITY_KEY,
                        VibeGramStrings.text(
                                "Звук, вибрация и всплытие из коробки",
                                "Out-of-the-box sound, vibration & pop-up"
                        ),
                        DEFAULT_HIGH_PRIORITY,
                        whenEnabled,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                highPriorityAlerts = newValue;
                                if (newValue) {
                                    ensureOutOfTheBoxAlertDefaults(ctx, true);
                                }
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_system",
                20,
                VibeGramStrings.text("Системные разрешения", "System permissions"),
                VibeGramStrings.text(
                        "На Xiaomi/HyperOS для сторонних APK система может по умолчанию включать «Тихий режим». Если звука или всплытия нет — откройте системные уведомления и включите их.",
                        "On Xiaomi/HyperOS, sideloaded APKs may have 'Silent mode' enabled by the OS. If sound or pop-ups are missing, enable them in system notification settings."
                ),
                VibeGramSettingItem.action(
                        ACTION_WIZARD_KEY,
                        VibeGramStrings.text(
                                "Мастер быстрой настройки",
                                "Quick setup wizard"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return needsAnySystemPermission(ctx)
                                        ? VibeGramStrings.pick("Настроить", "Configure")
                                        : VibeGramStrings.pick("Готово", "Ready");
                            }
                        },
                        whenEnabled,
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                runManualWizard(ctx);
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_system",
                20,
                VibeGramStrings.text("Системные разрешения", "System permissions"),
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
                                return enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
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
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_system",
                20,
                VibeGramStrings.text("Системные разрешения", "System permissions"),
                null,
                VibeGramSettingItem.action(
                        ACTION_AUTOSTART_KEY,
                        VibeGramStrings.text(
                                "Автозапуск (HyperOS / OEM)",
                                "Autostart (HyperOS / OEM)"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return VibeGramStrings.pick("Открыть", "Open");
                            }
                        },
                        new VibeGramSettingItem.VisibilityProvider() {
                            @Override
                            public boolean isVisible(Context ctx) {
                                return enabled && isOemAutostartRom();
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
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_system",
                20,
                VibeGramStrings.text("Системные разрешения", "System permissions"),
                null,
                VibeGramSettingItem.action(
                        ACTION_SYS_NOTIF_KEY,
                        VibeGramStrings.text(
                                "Звук, вибрация и Тихий режим",
                                "Sound, vibration & Silent mode"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                if (!hasPostNotificationsPermission(ctx)
                                        || !areNotificationsEnabled(ctx)) {
                                    return VibeGramStrings.pick("Выкл", "Off");
                                }
                                String degradedId = findFirstDegradedMessageChannelId(ctx);
                                if (degradedId != null) {
                                    return VibeGramStrings.pick("Ограничено", "Restricted");
                                }
                                return VibeGramStrings.pick("Открыть", "Open");
                            }
                        },
                        whenEnabled,
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                String degradedId = findFirstDegradedMessageChannelId(ctx);
                                openNotificationSettings(ctx, degradedId);
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                CATEGORY_NOTIFICATIONS,
                "vibegram_notif_system",
                20,
                VibeGramStrings.text("Системные разрешения", "System permissions"),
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
                        whenEnabled,
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                runTestNotification(ctx);
                            }
                        }
                )
        );
    }

    /**
     * Bytecode hook called from Lsm7.e0 right before NotificationManager.createNotificationChannel.
     * Upgrades newly created non-muted message channels (_private_ and _groups_) to IMPORTANCE_HIGH
     * with default sound and vibration enabled so heads-up pop-up alerts work out of the box.
     */
    public static void tuneChannelBeforeCreate(NotificationChannel channel) {
        if (!enabled || !highPriorityAlerts || channel == null
                || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            String id = channel.getId();
            if (id == null || id.startsWith("vibegram_")) {
                return;
            }
            if (!id.contains("_private_") && !id.contains("_groups_")) {
                return;
            }
            int importance = channel.getImportance();
            if (importance < NotificationManager.IMPORTANCE_DEFAULT) {
                return;
            }
            if (importance == NotificationManager.IMPORTANCE_DEFAULT) {
                channel.setImportance(NotificationManager.IMPORTANCE_HIGH);
            }
            if (!channel.shouldVibrate()) {
                channel.enableVibration(true);
                channel.setVibrationPattern(new long[] {0L, 200L, 100L, 200L});
            }
            if (channel.getSound() == null) {
                Uri defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build();
                channel.setSound(defaultSound, attrs);
            }
            channel.setShowBadge(true);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.tuneChannel", t);
        }
    }

    /**
     * Entry point retained for LaunchActivity.onCreate hook; ensures lifecycle callback
     * is registered even if Application context was wrapped.
     */
    public static void maybePromptOnLaunch(final Activity activity) {
        if (!enabled || activity == null) {
            return;
        }
        try {
            registerLifecycleHook(activity.getApplication());
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.maybePrompt", t);
        }
    }

    private static void registerLifecycleHook(Application app) {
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
                if (!enabled || a == null || a.isFinishing()) {
                    return;
                }
                if (!a.getClass().getName().endsWith("LaunchActivity")) {
                    return;
                }
                Window w = a.getWindow();
                View d = w != null ? w.getDecorView() : null;
                if (d == null) {
                    return;
                }
                if (pendingReturnStep != STEP_NONE) {
                    final int finishedStep = pendingReturnStep;
                    pendingReturnStep = STEP_NONE;
                    d.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            handleWizardReturn(a, finishedStep);
                        }
                    }, 600L);
                    return;
                }
                if (!wizardCheckedThisSession) {
                    d.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            checkAndStartAutoWizard(a);
                        }
                    }, 1200L);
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

    private static void checkAndStartAutoWizard(final Activity activity) {
        if (!enabled || activity == null || activity.isFinishing() || wizardCheckedThisSession) {
            return;
        }
        if (!isAnyAccountLoggedIn()) {
            scheduleWizardWhenLoggedIn(activity);
            return;
        }
        wizardCheckedThisSession = true;
        if (highPriorityAlerts) {
            ensureOutOfTheBoxAlertDefaults(activity, false);
        }
        int nextStep = determineNextWizardStep(activity, false);
        if (nextStep != STEP_NONE) {
            showWizardStep(activity, nextStep);
        }
    }

    private static void scheduleWizardWhenLoggedIn(final Activity activity) {
        if (activity == null || activity.isFinishing() || wizardCheckedThisSession) {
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
                if (!enabled || activity.isFinishing() || wizardCheckedThisSession) {
                    return;
                }
                if (isAnyAccountLoggedIn()) {
                    checkAndStartAutoWizard(activity);
                } else {
                    scheduleWizardWhenLoggedIn(activity);
                }
            }
        }, 2000L);
    }

    private static void runManualWizard(Context context) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        if (activity == null && context instanceof Activity) {
            activity = (Activity) context;
        }
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (highPriorityAlerts) {
            ensureOutOfTheBoxAlertDefaults(activity, true);
        }
        int step = determineNextWizardStep(activity, true);
        if (step != STEP_NONE) {
            showWizardStep(activity, step);
        } else {
            openNotificationSettings(activity, findFirstDegradedMessageChannelId(activity));
        }
    }

    private static boolean needsAnySystemPermission(Context context) {
        return !hasPostNotificationsPermission(context)
                || !areNotificationsEnabled(context)
                || !isIgnoringBatteryOptimizations(context)
                || findFirstDegradedMessageChannelId(context) != null
                || (isXiaomiDevice()
                        && (!VibeGramSettingsStore.getBoolean(context, KEY_AUTOSTART_PROMPTED, false)
                                || !VibeGramSettingsStore.getBoolean(context, KEY_CHANNEL_CONFIRMED, false)));
    }

    private static int determineNextWizardStep(Context context, boolean forceInteractive) {
        if (!hasPostNotificationsPermission(context)
                && (forceInteractive
                        || !VibeGramSettingsStore.getBoolean(context, KEY_POST_NOTIF_PROMPTED, false))) {
            return STEP_POST_NOTIF;
        }
        if (!isIgnoringBatteryOptimizations(context)
                && (forceInteractive
                        || !VibeGramSettingsStore.getBoolean(context, KEY_BATTERY_PROMPTED, false))) {
            return STEP_BATTERY;
        }
        if (isXiaomiDevice()
                && !VibeGramSettingsStore.getBoolean(context, KEY_AUTOSTART_PROMPTED, false)) {
            return STEP_AUTOSTART;
        }
        String degradedId = findFirstDegradedMessageChannelId(context);
        if (degradedId != null && (forceInteractive || !isChannelConfirmed(context, degradedId))) {
            pendingChannelId = degradedId;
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
                        VibeGramStrings.pick(
                                "Шаг 1: Разрешение на уведомления",
                                "Step 1: Notification permission"
                        ),
                        VibeGramStrings.pick(
                                "Разрешите Telegram отправку уведомлений, чтобы входящие сообщения отображались со звуком и всплывающим окном.",
                                "Allow Telegram to send notifications so incoming messages appear with sound and pop-up alerts."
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
                        VibeGramStrings.pick(
                                "Фоновые уведомления: Батарея",
                                "Background notifications: Battery"
                        ),
                        VibeGramStrings.pick(
                                "Выберите «Без ограничений», чтобы система не закрывала фоновое соединение Telegram.",
                                "Select 'Unrestricted' so the system does not kill Telegram's background connection."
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
                        VibeGramStrings.pick(
                                "Фоновые уведомления: Автозапуск",
                                "Background notifications: Autostart"
                        ),
                        VibeGramStrings.pick(
                                "На Xiaomi/HyperOS включите «Автозапуск» для Telegram, чтобы уведомления приходили при закрытом приложении и после перезагрузки.",
                                "On Xiaomi/HyperOS, enable 'Autostart' for Telegram so notifications arrive when closed or after reboot."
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
                                "На Xiaomi/HyperOS для APK из Morphe система часто включает «Тихий режим» (выключены звук и вибрация). Откройте «Уведомления» и включите звук, вибрацию и всплывающие уведомления.",
                                "On Xiaomi/HyperOS, sideloaded APKs often have 'Silent mode' enabled by the OS (sound and vibration off). Open Notification settings and enable sound, vibration, and pop-up alerts."
                        )
                        : VibeGramStrings.pick(
                                "В системных настройках Telegram ограничены звук, вибрация или всплывающие уведомления. Включите их в разделе «Уведомления».",
                                "System notification sound, vibration, or pop-ups are restricted for Telegram. Enable them in Notification settings."
                        );
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick(
                                "Звук, вибрация и всплывающие окна",
                                "Sound, vibration & pop-up alerts"
                        ),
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

    private static void handleWizardReturn(Activity activity, int finishedStep) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        if (finishedStep == STEP_CHANNEL) {
            String stillDegraded = findFirstDegradedMessageChannelId(activity);
            if (stillDegraded == null && areNotificationsEnabled(activity)) {
                VibeGramSettingsStore.setBoolean(activity, KEY_CHANNEL_CONFIRMED, true);
                if (pendingChannelId != null) {
                    markChannelConfirmed(activity, pendingChannelId);
                }
                pendingChannelId = null;
                return;
            }
            if (stillDegraded != null) {
                pendingChannelId = stillDegraded;
                showWizardStep(activity, STEP_CHANNEL);
                return;
            }
            VibeGramSettingsStore.setBoolean(activity, KEY_CHANNEL_CONFIRMED, true);
            pendingChannelId = null;
            return;
        }
        int next = determineNextWizardStep(activity, false);
        if (next != STEP_NONE) {
            showWizardStep(activity, next);
        }
    }

    /**
     * Ensures Telegram's per-account notification preferences default to sound + vibration +
     * high priority (pop-up), and rotates any legacy global _private_/_groups_ channels that
     * were created below IMPORTANCE_HIGH or without sound/vibration so Telegram recreates them cleanly.
     */
    private static void ensureOutOfTheBoxAlertDefaults(Context context, boolean force) {
        if (context == null) {
            return;
        }
        if (!force && VibeGramSettingsStore.getBoolean(context, KEY_ALERT_DEFAULTS_MIGRATED, false)) {
            return;
        }
        boolean touchedAnyAccount = false;
        try {
            Class<?> ucClass = Class.forName("a6c");
            Method getUc = ucClass.getMethod("h", int.class);
            Method isActivated = ucClass.getMethod("o");
            Class<?> aiClass = Class.forName("h5");
            Method getAi = aiClass.getMethod("a", int.class);
            Method getNotifPrefs = aiClass.getMethod("d");

            for (int account = 0; account < 4; account++) {
                Object uc = getUc.invoke(null, account);
                if (uc == null || !Boolean.TRUE.equals(isActivated.invoke(uc))) {
                    continue;
                }
                Object ai = getAi.invoke(null, account);
                Object prefsObj = ai != null ? getNotifPrefs.invoke(ai) : null;
                if (!(prefsObj instanceof SharedPreferences)) {
                    continue;
                }
                touchedAnyAccount = true;
                SharedPreferences sp = (SharedPreferences) prefsObj;
                SharedPreferences.Editor editor = sp.edit();
                boolean changed = false;

                if (!sp.contains("EnableAll") || !sp.getBoolean("EnableAll", true)) {
                    editor.putBoolean("EnableAll", true);
                    changed = true;
                }
                if (!sp.contains("EnableGroup") || !sp.getBoolean("EnableGroup", true)) {
                    editor.putBoolean("EnableGroup", true);
                    changed = true;
                }
                if (!sp.contains("EnablePreviewAll")) {
                    editor.putBoolean("EnablePreviewAll", true);
                    changed = true;
                }
                if (!sp.contains("EnablePreviewGroup")) {
                    editor.putBoolean("EnablePreviewGroup", true);
                    changed = true;
                }
                if (sp.getInt("priority_messages", 1) == 0) {
                    editor.putInt("priority_messages", 1);
                    changed = true;
                }
                if (sp.getInt("priority_group", 1) == 0) {
                    editor.putInt("priority_group", 1);
                    changed = true;
                }
                if (sp.getInt("vibrate_messages", 0) == 2) {
                    editor.putInt("vibrate_messages", 0);
                    changed = true;
                }
                if (sp.getInt("vibrate_group", 0) == 2) {
                    editor.putInt("vibrate_group", 0);
                    changed = true;
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    changed |= rotateGlobalChannelIfDegraded(context, sp, editor, "private", "overwrite_private");
                    changed |= rotateGlobalChannelIfDegraded(context, sp, editor, "groups", "overwrite_group");
                }

                if (changed) {
                    editor.apply();
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.alertDefaults", t);
        }
        if (touchedAnyAccount) {
            VibeGramSettingsStore.setBoolean(context, KEY_ALERT_DEFAULTS_MIGRATED, true);
        }
    }

    private static boolean rotateGlobalChannelIfDegraded(
            Context context,
            SharedPreferences sp,
            SharedPreferences.Editor editor,
            String key,
            String overwriteKey
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return false;
        }
        String channelId = sp.getString(key, null);
        if (channelId == null || channelId.isEmpty()) {
            return false;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return false;
            }
            NotificationChannel ch = nm.getNotificationChannel(channelId);
            if (ch == null) {
                return false;
            }
            if (ch.getImportance() >= NotificationManager.IMPORTANCE_HIGH
                    && ch.getSound() != null
                    && ch.shouldVibrate()) {
                return false;
            }
            nm.deleteNotificationChannel(channelId);
            editor.remove(key);
            editor.remove(key + "_s");
            editor.remove(overwriteKey);
            return true;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.rotateChannel", t);
            return false;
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
                            "Тест: звук, вибрация и всплывающее уведомление",
                            "Test: sound, vibration, and pop-up notification"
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
                                "Тестовое уведомление отправлено. Сработали ли звук, вибрация и всплывающее окно? Если нет — откройте системные настройки и отключите «Тихий режим».",
                                "Test notification sent. Did sound, vibration, and pop-up work? If not, open system settings and disable Silent mode."
                        ),
                        VibeGramStrings.pick("Открыть настройки", "Open settings"),
                        VibeGramStrings.pick("Всё работает", "It works"),
                        new Runnable() {
                            @Override
                            public void run() {
                                String degraded = findFirstDegradedMessageChannelId(activity);
                                openNotificationSettings(activity, degraded);
                            }
                        }
                );
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.testNotification", t);
        }
    }

    /**
     * Verified in LaunchActivity.onCreate (@0036..@0044) of Telegram 13.4.6 (build 74211):
     * La6c.h(accountIndex).o() returns UserConfig.isClientActivated().
     * Note: La6c.k() returns selectedAccount index (0 for primary account), NOT account count!
     */
    private static boolean isAnyAccountLoggedIn() {
        try {
            Class<?> uc = Class.forName("a6c");
            Method getInstance = uc.getMethod("h", int.class);
            Method isActivated = uc.getMethod("o");
            for (int i = 0; i < 4; i++) {
                Object inst = getInstance.invoke(null, i);
                if (inst != null && Boolean.TRUE.equals(isActivated.invoke(inst))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.accountCheck", t);
            return true;
        }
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

    private static String findFirstDegradedMessageChannelId(Context context) {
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
                int minImp = highPriorityAlerts
                        ? NotificationManager.IMPORTANCE_HIGH
                        : NotificationManager.IMPORTANCE_DEFAULT;
                if (ch.getImportance() < minImp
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

    private static boolean isOemAutostartRom() {
        String m = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase(Locale.ROOT) : "";
        return isXiaomiDevice()
                || m.contains("oppo")
                || m.contains("realme")
                || m.contains("oneplus")
                || m.contains("huawei")
                || m.contains("honor")
                || m.contains("samsung");
    }

    @Override
    public CharSequence getValue(Context context) {
        if (!enabled) {
            return VibeGramStrings.pick("Выкл", "Off");
        }
        if (needsAnySystemPermission(context)) {
            return VibeGramStrings.pick("Требуется настройка", "Setup needed");
        }
        return VibeGramStrings.pick("Активно", "Active");
    }

    @Override
    public e createScreen(String categoryId) {
        return new VibeGramNotificationsGroupScreen();
    }

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
        setTelegramBackgroundPrefs(newValue);
        if (newValue) {
            VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
            if (highPriorityAlerts) {
                ensureOutOfTheBoxAlertDefaults(context, true);
            }
        }
        VibeGramKeepAliveController.sync(context);
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        highPriorityAlerts = DEFAULT_HIGH_PRIORITY;
        VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, false);
        setTelegramBackgroundPrefs(true);
        VibeGramSettingsStore.setBoolean(context, KEY_TG_PREFS_APPLIED, true);
        ensureOutOfTheBoxAlertDefaults(context, true);
        VibeGramKeepAliveController.sync(context);
    }

    @Override
    public void onSettingsImported(Context context) {
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        highPriorityAlerts = VibeGramSettingsStore.getBoolean(
                context,
                PREF_HIGH_PRIORITY_KEY,
                DEFAULT_HIGH_PRIORITY
        );
        setTelegramBackgroundPrefs(enabled);
        VibeGramKeepAliveController.sync(context);
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        boolean val = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        boolean hp = VibeGramSettingsStore.getBoolean(
                context,
                PREF_HIGH_PRIORITY_KEY,
                DEFAULT_HIGH_PRIORITY
        );
        sb.append('\n')
                .append("background_notifications: ")
                .append(VibeGramDiagnostics.onOff(val))
                .append(" (high_priority=")
                .append(VibeGramDiagnostics.onOff(hp))
                .append(", battery_unrestricted=")
                .append(VibeGramDiagnostics.onOff(isIgnoringBatteryOptimizations(context)))
                .append(')');
    }
}
