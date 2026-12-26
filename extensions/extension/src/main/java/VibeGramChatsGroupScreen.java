import app.vibegram.extension.settings.VibeGramSettingsRegistry;

/**
 * Level-2 group screen "Чаты" (sponsored messages, content restrictions, stories).
 * Inherits Telegram's native UniversalFragment (Ls4c -> org.telegram.ui.ActionBar.e)
 * via VibeGramSettingsGroupScreen.
 */
public final class VibeGramChatsGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramChatsGroupScreen() {
        super(VibeGramSettingsRegistry.CATEGORY_CHATS, "Чаты");
    }
}
