package app.vibegram.extension.settings;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import app.vibegram.extension.BuildConfig;
import java.util.List;
import java.util.Locale;

/**
 * Builds privacy-safe technical diagnostic summaries and prefilled GitHub Issue Form URLs
 * for VibeGram Patches. Never collects accounts, usernames, phone numbers, chat content,
 * API hashes, tokens, or hardware/device identifiers.
 */
public final class VibeGramDiagnostics {
    public static final String REPO_URL = "https://github.com/AlexRahvalov/VibeGram-Patches";
    public static final String BUG_REPORT_TEMPLATE = "bug_report.yml";
    public static final String FEATURE_REQUEST_TEMPLATE = "feature_request.yml";

    private static final String FALLBACK_TELEGRAM_VERSION = "13.4.6 (74211)";

    private VibeGramDiagnostics() {
    }

    public static String getTelegramVersion(Context context) {
        if (context != null) {
            try {
                PackageManager pm = context.getPackageManager();
                if (pm != null) {
                    PackageInfo pi = pm.getPackageInfo(context.getPackageName(), 0);
                    if (pi != null && pi.versionName != null && pi.versionName.length() > 0) {
                        long code = Build.VERSION.SDK_INT >= 28
                                ? pi.getLongVersionCode()
                                : (long) pi.versionCode;
                        return pi.versionName + " (" + code + ")";
                    }
                }
            } catch (Throwable t) {
                VibeGramLog.warn("diag.pkgVersion", t);
            }
        }
        return FALLBACK_TELEGRAM_VERSION;
    }

    public static String getVersionsLine(Context context) {
        return "VibeGram " + BuildConfig.VIBEGRAM_VERSION
                + " on Telegram " + getTelegramVersion(context);
    }

    public static String getDeviceLine() {
        String manufacturer = safeTrim(Build.MANUFACTURER);
        String model = safeTrim(Build.MODEL);
        String deviceName;
        if (manufacturer.length() > 0 && model.length() > 0) {
            if (model.toLowerCase(Locale.US).startsWith(manufacturer.toLowerCase(Locale.US))) {
                deviceName = model;
            } else {
                deviceName = manufacturer + " " + model;
            }
        } else if (model.length() > 0) {
            deviceName = model;
        } else if (manufacturer.length() > 0) {
            deviceName = manufacturer;
        } else {
            deviceName = "Android device";
        }

        String release = safeTrim(Build.VERSION.RELEASE);
        if (release.length() == 0) {
            release = "unknown";
        }
        String abi = "unknown";
        if (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0) {
            String first = safeTrim(Build.SUPPORTED_ABIS[0]);
            if (first.length() > 0) {
                abi = first;
            }
        }
        return deviceName + ", Android " + release
                + " (API " + Build.VERSION.SDK_INT + ", " + abi + ")";
    }

    public static String buildDiagnosticBlock(Context context) {
        StringBuilder sb = new StringBuilder(384);
        sb.append("vibegram: ").append(BuildConfig.VIBEGRAM_VERSION).append('\n');
        sb.append("telegram: ").append(getTelegramVersion(context)).append('\n');
        sb.append("language: ").append(VibeGramStrings.getLanguageCode()).append('\n');

        List<String> modules = VibeGramSettingsRegistry.getRegisteredModules();
        sb.append("modules (").append(modules.size()).append("): ");
        for (int i = 0; i < modules.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(modules.get(i));
        }
        sb.append('\n');

        boolean amoled = VibeGramSettingsStore.getBoolean(context, "amoled_theme", true);
        sb.append("amoled_theme: ").append(onOff(amoled)).append('\n');

        boolean ghostMaster = VibeGramSettingsStore.getBoolean(context, "ghost_mode_enabled", false);
        boolean ghostRead = VibeGramSettingsStore.getBoolean(context, "ghost_hide_read", false);
        boolean ghostTyping = VibeGramSettingsStore.getBoolean(context, "ghost_hide_typing", false);
        boolean ghostStories = VibeGramSettingsStore.getBoolean(context, "ghost_hide_story_views", false);
        boolean ghostOnline = VibeGramSettingsStore.getBoolean(context, "ghost_hide_online", false);
        boolean ghostLocal = VibeGramSettingsStore.getBoolean(context, "ghost_hide_local_online", false);
        boolean ghostBadge = VibeGramSettingsStore.getBoolean(context, "ghost_show_badge", true);
        boolean ghostDeferred = VibeGramSettingsStore.getBoolean(context, "ghost_deferred_send", false);
        int ghostDelay = VibeGramSettingsStore.getInt(context, "ghost_deferred_delay_sec", 15);
        sb.append("ghost_mode: ").append(onOff(ghostMaster))
                .append(" (read=").append(onOff(ghostRead))
                .append(", typing=").append(onOff(ghostTyping))
                .append(", stories=").append(onOff(ghostStories))
                .append(", online=").append(onOff(ghostOnline))
                .append(", local_online=").append(onOff(ghostLocal))
                .append(", badge=").append(onOff(ghostBadge))
                .append(", deferred=").append(onOff(ghostDeferred))
                .append('/').append(ghostDelay).append("s)\n");

        boolean hideSponsored = VibeGramSettingsStore.getBoolean(
                context, "hide_sponsored_messages", true
        );
        sb.append("hide_sponsored_messages: ").append(onOff(hideSponsored)).append('\n');

        boolean copyForward = VibeGramSettingsStore.getBoolean(
                context, "unlock_copy_forward", false
        );
        boolean screenshots = VibeGramSettingsStore.getBoolean(
                context, "unlock_screenshots", false
        );
        sb.append("unlock_content: copy_forward=").append(onOff(copyForward))
                .append(", screenshots=").append(onOff(screenshots)).append('\n');

        boolean hideStories = VibeGramSettingsStore.getBoolean(context, "hide_stories", false);
        sb.append("hide_stories: ").append(onOff(hideStories));
        return sb.toString();
    }

    public static String buildFullClipboardReport(Context context) {
        return "Versions: " + getVersionsLine(context) + "\n"
                + "Device: " + getDeviceLine() + "\n"
                + buildDiagnosticBlock(context);
    }

    public static String buildBugReportUrl(Context context) {
        return Uri.parse(REPO_URL + "/issues/new")
                .buildUpon()
                .appendQueryParameter("template", BUG_REPORT_TEMPLATE)
                .appendQueryParameter("versions", getVersionsLine(context))
                .appendQueryParameter("device", getDeviceLine())
                .appendQueryParameter("diagnostic", buildDiagnosticBlock(context))
                .build()
                .toString();
    }

    public static String buildFeatureRequestUrl() {
        return Uri.parse(REPO_URL + "/issues/new")
                .buildUpon()
                .appendQueryParameter("template", FEATURE_REQUEST_TEMPLATE)
                .build()
                .toString();
    }

    public static boolean openUrl(Context context, String url) {
        if (context == null || url == null || url.length() == 0) {
            return false;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Throwable t) {
            VibeGramLog.warn("diag.openUrl", t);
            return false;
        }
    }

    public static boolean copyDiagnostics(Context context) {
        if (context == null) {
            return false;
        }
        try {
            Object service = context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (!(service instanceof ClipboardManager)) {
                return false;
            }
            ClipboardManager cm = (ClipboardManager) service;
            cm.setPrimaryClip(ClipData.newPlainText(
                    "VibeGram diagnostics",
                    buildFullClipboardReport(context)
            ));
            return true;
        } catch (Throwable t) {
            VibeGramLog.warn("diag.copy", t);
            return false;
        }
    }

    private static String onOff(boolean value) {
        return value ? "on" : "off";
    }

    private static String safeTrim(String value) {
        return value != null ? value.trim() : "";
    }
}
