import android.content.Context;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsCategory;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import java.util.HashSet;
import java.util.Set;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.e;

/**
 * Ghost Mode / Privacy runtime controller for Telegram Android 13.4.6 (build 74211).
 *
 * Registers the Level-1 "Приватность" category (opening VibeGramPrivacyGroupScreen),
 * selectively blocks outgoing privacy-sensitive MTProto requests inside
 * ConnectionsManager.sendRequestInternal(TLObject, ...), pushes an immediate
 * offline status when enabled, and optionally updates the local self-profile label.
 */
public final class VibeGramGhostMode implements
        VibeGramSettingItem.ValueProvider,
        VibeGramSettingsCategory.ScreenFactory,
        VibeGramSettingsRegistry.ResetListener {
    public static final String KEY_MASTER = "ghost_mode_enabled";
    public static final String KEY_HIDE_READ = "ghost_hide_read";
    public static final String KEY_HIDE_TYPING = "ghost_hide_typing";
    public static final String KEY_HIDE_STORY_VIEWS = "ghost_hide_story_views";
    public static final String KEY_HIDE_ONLINE = "ghost_hide_online";
    public static final String KEY_HIDE_LOCAL_ONLINE = "ghost_hide_local_online";

    private static final boolean DEFAULT_MASTER = false;
    private static final boolean DEFAULT_SUB_OPTION = true;
    private static final int MAX_ACCOUNTS = 4;

    // Verified in resources.arsc of Telegram Android 13.4.6 (build 74211): drawable/settings_privacy.
    private static final int ICON_SETTINGS_PRIVACY = 0x7f0807e4;
    private static final int PRIVACY_COLOR_TOP = 0xFF55CA47;
    private static final int PRIVACY_COLOR_BOTTOM = 0xFF27B434;

    private static final Set<String> READ_REQUESTS = new HashSet<String>(8);
    private static final Set<String> TYPING_REQUESTS = new HashSet<String>(4);
    private static final Set<String> STORY_VIEW_REQUESTS = new HashSet<String>(4);

    static {
        READ_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_readHistory");
        READ_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_channels_readHistory");
        READ_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_readEncryptedHistory");
        READ_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_readDiscussion");
        READ_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_readMessageContents");

        TYPING_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_setTyping");
        TYPING_REQUESTS.add("org.telegram.tgnet.TLRPC$TL_messages_setEncryptedTyping");

        STORY_VIEW_REQUESTS.add("org.telegram.tgnet.tl.TL_stories$TL_stories_readStories");
        STORY_VIEW_REQUESTS.add("org.telegram.tgnet.tl.TL_stories$TL_stories_incrementStoryViews");
    }

    private static final VibeGramGhostMode INSTANCE = new VibeGramGhostMode();

    private static volatile boolean initialized;
    private static volatile boolean masterEnabled = DEFAULT_MASTER;
    private static volatile boolean hideRead = DEFAULT_SUB_OPTION;
    private static volatile boolean hideTyping = DEFAULT_SUB_OPTION;
    private static volatile boolean hideStoryViews = DEFAULT_SUB_OPTION;
    private static volatile boolean hideOnline = DEFAULT_SUB_OPTION;
    private static volatile boolean hideLocalOnline = DEFAULT_SUB_OPTION;

    private VibeGramGhostMode() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        masterEnabled = VibeGramSettingsStore.getBoolean(context, KEY_MASTER, DEFAULT_MASTER);
        hideRead = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_READ, DEFAULT_SUB_OPTION);
        hideTyping = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_TYPING, DEFAULT_SUB_OPTION);
        hideStoryViews = VibeGramSettingsStore.getBoolean(
                context,
                KEY_HIDE_STORY_VIEWS,
                DEFAULT_SUB_OPTION
        );
        hideOnline = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_ONLINE, DEFAULT_SUB_OPTION);
        hideLocalOnline = VibeGramSettingsStore.getBoolean(
                context,
                KEY_HIDE_LOCAL_ONLINE,
                DEFAULT_SUB_OPTION
        );

        VibeGramSettingsRegistry.registerPatchModule("ghost_mode");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);

        VibeGramSettingsRegistry.registerCategory(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "Приватность",
                INSTANCE,
                "settings_privacy",
                ICON_SETTINGS_PRIVACY,
                PRIVACY_COLOR_TOP,
                PRIVACY_COLOR_BOTTOM,
                INSTANCE
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_master",
                "Режим призрака",
                "Главный переключатель. При включении сразу отправляет на сервер статус «не в сети» и блокирует выбранные ниже события.",
                VibeGramSettingItem.toggle(
                        KEY_MASTER,
                        "Режим призрака",
                        DEFAULT_MASTER,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                masterEnabled = newValue;
                                if (newValue && hideOnline) {
                                    pushOfflineNow();
                                }
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                "Что скрывать",
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_READ,
                        "Не отправлять «прочитано»",
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideRead = newValue;
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                "Что скрывать",
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_TYPING,
                        "Не отправлять «печатает…»",
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideTyping = newValue;
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                "Что скрывать",
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_STORY_VIEWS,
                        "Скрывать просмотр историй",
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideStoryViews = newValue;
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                "Что скрывать",
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_ONLINE,
                        "Не отправлять статус «в сети»",
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideOnline = newValue;
                                if (newValue && masterEnabled) {
                                    pushOfflineNow();
                                }
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                "Что скрывать",
                "Применяется мгновенно без перезапуска Telegram. Отправка собственного сообщения всё равно может обновить ваш статус на сервере.",
                VibeGramSettingItem.toggle(
                        KEY_HIDE_LOCAL_ONLINE,
                        "Показывать «Режим призрака» в профиле",
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideLocalOnline = newValue;
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_status",
                "Состояние",
                null,
                VibeGramSettingItem.info(
                        "vibegram_privacy_summary",
                        "Статус",
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return buildStatusLabel(ctx, false);
                            }
                        }
                )
        );
    }

    /**
     * Fast-path MTProto request gate invoked at entry of ConnectionsManager.sendRequestInternal.
     * Returns true to drop the outgoing request cleanly without touching the network.
     */
    public static boolean shouldBlockRequest(TLObject request) {
        if (!masterEnabled || request == null) {
            return false;
        }
        try {
            if (hideOnline && request instanceof TL_account.updateStatus) {
                return !((TL_account.updateStatus) request).offline;
            }
            String className = request.getClass().getName();
            if (hideRead && READ_REQUESTS.contains(className)) {
                return true;
            }
            if (hideTyping && TYPING_REQUESTS.contains(className)) {
                return true;
            }
            if (hideStoryViews && STORY_VIEW_REQUESTS.contains(className)) {
                return true;
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    /**
     * Optional local status override for LocaleController.formatUserStatus(account, user, isOnline, ...).
     * Returns a non-null label only for the local user (user.self == true) when Ghost Mode hides online status.
     */
    public static String getLocalSelfStatus(TLRPC.User user, boolean[] isOnline) {
        if (!masterEnabled || !hideOnline || !hideLocalOnline || user == null) {
            return null;
        }
        try {
            if (!user.self) {
                return null;
            }
            if (isOnline != null && isOnline.length > 0) {
                isOnline[0] = false;
            }
            return "Режим призрака";
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Local status override for ProfileActivity's direct self-profile R.string.Online lookup.
     */
    public static String overrideLocalProfileOnline(String original) {
        if (masterEnabled && hideOnline && hideLocalOnline) {
            return "Режим призрака";
        }
        return original;
    }

    private static void pushOfflineNow() {
        for (int account = 0; account < MAX_ACCOUNTS; account++) {
            try {
                ConnectionsManager cm = ConnectionsManager.getInstance(account);
                if (cm == null) {
                    continue;
                }
                TL_account.updateStatus req = new TL_account.updateStatus();
                req.offline = true;
                cm.sendRequest(req, null);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public e createScreen(String categoryId) {
        return new VibeGramPrivacyGroupScreen();
    }

    @Override
    public void onReset(Context context) {
        masterEnabled = DEFAULT_MASTER;
        hideRead = DEFAULT_SUB_OPTION;
        hideTyping = DEFAULT_SUB_OPTION;
        hideStoryViews = DEFAULT_SUB_OPTION;
        hideOnline = DEFAULT_SUB_OPTION;
        hideLocalOnline = DEFAULT_SUB_OPTION;
    }

    @Override
    public CharSequence getValue(Context context) {
        return buildStatusLabel(context, true);
    }

    private static CharSequence buildStatusLabel(Context context, boolean compact) {
        boolean active = context != null
                ? VibeGramSettingsStore.getBoolean(context, KEY_MASTER, masterEnabled)
                : masterEnabled;
        if (!active) {
            return compact ? "Выкл" : "Выключен";
        }
        int count = 0;
        if (context != null ? VibeGramSettingsStore.getBoolean(context, KEY_HIDE_READ, hideRead) : hideRead) {
            count++;
        }
        if (context != null ? VibeGramSettingsStore.getBoolean(context, KEY_HIDE_TYPING, hideTyping) : hideTyping) {
            count++;
        }
        if (context != null ? VibeGramSettingsStore.getBoolean(context, KEY_HIDE_STORY_VIEWS, hideStoryViews) : hideStoryViews) {
            count++;
        }
        if (context != null ? VibeGramSettingsStore.getBoolean(context, KEY_HIDE_ONLINE, hideOnline) : hideOnline) {
            count++;
        }
        if (count == 0) {
            return compact ? "Фильтры выкл" : "Без активных фильтров";
        }
        return compact ? ("Режим призрака (" + count + "/4)") : ("Включён (" + count + "/4)");
    }
}
