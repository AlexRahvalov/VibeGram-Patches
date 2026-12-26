import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramStrings;

/**
 * Level-2 group screen for "Приватность" / "Privacy" (Ghost Mode & privacy controls).
 */
public final class VibeGramPrivacyGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramPrivacyGroupScreen() {
        super(
                VibeGramSettingsRegistry.CATEGORY_PRIVACY,
                VibeGramStrings.pick("Приватность", "Privacy")
        );
    }
}
