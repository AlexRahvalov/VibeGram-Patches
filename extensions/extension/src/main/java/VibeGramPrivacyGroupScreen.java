import app.vibegram.extension.settings.VibeGramSettingsRegistry;

/**
 * Level-2 group screen for "Приватность" (Ghost Mode & privacy controls).
 */
public final class VibeGramPrivacyGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramPrivacyGroupScreen() {
        super(VibeGramSettingsRegistry.CATEGORY_PRIVACY, "Приватность");
    }
}
