import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramStrings;

/**
 * Level-2 group screen "Чаты" / "Chats" (sponsored messages, content restrictions, stories).
 * Inherits Telegram's native UniversalFragment (Ls4c -> org.telegram.ui.ActionBar.e)
 * via VibeGramSettingsGroupScreen.
 */
public final class VibeGramChatsGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramChatsGroupScreen() {
        super(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                VibeGramStrings.pick("Чаты", "Chats")
        );
    }
}
