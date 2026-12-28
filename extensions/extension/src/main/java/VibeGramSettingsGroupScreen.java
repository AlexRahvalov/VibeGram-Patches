import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.SparseArray;
import android.view.View;
import android.widget.Toast;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsBackup;
import app.vibegram.extension.settings.VibeGramSettingsCategory;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsSection;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.util.ArrayList;
import java.util.List;

/**
 * Base Level-2 group screen extending Telegram's UniversalFragment (Ls4c -> org.telegram.ui.ActionBar.e).
 * Renders the sections and settings items of a single VibeGram category with Telegram's native
 * SimpleActionBar, Back navigation, swipe-back gesture, rounded cards, and active theme.
 */
public class VibeGramSettingsGroupScreen extends s4c
        implements Runnable, VibeGramSettingsRegistry.BackupActionHandler {
    private static final int ITEM_ID_BASE = 2000;
    private static final int REQ_EXPORT_JSON = 916001;
    private static final int REQ_IMPORT_JSON = 916002;

    private final String categoryId;
    private final String fallbackTitle;
    private final SparseArray<VibeGramSettingItem> renderedItems =
            new SparseArray<VibeGramSettingItem>();
    private Context screenContext;

    public VibeGramSettingsGroupScreen(String categoryId, String fallbackTitle) {
        super();
        this.categoryId = categoryId;
        this.fallbackTitle = fallbackTitle;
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
        VibeGramSettingsCategory category = VibeGramSettingsRegistry.getCategory(categoryId);
        if (category != null && category.getTitle() != null) {
            return category.getTitle();
        }
        return fallbackTitle != null
                ? fallbackTitle
                : VibeGramStrings.pick("Настройки VibeGram", "VibeGram Settings");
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
        if (VibeGramSettingsRegistry.CATEGORY_ABOUT.equals(categoryId)) {
            VibeGramSettingsRegistry.setBackupActionHandler(this);
        }
        refreshList(false);
    }

    @Override
    public void onExportRequested(final Context context, final Runnable refreshList) {
        Activity activity = getParentActivity();
        if (activity == null) {
            performSaveToFolder(context);
            return;
        }
        CharSequence[] options = new CharSequence[] {
                VibeGramStrings.pick(
                        "Сохранить в Download/Telegram/VibeGram/config",
                        "Save to Download/Telegram/VibeGram/config"
                ),
                VibeGramStrings.pick(
                        "Поделиться файлом",
                        "Share file"
                )
        };
        VibeGramDialogs.showChoiceList(
                activity,
                VibeGramStrings.pick("Экспорт настроек (JSON)", "Export settings (JSON)"),
                options,
                new VibeGramDialogs.ChoiceCallback() {
                    @Override
                    public void onSelected(int index) {
                        if (index == 0) {
                            performSaveToFolder(context);
                        } else if (index == 1) {
                            onShareRequested(context, refreshList);
                        }
                    }
                }
        );
    }

    private void performSaveToFolder(Context context) {
        Context target = context != null ? context : resolveContext();
        String fileName = VibeGramSettingsBackup.buildSuggestedFileName();
        Uri saved = VibeGramSettingsBackup.saveToPublicConfigFolder(target, fileName);
        if (saved != null) {
            showToast(VibeGramStrings.pick(
                    "Сохранено в " + VibeGramSettingsBackup.CONFIG_RELATIVE_DIR + "/" + fileName,
                    "Saved to " + VibeGramSettingsBackup.CONFIG_RELATIVE_DIR + "/" + fileName
            ));
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, fileName);
            startActivityForResult(intent, REQ_EXPORT_JSON);
        } catch (Throwable t) {
            VibeGramLog.warn("backup.launchExport", t);
            showToast(VibeGramStrings.pick(
                    "Не удалось открыть выбор файла",
                    "Failed to open file picker"
            ));
        }
    }

    @Override
    public void onShareRequested(Context context, Runnable refreshList) {
        Context target = context != null ? context : resolveContext();
        String fileName = VibeGramSettingsBackup.buildSuggestedFileName();
        Uri saved = VibeGramSettingsBackup.saveToPublicConfigFolder(target, fileName);
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            if (saved != null) {
                send.setType("application/json");
                send.putExtra(Intent.EXTRA_STREAM, saved);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                String json = VibeGramSettingsBackup.exportToJson(target);
                if (json == null) {
                    showToast(VibeGramStrings.pick(
                            "Ошибка экспорта настроек",
                            "Failed to export settings"
                    ));
                    return;
                }
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, json);
            }
            send.putExtra(Intent.EXTRA_SUBJECT, fileName);
            Intent chooser = Intent.createChooser(
                    send,
                    VibeGramStrings.pick("Поделиться настройками", "Share settings")
            );
            Activity activity = getParentActivity();
            if (activity != null) {
                activity.startActivity(chooser);
            } else if (target != null) {
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                target.startActivity(chooser);
            }
        } catch (Throwable t) {
            VibeGramLog.warn("backup.share", t);
            showToast(VibeGramStrings.pick(
                    "Не удалось поделиться файлом",
                    "Failed to share settings"
            ));
        }
    }

    @Override
    public void onImportRequested(Context context, Runnable refreshList) {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "application/json", "text/plain" });
            startActivityForResult(intent, REQ_IMPORT_JSON);
        } catch (Throwable t) {
            VibeGramLog.warn("backup.launchImport", t);
            showToast(VibeGramStrings.pick(
                    "Не удалось открыть выбор файла",
                    "Failed to open file picker"
            ));
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        final Context context = resolveContext();
        Uri uri = data.getData();
        if (context == null || uri == null) {
            return;
        }
        if (requestCode == REQ_EXPORT_JSON) {
            boolean ok = VibeGramSettingsBackup.writeToUri(context, uri);
            showToast(ok
                    ? VibeGramStrings.pick("Настройки экспортированы", "Settings exported")
                    : VibeGramStrings.pick("Ошибка экспорта настроек", "Failed to export settings"));
        } else if (requestCode == REQ_IMPORT_JSON) {
            final VibeGramSettingsBackup.ParsedBackup parsed =
                    VibeGramSettingsBackup.readFromUri(context, uri);
            if (parsed == null || parsed.settings.isEmpty()) {
                showToast(VibeGramStrings.pick(
                        "Неверный файл настроек JSON",
                        "Invalid JSON settings file"
                ));
                return;
            }
            final Runnable applyAction = new Runnable() {
                @Override
                public void run() {
                    VibeGramSettingsBackup.applyBackup(context, parsed);
                    refreshList(true);
                    showToast(VibeGramStrings.pick(
                            "Настройки импортированы",
                            "Settings imported"
                    ));
                }
            };
            Activity activity = getParentActivity();
            if (activity != null) {
                int count = parsed.settings.size();
                VibeGramDialogs.showConfirm(
                        activity,
                        VibeGramStrings.pick("Импорт настроек", "Import settings"),
                        VibeGramStrings.pick(
                                "Импортировать параметров: " + count
                                        + "? Текущие настройки VibeGram будут перезаписаны.",
                                "Import " + count
                                        + " settings? Current VibeGram settings will be overwritten."
                        ),
                        VibeGramStrings.pick("Импортировать", "Import"),
                        VibeGramStrings.pick("Отмена", "Cancel"),
                        applyAction
                );
            } else {
                applyAction.run();
            }
        }
    }

    private void showToast(String message) {
        Context ctx = resolveContext();
        if (ctx != null && message != null) {
            try {
                Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                VibeGramLog.warn("backup.toast", t);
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
        renderedItems.clear();
        VibeGramSettingsCategory category = VibeGramSettingsRegistry.getCategory(categoryId);
        if (category == null) {
            return;
        }

        Context context = resolveContext();
        int nextId = ITEM_ID_BASE;
        List<VibeGramSettingsSection> sections = category.getSections();
        for (int s = 0; s < sections.size(); s++) {
            VibeGramSettingsSection section = sections.get(s);
            String title = section.getTitle();
            if (title != null && title.length() > 0) {
                items.add(h3c.v(title));
            }

            List<VibeGramSettingItem> sectionItems = section.getItems();
            int visibleCount = 0;
            for (int i = 0; i < sectionItems.size(); i++) {
                VibeGramSettingItem item = sectionItems.get(i);
                if (!item.isVisible(context)) {
                    continue;
                }
                int rowId = nextId++;
                renderedItems.put(rowId, item);

                h3c row = buildRow(context, rowId, item);
                if (row != null) {
                    items.add(row);
                    visibleCount++;
                }
            }

            if (visibleCount > 0) {
                String footer = section.getFooter();
                items.add(h3c.D(footer != null && footer.length() > 0 ? footer : null));
            }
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
        VibeGramSettingsRegistry.setHostActivity(getParentActivity());
        Context context = resolveContext();
        VibeGramSettingItem.Type type = setting.getType();
        if (type == VibeGramSettingItem.Type.TOGGLE) {
            VibeGramSettingsRegistry.clearResetFeedback();
            boolean newValue = VibeGramSettingsStore.toggleBoolean(
                    context,
                    setting.getKey(),
                    setting.getDefaultBoolean()
            );
            VibeGramSettingItem.OnToggleListener listener = setting.getToggleListener();
            if (listener != null) {
                listener.onToggle(context, newValue);
            }
            refreshList(true);
        } else if (type == VibeGramSettingItem.Type.ACTION) {
            VibeGramSettingItem.OnActionClickListener listener = setting.getActionClickListener();
            if (listener != null) {
                listener.onClick(context, this);
            }
        }
    }

    @Override
    public boolean c0(h3c item, View view) {
        return false;
    }

    @Override
    public void run() {
        refreshList(true);
    }

    private Context resolveContext() {
        Context ctx = getContext();
        return ctx != null ? ctx : this.screenContext;
    }

    private void refreshList(boolean animated) {
        if (this.a != null) {
            q4c adapter = ((v4c) this.a).h3;
            if (adapter != null) {
                adapter.O(animated);
            }
        }
    }
}
