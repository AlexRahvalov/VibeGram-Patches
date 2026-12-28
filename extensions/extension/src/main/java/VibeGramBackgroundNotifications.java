import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import app.vibegram.extension.settings.VibeGramDiagnostics;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.RequestDelegate;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;

/**
 * Two-stage background notification controller for Telegram 13.4.6 (build 74211):
 * 1. Supplies official Telegram Google Play certificate SHA-1 in Firebase Installations'
 *    "X-Android-Cert" header (Lle4.c) so native Google FCM registers when stock API ID is used.
 * 2. When a custom API ID is used (app.vibegram.custom_api_credentials meta-data or manual mode)
 *    or when Firebase / Telegram's server turns down FCM registration, automatically enables
 *    Telegram's native Background Connection + Keep-Alive NotificationsService promoted to a
 *    quiet Foreground Service, while respecting any explicit manual overrides in Telegram Settings.
 */
public final class VibeGramBackgroundNotifications implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.ReloadListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String PREF_KEY = "background_notifications_enabled";
    public static final String PREF_MODE_KEY = "background_notifications_mode";

    public static final int MODE_AUTO = 0;
    public static final int MODE_KEEP_ALIVE = 1;
    public static final int MODE_FCM_ONLY = 2;

    private static final String OFFICIAL_TELEGRAM_PKG = "org.telegram.messenger";
    // Extracted from APK Signature Scheme v2/v3 of official Google Play Telegram 13.4.6 (74211).
    private static final String OFFICIAL_TELEGRAM_CERT_SHA1 =
            "9723E5838612E9C7C08CA2C6573B6026D7A51F8F";
    private static final String META_CUSTOM_API = "app.vibegram.custom_api_credentials";

    private static final String KEY_SERVER_PUSH_REJECTED = "bg_notif_server_push_rejected";
    private static final String KEY_SERVER_PUSH_ACCEPTED = "bg_notif_server_push_accepted";
    private static final String KEY_LEGACY_CLEANUP_DONE = "fcm_repair_legacy_cleanup_v1";
    private static final String LEGACY_TG_PREFS_KEY = "bg_notif_tg_prefs_applied";

    private static final String ACTION_MODE_KEY = "bg_notif_delivery_mode";
    private static final String ACTION_PERMS_KEY = "bg_notif_bg_perms";
    private static final String INFO_STATUS_KEY = "fcm_repair_status";

    private static final String KEEP_ALIVE_CHANNEL_ID = "vibegram_tg_keep_alive";
    private static final int KEEP_ALIVE_NOTIFICATION_ID = 915011;
    private static final int RESTART_ALARM_REQ_CODE = 915012;
    private static final int FGS_TYPE_SPECIAL_USE = 0x40000000;

    private static final boolean DEFAULT_ENABLED = true;

    private static final VibeGramBackgroundNotifications INSTANCE =
            new VibeGramBackgroundNotifications();

    private static volatile boolean initialized;
    private static volatile boolean prefLoaded;
    private static volatile boolean enabled = DEFAULT_ENABLED;
    private static volatile int deliveryMode = MODE_AUTO;
    private static volatile boolean customApiPatched;
    private static volatile boolean serverPushRejected;
    private static volatile boolean serverPushAccepted;

    private VibeGramBackgroundNotifications() {
    }

    public static void init(final Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        loadState(context);
        cleanupLegacyWorkaroundsOnce(context);
        if (enabled && deliveryMode != MODE_KEEP_ALIVE) {
            clearFailedFirebaseInstallationsCache(context);
        }
        VibeGramKeepAliveController.sync(context);
        applyActiveTransport(context);

        VibeGramSettingsRegistry.registerPatchModule("background_notifications");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.registerReloadListener(INSTANCE);
        VibeGramSettingsRegistry.registerDiagnosticProvider(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingItem.VisibilityProvider whenEnabled =
                new VibeGramSettingItem.VisibilityProvider() {
                    @Override
                    public boolean isVisible(Context ctx) {
                        return enabled;
                    }
                };

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                VibeGramStrings.text(
                        "Восстанавливает Google Firebase Push (FCM). Со своим API ID автоматически переключается на тихую фоновую службу и фоновое соединение Telegram. На HyperOS для фоновой службы включите «Автозапуск» и «Батарея: Без ограничений».",
                        "Repairs Google Firebase Push (FCM). With a custom API ID, automatically falls back to Telegram's quiet Keep-Alive service and Background Connection. On HyperOS, enable Autostart and Unrestricted battery for Keep-Alive."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text(
                                "Фоновые уведомления",
                                "Background notifications"
                        ),
                        DEFAULT_ENABLED,
                        INSTANCE
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.action(
                        ACTION_MODE_KEY,
                        VibeGramStrings.text(
                                "Режим доставки",
                                "Delivery mode"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return formatModeLabel(deliveryMode);
                            }
                        },
                        whenEnabled,
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(final Context ctx, final Runnable refreshList) {
                                showModePicker(ctx, refreshList);
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.action(
                        ACTION_PERMS_KEY,
                        VibeGramStrings.text(
                                "Разрешения для фона (Батарея / Автозапуск)",
                                "Background permissions (Battery / Autostart)"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return isIgnoringBatteryOptimizations(ctx)
                                        ? VibeGramStrings.pick("Открыть", "Open")
                                        : VibeGramStrings.pick("Настроить", "Configure");
                            }
                        },
                        new VibeGramSettingItem.VisibilityProvider() {
                            @Override
                            public boolean isVisible(Context ctx) {
                                return enabled && shouldUseKeepAliveFallback();
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                showPermissionsPicker(ctx, refreshList);
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления", "Notifications"),
                null,
                VibeGramSettingItem.info(
                        INFO_STATUS_KEY,
                        VibeGramStrings.text(
                                "Активный канал",
                                "Active transport"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return resolveActiveTransportLabel();
                            }
                        }
                )
        );
    }

    private static void loadState(Context context) {
        if (context == null) {
            return;
        }
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        deliveryMode = VibeGramSettingsStore.getInt(context, PREF_MODE_KEY, MODE_AUTO);
        if (deliveryMode < MODE_AUTO || deliveryMode > MODE_FCM_ONLY) {
            deliveryMode = MODE_AUTO;
        }
        customApiPatched = detectCustomApiMetaData(context);
        serverPushRejected = VibeGramSettingsStore.getBoolean(
                context,
                KEY_SERVER_PUSH_REJECTED,
                false
        );
        serverPushAccepted = VibeGramSettingsStore.getBoolean(
                context,
                KEY_SERVER_PUSH_ACCEPTED,
                false
        );
        prefLoaded = true;
    }

    private static void ensureStateLoaded() {
        if (prefLoaded) {
            return;
        }
        Context appCtx = resolveAppContext();
        if (appCtx != null) {
            loadState(appCtx);
        }
    }

    public static boolean shouldUseKeepAliveFallback() {
        ensureStateLoaded();
        if (!enabled) {
            return false;
        }
        if (deliveryMode == MODE_KEEP_ALIVE) {
            return true;
        }
        if (deliveryMode == MODE_FCM_ONLY) {
            return false;
        }
        return customApiPatched
                || serverPushRejected
                || "failed".equals(queryFcmTokenStateCode());
    }

    /**
     * Bytecode hook in Lle4.c(URL, String): supplies official Telegram SHA-1 to Firebase Installations.
     */
    public static String resolveFirebaseCertHash(String currentHash) {
        try {
            ensureStateLoaded();
            if (!enabled || deliveryMode == MODE_KEEP_ALIVE) {
                return currentHash;
            }
            Context appCtx = resolveAppContext();
            if (appCtx != null && !OFFICIAL_TELEGRAM_PKG.equals(appCtx.getPackageName())) {
                return currentHash;
            }
            return OFFICIAL_TELEGRAM_CERT_SHA1;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.resolveCert", t);
            return enabled ? OFFICIAL_TELEGRAM_CERT_SHA1 : currentHash;
        }
    }

    /**
     * Bytecode hook in Lx87.l4(int, String) wrapping TL_account.registerDevice callback.
     */
    public static RequestDelegate wrapPushRegisterDelegate(final RequestDelegate original) {
        return new RequestDelegate() {
            @Override
            public void run(TLObject response, TLRPC.TL_error error) {
                if (original != null) {
                    original.run(response, error);
                }
                try {
                    boolean accepted = error == null
                            && response != null
                            && response.getClass().getName().endsWith("TL_boolTrue");
                    Context ctx = resolveAppContext();
                    if (accepted && !customApiPatched) {
                        serverPushAccepted = true;
                        serverPushRejected = false;
                        if (ctx != null) {
                            VibeGramSettingsStore.setBoolean(ctx, KEY_SERVER_PUSH_ACCEPTED, true);
                            VibeGramSettingsStore.setBoolean(ctx, KEY_SERVER_PUSH_REJECTED, false);
                            applyActiveTransport(ctx);
                        }
                    } else if (!accepted) {
                        serverPushRejected = true;
                        serverPushAccepted = false;
                        if (ctx != null) {
                            VibeGramSettingsStore.setBoolean(ctx, KEY_SERVER_PUSH_REJECTED, true);
                            VibeGramSettingsStore.setBoolean(ctx, KEY_SERVER_PUSH_ACCEPTED, false);
                            applyActiveTransport(ctx);
                        }
                    }
                } catch (Throwable t) {
                    VibeGramLog.warn("bgnotif.registerDeviceCb", t);
                }
            }
        };
    }

    /**
     * Bytecode hook in Lts7.onComplete(Task) when Firebase token retrieval fails (__FIREBASE_FAILED__).
     */
    public static void onFirebaseRegistrationFailed() {
        try {
            serverPushRejected = true;
            Context ctx = resolveAppContext();
            if (ctx != null) {
                VibeGramSettingsStore.setBoolean(ctx, KEY_SERVER_PUSH_REJECTED, true);
                applyActiveTransport(ctx);
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.fbFailedHook", t);
        }
    }

    /**
     * Bytecode hook at entry of Lorg/telegram/messenger/a;->s()V.
     * Starts Telegram's own NotificationsService as a foreground service when fallback is active,
     * unless the user explicitly turned off Keep-Alive Service in Telegram Settings.
     */
    public static boolean handleStartPushService() {
        try {
            if (!shouldUseKeepAliveFallback()) {
                return false;
            }
            SharedPreferences globalNotif = getTelegramGlobalNotificationsPrefs();
            if (globalNotif != null && globalNotif.contains("pushService")) {
                if (!globalNotif.getBoolean("pushService", true)) {
                    return false;
                }
            }
            Context ctx = resolveAppContext();
            if (ctx == null) {
                return false;
            }
            Intent intent = new Intent();
            intent.setClassName(ctx, "org.telegram.messenger.NotificationsService");
            ComponentName started = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? ctx.startForegroundService(intent)
                    : ctx.startService(intent);
            if (started == null) {
                VibeGramLog.warn("bgnotif.startNotifSvcNull", new IllegalStateException());
            }
            return true;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.handleStartPushService", t);
            return true;
        }
    }

    /**
     * Bytecode hook at entry of ConnectionsManager.isPushConnectionEnabled().
     * Returns 1 (true) when fallback is active and user hasn't manually set pushConnection,
     * or -1 to defer to Telegram's stock implementation.
     */
    public static int overridePushConnectionEnabled() {
        try {
            if (!shouldUseKeepAliveFallback()) {
                return -1;
            }
            SharedPreferences globalNotif = getTelegramGlobalNotificationsPrefs();
            if (globalNotif != null && globalNotif.contains("pushConnection")) {
                return -1;
            }
            return 1;
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.overridePushConn", t);
            return -1;
        }
    }

    /**
     * Bytecode hook at entry of NotificationsService.onStartCommand().
     * Promotes Telegram's native NotificationsService to a quiet Foreground Service when fallback is active.
     */
    public static void onNotificationsServiceStart(Service service) {
        if (service == null || !shouldPromoteNotificationsService()) {
            return;
        }
        try {
            VibeGramLocale.install();
            ensureKeepAliveChannel(service);
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(service, KEEP_ALIVE_CHANNEL_ID)
                    : new Notification.Builder(service);
            Notification notification = builder
                    .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                    .setContentTitle("Telegram")
                    .setContentText(VibeGramStrings.pick(
                            "Фоновое соединение активно",
                            "Background connection active"
                    ))
                    .setOngoing(true)
                    .build();

            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    Method m = Service.class.getMethod(
                            "startForeground",
                            int.class,
                            Notification.class,
                            int.class
                    );
                    m.invoke(service, KEEP_ALIVE_NOTIFICATION_ID, notification, FGS_TYPE_SPECIAL_USE);
                    return;
                } catch (Throwable t) {
                    VibeGramLog.warn("bgnotif.startFg34", t);
                }
            }
            service.startForeground(KEEP_ALIVE_NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.promoteNotifSvc", t);
        }
    }

    /**
     * Bytecode hook at entry of NotificationsService.onDestroy().
     * Stops foreground state and schedules a backup AlarmManager restart broadcast (org.telegram.start)
     * in 2.5 seconds if fallback Keep-Alive should remain running.
     */
    public static void onNotificationsServiceDestroy(Service service) {
        if (service == null) {
            return;
        }
        try {
            service.stopForeground(true);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.stopFg", t);
        }
        if (!shouldPromoteNotificationsService()) {
            return;
        }
        try {
            AlarmManager am = (AlarmManager) service.getSystemService(Context.ALARM_SERVICE);
            if (am == null) {
                return;
            }
            Intent restart = new Intent("org.telegram.start");
            restart.setPackage(service.getPackageName());
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getBroadcast(
                    service,
                    RESTART_ALARM_REQ_CODE,
                    restart,
                    flags
            );
            long triggerAt = SystemClock.elapsedRealtime() + 2500L;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.scheduleRestart", t);
        }
    }

    private static boolean shouldPromoteNotificationsService() {
        if (!shouldUseKeepAliveFallback()) {
            return false;
        }
        SharedPreferences globalNotif = getTelegramGlobalNotificationsPrefs();
        if (globalNotif != null && globalNotif.contains("pushService")) {
            return globalNotif.getBoolean("pushService", true);
        }
        return true;
    }

    private static void applyActiveTransport(Context context) {
        if (context == null) {
            return;
        }
        try {
            boolean useFallback = shouldUseKeepAliveFallback();
            for (int account = 0; account < 4; account++) {
                try {
                    ConnectionsManager cm = ConnectionsManager.getInstance(account);
                    if (cm != null) {
                        cm.setPushConnectionEnabled(cm.isPushConnectionEnabled());
                    }
                } catch (Throwable t) {
                    VibeGramLog.warn("bgnotif.syncPushConn", t);
                }
            }
            if (useFallback) {
                handleStartPushService();
            } else {
                SharedPreferences globalNotif = getTelegramGlobalNotificationsPrefs();
                boolean userForcedOn = globalNotif != null
                        && globalNotif.contains("pushService")
                        && globalNotif.getBoolean("pushService", false);
                if (!userForcedOn) {
                    Intent intent = new Intent();
                    intent.setClassName(context, "org.telegram.messenger.NotificationsService");
                    context.stopService(intent);
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.applyTransport", t);
        }
    }

    private static void ensureKeepAliveChannel(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context == null) {
            return;
        }
        NotificationManager nm =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(KEEP_ALIVE_CHANNEL_ID) != null) {
            return;
        }
        NotificationChannel ch = new NotificationChannel(
                KEEP_ALIVE_CHANNEL_ID,
                VibeGramStrings.pick("Фоновая доставка Telegram", "Telegram background delivery"),
                NotificationManager.IMPORTANCE_LOW
        );
        ch.setSound(null, null);
        ch.enableVibration(false);
        ch.enableLights(false);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private static void showModePicker(final Context context, final Runnable refreshList) {
        Activity activity = VibeGramSettingsRegistry.getHostActivity();
        if (activity == null && context instanceof Activity) {
            activity = (Activity) context;
        }
        if (activity == null) {
            return;
        }
        CharSequence[] labels = new CharSequence[] {
                formatModeLabel(MODE_AUTO),
                formatModeLabel(MODE_KEEP_ALIVE),
                formatModeLabel(MODE_FCM_ONLY)
        };
        VibeGramDialogs.showChoiceList(
                activity,
                VibeGramStrings.pick("Режим доставки", "Delivery mode"),
                labels,
                new VibeGramDialogs.ChoiceCallback() {
                    @Override
                    public void onSelected(int index) {
                        int chosen = (index >= MODE_AUTO && index <= MODE_FCM_ONLY)
                                ? index
                                : MODE_AUTO;
                        deliveryMode = chosen;
                        VibeGramSettingsStore.setInt(context, PREF_MODE_KEY, chosen);
                        applyActiveTransport(context);
                        if (refreshList != null) {
                            refreshList.run();
                        }
                    }
                }
        );
    }

    private static void showPermissionsPicker(final Context context, final Runnable refreshList) {
        final Activity activity = VibeGramSettingsRegistry.getHostActivity();
        final Context target = activity != null ? activity : context;
        if (activity == null) {
            requestUnrestrictedBattery(target);
            return;
        }
        CharSequence[] labels = new CharSequence[] {
                VibeGramStrings.pick(
                        "Батарея: Без ограничений",
                        "Battery: Unrestricted"
                ),
                VibeGramStrings.pick(
                        "Автозапуск (HyperOS / MIUI / OEM)",
                        "Autostart (HyperOS / MIUI / OEM)"
                ),
                VibeGramStrings.pick(
                        "Системные настройки уведомлений",
                        "System notification settings"
                )
        };
        VibeGramDialogs.showChoiceList(
                activity,
                VibeGramStrings.pick("Разрешения для фона", "Background permissions"),
                labels,
                new VibeGramDialogs.ChoiceCallback() {
                    @Override
                    public void onSelected(int index) {
                        if (index == 0) {
                            requestUnrestrictedBattery(target);
                        } else if (index == 1) {
                            openAutostartSettings(target);
                        } else if (index == 2) {
                            openAppNotificationSettings(target);
                        }
                        if (refreshList != null) {
                            refreshList.run();
                        }
                    }
                }
        );
    }

    private static CharSequence formatModeLabel(int mode) {
        if (mode == MODE_KEEP_ALIVE) {
            return VibeGramStrings.pick(
                    "Фоновая служба (свой API ID)",
                    "Keep-Alive (custom API ID)"
            );
        }
        if (mode == MODE_FCM_ONLY) {
            return VibeGramStrings.pick(
                    "Только Google FCM",
                    "Google FCM only"
            );
        }
        return VibeGramStrings.pick(
                "Авто (FCM → Фоновая служба)",
                "Auto (FCM → Keep-Alive)"
        );
    }

    private static CharSequence resolveActiveTransportLabel() {
        ensureStateLoaded();
        if (!enabled) {
            return VibeGramStrings.pick("Выкл", "Off");
        }
        if (shouldUseKeepAliveFallback()) {
            if (customApiPatched || deliveryMode == MODE_KEEP_ALIVE) {
                return VibeGramStrings.pick(
                        "Фоновая служба (свой API ID)",
                        "Keep-Alive (custom API ID)"
                );
            }
            return VibeGramStrings.pick(
                    "Фоновая служба (откат FCM)",
                    "Keep-Alive (FCM fallback)"
            );
        }
        String fcmState = queryFcmTokenStateCode();
        if ("connected".equals(fcmState) && (serverPushAccepted || isAnyAccountRegisteredForPush())) {
            return VibeGramStrings.pick(
                    "Google FCM (принят сервером)",
                    "Google FCM (server registered)"
            );
        }
        if ("connected".equals(fcmState)) {
            return VibeGramStrings.pick(
                    "Google FCM (токен получен)",
                    "Google FCM (token acquired)"
            );
        }
        return VibeGramStrings.pick("Ожидание", "Pending");
    }

    private static boolean detectCustomApiMetaData(Context context) {
        if (context == null) {
            return false;
        }
        try {
            PackageManager pm = context.getPackageManager();
            if (pm == null) {
                return false;
            }
            ApplicationInfo ai = pm.getApplicationInfo(
                    context.getPackageName(),
                    PackageManager.GET_META_DATA
            );
            Bundle meta = ai != null ? ai.metaData : null;
            return meta != null && meta.getBoolean(META_CUSTOM_API, false);
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.metaCheck", t);
            return false;
        }
    }

    private static boolean isAnyAccountRegisteredForPush() {
        try {
            Class<?> uc = Class.forName("a6c");
            Method getInst = uc.getMethod("h", int.class);
            Method isAct = uc.getMethod("o");
            Field regField = uc.getDeclaredField("d");
            regField.setAccessible(true);
            for (int i = 0; i < 4; i++) {
                Object inst = getInst.invoke(null, i);
                if (inst != null
                        && Boolean.TRUE.equals(isAct.invoke(inst))
                        && Boolean.TRUE.equals(regField.get(inst))) {
                    return true;
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.regPushCheck", t);
        }
        return false;
    }

    private static SharedPreferences getTelegramGlobalNotificationsPrefs() {
        try {
            Class<?> mc = Class.forName("x87");
            Method getGlobal = mc.getMethod("f1");
            Object res = getGlobal.invoke(null);
            if (res instanceof SharedPreferences) {
                return (SharedPreferences) res;
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.globalPrefs", t);
        }
        return null;
    }

    private static Context resolveAppContext() {
        try {
            Class<?> appLoader = Class.forName("org.telegram.messenger.a");
            Field ctxField = appLoader.getDeclaredField("b");
            ctxField.setAccessible(true);
            Object val = ctxField.get(null);
            if (val instanceof Context) {
                return (Context) val;
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.appCtx", t);
        }
        return null;
    }

    private static void cleanupLegacyWorkaroundsOnce(Context context) {
        if (context == null
                || VibeGramSettingsStore.getBoolean(context, KEY_LEGACY_CLEANUP_DONE, false)) {
            return;
        }
        VibeGramSettingsStore.setBoolean(context, KEY_LEGACY_CLEANUP_DONE, true);
        if (!VibeGramSettingsStore.getBoolean(context, LEGACY_TG_PREFS_KEY, false)) {
            return;
        }
        SharedPreferences sp = getTelegramGlobalNotificationsPrefs();
        if (sp != null) {
            sp.edit()
                    .remove("pushService")
                    .remove("pushConnection")
                    .apply();
        }
    }

    private static void clearFailedFirebaseInstallationsCache(Context context) {
        if (context == null) {
            return;
        }
        File[] dirs = new File[] {
                context.getNoBackupFilesDir(),
                context.getFilesDir()
        };
        for (int d = 0; d < dirs.length; d++) {
            File dir = dirs[d];
            if (dir == null || !dir.isDirectory()) {
                continue;
            }
            File[] files = dir.listFiles();
            if (files == null) {
                continue;
            }
            for (int i = 0; i < files.length; i++) {
                File f = files[i];
                if (f == null || !f.isFile()) {
                    continue;
                }
                String name = f.getName();
                if (!name.startsWith("PersistedInstallation.") || !name.endsWith(".json")) {
                    continue;
                }
                try {
                    String body = readSmallUtf8File(f);
                    if (body.contains("\"Status\":4") || body.contains("\"Status\": 4")) {
                        if (!f.delete()) {
                            VibeGramLog.warn("bgnotif.deletePersistedFailed", new IllegalStateException());
                        }
                    }
                } catch (Throwable t) {
                    VibeGramLog.warn("bgnotif.cleanPersisted", t);
                }
            }
        }
    }

    private static String readSmallUtf8File(File file) throws Exception {
        FileInputStream in = new FileInputStream(file);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[1024];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0 && total < 16384) {
                out.write(buf, 0, n);
                total += n;
            }
            return out.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    private static String queryFcmTokenStateCode() {
        try {
            Class<?> sharedCfg = Class.forName("gaa");
            Field tokenField = sharedCfg.getDeclaredField("f");
            Field statusField = sharedCfg.getDeclaredField("g");
            tokenField.setAccessible(true);
            statusField.setAccessible(true);
            Object tokenObj = tokenField.get(null);
            Object statusObj = statusField.get(null);
            String token = tokenObj instanceof String ? (String) tokenObj : "";
            String status = statusObj instanceof String ? (String) statusObj : "";
            if ("__FIREBASE_FAILED__".equals(status)) {
                return "failed";
            }
            if (!token.isEmpty()) {
                return "connected";
            }
        } catch (Throwable t) {
            VibeGramLog.warn("bgnotif.queryState", t);
        }
        return "pending";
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

    private static void requestUnrestrictedBattery(Context target) {
        if (target == null) {
            return;
        }
        String pkg = target.getPackageName();
        if (!isIgnoringBatteryOptimizations(target) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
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

    private static void openAutostartSettings(Context target) {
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

    private static void openAppNotificationSettings(Context target) {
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

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
        prefLoaded = true;
        if (newValue && deliveryMode != MODE_KEEP_ALIVE) {
            clearFailedFirebaseInstallationsCache(context);
        }
        applyActiveTransport(context);
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        deliveryMode = MODE_AUTO;
        serverPushRejected = false;
        serverPushAccepted = false;
        prefLoaded = true;
        clearFailedFirebaseInstallationsCache(context);
        applyActiveTransport(context);
    }

    @Override
    public void onSettingsImported(Context context) {
        loadState(context);
        applyActiveTransport(context);
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        ensureStateLoaded();
        sb.append('\n')
                .append("background_notifications: ")
                .append(VibeGramDiagnostics.onOff(enabled))
                .append(" (mode=")
                .append(deliveryMode)
                .append(", custom_api=")
                .append(VibeGramDiagnostics.onOff(customApiPatched))
                .append(", fallback=")
                .append(VibeGramDiagnostics.onOff(shouldUseKeepAliveFallback()))
                .append(", fcm_token=")
                .append(queryFcmTokenStateCode())
                .append(')');
    }
}
