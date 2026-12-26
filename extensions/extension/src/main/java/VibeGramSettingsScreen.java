import android.content.Context;
import android.util.SparseArray;
import android.view.View;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsSection;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import java.util.ArrayList;
import java.util.List;

/**
 * Native Telegram UniversalFragment (Ls4c) hosting the VibeGram Settings section.
 *
 * Kept in the unnamed package solely because Telegram's obfuscated UniversalFragment (s4c),
 * UniversalRecyclerView (ta/v4c/z39), UniversalAdapter (q4c), and UItem (h3c) reside in
 * the unnamed package in DEX. All UI components and colors come directly from Telegram's
 * native Settings renderer and active Theme/ResourcesProvider.
 */
public final class VibeGramSettingsScreen extends s4c {
    private static final int ITEM_ID_BASE = 1000;

    private final SparseArray<VibeGramSettingItem> renderedItems =
            new SparseArray<VibeGramSettingItem>();
    private Context screenContext;

    public VibeGramSettingsScreen() {
        super();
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
        return "Настройки VibeGram";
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
    @SuppressWarnings("unchecked")
    public void Z(ArrayList items, q4c adapter) {
        if (items == null) {
            return;
        }
        renderedItems.clear();
        Context context = resolveContext();
        int nextId = ITEM_ID_BASE;

        List<VibeGramSettingsSection> sections = VibeGramSettingsRegistry.getDisplaySections();
        for (int s = 0; s < sections.size(); s++) {
            VibeGramSettingsSection section = sections.get(s);
            String title = section.getTitle();
            if (title != null && title.length() > 0) {
                items.add(h3c.v(title));
            }

            List<VibeGramSettingItem> sectionItems = section.getItems();
            for (int i = 0; i < sectionItems.size(); i++) {
                VibeGramSettingItem item = sectionItems.get(i);
                int rowId = nextId++;
                renderedItems.put(rowId, item);

                h3c row = buildRow(context, rowId, item);
                if (row != null) {
                    items.add(row);
                }
            }

            String footer = section.getFooter();
            items.add(h3c.D(footer != null && footer.length() > 0 ? footer : null));
        }
    }

    private static h3c buildRow(Context context, int rowId, VibeGramSettingItem item) {
        VibeGramSettingItem.Type type = item.getType();
        if (type == VibeGramSettingItem.Type.TOGGLE) {
            h3c checkRow = h3c.i(rowId, item.getTitle());
            checkRow.e = VibeGramSettingsStore.getBoolean(
                    context,
                    item.getKey(),
                    item.getDefaultBoolean()
            );
            return checkRow;
        }
        if (type == VibeGramSettingItem.Type.ACTION) {
            CharSequence value = item.getValue(context);
            if (value != null && value.length() > 0) {
                return h3c.f(item.getTitle(), value, rowId);
            }
            return h3c.e(rowId, item.getTitle());
        }
        CharSequence infoValue = item.getValue(context);
        return h3c.f(item.getTitle(), infoValue != null ? infoValue : "", rowId);
    }

    @Override
    public void b0(h3c item, View view) {
        if (item == null) {
            return;
        }
        VibeGramSettingItem setting = renderedItems.get(item.d);
        if (setting == null) {
            return;
        }
        Context context = resolveContext();
        VibeGramSettingItem.Type type = setting.getType();
        if (type == VibeGramSettingItem.Type.TOGGLE) {
            boolean newValue = VibeGramSettingsStore.toggleBoolean(
                    context,
                    setting.getKey(),
                    setting.getDefaultBoolean()
            );
            VibeGramSettingItem.OnToggleListener listener = setting.getToggleListener();
            if (listener != null) {
                listener.onToggle(context, newValue);
            }
            refreshList();
        } else if (type == VibeGramSettingItem.Type.ACTION) {
            VibeGramSettingItem.OnActionClickListener listener = setting.getActionClickListener();
            if (listener != null) {
                listener.onClick(context, new Runnable() {
                    @Override
                    public void run() {
                        refreshList();
                    }
                });
            }
        }
    }

    @Override
    public boolean c0(h3c item, View view) {
        return false;
    }

    private Context resolveContext() {
        Context ctx = getContext();
        return ctx != null ? ctx : this.screenContext;
    }

    private void refreshList() {
        if (this.a != null) {
            q4c adapter = ((v4c) this.a).h3;
            if (adapter != null) {
                adapter.O(true);
            }
        }
    }
}
