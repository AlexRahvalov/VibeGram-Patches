import android.content.Context;
import android.content.SharedPreferences;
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

/**
 * Restores native Google Firebase Cloud Messaging (FCM) push registration in re-signed
 * Telegram 13.4.6 (build 74211) APKs by supplying Telegram's official Google Play signing
 * certificate SHA-1 in Firebase Installations' "X-Android-Cert" HTTP header (Lle4.c).
 *
 * Leaves Telegram's own notification channels, services, sounds, vibration, and UI
 * completely untouched so notifications behave identically to official Telegram.
 */
public final class VibeGramBackgroundNotifications implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.ReloadListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String PREF_KEY = "background_notifications_enabled";
    private static final String OFFICIAL_TELEGRAM_PKG = "org.telegram.messenger";
    // Extracted from APK Signature Scheme v2/v3 of official Google Play Telegram 13.4.6 (74211).
    private static final String OFFICIAL_TELEGRAM_CERT_SHA1 =
            "9723E5838612E9C7C08CA2C6573B6026D7A51F8F";

    private static final String KEY_LEGACY_CLEANUP_DONE = "fcm_repair_legacy_cleanup_v1";
    private static final String LEGACY_TG_PREFS_KEY = "bg_notif_tg_prefs_applied";
    private static final String INFO_FCM_STATUS_KEY = "fcm_repair_status";
    private static final boolean DEFAULT_ENABLED = true;

    private static final VibeGramBackgroundNotifications INSTANCE =
            new VibeGramBackgroundNotifications();

    private static volatile boolean initialized;
    private static volatile boolean prefLoaded;
    private static volatile boolean enabled = DEFAULT_ENABLED;

    private VibeGramBackgroundNotifications() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        prefLoaded = true;

        cleanupLegacyWorkaroundsOnce(context);
        if (enabled) {
            clearFailedFirebaseInstallationsCache(context);
        }
        VibeGramKeepAliveController.sync(context);

        VibeGramSettingsRegistry.registerPatchModule("background_notifications");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.registerReloadListener(INSTANCE);
        VibeGramSettingsRegistry.registerDiagnosticProvider(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления (FCM)", "Notifications (FCM)"),
                VibeGramStrings.text(
                        "Восстанавливает штатную регистрацию Google Firebase Push (FCM) в переподписанном APK без запуска лишних фоновых служб. Работает со стандартным API ID Telegram.",
                        "Restores stock Google Firebase Push (FCM) registration in re-signed APKs without extra background services. Works with Telegram's standard API ID."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text(
                                "Штатный Google Firebase Push",
                                "Native Google Firebase Push"
                        ),
                        DEFAULT_ENABLED,
                        INSTANCE
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_fcm",
                50,
                VibeGramStrings.text("Уведомления (FCM)", "Notifications (FCM)"),
                null,
                VibeGramSettingItem.info(
                        INFO_FCM_STATUS_KEY,
                        VibeGramStrings.text(
                                "Статус регистрации FCM",
                                "FCM registration status"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return resolveFcmStatusLabel();
                            }
                        }
                )
        );
    }

    /**
     * Called from Lle4.c(URL, String) right before URLConnection.addRequestProperty("X-Android-Cert", cert).
     * May run on a Firebase background thread during FirebaseInitProvider.onCreate() before
     * Application.onCreate(), so resolves the preference lazily if init() has not run yet.
     */
    public static String resolveFirebaseCertHash(String currentHash) {
        try {
            Context appCtx = resolveAppContext();
            if (!prefLoaded && appCtx != null) {
                enabled = VibeGramSettingsStore.getBoolean(appCtx, PREF_KEY, DEFAULT_ENABLED);
                prefLoaded = true;
            }
            if (!enabled) {
                return currentHash;
            }
            if (appCtx != null && !OFFICIAL_TELEGRAM_PKG.equals(appCtx.getPackageName())) {
                return currentHash;
            }
            return OFFICIAL_TELEGRAM_CERT_SHA1;
        } catch (Throwable t) {
            VibeGramLog.warn("fcm.resolveCert", t);
            return enabled ? OFFICIAL_TELEGRAM_CERT_SHA1 : currentHash;
        }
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
            VibeGramLog.warn("fcm.appCtx", t);
        }
        return null;
    }

    /**
     * Reverts forced pushService/pushConnection overrides applied by earlier 1.3.0-dev builds
     * so Telegram returns to its stock notification behavior.
     */
    private static void cleanupLegacyWorkaroundsOnce(Context context) {
        if (context == null
                || VibeGramSettingsStore.getBoolean(context, KEY_LEGACY_CLEANUP_DONE, false)) {
            return;
        }
        VibeGramSettingsStore.setBoolean(context, KEY_LEGACY_CLEANUP_DONE, true);
        if (!VibeGramSettingsStore.getBoolean(context, LEGACY_TG_PREFS_KEY, false)) {
            return;
        }
        try {
            Class<?> mc = Class.forName("x87");
            Method getGlobal = mc.getMethod("f1");
            Object res = getGlobal.invoke(null);
            if (res instanceof SharedPreferences) {
                SharedPreferences sp = (SharedPreferences) res;
                sp.edit()
                        .remove("pushService")
                        .remove("pushConnection")
                        .apply();
            }
        } catch (Throwable t) {
            VibeGramLog.warn("fcm.legacyCleanup", t);
        }
    }

    /**
     * Deletes any cached PersistedInstallation.*.json stuck in REGISTER_ERROR ("Status":4)
     * from earlier unpatched runs so Firebase Installations requests a fresh FIS token.
     */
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
                            VibeGramLog.warn("fcm.deletePersistedFailed", new IllegalStateException());
                        }
                    }
                } catch (Throwable t) {
                    VibeGramLog.warn("fcm.cleanPersisted", t);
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

    private static CharSequence resolveFcmStatusLabel() {
        if (!enabled) {
            return VibeGramStrings.pick("Выкл", "Off");
        }
        String state = queryFcmStateCode();
        if ("connected".equals(state)) {
            return VibeGramStrings.pick("Подключено", "Connected");
        }
        if ("failed".equals(state)) {
            return VibeGramStrings.pick("Ошибка токена", "Token failed");
        }
        return VibeGramStrings.pick("Ожидание", "Pending");
    }

    private static String queryFcmStateCode() {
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
            VibeGramLog.warn("fcm.queryState", t);
        }
        return "pending";
    }

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
        prefLoaded = true;
        if (newValue) {
            clearFailedFirebaseInstallationsCache(context);
        }
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        prefLoaded = true;
        clearFailedFirebaseInstallationsCache(context);
    }

    @Override
    public void onSettingsImported(Context context) {
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        prefLoaded = true;
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        boolean val = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        sb.append('\n')
                .append("firebase_push_repair: ")
                .append(VibeGramDiagnostics.onOff(val))
                .append(" (fcm=")
                .append(queryFcmStateCode())
                .append(')');
    }
}
