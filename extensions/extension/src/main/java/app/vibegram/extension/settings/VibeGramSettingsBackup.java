package app.vibegram.extension.settings;

import android.content.Context;
import android.net.Uri;
import app.vibegram.extension.BuildConfig;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import org.json.JSONObject;

/**
 * Exports and imports VibeGram patch preferences in a portable JSON format.
 * Only VibeGram settings are included (never Telegram accounts, chat history, or API keys).
 */
public final class VibeGramSettingsBackup {
    public static final int FORMAT_VERSION = 1;
    private static final int MAX_IMPORT_BYTES = 256 * 1024;

    public static final class ParsedBackup {
        public final String patchVersion;
        public final Map<String, Object> settings;

        ParsedBackup(String patchVersion, Map<String, Object> settings) {
            this.patchVersion = patchVersion;
            this.settings = settings;
        }
    }

    private VibeGramSettingsBackup() {
    }

    public static String exportToJson(Context context) {
        try {
            JSONObject root = new JSONObject();
            root.put("format_version", FORMAT_VERSION);
            root.put("patch_version", BuildConfig.VIBEGRAM_VERSION);

            SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            iso.setTimeZone(TimeZone.getTimeZone("UTC"));
            root.put("exported_at", iso.format(new Date()));

            JSONObject settingsObj = new JSONObject();
            Map<String, Object> all = new LinkedHashMap<String, Object>();
            java.util.List<VibeGramSettingsCategory> categories =
                    VibeGramSettingsRegistry.getCategories(context);
            for (int c = 0; c < categories.size(); c++) {
                java.util.List<VibeGramSettingsSection> sections =
                        categories.get(c).getSections();
                for (int s = 0; s < sections.size(); s++) {
                    java.util.List<VibeGramSettingItem> items = sections.get(s).getItems();
                    for (int i = 0; i < items.size(); i++) {
                        VibeGramSettingItem item = items.get(i);
                        if (item.getType() == VibeGramSettingItem.Type.TOGGLE
                                && item.getKey() != null) {
                            all.put(item.getKey(), Boolean.valueOf(item.getDefaultBoolean()));
                        }
                    }
                }
            }
            all.putAll(VibeGramSettingsStore.getAll(context));
            for (Map.Entry<String, Object> entry : all.entrySet()) {
                String key = entry.getKey();
                Object val = entry.getValue();
                if (key == null || val == null) {
                    continue;
                }
                if (val instanceof Boolean || val instanceof Integer
                        || val instanceof Long || val instanceof String) {
                    settingsObj.put(key, val);
                } else if (val instanceof Float) {
                    settingsObj.put(key, ((Float) val).doubleValue());
                }
            }
            root.put("settings", settingsObj);
            return root.toString(2);
        } catch (Throwable t) {
            VibeGramLog.warn("backup.exportJson", t);
            return null;
        }
    }

    public static boolean writeToUri(Context context, Uri uri) {
        if (context == null || uri == null) {
            return false;
        }
        String json = exportToJson(context);
        if (json == null) {
            return false;
        }
        OutputStream out = null;
        try {
            out = context.getContentResolver().openOutputStream(uri, "wt");
            if (out == null) {
                return false;
            }
            out.write(json.getBytes("UTF-8"));
            out.flush();
            return true;
        } catch (Throwable t) {
            VibeGramLog.warn("backup.writeUri", t);
            return false;
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Throwable t) {
                    VibeGramLog.warn("backup.writeUri.close", t);
                }
            }
        }
    }

    public static ParsedBackup readFromUri(Context context, Uri uri) {
        if (context == null || uri == null) {
            return null;
        }
        InputStream in = null;
        try {
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int total = 0;
            int read;
            while ((read = in.read(chunk)) != -1) {
                total += read;
                if (total > MAX_IMPORT_BYTES) {
                    VibeGramLog.warn("backup.readUri.tooLarge", null);
                    return null;
                }
                buffer.write(chunk, 0, read);
            }
            String raw = new String(buffer.toByteArray(), "UTF-8");
            return parseJson(raw);
        } catch (Throwable t) {
            VibeGramLog.warn("backup.readUri", t);
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable t) {
                    VibeGramLog.warn("backup.readUri.close", t);
                }
            }
        }
    }

    public static ParsedBackup parseJson(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(raw);
            int format = root.optInt("format_version", -1);
            if (format != FORMAT_VERSION) {
                return null;
            }
            JSONObject settingsObj = root.optJSONObject("settings");
            if (settingsObj == null) {
                return null;
            }
            Map<String, Object> parsed = new LinkedHashMap<String, Object>();
            Iterator<String> keys = settingsObj.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                if (key == null || key.length() == 0 || settingsObj.isNull(key)) {
                    continue;
                }
                Object val = settingsObj.get(key);
                if (val instanceof Boolean || val instanceof Integer || val instanceof String) {
                    parsed.put(key, val);
                } else if (val instanceof Long) {
                    long l = ((Long) val).longValue();
                    if (l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) {
                        parsed.put(key, Integer.valueOf((int) l));
                    } else {
                        parsed.put(key, val);
                    }
                } else if (val instanceof Number) {
                    parsed.put(key, Integer.valueOf(((Number) val).intValue()));
                }
            }
            String patchVersion = root.optString("patch_version", "");
            return new ParsedBackup(patchVersion, parsed);
        } catch (Throwable t) {
            VibeGramLog.warn("backup.parseJson", t);
            return null;
        }
    }

    public static void applyBackup(Context context, ParsedBackup backup) {
        if (context == null || backup == null || backup.settings == null) {
            return;
        }
        VibeGramSettingsStore.replaceAll(context, backup.settings);
        VibeGramSettingsRegistry.reloadAllSettings(context);
    }
}
