import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.SparseArray;
import android.view.View;
import android.widget.Toast;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramStrings;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Native Telegram-styled screen (UniversalFragment Ls4c -> org.telegram.ui.ActionBar.e)
 * displaying previous versions of a single edited message, matching AyuGram's UX:
 * - Standard Telegram ActionBar, Back button, swipe-back gesture, and active Light/Dark/AMOLED theme.
 * - Shows only previous versions (the current version remains visible in the chat).
 * - Tapping any version copies its text to the clipboard.
 */
public final class VibeGramEditHistoryScreen extends s4c {
    private static final int ROW_ID_BASE = 4000;

    private final long channelId;
    private final int msgId;
    private final SparseArray<String> rowTexts = new SparseArray<String>();
    private Context screenContext;

    public VibeGramEditHistoryScreen(long channelId, int msgId) {
        super();
        this.channelId = channelId;
        this.msgId = msgId;
    }

    @Override
    public boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public z39 getListViewForSimpleGlass() {
        return this.a;
    }

    @Override
    public CharSequence a0() {
        VibeGramLocale.install();
        return VibeGramStrings.pick("История правок", "Edit history");
    }

    @Override
    public View createView(Context context) {
        this.screenContext = context != null ? context.getApplicationContext() : null;
        if (this.screenContext == null) {
            this.screenContext = context;
        }
        setHasOwnBackground(true);
        this.fragmentView = super.createView(context);
        if (this.a != null) {
            z39 listView = this.a;
            listView.y1();
            listView.setSectionsDrawBackground(true);
        }
        return this.fragmentView;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (this.a != null) {
            q4c adapter = ((v4c) this.a).h3;
            if (adapter != null) {
                adapter.O(false);
            }
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public void Z(ArrayList items, q4c adapter) {
        if (items == null) {
            return;
        }
        VibeGramLocale.install();
        rowTexts.clear();

        List<VibeGramEditHistoryStore.EditEntry> versions =
                VibeGramEditHistoryStore.getVersions(channelId, msgId);
        int previousCount = versions.size() > 1 ? versions.size() - 1 : 0;

        if (previousCount == 0) {
            items.add(h3c.D(VibeGramStrings.pick(
                    "Предыдущие версии этого сообщения не найдены.",
                    "No previous versions saved for this message."
            )));
            return;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm:ss", Locale.getDefault());
        int nextId = ROW_ID_BASE;
        for (int i = 0; i < previousCount; i++) {
            VibeGramEditHistoryStore.EditEntry entry = versions.get(i);
            String label = i == 0
                    ? VibeGramStrings.pick("Исходное", "Original")
                    : VibeGramStrings.pick("Правка #" + i, "Edit #" + i);
            String header = label + " · " + fmt.format(new Date(entry.editedAt));
            items.add(h3c.v(header));

            int rowId = nextId++;
            String text = entry.text != null ? entry.text : "";
            rowTexts.put(rowId, text);
            items.add(h3c.e(rowId, text));
            items.add(h3c.D(null));
        }

        items.add(h3c.D(VibeGramStrings.pick(
                "Текущая версия отображается в чате. Нажмите на любую версию, чтобы скопировать её.",
                "The current version is shown in the chat. Tap any version to copy it."
        )));
    }

    @Override
    public void b0(h3c item, View view) {
        if (item == null) {
            return;
        }
        String text = rowTexts.get(item.d);
        if (text == null) {
            return;
        }
        Context ctx = getContext() != null ? getContext() : this.screenContext;
        if (ctx == null) {
            return;
        }
        try {
            ClipboardManager cm =
                    (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("VibeGram Edit History", text));
                Toast.makeText(
                        ctx,
                        VibeGramStrings.pick("Скопировано", "Copied"),
                        Toast.LENGTH_SHORT
                ).show();
            }
        } catch (Throwable t) {
            VibeGramLog.warn("edithistory.copyVersion", t);
        }
    }

    @Override
    public boolean c0(h3c item, View view) {
        return false;
    }
}
