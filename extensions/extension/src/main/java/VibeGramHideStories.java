import android.content.Context;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;

/**
 * Runtime controller for Hide Stories (hides the Stories shelf in Chats and story rings
 * on avatars) on Telegram Android 13.4.6 (build 74211).
 *
 * Registers under the shared Level-1 "Чаты" category (VibeGramChatsGroupScreen).
 */
public final class VibeGramHideStories implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener {
    public static final String PREF_KEY = "hide_stories";
    private static final boolean DEFAULT_ENABLED = false;

    private static final VibeGramHideStories INSTANCE = new VibeGramHideStories();

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;

    private VibeGramHideStories() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);

        VibeGramSettingsRegistry.registerPatchModule("hide_stories");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_chats_stories",
                VibeGramStrings.text("Истории", "Stories"),
                VibeGramStrings.text(
                        "Скрывает верхнюю панель историй в списке чатов и цветные кольца историй вокруг аватаров.",
                        "Hides the top Stories bar in the chat list and colored story rings around avatars."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text(
                                "Скрыть панель и кружки историй",
                                "Hide Stories bar and avatar rings"
                        ),
                        DEFAULT_ENABLED,
                        INSTANCE
                )
        );
    }

    public static boolean isEnabled() {
        return enabled;
    }

    @Override
    public void onToggle(Context context, boolean newValue) {
        enabled = newValue;
    }

    @Override
    public void onReset(Context context) {
        enabled = DEFAULT_ENABLED;
    }
}
