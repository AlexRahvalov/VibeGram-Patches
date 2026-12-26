import android.content.Context;
import android.os.SystemClock;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsCategory;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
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
 * ConnectionsManager.sendRequestInternal(TLObject, ...), pushes offline/online
 * status transitions immediately, overrides the local self-profile status label with
 * real last-seen time, and optionally defers outgoing messages via Telegram's native
 * scheduleDate (SendMessagesHelper.sendMessage / Lh4a.q0(Lf4a)).
 *
 * Disabling the master Ghost Mode toggle immediately disables all dependent sub-toggles
 * (preserving the user's previous sub-toggle selection to restore when re-enabled) and
 * restores normal Telegram online presence.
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
    public static final String KEY_DEFERRED_SEND = "ghost_deferred_send";
    public static final String KEY_DEFERRED_DELAY_SEC = "ghost_deferred_delay_sec";
    private static final String KEY_LAST_OFFLINE_SEC = "ghost_last_offline_sec";
    private static final String KEY_SAVED_SUB_MASK = "ghost_saved_sub_mask";

    private static final int MASK_HIDE_READ = 1;
    private static final int MASK_HIDE_TYPING = 1 << 1;
    private static final int MASK_HIDE_STORY_VIEWS = 1 << 2;
    private static final int MASK_HIDE_ONLINE = 1 << 3;
    private static final int MASK_HIDE_LOCAL_ONLINE = 1 << 4;
    private static final int MASK_DEFERRED_SEND = 1 << 5;
    private static final int MASK_ALL_SUBS =
            MASK_HIDE_READ
                    | MASK_HIDE_TYPING
                    | MASK_HIDE_STORY_VIEWS
                    | MASK_HIDE_ONLINE
                    | MASK_HIDE_LOCAL_ONLINE
                    | MASK_DEFERRED_SEND;

    private static final boolean DEFAULT_MASTER = false;
    private static final boolean DEFAULT_SUB_OPTION = false;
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
    private static final Object LISTENERS_LOCK = new Object();
    private static final List<Runnable> STATE_LISTENERS = new ArrayList<Runnable>();

    private static volatile boolean initialized;
    private static volatile Context appContext;
    private static volatile boolean masterEnabled = DEFAULT_MASTER;
    private static volatile boolean hideRead = DEFAULT_SUB_OPTION;
    private static volatile boolean hideTyping = DEFAULT_SUB_OPTION;
    private static volatile boolean hideStoryViews = DEFAULT_SUB_OPTION;
    private static volatile boolean hideOnline = DEFAULT_SUB_OPTION;
    private static volatile boolean hideLocalOnline = DEFAULT_SUB_OPTION;
    private static volatile boolean deferredSend = DEFAULT_SUB_OPTION;
    private static volatile int deferredDelaySec = DEFAULT_DELAY_SEC;
    private static volatile int lastOfflineSec = 0;
    private static volatile long lastDeferredSendElapsedMs = 0L;
    private static volatile Field mcStatusSettingField;
    private static volatile Field mcStatusSentField;
    private static volatile Field mcLastStatusTimeField;
    private static volatile Field mcStatusRequestField;

    private VibeGramGhostMode() {
    }

    public static boolean isMasterEnabled() {
        return masterEnabled;
    }

    public static void registerStateListener(Runnable listener) {
        if (listener == null) {
            return;
        }
        synchronized (LISTENERS_LOCK) {
            if (!STATE_LISTENERS.contains(listener)) {
                STATE_LISTENERS.add(listener);
            }
        }
    }

    private static void notifyStateListeners() {
        List<Runnable> snapshot;
        synchronized (LISTENERS_LOCK) {
            if (STATE_LISTENERS.isEmpty()) {
                return;
            }
            snapshot = new ArrayList<Runnable>(STATE_LISTENERS);
        }
        for (int i = 0; i < snapshot.size(); i++) {
            try {
                snapshot.get(i).run();
            } catch (Throwable t) {
                VibeGramLog.warn("ghost.stateListener", t);
            }
        }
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
        if (masterEnabled) {
            hideRead = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_READ, true);
            hideTyping = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_TYPING, true);
            hideStoryViews = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_STORY_VIEWS, true);
            hideOnline = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_ONLINE, true);
            hideLocalOnline = VibeGramSettingsStore.getBoolean(context, KEY_HIDE_LOCAL_ONLINE, true);
            deferredSend = VibeGramSettingsStore.getBoolean(context, KEY_DEFERRED_SEND, true);
            if (currentSubMask() == 0) {
                masterEnabled = false;
                VibeGramSettingsStore.setBoolean(context, KEY_MASTER, false);
            }
        } else {
            // Ensure no stale dependent sub-toggles remain enabled while Ghost Mode is off.
            int staleMask = readStoredSubMask(context);
            if (staleMask != 0) {
                int saved = VibeGramSettingsStore.getInt(context, KEY_SAVED_SUB_MASK, 0);
                if (saved == 0) {
                    VibeGramSettingsStore.setInt(context, KEY_SAVED_SUB_MASK, staleMask);
                }
                applySubMask(context, 0);
            } else {
                hideRead = false;
                hideTyping = false;
                hideStoryViews = false;
                hideOnline = false;
                hideLocalOnline = false;
                deferredSend = false;
            }
        }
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
                        "Главный переключатель. При отключении выключает все зависимые параметры ниже и сразу возвращает обычный статус «в сети»; при повторном включении восстанавливает выбранные параметры.",
                        "Master switch. Turning it off disables all dependent options below and immediately restores normal online status; turning it back on restores your selected options."
                ),
                VibeGramSettingItem.toggle(
                        KEY_MASTER,
                        VibeGramStrings.text("Режим призрака", "Ghost Mode"),
                        DEFAULT_MASTER,
                        new VibeGramSettingItem.OnToggleListener() {
                            @Override
                            public void onToggle(Context ctx, boolean newValue) {
                                handleMasterToggle(ctx, newValue);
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
                                syncMasterAfterSubToggle(ctx, newValue, false);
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
                                syncMasterAfterSubToggle(ctx, newValue, false);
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
                                syncMasterAfterSubToggle(ctx, newValue, false);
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
                                syncMasterAfterSubToggle(ctx, newValue, true);
                            }
                        }
                )
        );
        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                "vibegram_privacy_filters",
                VibeGramStrings.text("Что скрывать", "Hide activity"),
                VibeGramStrings.text(
                        "Применяется мгновенно без перезапуска Telegram.",
                        "Applies immediately without restarting Telegram."
                ),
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
                                syncMasterAfterSubToggle(ctx, newValue, false);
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
                                if (!newValue) {
                                    lastDeferredSendElapsedMs = 0L;
                                }
                                syncMasterAfterSubToggle(ctx, newValue, false);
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

    private static void handleMasterToggle(Context ctx, boolean enabled) {
        Context target = ctx != null ? ctx : appContext;
        if (enabled) {
            masterEnabled = true;
            int mask = currentSubMask();
            if (mask == 0) {
                int saved = VibeGramSettingsStore.getInt(target, KEY_SAVED_SUB_MASK, MASK_ALL_SUBS);
                mask = (saved & MASK_ALL_SUBS) != 0 ? (saved & MASK_ALL_SUBS) : MASK_ALL_SUBS;
                applySubMask(target, mask);
            }
            if (hideOnline) {
                recordOfflineNow(target);
                pushOfflineNow();
            }
        } else {
            int activeMask = currentSubMask();
            if (activeMask != 0) {
                VibeGramSettingsStore.setInt(target, KEY_SAVED_SUB_MASK, activeMask);
            }
            masterEnabled = false;
            lastDeferredSendElapsedMs = 0L;
            applySubMask(target, 0);
            clearOfflineTimestamp(target);
            pushOnlineNow();
        }
        notifyStateListeners();
    }

    private static void syncMasterAfterSubToggle(
            Context ctx,
            boolean newValue,
            boolean isOnlineToggle
    ) {
        Context target = ctx != null ? ctx : appContext;
        int mask = currentSubMask();
        if (newValue) {
            VibeGramSettingsStore.setInt(target, KEY_SAVED_SUB_MASK, mask);
            if (!masterEnabled) {
                masterEnabled = true;
                VibeGramSettingsStore.setBoolean(target, KEY_MASTER, true);
                if (hideOnline) {
                    recordOfflineNow(target);
                    pushOfflineNow();
                }
                notifyStateListeners();
            } else if (isOnlineToggle) {
                recordOfflineNow(target);
                pushOfflineNow();
            }
        } else {
            if (isOnlineToggle) {
                clearOfflineTimestamp(target);
                pushOnlineNow();
            }
            if (mask == 0 && masterEnabled) {
                masterEnabled = false;
                lastDeferredSendElapsedMs = 0L;
                VibeGramSettingsStore.setBoolean(target, KEY_MASTER, false);
                clearOfflineTimestamp(target);
                if (!isOnlineToggle) {
                    pushOnlineNow();
                }
                notifyStateListeners();
            } else if (mask != 0) {
                VibeGramSettingsStore.setInt(target, KEY_SAVED_SUB_MASK, mask);
            }
        }
    }

    private static int currentSubMask() {
        int mask = 0;
        if (hideRead) {
            mask |= MASK_HIDE_READ;
        }
        if (hideTyping) {
            mask |= MASK_HIDE_TYPING;
        }
        if (hideStoryViews) {
            mask |= MASK_HIDE_STORY_VIEWS;
        }
        if (hideOnline) {
            mask |= MASK_HIDE_ONLINE;
        }
        if (hideLocalOnline) {
            mask |= MASK_HIDE_LOCAL_ONLINE;
        }
        if (deferredSend) {
            mask |= MASK_DEFERRED_SEND;
        }
        return mask;
    }

    private static int readStoredSubMask(Context ctx) {
        int mask = 0;
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_HIDE_READ, false)) {
            mask |= MASK_HIDE_READ;
        }
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_HIDE_TYPING, false)) {
            mask |= MASK_HIDE_TYPING;
        }
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_HIDE_STORY_VIEWS, false)) {
            mask |= MASK_HIDE_STORY_VIEWS;
        }
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_HIDE_ONLINE, false)) {
            mask |= MASK_HIDE_ONLINE;
        }
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_HIDE_LOCAL_ONLINE, false)) {
            mask |= MASK_HIDE_LOCAL_ONLINE;
        }
        if (VibeGramSettingsStore.getBoolean(ctx, KEY_DEFERRED_SEND, false)) {
            mask |= MASK_DEFERRED_SEND;
        }
        return mask;
    }

    private static void applySubMask(Context ctx, int mask) {
        hideRead = (mask & MASK_HIDE_READ) != 0;
        hideTyping = (mask & MASK_HIDE_TYPING) != 0;
        hideStoryViews = (mask & MASK_HIDE_STORY_VIEWS) != 0;
        hideOnline = (mask & MASK_HIDE_ONLINE) != 0;
        hideLocalOnline = (mask & MASK_HIDE_LOCAL_ONLINE) != 0;
        deferredSend = (mask & MASK_DEFERRED_SEND) != 0;

        VibeGramSettingsStore.setBoolean(ctx, KEY_HIDE_READ, hideRead);
        VibeGramSettingsStore.setBoolean(ctx, KEY_HIDE_TYPING, hideTyping);
        VibeGramSettingsStore.setBoolean(ctx, KEY_HIDE_STORY_VIEWS, hideStoryViews);
        VibeGramSettingsStore.setBoolean(ctx, KEY_HIDE_ONLINE, hideOnline);
        VibeGramSettingsStore.setBoolean(ctx, KEY_HIDE_LOCAL_ONLINE, hideLocalOnline);
        VibeGramSettingsStore.setBoolean(ctx, KEY_DEFERRED_SEND, deferredSend);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.shouldBlockRequest", t);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.applyDeferredSend", t);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.getLocalSelfStatus", t);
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
            } catch (Throwable t) {
                VibeGramLog.warn("ghost.overrideLocalProfileOnline", t);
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
            } catch (Throwable t) {
                VibeGramLog.warn("ghost.resolveSelfUser", t);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.formatDateOnline", t);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.getServerTime", t);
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
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.recordOfflineAccount", t);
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

    private static void pushOfflineNow() {
        for (int account = 0; account < MAX_ACCOUNTS; account++) {
            try {
                if (!isAccountLoggedIn(account)) {
                    continue;
                }
                ConnectionsManager cm = ConnectionsManager.getInstance(account);
                if (cm == null) {
                    continue;
                }
                TL_account.updateStatus req = new TL_account.updateStatus();
                req.offline = true;
                cm.sendRequest(req, null);
            } catch (Throwable t) {
                VibeGramLog.warn("ghost.pushOffline", t);
            }
        }
    }

    /**
     * Restores normal Telegram online presence immediately when Ghost Mode (or Hide Online)
     * is disabled: resets MessagesController's cached status state (G2/H2/E2/F2) so periodic
     * heartbeats resume cleanly, and pushes an immediate TL_account.updateStatus(offline=false).
     */
    private static void pushOnlineNow() {
        for (int account = 0; account < MAX_ACCOUNTS; account++) {
            try {
                if (!isAccountLoggedIn(account)) {
                    continue;
                }
                resetMessagesControllerStatusState(account);
                ConnectionsManager cm = ConnectionsManager.getInstance(account);
                if (cm == null) {
                    continue;
                }
                TL_account.updateStatus req = new TL_account.updateStatus();
                req.offline = false;
                cm.sendRequest(req, null);
            } catch (Throwable t) {
                VibeGramLog.warn("ghost.pushOnline", t);
            }
        }
    }

    private static boolean isAccountLoggedIn(int account) {
        try {
            a6c userConfig = a6c.h(account);
            return userConfig != null && userConfig.e() > 0L;
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.isAccountLoggedIn", t);
            return account == 0;
        }
    }

    private static void resetMessagesControllerStatusState(int account) {
        try {
            x87 controller = x87.s1(account);
            if (controller == null) {
                return;
            }
            Field fSetting = mcStatusSettingField;
            if (fSetting == null) {
                fSetting = x87.class.getDeclaredField("G2");
                fSetting.setAccessible(true);
                mcStatusSettingField = fSetting;
            }
            Field fSent = mcStatusSentField;
            if (fSent == null) {
                fSent = x87.class.getDeclaredField("H2");
                fSent.setAccessible(true);
                mcStatusSentField = fSent;
            }
            Field fTime = mcLastStatusTimeField;
            if (fTime == null) {
                fTime = x87.class.getDeclaredField("E2");
                fTime.setAccessible(true);
                mcLastStatusTimeField = fTime;
            }
            Field fReq = mcStatusRequestField;
            if (fReq == null) {
                fReq = x87.class.getDeclaredField("F2");
                fReq.setAccessible(true);
                mcStatusRequestField = fReq;
            }
            fSetting.setByte(controller, (byte) 0);
            fSent.setBoolean(controller, false);
            fTime.setLong(controller, 0L);
            fReq.setInt(controller, 0);
        } catch (Throwable t) {
            VibeGramLog.warn("ghost.resetStatusState", t);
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
        boolean wasActive = masterEnabled && hideOnline;
        masterEnabled = DEFAULT_MASTER;
        hideRead = DEFAULT_SUB_OPTION;
        hideTyping = DEFAULT_SUB_OPTION;
        hideStoryViews = DEFAULT_SUB_OPTION;
        hideOnline = DEFAULT_SUB_OPTION;
        hideLocalOnline = DEFAULT_SUB_OPTION;
        deferredSend = DEFAULT_SUB_OPTION;
        deferredDelaySec = DEFAULT_DELAY_SEC;
        lastOfflineSec = 0;
        lastDeferredSendElapsedMs = 0L;
        if (wasActive) {
            pushOnlineNow();
        }
        notifyStateListeners();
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
