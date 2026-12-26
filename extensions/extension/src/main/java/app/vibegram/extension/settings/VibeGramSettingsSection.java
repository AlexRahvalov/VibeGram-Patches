package app.vibegram.extension.settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Logical card section in the VibeGram Settings screen (header + items + optional footer).
 */
public final class VibeGramSettingsSection {
    private final String id;
    private final VibeGramStrings.TextProvider titleProvider;
    private final VibeGramStrings.TextProvider footerProvider;
    private final List<VibeGramSettingItem> items;

    public VibeGramSettingsSection(
            String id,
            String title,
            String footer,
            List<VibeGramSettingItem> items
    ) {
        this(id, VibeGramStrings.literal(title), VibeGramStrings.literal(footer), items);
    }

    public VibeGramSettingsSection(
            String id,
            VibeGramStrings.TextProvider titleProvider,
            VibeGramStrings.TextProvider footerProvider,
            List<VibeGramSettingItem> items
    ) {
        this.id = id;
        this.titleProvider = titleProvider;
        this.footerProvider = footerProvider;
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
        return titleProvider != null ? titleProvider.getText() : null;
    }

    public String getFooter() {
        return footerProvider != null ? footerProvider.getText() : null;
    }

    public List<VibeGramSettingItem> getItems() {
        return items;
    }
}
