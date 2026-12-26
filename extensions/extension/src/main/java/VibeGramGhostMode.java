import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.widget.TextView;
import app.vibegram.extension.settings.VibeGramGhostBadgeDrawable;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsCategory;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.Set;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.ui.ActionBar.a;
import org.telegram.ui.ActionBar.e;

/**
 * Ghost Mode / Privacy runtime controller for Telegram Android 13.4.6 (build 74211).
 *
 * Registers the Level-1 "Приватность" category (opening VibeGramPrivacyGroupScreen),
 * selectively blocks outgoing privacy-sensitive MTProto requests inside
 * ConnectionsManager.sendRequestInternal(TLObject, ...), pushes an immediate
 * offline status when enabled, overrides the local self-profile status label,
 * and optionally defers outgoing messages via Telegram's native scheduleDate
 * (SendMessagesHelper.sendMessage / Lh4a.q0(Lf4a)) so sending does not expose online status.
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
    public static final String KEY_SHOW_GHOST_BADGE = "ghost_show_badge";
    public static final String KEY_DEFERRED_SEND = "ghost_deferred_send";
    public static final String KEY_DEFERRED_DELAY_SEC = "ghost_deferred_delay_sec";
    private static final String KEY_LAST_OFFLINE_SEC = "ghost_last_offline_sec";

    private static final String GHOST_TITLE_SUFFIX = " \uD83D\uDC7B";
    private static final String GHOST_NAME_SUFFIX = "\u00A0 \uD83D\uDC7B";
    // Verified in Telegram Android 13.4.6 (build 74211) ContactsActivity.createView.
    private static final int R_STRING_CONTACTS = 0x7f0ff33a;

    private static final boolean DEFAULT_MASTER = false;
    private static final boolean DEFAULT_SUB_OPTION = true;
    private static final int DEFAULT_DELAY_SEC = 15;
    private static final int[] DELAY_OPTIONS_SEC = new int[] { 10, 15, 30 };
    private static final long SUPPRESS_OPEN_SCHEDULED_WINDOW_MS = 1800L;
    private static final int MAX_ACCOUNTS = 4;

    // Bitmasks verified in Ljb3.B(J)Z and Ljb3.C(J)Z for Telegram 13.4.6 (build 74211).
    private static final long SPECIAL_POSITIVE_DIALOG_MASK = 0x6000000000000000L;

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
    private static volatile Context appContext;
    private static volatile boolean masterEnabled = DEFAULT_MASTER;
    private static volatile boolean hideRead = DEFAULT_SUB_OPTION;
    private static volatile boolean hideTyping = DEFAULT_SUB_OPTION;
    private static volatile boolean hideStoryViews = DEFAULT_SUB_OPTION;
    private static volatile boolean hideOnline = DEFAULT_SUB_OPTION;
    private static volatile boolean hideLocalOnline = DEFAULT_SUB_OPTION;
    private static volatile boolean showGhostBadge = DEFAULT_SUB_OPTION;
    private static volatile boolean deferredSend = DEFAULT_SUB_OPTION;
    private static volatile int deferredDelaySec = DEFAULT_DELAY_SEC;
    private static volatile int lastOfflineSec = 0;
    private static volatile long lastDeferredSendElapsedMs = 0L;

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<e> lastDialogsRef;
    private static volatile WeakReference<Object> lastDialogsHeaderRef;
    private static volatile WeakReference<e> lastContactsRef;
    private static volatile WeakReference<h7a> lastSettingsRef;
    private static volatile WeakReference<e> lastSelfProfileRef;
    private static volatile Field actionBarField;
    private static volatile Field currentAccountField;
    private static volatile Field simpleActionBarField;
    private static volatile Field dialogsHeaderField;
    private static volatile Field cc3TitleField;
    private static volatile Field cc3TitleViewField;
    private static volatile Field cc3OverlayActiveField;
    private static volatile Field profileUserIdField;
    private static volatile Field profileNameViewField;

    private VibeGramGhostMode() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        if (context != null) {
            Context app = context.getApplicationContext();
            appContext = app != null ? app : context;
        }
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
        showGhostBadge = VibeGramSettingsStore.getBoolean(
                context,
                KEY_SHOW_GHOST_BADGE,
                DEFAULT_SUB_OPTION
        );
        deferredSend = VibeGramSettingsStore.getBoolean(
                context,
                KEY_DEFERRED_SEND,
                DEFAULT_SUB_OPTION
        );
        deferredDelaySec = normalizeDelaySec(
                VibeGramSettingsStore.getInt(context, KEY_DEFERRED_DELAY_SEC, DEFAULT_DELAY_SEC)
        );
        lastOfflineSec = VibeGramSettingsStore.getInt(context, KEY_LAST_OFFLINE_SEC, 0);

        VibeGramSettingsRegistry.registerPatchModule("ghost_mode");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);

        VibeGramSettingsRegistry.registerCategory(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                VibeGramStrings.text("Приватность", "Privacy"),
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
                VibeGramStrings.text("Режим призрака", "Ghost Mode"),
                VibeGramStrings.text(
                        "Главный переключатель. При включении сразу отправляет на сервер статус «не в сети» и блокирует выбранные ниже события.",
                        "Master switch. Immediately pushes an offline status on enable and blocks the events selected below."
                ),
                VibeGramSettingItem.toggle(
                        KEY_MASTER,
                        VibeGramStrings.text("Режим призрака", "Ghost Mode"),
                        DEFAULT_MASTER,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                masterEnabled = newValue;
                                if (newValue && hideOnline) {
                                    recordOfflineNow(ctx);
                                    pushOfflineNow();
                                } else if (!newValue) {
                                    clearOfflineTimestamp(ctx);
                                }
                                refreshGhostBadgesNow();
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_READ,
                        VibeGramStrings.text("Не отправлять «прочитано»", "Hide read receipts"),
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
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_TYPING,
                        VibeGramStrings.text("Не отправлять «печатает…»", "Hide typing status"),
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
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_STORY_VIEWS,
                        VibeGramStrings.text("Скрывать просмотр историй", "Hide story views"),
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
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_ONLINE,
                        VibeGramStrings.text("Не отправлять статус «в сети»", "Hide online status"),
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                hideOnline = newValue;
                                if (newValue && masterEnabled) {
                                    recordOfflineNow(ctx);
                                    pushOfflineNow();
                                } else if (!newValue) {
                                    clearOfflineTimestamp(ctx);
                                }
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_HIDE_LOCAL_ONLINE,
                        VibeGramStrings.text(
                                "Показывать время последней активности в профиле",
                                "Show last seen time in profile"
                        ),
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
                "vibegram_privacy_filters",
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                VibeGramStrings.text(
                        "Применяется мгновенно без перезапуска Telegram. Значок 👻 добавляется рядом с заголовками и именем без замены вашего эмодзи-статуса.",
                        "Applies immediately without restarting Telegram. The 👻 indicator is placed beside headers and your name without replacing your custom emoji status."
                ),
                VibeGramSettingItem.toggle(
                        KEY_SHOW_GHOST_BADGE,
                        VibeGramStrings.text(
                                "Показывать значок 👻 в заголовках и профиле",
                                "Show 👻 badge in headers and profile"
                        ),
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                showGhostBadge = newValue;
                                refreshGhostBadgesNow();
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_deferred",
                VibeGramStrings.text("Отложенная отправка", "Deferred send"),
                null,
                VibeGramSettingItem.toggle(
                        KEY_DEFERRED_SEND,
                        VibeGramStrings.text(
                                "Отправлять сообщения отложенно",
                                "Send messages deferred"
                        ),
                        DEFAULT_SUB_OPTION,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                deferredSend = newValue;
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_deferred",
                VibeGramStrings.text("Отложенная отправка", "Deferred send"),
                VibeGramStrings.text(
                        "При активном «Режиме призрака» сообщения отправляются как отложенные на выбранную задержку, чтобы отправка не переводила аккаунт в «в сети». Не применяется в «Избранном», секретных чатах и ботах.",
                        "When Ghost Mode is on, outgoing messages are scheduled by the chosen delay so sending keeps your account offline. Skipped in Saved Messages, secret chats, and bots."
                ),
                VibeGramSettingItem.action(
                        KEY_DEFERRED_DELAY_SEC,
                        VibeGramStrings.text("Задержка отправки", "Send delay"),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                int sec = ctx != null
                                        ? normalizeDelaySec(VibeGramSettingsStore.getInt(
                                                ctx,
                                                KEY_DEFERRED_DELAY_SEC,
                                                deferredDelaySec
                                        ))
                                        : deferredDelaySec;
                                return sec + VibeGramStrings.pick(" сек", "s");
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                int current = ctx != null
                                        ? normalizeDelaySec(VibeGramSettingsStore.getInt(
                                                ctx,
                                                KEY_DEFERRED_DELAY_SEC,
                                                deferredDelaySec
                                        ))
                                        : deferredDelaySec;
                                int next = nextDelaySec(current);
                                deferredDelaySec = next;
                                VibeGramSettingsStore.setInt(ctx, KEY_DEFERRED_DELAY_SEC, next);
                                VibeGramSettingsRegistry.clearResetFeedback();
                                if (refreshList != null) {
                                    refreshList.run();
                                }
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_status",
                VibeGramStrings.text("Состояние", "Status"),
                null,
                VibeGramSettingItem.info(
                        "vibegram_privacy_summary",
                        VibeGramStrings.text("Статус", "Status"),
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
     * Invoked at entry of SendMessagesHelper.sendMessage(SendMessageParams) (Lh4a.q0(Lf4a)).
     * Automatically assigns a short future scheduleDate when Ghost Mode + Deferred Send are active,
     * so Telegram delivers the message via its native scheduled queue without flipping online status.
     */
    public static void applyDeferredSend(vc0 sender, f4a params) {
        if (!masterEnabled || !deferredSend || sender == null || params == null) {
            return;
        }
        try {
            // Respect manual scheduleDate (A) and quick-reply shortcuts (C).
            if (params.A != 0 || params.C != 0) {
                return;
            }
            long dialogId = params.p;
            if (dialogId == 0L) {
                return;
            }
            // Skip encrypted (secret) chats and folder/special positive dialog IDs.
            if (dialogId > 0L && (dialogId & SPECIAL_POSITIVE_DIALOG_MASK) != 0L) {
                return;
            }
            int account = sender.currentAccount;
            // Skip Saved Messages (sending to self).
            a6c userConfig = a6c.h(account);
            if (userConfig != null && dialogId == userConfig.e()) {
                return;
            }
            // Skip bots (Telegram rejects scheduled messages to bots).
            if (dialogId > 0L) {
                x87 controller = x87.s1(account);
                if (controller != null) {
                    TLRPC.User user = controller.X1(Long.valueOf(dialogId));
                    if (user != null && user.bot) {
                        return;
                    }
                }
            }
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            int now = cm != null ? cm.getCurrentTime() : 0;
            if (now <= 0) {
                now = (int) (System.currentTimeMillis() / 1000L);
            }
            params.A = now + normalizeDelaySec(deferredDelaySec);
            lastDeferredSendElapsedMs = SystemClock.elapsedRealtime();
        } catch (Throwable ignored) {
        }
    }

    /**
     * Prevents ChatActivity.openScheduledMessages (Lvr1.za(IZ)V) from hijacking the active chat
     * right after an automatic Ghost Mode deferred send, while preserving manual taps on the
     * scheduled messages icon.
     */
    public static boolean shouldSuppressOpenScheduled() {
        if (!masterEnabled || !deferredSend) {
            lastDeferredSendElapsedMs = 0L;
            return false;
        }
        long ts = lastDeferredSendElapsedMs;
        if (ts <= 0L) {
            return false;
        }
        long elapsed = SystemClock.elapsedRealtime() - ts;
        if (elapsed >= 0L && elapsed < SUPPRESS_OPEN_SCHEDULED_WINDOW_MS) {
            return true;
        }
        lastDeferredSendElapsedMs = 0L;
        return false;
    }

    /**
     * Optional local status override for LocaleController.formatUserStatus(account, user, isOnline, ...).
     * Returns Telegram's native formatted last-seen timestamp for the local user (user.self == true)
     * when Ghost Mode hides online status.
     */
    public static String getLocalSelfStatus(int account, TLRPC.User user, boolean[] isOnline) {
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
            return formatLocalLastSeen(account, user);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Local status override for ProfileActivity's direct self-profile R.string.Online lookup.
     * Formats the local user's real offline timestamp (or recorded Ghost Mode offline time)
     * via Telegram's native LocaleController.formatDateOnline (Ln76.w).
     */
    public static String overrideLocalProfileOnline(String original) {
        if (masterEnabled && hideOnline && hideLocalOnline) {
            try {
                int account = a6c.t0;
                if (account < 0 || account >= MAX_ACCOUNTS) {
                    account = 0;
                }
                String formatted = formatLocalLastSeen(account, null);
                if (formatted != null && formatted.length() > 0) {
                    return formatted;
                }
            } catch (Throwable ignored) {
            }
            VibeGramLocale.install();
            return VibeGramStrings.pick("был(а) недавно", "last seen recently");
        }
        return original;
    }

    private static String formatLocalLastSeen(int account, TLRPC.User user) {
        int now = getServerTimeSec(account);
        TLRPC.User selfUser = user;
        if (selfUser == null) {
            try {
                a6c userConfig = a6c.h(account);
                if (userConfig != null) {
                    long selfId = userConfig.e();
                    if (selfId > 0L) {
                        x87 controller = x87.s1(account);
                        if (controller != null) {
                            selfUser = controller.X1(Long.valueOf(selfId));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        int ts = 0;
        if (selfUser != null && selfUser.status != null) {
            int expires = selfUser.status.expires;
            // Positive expires <= now is Telegram's real server-side TL_userStatusOffline.was_online.
            if (expires > 0 && expires <= now) {
                ts = expires;
            }
        }
        if (ts <= 0) {
            int recorded = lastOfflineSec;
            if (recorded > 0 && recorded <= now) {
                ts = recorded;
            } else {
                ts = now;
                lastOfflineSec = now;
                VibeGramSettingsStore.setInt(appContext, KEY_LAST_OFFLINE_SEC, now);
            }
        }

        try {
            String formatted = n76.w((long) ts, null);
            if (formatted != null && formatted.length() > 0) {
                return formatted;
            }
        } catch (Throwable ignored) {
        }
        VibeGramLocale.install();
        return VibeGramStrings.pick("был(а) недавно", "last seen recently");
    }

    private static int getServerTimeSec(int account) {
        try {
            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (cm != null) {
                int t = cm.getCurrentTime();
                if (t > 0) {
                    return t;
                }
            }
        } catch (Throwable ignored) {
        }
        return (int) (System.currentTimeMillis() / 1000L);
    }

    private static void recordOfflineNow(Context ctx) {
        int account = 0;
        try {
            int selected = a6c.t0;
            if (selected >= 0 && selected < MAX_ACCOUNTS) {
                account = selected;
            }
        } catch (Throwable ignored) {
        }
        int now = getServerTimeSec(account);
        lastOfflineSec = now;
        Context target = ctx != null ? ctx : appContext;
        VibeGramSettingsStore.setInt(target, KEY_LAST_OFFLINE_SEC, now);
    }

    private static void clearOfflineTimestamp(Context ctx) {
        lastOfflineSec = 0;
        Context target = ctx != null ? ctx : appContext;
        VibeGramSettingsStore.setInt(target, KEY_LAST_OFFLINE_SEC, 0);
    }

    private static boolean shouldShowGhostBadge() {
        return masterEnabled && showGhostBadge;
    }

    public static void scheduleDialogsGhostBadge(final e fragment) {
        if (fragment == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                applyDialogsGhostBadge(fragment);
            }
        });
    }

    public static void scheduleDialogsHeaderGhostBadge(final Object header) {
        if (header == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                applyDialogsHeaderGhostBadge(header);
            }
        });
    }

    public static void scheduleContactsGhostBadge(final e fragment) {
        if (fragment == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                applyContactsGhostBadge(fragment);
            }
        });
    }

    public static void scheduleSettingsGhostBadge(final h7a settings) {
        if (settings == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                applySettingsGhostBadge(settings);
            }
        });
    }

    public static void scheduleProfileGhostBadge(final e fragment) {
        if (fragment == null) {
            return;
        }
        MAIN_HANDLER.post(new Runnable() {
            @Override
            public void run() {
                applyProfileGhostBadge(fragment);
            }
        });
    }

    /**
     * Updates the Chats tab ActionBar title ("Telegram" <-> "Telegram 👻") in DialogsActivity (Lgf3).
     * Leaves Archive, Folders, and chat-picker titles untouched.
     */
    public static void applyDialogsGhostBadge(e fragment) {
        if (fragment == null) {
            return;
        }
        try {
            lastDialogsRef = new WeakReference<e>(fragment);
            boolean show = shouldShowGhostBadge();
            a ab = getActionBar(fragment);
            if (ab != null) {
                String cur = ab.getTitle();
                String base = stripGhostTitleSuffix(cur);
                if (isMainTelegramTitle(base)) {
                    String target = show ? (base + GHOST_TITLE_SUFFIX) : base;
                    if (!target.equals(cur)) {
                        ab.setTitle(target);
                    }
                }
            }
            sga sab = getSimpleActionBar(fragment);
            if (sab != null) {
                String cur = sab.getTitle();
                String base = stripGhostTitleSuffix(cur);
                if (isMainTelegramTitle(base)) {
                    String target = show ? (base + GHOST_TITLE_SUFFIX) : base;
                    if (!target.equals(cur)) {
                        sab.setTitle(target);
                    }
                }
            }
            Object header = getDialogsHeader(fragment);
            if (header != null) {
                applyDialogsHeaderGhostBadge(header);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Updates Telegram 13.4.6's main Chats header (DialogStoriesCell / Lcc3):
     * g0 (CharSequence base title), h0 (overlay active), and U (AnimatedTextView / Lsn).
     */
    public static void applyDialogsHeaderGhostBadge(Object header) {
        if (header == null) {
            return;
        }
        try {
            lastDialogsHeaderRef = new WeakReference<Object>(header);
            Class<?> cc3 = findFieldOwner(header.getClass(), "g0");
            if (cc3 == null) {
                return;
            }
            Field fTitle = cc3TitleField;
            if (fTitle == null) {
                fTitle = cc3.getDeclaredField("g0");
                fTitle.setAccessible(true);
                cc3TitleField = fTitle;
            }
            Field fView = cc3TitleViewField;
            if (fView == null) {
                fView = cc3.getDeclaredField("U");
                fView.setAccessible(true);
                cc3TitleViewField = fView;
            }
            Field fOverlay = cc3OverlayActiveField;
            if (fOverlay == null) {
                fOverlay = cc3.getDeclaredField("h0");
                fOverlay.setAccessible(true);
                cc3OverlayActiveField = fOverlay;
            }

            Object viewObj = fView.get(header);
            sn titleView = viewObj instanceof sn ? (sn) viewObj : null;

            Object rawTitleObj = fTitle.get(header);
            String curTitle = rawTitleObj != null ? rawTitleObj.toString() : null;
            if ((curTitle == null || curTitle.length() == 0) && titleView != null) {
                CharSequence tvText = titleView.getText();
                if (tvText != null) {
                    curTitle = tvText.toString();
                }
            }
            String base = stripGhostTitleSuffix(curTitle);
            if (!isMainTelegramTitle(base)) {
                return;
            }

            boolean show = shouldShowGhostBadge();
            String target = show ? (base + GHOST_TITLE_SUFFIX) : base;
            if (!target.equals(curTitle)) {
                fTitle.set(header, target);
            }
            boolean overlayActive = fOverlay.getBoolean(header);
            if (!overlayActive && titleView != null) {
                CharSequence rendered = titleView.getText();
                String renderedStr = rendered != null ? rendered.toString() : null;
                if (!target.equals(renderedStr)) {
                    titleView.c(target, false, false);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Updates the Contacts tab SimpleActionBar title ("Контакты" <-> "Контакты 👻") in ContactsActivity.
     * Leaves group creation and contact-picker titles untouched.
     */
    public static void applyContactsGhostBadge(e fragment) {
        if (fragment == null) {
            return;
        }
        try {
            lastContactsRef = new WeakReference<e>(fragment);
            boolean show = shouldShowGhostBadge();
            sga sab = getSimpleActionBar(fragment);
            if (sab != null) {
                String cur = sab.getTitle();
                String base = stripGhostTitleSuffix(cur);
                if (isContactsTabTitle(base)) {
                    String target = show ? (base + GHOST_TITLE_SUFFIX) : base;
                    if (!target.equals(cur)) {
                        sab.setTitle(target);
                    }
                }
            }
            a ab = getActionBar(fragment);
            if (ab != null) {
                String cur = ab.getTitle();
                String base = stripGhostTitleSuffix(cur);
                if (isContactsTabTitle(base)) {
                    String target = show ? (base + GHOST_TITLE_SUFFIX) : base;
                    if (!target.equals(cur)) {
                        ab.setTitle(target);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Appends a spaced ghost emoji beside the user's name in SettingsActivity (Lh7a.L)
     * without replacing any emoji inside the user's own name.
     */
    public static void applySettingsGhostBadge(h7a settings) {
        if (settings == null) {
            return;
        }
        try {
            lastSettingsRef = new WeakReference<h7a>(settings);
            TextView nameView = settings.L;
            if (nameView == null) {
                return;
            }
            CharSequence current = nameView.getText();
            if (current == null || current.length() == 0) {
                return;
            }
            String curStr = current.toString();
            boolean hasSuffix = curStr.endsWith(GHOST_NAME_SUFFIX);
            boolean show = shouldShowGhostBadge();
            if (show && !hasSuffix) {
                SpannableStringBuilder ssb = new SpannableStringBuilder(current);
                ssb.append(GHOST_NAME_SUFFIX);
                nameView.setText(ssb);
            } else if (!show && hasSuffix) {
                SpannableStringBuilder ssb = new SpannableStringBuilder(
                        current,
                        0,
                        current.length() - GHOST_NAME_SUFFIX.length()
                );
                nameView.setText(ssb);
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Places a spaced ghost emoji in ProfileActivity's secondary right-drawable slot (Lnha.j)
     * for the local user's own profile ONLY, leaving the user's own Premium emoji status
     * (Lnha.i / rightDrawable) completely untouched.
     */
    public static void applyProfileGhostBadge(e fragment) {
        if (fragment == null) {
            return;
        }
        try {
            long selfId = 0L;
            int account = getFragmentAccount(fragment);
            a6c userConfig = a6c.h(account);
            if (userConfig != null) {
                selfId = userConfig.e();
            }
            if (selfId <= 0L) {
                return;
            }
            long profileUserId = getProfileUserId(fragment);
            if (profileUserId != selfId) {
                return;
            }
            lastSelfProfileRef = new WeakReference<e>(fragment);
            nha nameView = getProfileNameView(fragment);
            if (nameView == null) {
                return;
            }
            Drawable current2 = nameView.getRightDrawable2();
            boolean isWrapped = current2 instanceof VibeGramGhostBadgeDrawable;
            Drawable base2 = isWrapped
                    ? ((VibeGramGhostBadgeDrawable) current2).getWrapped()
                    : current2;

            if (shouldShowGhostBadge()) {
                if (!isWrapped) {
                    float density = 3.0f;
                    try {
                        if (nameView.getResources() != null
                                && nameView.getResources().getDisplayMetrics() != null) {
                            density = nameView.getResources().getDisplayMetrics().density;
                        }
                    } catch (Throwable ignored) {
                    }
                    int sizePx = Math.round(20f * density);
                    int gapPx = Math.round(6f * density);
                    nameView.j(new VibeGramGhostBadgeDrawable(base2, sizePx, gapPx));
                }
            } else if (isWrapped) {
                nameView.j(base2);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void refreshGhostBadgesNow() {
        try {
            Runnable task = new Runnable() {
                @Override
                public void run() {
                    WeakReference<e> dialogs = lastDialogsRef;
                    if (dialogs != null) {
                        e f = dialogs.get();
                        if (f != null) {
                            applyDialogsGhostBadge(f);
                        }
                    }
                    WeakReference<Object> dialogsHeader = lastDialogsHeaderRef;
                    if (dialogsHeader != null) {
                        Object h = dialogsHeader.get();
                        if (h != null) {
                            applyDialogsHeaderGhostBadge(h);
                        }
                    }
                    WeakReference<e> contacts = lastContactsRef;
                    if (contacts != null) {
                        e f = contacts.get();
                        if (f != null) {
                            applyContactsGhostBadge(f);
                        }
                    }
                    WeakReference<h7a> settings = lastSettingsRef;
                    if (settings != null) {
                        h7a f = settings.get();
                        if (f != null) {
                            applySettingsGhostBadge(f);
                        }
                    }
                    WeakReference<e> profile = lastSelfProfileRef;
                    if (profile != null) {
                        e f = profile.get();
                        if (f != null) {
                            applyProfileGhostBadge(f);
                        }
                    }
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                task.run();
            } else {
                new Handler(Looper.getMainLooper()).post(task);
            }
        } catch (Throwable ignored) {
        }
    }

    private static String stripGhostTitleSuffix(String title) {
        if (title == null) {
            return null;
        }
        if (title.endsWith(GHOST_TITLE_SUFFIX)) {
            return title.substring(0, title.length() - GHOST_TITLE_SUFFIX.length());
        }
        return title;
    }

    private static boolean isMainTelegramTitle(String base) {
        if (base == null || base.length() == 0) {
            return false;
        }
        return "Telegram".equals(base) || "Telegram Beta".equals(base);
    }

    private static boolean isContactsTabTitle(String base) {
        if (base == null || base.length() == 0) {
            return false;
        }
        try {
            String localized = n76.L0(R_STRING_CONTACTS);
            if (localized != null && localized.equals(base)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return "Контакты".equals(base) || "Contacts".equals(base);
    }

    private static Object getDialogsHeader(e fragment) {
        try {
            Field f = dialogsHeaderField;
            if (f == null) {
                Class<?> owner = findFieldOwner(fragment.getClass(), "F0");
                if (owner == null) {
                    return null;
                }
                f = owner.getDeclaredField("F0");
                f.setAccessible(true);
                dialogsHeaderField = f;
            }
            return f.get(fragment);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?> findFieldOwner(Class<?> start, String fieldName) {
        Class<?> cls = start;
        while (cls != null && cls != Object.class) {
            try {
                cls.getDeclaredField(fieldName);
                return cls;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            }
        }
        return null;
    }

    private static a getActionBar(e fragment) {
        try {
            Field f = actionBarField;
            if (f == null) {
                f = e.class.getDeclaredField("actionBar");
                f.setAccessible(true);
                actionBarField = f;
            }
            Object val = f.get(fragment);
            return val instanceof a ? (a) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int getFragmentAccount(e fragment) {
        try {
            Field f = currentAccountField;
            if (f == null) {
                f = e.class.getDeclaredField("currentAccount");
                f.setAccessible(true);
                currentAccountField = f;
            }
            int acc = f.getInt(fragment);
            if (acc >= 0 && acc < MAX_ACCOUNTS) {
                return acc;
            }
        } catch (Throwable ignored) {
        }
        try {
            int selected = a6c.t0;
            if (selected >= 0 && selected < MAX_ACCOUNTS) {
                return selected;
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static sga getSimpleActionBar(e fragment) {
        try {
            Field f = simpleActionBarField;
            if (f == null) {
                f = e.class.getDeclaredField("simpleActionBar");
                f.setAccessible(true);
                simpleActionBarField = f;
            }
            Object val = f.get(fragment);
            return val instanceof sga ? (sga) val : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static long getProfileUserId(e fragment) {
        try {
            Field f = profileUserIdField;
            if (f == null) {
                f = fragment.getClass().getDeclaredField("e1");
                f.setAccessible(true);
                profileUserIdField = f;
            }
            return f.getLong(fragment);
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private static nha getProfileNameView(e fragment) {
        try {
            Field f = profileNameViewField;
            if (f == null) {
                f = fragment.getClass().getDeclaredField("f");
                f.setAccessible(true);
                profileNameViewField = f;
            }
            Object val = f.get(fragment);
            return val instanceof nha ? (nha) val : null;
        } catch (Throwable ignored) {
            return null;
        }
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

    private static int normalizeDelaySec(int value) {
        for (int i = 0; i < DELAY_OPTIONS_SEC.length; i++) {
            if (DELAY_OPTIONS_SEC[i] == value) {
                return value;
            }
        }
        return DEFAULT_DELAY_SEC;
    }

    private static int nextDelaySec(int current) {
        for (int i = 0; i < DELAY_OPTIONS_SEC.length; i++) {
            if (DELAY_OPTIONS_SEC[i] == current) {
                return DELAY_OPTIONS_SEC[(i + 1) % DELAY_OPTIONS_SEC.length];
            }
        }
        return DEFAULT_DELAY_SEC;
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
        showGhostBadge = DEFAULT_SUB_OPTION;
        deferredSend = DEFAULT_SUB_OPTION;
        deferredDelaySec = DEFAULT_DELAY_SEC;
        lastOfflineSec = 0;
        lastDeferredSendElapsedMs = 0L;
        refreshGhostBadgesNow();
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
            return compact
                    ? VibeGramStrings.pick("Выкл", "Off")
                    : VibeGramStrings.pick("Выключен", "Disabled");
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
        boolean deferred = context != null
                ? VibeGramSettingsStore.getBoolean(context, KEY_DEFERRED_SEND, deferredSend)
                : deferredSend;
        if (deferred) {
            count++;
        }
        if (count == 0) {
            return compact
                    ? VibeGramStrings.pick("Фильтры выкл", "Filters off")
                    : VibeGramStrings.pick("Без активных фильтров", "No active filters");
        }
        return compact
                ? (VibeGramStrings.pick("Режим призрака (", "Ghost Mode (") + count + "/5)")
                : (VibeGramStrings.pick("Включён (", "Enabled (") + count + "/5)");
    }
}
