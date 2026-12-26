package app.vibegram.extension.settings;

import android.content.Context;
import app.vibegram.extension.BuildConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Central multi-level declarative registry for VibeGram Settings.
 *
 * Level 1 (root screen): ordered list of categories
 * (Privacy -> Chats -> Appearance -> ... -> About).
 * Level 2 (group screen): ordered list of sections and items inside each category.
 *
 * All user-facing strings resolve dynamically via VibeGramStrings so switching
 * Telegram's in-app language updates every screen without restarting the app.
 */
public final class VibeGramSettingsRegistry {
    public static final String CATEGORY_PRIVACY = "vibegram_privacy";
    public static final String CATEGORY_CHATS = "vibegram_chats";
    public static final String CATEGORY_APPEARANCE = "vibegram_appearance";
    public static final String CATEGORY_ABOUT = "vibegram_about";

    private static final String[] PREFERRED_CATEGORY_ORDER = new String[] {
            CATEGORY_PRIVACY,
            CATEGORY_CHATS,
            CATEGORY_APPEARANCE
    };

    private static final String[] PREFERRED_PRIVACY_SECTION_ORDER = new String[] {
            "vibegram_privacy_master",
            "vibegram_privacy_filters",
            "vibegram_privacy_deferred",
            "vibegram_privacy_status"
    };

    private static final String[] PREFERRED_APPEARANCE_SECTION_ORDER = new String[] {
            "vibegram_appearance_theme",
            "vibegram_appearance_indicator",
            "vibegram_appearance_state"
    };

    // Verified in resources.arsc of Telegram Android 13.4.6 (build 74211): drawable/settings_features.
    private static final int ICON_SETTINGS_FEATURES = 0x7f0807da;
    private static final int ICON_SETTINGS_CHAT = 0x7f0807d6;
    private static final int ABOUT_COLOR_TOP = 0xFF6C78FF;
    private static final int ABOUT_COLOR_BOTTOM = 0xFF4D5BF0;
    private static final int CHATS_COLOR_TOP = 0xFF38BDF8;
    private static final int CHATS_COLOR_BOTTOM = 0xFF2563EB;
    private static final int APPEARANCE_COLOR_TOP = 0xFF8B5CF6;
    private static final int APPEARANCE_COLOR_BOTTOM = 0xFF6D28D9;

    public interface ResetListener {
        void onReset(Context context);
    }

    private static final Object LOCK = new Object();
    private static final Map<String, MutableCategory> REGISTERED_CATEGORIES =
            new LinkedHashMap<String, MutableCategory>();
    private static final Set<String> REGISTERED_MODULES = new LinkedHashSet<String>();
    private static final List<ResetListener> RESET_LISTENERS = new ArrayList<ResetListener>();

    private static volatile VibeGramSettingItem.ValueProvider themeModeProvider;
    private static volatile VibeGramSettingsCategory.ScreenFactory aboutScreenFactory;
    private static volatile VibeGramSettingsCategory.ScreenFactory chatsScreenFactory;
    private static volatile VibeGramSettingsCategory.ScreenFactory appearanceScreenFactory;
    private static volatile boolean resetFeedbackShown;
    private static volatile boolean diagnosticsCopiedShown;
    private static volatile boolean bugReportFallbackCopied;

    private static final List<VibeGramSettingsSection> ABOUT_SECTIONS;

    static {
        List<VibeGramSettingItem> infoItems = new ArrayList<VibeGramSettingItem>();
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_project",
                VibeGramStrings.text("Проект", "Project"),
                "VibeGram"
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_version",
                VibeGramStrings.text("Версия патча", "Patch version"),
                BuildConfig.VIBEGRAM_VERSION
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_target",
                VibeGramStrings.text("Целевая версия", "Target version"),
                "13.4.6 (74211)"
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_modules",
                VibeGramStrings.text("Подключённые модули", "Loaded modules"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return String.valueOf(getRegisteredModuleCount());
                    }
                }
        ));
        infoItems.add(VibeGramSettingItem.info(
                "vibegram_about_theme",
                VibeGramStrings.text("Оформление", "Appearance"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return getThemeModeLabel(context);
                    }
                }
        ));

        List<VibeGramSettingItem> feedbackItems = new ArrayList<VibeGramSettingItem>();
        feedbackItems.add(VibeGramSettingItem.action(
                "vibegram_about_bug_report",
                VibeGramStrings.text("Сообщить об ошибке", "Report a bug"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        if (bugReportFallbackCopied) {
                            return VibeGramStrings.pick("Скопировано", "Copied");
                        }
                        return "GitHub";
                    }
                },
                new VibeGramSettingItem.OnActionClickListener() {
                    @Override
                    public void onClick(Context context, Runnable refreshList) {
                        bugReportFallbackCopied = false;
                        diagnosticsCopiedShown = false;
                        resetFeedbackShown = false;
                        String url = VibeGramDiagnostics.buildBugReportUrl(context);
                        boolean opened = VibeGramDiagnostics.openUrl(context, url);
                        if (!opened) {
                            bugReportFallbackCopied = VibeGramDiagnostics.copyDiagnostics(context);
                        }
                        if (refreshList != null) {
                            refreshList.run();
                        }
                    }
                }
        ));
        feedbackItems.add(VibeGramSettingItem.action(
                "vibegram_about_feature_request",
                VibeGramStrings.text("Предложить функцию", "Request a feature"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return "GitHub";
                    }
                },
                new VibeGramSettingItem.OnActionClickListener() {
                    @Override
                    public void onClick(Context context, Runnable refreshList) {
                        clearFeedbackFlags();
                        VibeGramDiagnostics.openUrl(
                                context,
                                VibeGramDiagnostics.buildFeatureRequestUrl()
                        );
                    }
                }
        ));
        feedbackItems.add(VibeGramSettingItem.action(
                "vibegram_about_copy_diagnostics",
                VibeGramStrings.text("Скопировать диагностику", "Copy diagnostics"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return diagnosticsCopiedShown
                                ? VibeGramStrings.pick("Скопировано", "Copied")
                                : VibeGramStrings.pick("Буфер обмена", "Clipboard");
                    }
                },
                new VibeGramSettingItem.OnActionClickListener() {
                    @Override
                    public void onClick(Context context, Runnable refreshList) {
                        resetFeedbackShown = false;
                        bugReportFallbackCopied = false;
                        diagnosticsCopiedShown = VibeGramDiagnostics.copyDiagnostics(context);
                        if (refreshList != null) {
                            refreshList.run();
                        }
                    }
                }
        ));

        List<VibeGramSettingItem> controlItems = new ArrayList<VibeGramSettingItem>();
        controlItems.add(VibeGramSettingItem.action(
                "vibegram_about_reset",
                VibeGramStrings.text("Сбросить настройки VibeGram", "Reset VibeGram settings"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return resetFeedbackShown
                                ? VibeGramStrings.pick("Сброшено", "Reset")
                                : VibeGramStrings.pick("По умолчанию", "Defaults");
                    }
                },
                new VibeGramSettingItem.OnActionClickListener() {
                    @Override
                    public void onClick(Context context, Runnable refreshList) {
                        resetAllSettings(context);
                        diagnosticsCopiedShown = false;
                        bugReportFallbackCopied = false;
                        resetFeedbackShown = true;
                        if (refreshList != null) {
                            refreshList.run();
                        }
                    }
                }
        ));

        List<VibeGramSettingItem> descriptionItems = new ArrayList<VibeGramSettingItem>();
        descriptionItems.add(VibeGramSettingItem.info(
                "vibegram_about_format",
                VibeGramStrings.text("Формат", "Format"),
                "Morphe MPP"
        ));
        descriptionItems.add(VibeGramSettingItem.info(
                "vibegram_about_license",
                VibeGramStrings.text("Лицензия", "License"),
                "GPL-3.0-only"
        ));

        List<VibeGramSettingsSection> sections = new ArrayList<VibeGramSettingsSection>();
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_info",
                VibeGramStrings.text("Сведения", "Details"),
                null,
                infoItems
        ));
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_feedback",
                VibeGramStrings.text("Обратная связь", "Feedback"),
                VibeGramStrings.text(
                        "Форма ошибки автоматически подставляет только технические данные (версии, устройство и состояние тумблеров) — без аккаунтов и переписок.",
                        "The bug form prefills only technical data (versions, device, and toggle states) — never accounts, chats, or personal info."
                ),
                feedbackItems
        ));
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_controls",
                VibeGramStrings.text("Управление", "Management"),
                VibeGramStrings.text(
                        "Возвращает все параметры патчей VibeGram к значениям по умолчанию без перезапуска Telegram.",
                        "Restores all VibeGram patch settings to their default values without restarting Telegram."
                ),
                controlItems
        ));
        sections.add(new VibeGramSettingsSection(
                "vibegram_about_description",
                VibeGramStrings.text("Описание", "Description"),
                VibeGramStrings.text(
                        "Независимый набор патчей для Telegram Android с нативным интерфейсом и поддержкой тем Telegram.",
                        "An independent patch suite for Telegram Android with native UI and Telegram theme support."
                ),
                descriptionItems
        ));
        ABOUT_SECTIONS = Collections.unmodifiableList(sections);
    }

    private VibeGramSettingsRegistry() {
    }

    public static void registerPatchModule(String moduleId) {
        if (moduleId == null || moduleId.length() == 0) {
            return;
        }
        synchronized (LOCK) {
            REGISTERED_MODULES.add(moduleId);
        }
    }

    public static int getRegisteredModuleCount() {
        synchronized (LOCK) {
            return REGISTERED_MODULES.size();
        }
    }

    public static List<String> getRegisteredModules() {
        synchronized (LOCK) {
            return Collections.unmodifiableList(new ArrayList<String>(REGISTERED_MODULES));
        }
    }

    public static void registerResetListener(ResetListener listener) {
        if (listener == null) {
            return;
        }
        synchronized (LOCK) {
            if (!RESET_LISTENERS.contains(listener)) {
                RESET_LISTENERS.add(listener);
            }
        }
    }

    public static void resetAllSettings(Context context) {
        VibeGramSettingsStore.clearAll(context);
        List<ResetListener> snapshot;
        synchronized (LOCK) {
            snapshot = new ArrayList<ResetListener>(RESET_LISTENERS);
        }
        for (int i = 0; i < snapshot.size(); i++) {
            try {
                snapshot.get(i).onReset(context);
            } catch (Throwable t) {
                VibeGramLog.warn("registry.onReset", t);
            }
        }
    }

    public static void clearResetFeedback() {
        clearFeedbackFlags();
    }

    public static void clearFeedbackFlags() {
        resetFeedbackShown = false;
        diagnosticsCopiedShown = false;
        bugReportFallbackCopied = false;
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
        return VibeGramStrings.pick("Тема Telegram", "Telegram Theme");
    }

    public static void setAboutScreenFactory(VibeGramSettingsCategory.ScreenFactory factory) {
        aboutScreenFactory = factory;
    }

    public static void setChatsScreenFactory(VibeGramSettingsCategory.ScreenFactory factory) {
        chatsScreenFactory = factory;
    }

    public static void setAppearanceScreenFactory(VibeGramSettingsCategory.ScreenFactory factory) {
        appearanceScreenFactory = factory;
    }

    /**
     * Ensures the shared Level-1 "Appearance" category exists with consistent icon, color,
     * screen factory, and dynamic theme-mode subtitle even when AMOLED Theme is not installed.
     */
    public static void ensureAppearanceCategory() {
        registerCategory(
                CATEGORY_APPEARANCE,
                VibeGramStrings.text("Оформление", "Appearance"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return getThemeModeLabel(context);
                    }
                },
                "settings_chat",
                ICON_SETTINGS_CHAT,
                APPEARANCE_COLOR_TOP,
                APPEARANCE_COLOR_BOTTOM,
                appearanceScreenFactory
        );
    }

    /**
     * Ensures the shared Level-1 "Chats" category exists with consistent icon, color,
     * screen factory, and dynamic subtitle counting active toggles inside it.
     */
    public static void ensureChatsCategory() {
        registerCategory(
                CATEGORY_CHATS,
                VibeGramStrings.text("Чаты", "Chats"),
                new VibeGramSettingItem.ValueProvider() {
                    @Override
                    public CharSequence getValue(Context context) {
                        return buildChatsCategorySubtitle(context);
                    }
                },
                "settings_folders",
                ICON_SETTINGS_CHAT,
                CHATS_COLOR_TOP,
                CHATS_COLOR_BOTTOM,
                chatsScreenFactory
        );
    }

    private static CharSequence buildChatsCategorySubtitle(Context context) {
        VibeGramSettingsCategory chats = getCategory(CATEGORY_CHATS);
        if (chats == null) {
            return VibeGramStrings.pick("Настройки чатов", "Chat settings");
        }
        int totalToggles = 0;
        int enabledToggles = 0;
        List<VibeGramSettingsSection> sections = chats.getSections();
        for (int s = 0; s < sections.size(); s++) {
            List<VibeGramSettingItem> items = sections.get(s).getItems();
            for (int i = 0; i < items.size(); i++) {
                VibeGramSettingItem item = items.get(i);
                if (item.getType() == VibeGramSettingItem.Type.TOGGLE) {
                    totalToggles++;
                    if (VibeGramSettingsStore.getBoolean(context, item.getKey(), item.getDefaultBoolean())) {
                        enabledToggles++;
                    }
                }
            }
        }
        if (totalToggles == 0) {
            return VibeGramStrings.pick("Настройки чатов", "Chat settings");
        }
        if (enabledToggles == 0) {
            return VibeGramStrings.pick("Выкл", "Off");
        }
        return VibeGramStrings.pick("Активно: ", "Active: ") + enabledToggles + "/" + totalToggles;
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
        registerCategory(
                categoryId,
                VibeGramStrings.literal(title),
                subtitleProvider,
                iconName,
                fallbackIconRes,
                iconColorTop,
                iconColorBottom,
                screenFactory
        );
    }

    public static void registerCategory(
            String categoryId,
            VibeGramStrings.TextProvider titleProvider,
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
            if (titleProvider != null) {
                category.titleProvider = titleProvider;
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
        registerSectionItem(
                categoryId,
                sectionId,
                VibeGramStrings.literal(sectionTitle),
                VibeGramStrings.literal(sectionFooter),
                item
        );
    }

    public static void registerSectionItem(
            String categoryId,
            String sectionId,
            VibeGramStrings.TextProvider sectionTitleProvider,
            VibeGramStrings.TextProvider sectionFooterProvider,
            VibeGramSettingItem item
    ) {
        if (categoryId == null || sectionId == null || item == null) {
            return;
        }
        clearFeedbackFlags();
        synchronized (LOCK) {
            MutableCategory category = REGISTERED_CATEGORIES.get(categoryId);
            if (category == null) {
                category = new MutableCategory(categoryId);
                category.titleProvider = sectionTitleProvider != null
                        ? sectionTitleProvider
                        : VibeGramStrings.literal(categoryId);
                REGISTERED_CATEGORIES.put(categoryId, category);
            }
            category.putSectionItem(sectionId, sectionTitleProvider, sectionFooterProvider, item);
        }
    }

    /**
     * Returns all Level-1 categories for the root VibeGram Settings screen
     * in a predictable Telegram-like order.
     */
    public static List<VibeGramSettingsCategory> getCategories() {
        List<VibeGramSettingsCategory> result = new ArrayList<VibeGramSettingsCategory>();
        Set<String> added = new LinkedHashSet<String>();
        synchronized (LOCK) {
            for (int i = 0; i < PREFERRED_CATEGORY_ORDER.length; i++) {
                String preferredId = PREFERRED_CATEGORY_ORDER[i];
                MutableCategory category = REGISTERED_CATEGORIES.get(preferredId);
                if (category != null && !category.sections.isEmpty()) {
                    result.add(category.toImmutable());
                    added.add(preferredId);
                }
            }
            for (MutableCategory category : REGISTERED_CATEGORIES.values()) {
                if (!added.contains(category.id) && !category.sections.isEmpty()) {
                    result.add(category.toImmutable());
                    added.add(category.id);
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
                VibeGramStrings.text("О патче", "About"),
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
        VibeGramStrings.TextProvider titleProvider;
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
                VibeGramStrings.TextProvider sectionTitleProvider,
                VibeGramStrings.TextProvider sectionFooterProvider,
                VibeGramSettingItem item
        ) {
            MutableSection section = sections.get(sectionId);
            if (section == null) {
                section = new MutableSection(sectionId, sectionTitleProvider, sectionFooterProvider);
                sections.put(sectionId, section);
            } else {
                if (sectionTitleProvider != null) {
                    section.titleProvider = sectionTitleProvider;
                }
                if (sectionFooterProvider != null) {
                    section.footerProvider = sectionFooterProvider;
                }
            }
            section.putItem(item);
        }

        VibeGramSettingsCategory toImmutable() {
            List<VibeGramSettingsSection> list = new ArrayList<VibeGramSettingsSection>();
            Set<String> added = new LinkedHashSet<String>();
            String[] preferredOrder = null;
            if (CATEGORY_PRIVACY.equals(id)) {
                preferredOrder = PREFERRED_PRIVACY_SECTION_ORDER;
            } else if (CATEGORY_APPEARANCE.equals(id)) {
                preferredOrder = PREFERRED_APPEARANCE_SECTION_ORDER;
            }
            if (preferredOrder != null) {
                for (int i = 0; i < preferredOrder.length; i++) {
                    String preferredId = preferredOrder[i];
                    MutableSection section = sections.get(preferredId);
                    if (section != null && !section.items.isEmpty()) {
                        list.add(section.toImmutable());
                        added.add(preferredId);
                    }
                }
            }
            for (MutableSection section : sections.values()) {
                if (!added.contains(section.id) && !section.items.isEmpty()) {
                    list.add(section.toImmutable());
                }
            }
            return new VibeGramSettingsCategory(
                    id,
                    titleProvider != null ? titleProvider : VibeGramStrings.literal(id),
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
        VibeGramStrings.TextProvider titleProvider;
        VibeGramStrings.TextProvider footerProvider;
        final List<VibeGramSettingItem> items = new ArrayList<VibeGramSettingItem>();

        MutableSection(
                String id,
                VibeGramStrings.TextProvider titleProvider,
                VibeGramStrings.TextProvider footerProvider
        ) {
            this.id = id;
            this.titleProvider = titleProvider;
            this.footerProvider = footerProvider;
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
            return new VibeGramSettingsSection(id, titleProvider, footerProvider, items);
        }
    }
}
