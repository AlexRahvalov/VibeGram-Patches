import app.vibegram.extension.settings.VibeGramSettingsRegistry;

/**
 * Level-2/3 group screen for "О патче" (Project metadata & description).
 */
public final class VibeGramAboutGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramAboutGroupScreen() {
        super(VibeGramSettingsRegistry.CATEGORY_ABOUT, "О патче");
    }
}
