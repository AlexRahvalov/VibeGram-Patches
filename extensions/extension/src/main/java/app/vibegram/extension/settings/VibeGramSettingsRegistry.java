package app.vibegram.extension.settings;

import android.content.Context;
import app.vibegram.extension.BuildConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central multi-level declarative registry for VibeGram Settings.
 *
 * Level 1 (root screen): ordered list of categories (e.g. "Оформление", "О патче").
 * Level 2 (group screen): ordered list of sections and items inside each category.
 */
public final class VibeGramSettingsRegistry {
    public static final String CATEGORY_APPEARANCE = "vibegram_appearance";
    public static final String CATEGORY_PRIVACY = "vibegram_privacy";
    public static final String CATEGORY_ABOUT = "vibegram_about";

    // Verified in resources.arsc of Telegram Android 13.4.6 (build 74211): drawable/settings_features.
    private static final int ICON_SETTINGS_FEATURES = 0x7f0807da;
    private static final int ABOUT_COLOR_TOP = 0xFF6C78FF;
    private static final int ABOUT_COLOR_BOTTOM = 0xFF4D5BF0;

    private static final Object LOCK = new Object();
    private static final Map<String, MutableCategory> REGISTERED_CATEGORIES =
            new LinkedHashMap<String, MutableCategory>();

    private static volatile VibeGramSettingItem.ValueProvider themeModeProvider;
    private static volatile VibeGramSettingsCategory.ScreenFactory aboutScreenFactory;

    private static final List<VibeGramSettingsSection> ABOUT_SECTIONS;

    static {
        List<VibeGramSettingItem> infoItems = new ArrayList<VibeGramSettingItem>();
        infoItems.add(VibeGramSettingItem.info("vibegram_about_project", "Проект", "VibeGram"));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_version",
                "Версия патча",
                BuildConfig.VIBEGRAM_VERSION
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_target",
                "Целевая версия",
                "13.4.6 (74211)"
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_theme",
                "Оформление",
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return getThemeModeLabel(context);
                    }
                }
        ));

        List<VibeGramSettingItem> descriptionItems = new ArrayList<VibeGramSettingItem>();
        descriptionItems.add(VibeGramSettingItem.info(
                "vibegram_about_format",
                "Формат",
                "Morphe MPP"
        ));
        descriptionItems.add(VibeGramSettingItem.info(
                "vibegram_about_license",
                "Лицензия",
                "GPL-3.0-only"
        ));

        List<VibeGramSettingsSection> sections = new ArrayList<VibeGramSettingsSection>();
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_info",
                "Сведения",
                null,
                infoItems
        ));
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_description",
                "Описание",
                "Независимый набор патчей для Telegram Android с нативным интерфейсом и поддержкой тем Telegram.",
                descriptionItems
        ));
        ABOUT_SECTIONS = Collections.unmodifiableList(sections);
    }

    private VibeGramSettingsRegistry() {
    }

    public static void setThemeModeProvider(VibeGramSettingItem.ValueProvider provider) {
        themeModeProvider = provider;
    }

    public static CharSequence getThemeModeLabel(Context context) {
        VibeGramSettingItem.ValueProvider provider = themeModeProvider;
        if (provider != null) {
            CharSequence value = provider.getValue(context);
            if (value != null && value.length() > 0) {
                return value;
            }
        }
        return "Тема Telegram";
    }

    public static void setAboutScreenFactory(VibeGramSettingsCategory.ScreenFactory factory) {
        aboutScreenFactory = factory;
    }

    /**
     * Registers or updates a Level-1 category metadata and screen factory.
     */
    public static void registerCategory(
            String categoryId,
            String title,
            VibeGramSettingItem.ValueProvider subtitleProvider,
            String iconName,
            int fallbackIconRes,
            int iconColorTop,
            int iconColorBottom,
            VibeGramSettingsCategory.ScreenFactory screenFactory
    ) {
        if (categoryId == null) {
            return;
        }
        synchronized (LOCK) {
            MutableCategory category = REGISTERED_CATEGORIES.get(categoryId);
            if (category == null) {
                category = new MutableCategory(categoryId);
                REGISTERED_CATEGORIES.put(categoryId, category);
            }
            if (title != null) {
                category.title = title;
            }
            if (subtitleProvider != null) {
                category.subtitleProvider = subtitleProvider;
            }
            if (iconName != null) {
                category.iconName = iconName;
            }
            if (fallbackIconRes != 0) {
                category.fallbackIconRes = fallbackIconRes;
            }
            if (iconColorTop != 0) {
                category.iconColorTop = iconColorTop;
            }
            if (iconColorBottom != 0) {
                category.iconColorBottom = iconColorBottom;
            }
            if (screenFactory != null) {
                category.screenFactory = screenFactory;
            }
        }
    }

    /**
     * Registers or updates a setting item inside a section of a specific Level-1 category.
     */
    public static void registerSectionItem(
            String categoryId,
            String sectionId,
            String sectionTitle,
            String sectionFooter,
            VibeGramSettingItem item
    ) {
        if (categoryId == null || sectionId == null || item == null) {
            return;
        }
        synchronized (LOCK) {
            MutableCategory category = REGISTERED_CATEGORIES.get(categoryId);
            if (category == null) {
                category = new MutableCategory(categoryId);
                category.title = sectionTitle != null ? sectionTitle : categoryId;
                REGISTERED_CATEGORIES.put(categoryId, category);
            }
            category.putSectionItem(sectionId, sectionTitle, sectionFooter, item);
        }
    }

    /**
     * Returns all Level-1 categories for the root "Настройки VibeGram" screen.
     */
    public static List<VibeGramSettingsCategory> getCategories() {
        List<VibeGramSettingsCategory> result = new ArrayList<VibeGramSettingsCategory>();
        synchronized (LOCK) {
            for (MutableCategory category : REGISTERED_CATEGORIES.values()) {
                if (!category.sections.isEmpty()) {
                    result.add(category.toImmutable());
                }
            }
        }
        result.add(buildAboutCategory());
        return Collections.unmodifiableList(result);
    }

    /**
     * Finds a specific category by its stable ID for rendering its Level-2 group screen.
     */
    public static VibeGramSettingsCategory getCategory(String categoryId) {
        if (CATEGORY_ABOUT.equals(categoryId)) {
            return buildAboutCategory();
        }
        if (categoryId == null) {
            return null;
        }
        synchronized (LOCK) {
            MutableCategory category = REGISTERED_CATEGORIES.get(categoryId);
            return category != null ? category.toImmutable() : null;
        }
    }

    private static VibeGramSettingsCategory buildAboutCategory() {
        return new VibeGramSettingsCategory(
                CATEGORY_ABOUT,
                "О патче",
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return "VibeGram " + BuildConfig.VIBEGRAM_VERSION;
                    }
                },
                "settings_features",
                ICON_SETTINGS_FEATURES,
                ABOUT_COLOR_TOP,
                ABOUT_COLOR_BOTTOM,
                ABOUT_SECTIONS,
                aboutScreenFactory
        );
    }

    private static final class MutableCategory {
        final String id;
        String title;
        VibeGramSettingItem.ValueProvider subtitleProvider;
        String iconName = "settings_features";
        int fallbackIconRes = ICON_SETTINGS_FEATURES;
        int iconColorTop = ABOUT_COLOR_TOP;
        int iconColorBottom = ABOUT_COLOR_BOTTOM;
        VibeGramSettingsCategory.ScreenFactory screenFactory;
        final Map<String, MutableSection> sections = new LinkedHashMap<String, MutableSection>();

        MutableCategory(String id) {
            this.id = id;
        }

        void putSectionItem(
                String sectionId,
                String sectionTitle,
                String sectionFooter,
                VibeGramSettingItem item
        ) {
            MutableSection section = sections.get(sectionId);
            if (section == null) {
                section = new MutableSection(sectionId, sectionTitle, sectionFooter);
                sections.put(sectionId, section);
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

        VibeGramSettingsCategory toImmutable() {
            List<VibeGramSettingsSection> list = new ArrayList<VibeGramSettingsSection>();
            for (MutableSection section : sections.values()) {
                if (!section.items.isEmpty()) {
                    list.add(section.toImmutable());
                }
            }
            return new VibeGramSettingsCategory(
                    id,
                    title != null ? title : id,
                    subtitleProvider,
                    iconName,
                    fallbackIconRes,
                    iconColorTop,
                    iconColorBottom,
                    list,
                    screenFactory
            );
        }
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
