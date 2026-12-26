import android.app.Activity;
import android.content.Context;
import android.text.TextPaint;
import android.text.TextUtils;
import app.vibegram.extension.settings.VibeGramDiagnostics;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Runtime controller for Edit History (records text snapshots on new/edited updates
 * and chat rendering, marks edited messages with a native-themed ✎ indicator,
 * and lets users browse or clear saved versions from VibeGram Settings -> Content)
 * on Telegram Android 13.4.6 (build 74211).
 *
 * Default state is OFF (false). Secret Chats (negative message IDs) remain unaffected.
 */
public final class VibeGramEditHistory implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener,
        VibeGramSettingsRegistry.DiagnosticProvider {
    public static final String PREF_KEY = "edit_history_enabled";
    private static final String ACTION_VIEW_KEY = "edit_history_view";
    private static final String ACTION_CLEAR_KEY = "edit_history_clear";
    private static final boolean DEFAULT_ENABLED = false;
    private static final String EDITED_PREFIX = "\u270E ";
    private static final int MAX_PREVIEW_LEN = 48;
    private static final int MAX_RECENT_LIST = 25;

    private static final VibeGramEditHistory INSTANCE = new VibeGramEditHistory();

    private static final String CLS_UPDATE_NEW =
            "org.telegram.tgnet.tl.TL_update$TL_updateNewMessage";
    private static final String CLS_UPDATE_NEW_CH =
            "org.telegram.tgnet.tl.TL_update$TL_updateNewChannelMessage";
    private static final String CLS_UPDATE_EDIT =
            "org.telegram.tgnet.tl.TL_update$TL_updateEditMessage";
    private static final String CLS_UPDATE_EDIT_CH =
            "org.telegram.tgnet.tl.TL_update$TL_updateEditChannelMessage";

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;

    private static volatile Field newMsgField;
    private static volatile Field newChMsgField;
    private static volatile Field editMsgField;
    private static volatile Field editChMsgField;
    private static volatile boolean updateFieldsReady;

    private static volatile boolean tlFieldsReady;
    private static volatile Field tlMsgIdField;
    private static volatile Field tlMsgTextField;
    private static volatile Field tlMsgDateField;
    private static volatile Field tlMsgEditDateField;
    private static volatile Field tlMsgPeerField;
    private static volatile Field peerChannelIdField;

    private static volatile boolean uiFieldsReady;
    private static volatile Field msgObjOwnerField;
    private static volatile Field cellTimeStringField;
    private static volatile Field cellTimeWidthField;
    private static volatile Field cellTimeTextWidthField;
    private static volatile Field themeTimePaintField;

    private VibeGramEditHistory() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        VibeGramEditHistoryStore.init(context);

        VibeGramSettingsRegistry.registerPatchModule("edit_history");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.registerDiagnosticProvider(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_edits",
                40,
                VibeGramStrings.text("История правок", "Edit history"),
                VibeGramStrings.text(
                        "Локально сохраняет предыдущие версии изменённых сообщений в обычных чатах и каналах и помечает их значком ✎. Секретные чаты не затрагиваются.",
                        "Locally saves previous versions of edited messages in regular chats and channels and marks them with a ✎ icon. Secret Chats are unaffected."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text(
                                "Сохранять историю правок",
                                "Save edit history"
                        ),
                        DEFAULT_ENABLED,
                        INSTANCE
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_edits",
                40,
                VibeGramStrings.text("История правок", "Edit history"),
                null,
                VibeGramSettingItem.action(
                        ACTION_VIEW_KEY,
                        VibeGramStrings.text(
                                "Просмотреть правки",
                                "View recent edits"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                int count = VibeGramEditHistoryStore.getEditedMessageCount();
                                return count > 0
                                        ? String.valueOf(count)
                                        : VibeGramStrings.pick("Пусто", "Empty");
                            }
                        },
                        new VibeGramSettingItem.VisibilityProvider() {
                            @Override
                            public boolean isVisible(Context ctx) {
                                return enabled || VibeGramEditHistoryStore.getEditedMessageCount() > 0;
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(Context ctx, Runnable refreshList) {
                                showRecentEditsDialog();
                            }
                        }
                )
        );

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_content_edits",
                40,
                VibeGramStrings.text("История правок", "Edit history"),
                null,
                VibeGramSettingItem.action(
                        ACTION_CLEAR_KEY,
                        VibeGramStrings.text(
                                "Очистить историю правок",
                                "Clear edit history"
                        ),
                        new VibeGramSettingItem.ValueProvider() {
                            @Override
                            public CharSequence getValue(Context ctx) {
                                return "";
                            }
                        },
                        new VibeGramSettingItem.VisibilityProvider() {
                            @Override
                            public boolean isVisible(Context ctx) {
                                return VibeGramEditHistoryStore.getEditedMessageCount() > 0;
                            }
                        },
                        new VibeGramSettingItem.OnActionClickListener() {
                            @Override
                            public void onClick(final Context ctx, final Runnable refreshList) {
                                final Runnable performClear = new Runnable() {
                                    @Override
                                    public void run() {
                                        VibeGramEditHistoryStore.clearAll(ctx);
                                        if (refreshList != null) {
                                            refreshList.run();
                                        }
                                    }
                                };
                                Activity activity = VibeGramSettingsRegistry.getHostActivity();
                                if (activity != null) {
                                    VibeGramDialogs.showConfirm(
                                            activity,
                                            VibeGramStrings.pick(
                                                    "Очистить историю правок?",
                                                    "Clear edit history?"
                                            ),
                                            VibeGramStrings.pick(
                                                    "Все сохранённые версии изменённых сообщений будут удалены.",
                                                    "All saved message edit versions will be removed."
                                            ),
                                            VibeGramStrings.pick("Очистить", "Clear"),
                                            VibeGramStrings.pick("Отмена", "Cancel"),
                                            performClear
                                    );
                                } else {
                                    performClear.run();
                                }
                            }
                        }
                )
        );
    }

    public static boolean isEnabled() {
        return enabled;
    }

    /**
     * Called at the top of Lx87.Y3 (MessagesController.processUpdateArray).
     * Captures text snapshots from new and edited message updates.
     */
    public static void observeUpdates(ArrayList<?> updates) {
        if (!enabled || updates == null || updates.isEmpty()) {
            return;
        }
        try {
            ensureUpdateFields();
            for (int i = 0; i < updates.size(); i++) {
                Object upd = updates.get(i);
                if (upd == null) {
                    continue;
                }
                String clsName = upd.getClass().getName();
                Object tlMsg = null;
                if (CLS_UPDATE_NEW.equals(clsName) && newMsgField != null) {
                    tlMsg = newMsgField.get(upd);
                } else if (CLS_UPDATE_NEW_CH.equals(clsName) && newChMsgField != null) {
                    tlMsg = newChMsgField.get(upd);
                } else if (CLS_UPDATE_EDIT.equals(clsName) && editMsgField != null) {
                    tlMsg = editMsgField.get(upd);
                } else if (CLS_UPDATE_EDIT_CH.equals(clsName) && editChMsgField != null) {
                    tlMsg = editChMsgField.get(upd);
                }
                if (tlMsg != null) {
                    captureMessage(tlMsg);
                }
            }
        } catch (Throwable t) {
            VibeGramLog.warn("edithistory.observeUpdates", t);
        }
    }

    /**
     * Called before return-void in Lf92.X2 (ChatMessageCell.measureTime).
     * Captures the currently displayed text snapshot and prepends a ✎ indicator
     * when at least two versions exist for the message.
     */
    public static void onMeasureTime(Object cell, Object messageObject) {
        if (!enabled || cell == null || messageObject == null) {
            return;
        }
        try {
            if (!ensureUiFields(cell, messageObject)) {
                return;
            }
            Object tlMsg = msgObjOwnerField.get(messageObject);
            if (tlMsg == null) {
                return;
            }
            long[] meta = captureMessage(tlMsg);
            if (meta == null) {
                return;
            }
            long channelId = meta[0];
            int msgId = (int) meta[1];
            if (!VibeGramEditHistoryStore.hasHistory(channelId, msgId)) {
                return;
            }
            CharSequence current = (CharSequence) cellTimeStringField.get(cell);
            if (current == null || current.length() == 0) {
                return;
            }
            if (current.toString().contains(EDITED_PREFIX)) {
                return;
            }
            CharSequence updated = TextUtils.concat(EDITED_PREFIX, current);
            cellTimeStringField.set(cell, updated);

            int extraWidth = 0;
            if (themeTimePaintField != null) {
                TextPaint paint = (TextPaint) themeTimePaintField.get(null);
                if (paint != null) {
                    extraWidth = (int) Math.ceil(paint.measureText(EDITED_PREFIX));
                }
            }
            if (extraWidth > 0) {
                cellTimeWidthField.setInt(cell, cellTimeWidthField.getInt(cell) + extraWidth);
                cellTimeTextWidthField.setInt(
                        cell,
                        cellTimeTextWidthField.getInt(cell) + extraWidth
                );
            }
        } catch (Throwable t) {
            VibeGramLog.warn("edithistory.onMeasureTime", t);
        }
    }

    private static long[] captureMessage(Object tlMsg) {
        if (!ensureTlFields()) {
            return null;
        }
        try {
            int msgId = tlMsgIdField.getInt(tlMsg);
            if (msgId <= 0) {
                return null;
            }
            long channelId = 0L;
            if (tlMsgPeerField != null) {
                Object peer = tlMsgPeerField.get(tlMsg);
                if (peer != null) {
                    ensurePeerChannelField(peer);
                    if (peerChannelIdField != null) {
                        channelId = peerChannelIdField.getLong(peer);
                    }
                }
            }
            String text = (String) tlMsgTextField.get(tlMsg);
            if (text != null && text.length() > 0) {
                int editDate = tlMsgEditDateField != null ? tlMsgEditDateField.getInt(tlMsg) : 0;
                int msgDate = tlMsgDateField != null ? tlMsgDateField.getInt(tlMsg) : 0;
                long tsMs = (editDate > 0 ? editDate : msgDate) * 1000L;
                if (tsMs <= 0L) {
                    tsMs = System.currentTimeMillis();
                }
                VibeGramEditHistoryStore.recordSnapshot(channelId, msgId, text, tsMs);
            }
            return new long[] { channelId, msgId };
        } catch (Throwable t) {
            VibeGramLog.warn("edithistory.captureMessage", t);
            return null;
        }
    }

    private static void showRecentEditsDialog() {
        final Activity activity = VibeGramSettingsRegistry.getHostActivity();
        if (activity == null) {
            return;
        }
        final List<VibeGramEditHistoryStore.EditedMessageSummary> items =
                VibeGramEditHistoryStore.getRecentEditedMessages(MAX_RECENT_LIST);
        if (items.isEmpty()) {
            return;
        }
        CharSequence[] labels = new CharSequence[items.size()];
        for (int i = 0; i < items.size(); i++) {
            VibeGramEditHistoryStore.EditedMessageSummary s = items.get(i);
            String preview = s.latestText != null ? s.latestText.replace('\n', ' ') : "";
            if (preview.length() > MAX_PREVIEW_LEN) {
                preview = preview.substring(0, MAX_PREVIEW_LEN) + "…";
            }
            labels[i] = "[" + s.versionCount + "] " + preview;
        }
        VibeGramDialogs.showChoiceList(
                activity,
                VibeGramStrings.pick("Последние правки", "Recent edits"),
                labels,
                new VibeGramDialogs.ChoiceCallback() {
                    @Override
                    public void onSelected(int index) {
                        if (index < 0 || index >= items.size()) {
                            return;
                        }
                        VibeGramEditHistoryStore.EditedMessageSummary s = items.get(index);
                        showVersionsDialog(activity, s.channelId, s.msgId);
                    }
                }
        );
    }

    private static void showVersionsDialog(Activity activity, long channelId, int msgId) {
        List<VibeGramEditHistoryStore.EditEntry> versions =
                VibeGramEditHistoryStore.getVersions(channelId, msgId);
        if (versions.isEmpty()) {
            return;
        }
        SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < versions.size(); i++) {
            VibeGramEditHistoryStore.EditEntry e = versions.get(i);
            if (i > 0) {
                sb.append("\n\n");
            }
            sb.append("#").append(i + 1)
                    .append(" · ")
                    .append(fmt.format(new Date(e.editedAt)))
                    .append('\n')
                    .append(e.text);
        }
        VibeGramDialogs.showConfirm(
                activity,
                VibeGramStrings.pick("Версии сообщения", "Message versions"),
                sb.toString(),
                VibeGramStrings.pick("OK", "OK"),
                VibeGramStrings.pick("Закрыть", "Close"),
                null
        );
    }

    private static void ensureUpdateFields() {
        if (updateFieldsReady) {
            return;
        }
        updateFieldsReady = true;
        newMsgField = findMessageField(CLS_UPDATE_NEW, "edithistory.newMsg");
        newChMsgField = findMessageField(CLS_UPDATE_NEW_CH, "edithistory.newChMsg");
        editMsgField = findMessageField(CLS_UPDATE_EDIT, "edithistory.editMsg");
        editChMsgField = findMessageField(CLS_UPDATE_EDIT_CH, "edithistory.editChMsg");
    }

    private static Field findMessageField(String className, String tag) {
        try {
            Class<?> cls = Class.forName(className);
            Field f = cls.getField("message");
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            VibeGramLog.warn(tag, t);
            return null;
        }
    }

    private static boolean ensureTlFields() {
        if (tlFieldsReady) {
            return tlMsgIdField != null && tlMsgTextField != null;
        }
        synchronized (VibeGramEditHistory.class) {
            if (tlFieldsReady) {
                return tlMsgIdField != null && tlMsgTextField != null;
            }
            try {
                Class<?> tlMsgCls = Class.forName("org.telegram.tgnet.TLRPC$Message");
                tlMsgIdField = getAccessibleField(tlMsgCls, "id");
                tlMsgTextField = getAccessibleField(tlMsgCls, "message");
                tlMsgDateField = getAccessibleField(tlMsgCls, "date");
                tlMsgEditDateField = getAccessibleField(tlMsgCls, "edit_date");
                tlMsgPeerField = getAccessibleField(tlMsgCls, "peer_id");
            } catch (Throwable t) {
                VibeGramLog.warn("edithistory.reflectTl", t);
            } finally {
                tlFieldsReady = true;
            }
        }
        return tlMsgIdField != null && tlMsgTextField != null;
    }

    private static boolean ensureUiFields(Object cell, Object messageObject) {
        if (uiFieldsReady) {
            return msgObjOwnerField != null
                    && cellTimeStringField != null
                    && cellTimeWidthField != null
                    && cellTimeTextWidthField != null;
        }
        synchronized (VibeGramEditHistory.class) {
            if (uiFieldsReady) {
                return msgObjOwnerField != null
                        && cellTimeStringField != null
                        && cellTimeWidthField != null
                        && cellTimeTextWidthField != null;
            }
            try {
                Field owner = messageObject.getClass().getDeclaredField("k");
                owner.setAccessible(true);
                msgObjOwnerField = owner;

                Class<?> cellCls = cell.getClass();
                cellTimeStringField = getDeclaredAccessibleField(cellCls, "T9");
                cellTimeWidthField = getDeclaredAccessibleField(cellCls, "P9");
                cellTimeTextWidthField = getDeclaredAccessibleField(cellCls, "Q9");

                try {
                    Class<?> themeCls = Class.forName("hjb");
                    themeTimePaintField = getDeclaredAccessibleField(themeCls, "T2");
                } catch (Throwable t) {
                    VibeGramLog.warn("edithistory.reflectThemePaint", t);
                }
            } catch (Throwable t) {
                VibeGramLog.warn("edithistory.reflectUi", t);
            } finally {
                uiFieldsReady = true;
            }
        }
        return msgObjOwnerField != null
                && cellTimeStringField != null
                && cellTimeWidthField != null
                && cellTimeTextWidthField != null;
    }

    private static void ensurePeerChannelField(Object peer) {
        if (peerChannelIdField != null) {
            return;
        }
        try {
            peerChannelIdField = getAccessibleField(peer.getClass(), "channel_id");
        } catch (Throwable t) {
            VibeGramLog.warn("edithistory.reflectPeerChannel", t);
        }
    }

    private static Field getAccessibleField(Class<?> cls, String name) throws NoSuchFieldException {
        Field f = cls.getField(name);
        f.setAccessible(true);
        return f;
    }

    private static Field getDeclaredAccessibleField(Class<?> cls, String name)
            throws NoSuchFieldException {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
        VibeGramEditHistoryStore.clearAll(context);
    }

    @Override
    public void appendDiagnostics(Context context, StringBuilder sb) {
        boolean val = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);
        sb.append('\n')
                .append("edit_history: ")
                .append(VibeGramDiagnostics.onOff(val))
                .append(" (edited=")
                .append(VibeGramEditHistoryStore.getEditedMessageCount())
                .append(')');
    }
}
