package app.vibegram.extension.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central registry for VibeGram Settings sections and items.
 *
 * Future patches register their own sections/toggles/actions here without modifying
 * the screen layout or Telegram Settings entry hook.
 */
public final class VibeGramSettingsRegistry {
    private static final Object LOCK = new Object();
    private static final Map<String, MutableSection> REGISTERED_SECTIONS =
            new LinkedHashMap<String, MutableSection>();

    private static final VibeGramSettingsSection EMPTY_PATCHES_SECTION;
    private static final VibeGramSettingsSection ABOUT_SECTION;

    static {
        List<VibeGramSettingItem> placeholderItems = new ArrayList<VibeGramSettingItem>();
        placeholderItems.add(VibeGramSettingItem.info(
                "vibegram_patches_empty",
                "Настройки патчей",
                "Нет активных"
        ));
        EMPTY_PATCHES_SECTION = new VibeGramSettingsSection(
                "vibegram_patches_placeholder",
                "Патчи",
                "Здесь будут отображаться настройки подключённых патчей VibeGram.",
                placeholderItems
        );

        List<VibeGramSettingItem> aboutItems = new ArrayList<VibeGramSettingItem>();
        aboutItems.add(VibeGramSettingItem.info("vibegram_about_project", "Проект", "VibeGram"));
        aboutItems.add(VibeGramSettingItem.info(
                "vibegram_about_target",
                "Целевая версия",
                "Telegram 13.4.6 (74211)"
        ));
        aboutItems.add(VibeGramSettingItem.info(
                "vibegram_about_theme",
                "Оформление",
                "Тема Telegram"
        ));
        ABOUT_SECTION = new VibeGramSettingsSection(
                "vibegram_about",
                "О патче",
                "Независимый набор патчей для Telegram Android.",
                aboutItems
        );
    }

    private VibeGramSettingsRegistry() {
    }

    /**
     * Registers or updates a setting item inside a named section.
     * Duplicate item keys within the same section replace the previous definition.
     */
    public static void registerItem(
            String sectionId,
            String sectionTitle,
            String sectionFooter,
            VibeGramSettingItem item
    ) {
        if (sectionId == null || item == null) {
            return;
        }
        synchronized (LOCK) {
            MutableSection section = REGISTERED_SECTIONS.get(sectionId);
            if (section == null) {
                section = new MutableSection(sectionId, sectionTitle, sectionFooter);
                REGISTERED_SECTIONS.put(sectionId, section);
            } else {
                if (sectionTitle != null) {
                    section.title = sectionTitle;
                }
                if (sectionFooter != null) {
                    section.footer = sectionFooter;
                }
            }
            section.putItem(item);
        }
    }

    /**
     * Convenience overload for registering a setting item without changing the section footer.
     */
    public static void registerItem(
            String sectionId,
            String sectionTitle,
            VibeGramSettingItem item
    ) {
        registerItem(sectionId, sectionTitle, null, item);
    }

    /**
     * Returns the ordered list of sections to render in VibeGramSettingsScreen.
     */
    public static List<VibeGramSettingsSection> getDisplaySections() {
        List<VibeGramSettingsSection> result = new ArrayList<VibeGramSettingsSection>();
        synchronized (LOCK) {
            if (REGISTERED_SECTIONS.isEmpty()) {
                result.add(EMPTY_PATCHES_SECTION);
            } else {
                for (MutableSection section : REGISTERED_SECTIONS.values()) {
                    if (!section.items.isEmpty()) {
                        result.add(section.toImmutable());
                    }
                }
            }
        }
        result.add(ABOUT_SECTION);
        return Collections.unmodifiableList(result);
    }

    private static final class MutableSection {
        final String id;
        String title;
        String footer;
        final List<VibeGramSettingItem> items = new ArrayList<VibeGramSettingItem>();

        MutableSection(String id, String title, String footer) {
            this.id = id;
            this.title = title;
            this.footer = footer;
        }

        void putItem(VibeGramSettingItem item) {
            String key = item.getKey();
            if (key != null) {
                for (int i = 0; i < items.size(); i++) {
                    if (key.equals(items.get(i).getKey())) {
                        items.set(i, item);
                        return;
                    }
                }
            }
            items.add(item);
        }

        VibeGramSettingsSection toImmutable() {
            return new VibeGramSettingsSection(id, title, footer, items);
        }
    }
}
