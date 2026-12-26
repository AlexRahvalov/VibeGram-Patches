package app.vibegram.extension.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Logical card section in the VibeGram Settings screen (header + items + optional footer).
 */
public final class VibeGramSettingsSection {
    private final String id;
    private final String title;
    private final String footer;
    private final List<VibeGramSettingItem> items;

    public VibeGramSettingsSection(
            String id,
            String title,
            String footer,
            List<VibeGramSettingItem> items
    ) {
        this.id = id;
        this.title = title;
        this.footer = footer;
        if (items == null || items.isEmpty()) {
            this.items = Collections.emptyList();
        } else {
            this.items = Collections.unmodifiableList(new ArrayList<VibeGramSettingItem>(items));
        }
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getFooter() {
        return footer;
    }

    public List<VibeGramSettingItem> getItems() {
        return items;
    }
}
