package app.vibegram.extension.about;

import java.util.Collections;
import java.util.List;

/** Empty registry reserved for future About-screen settings; no keys are allocated. */
public final class AboutSettingsRegistry {
    private static final List<SettingEntry> ENTRIES = Collections.emptyList();

    private AboutSettingsRegistry() {
    }

    public static List<SettingEntry> entries() {
        return ENTRIES;
    }

    public static final class SettingEntry {
        private final String key;

        public SettingEntry(String key) {
            this.key = key;
        }

        public String key() {
            return key;
        }
    }
}
