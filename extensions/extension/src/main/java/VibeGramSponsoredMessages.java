import android.content.Context;
import app.vibegram.extension.settings.VibeGramSettingItem;
import app.vibegram.extension.settings.VibeGramSettingsRegistry;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;

/**
 * Runtime controller for Hide Sponsored Messages (channel ads, video ads, feed ads)
 * on Telegram Android 13.4.6 (build 74211).
 *
 * Registers under the shared Level-1 "Чаты" category (VibeGramChatsGroupScreen).
 */
public final class VibeGramSponsoredMessages implements
        VibeGramSettingItem.OnToggleListener,
        VibeGramSettingsRegistry.ResetListener {
    public static final String PREF_KEY = "hide_sponsored_messages";
    private static final boolean DEFAULT_ENABLED = true;

    private static final VibeGramSponsoredMessages INSTANCE = new VibeGramSponsoredMessages();

    private static volatile boolean initialized;
    private static volatile boolean enabled = DEFAULT_ENABLED;

    private VibeGramSponsoredMessages() {
    }

    public static void init(Context context) {
        if (initialized) {
            return;
        }
        initialized = true;
        VibeGramLocale.install();
        enabled = VibeGramSettingsStore.getBoolean(context, PREF_KEY, DEFAULT_ENABLED);

        VibeGramSettingsRegistry.registerPatchModule("hide_sponsored_messages");
        VibeGramSettingsRegistry.registerResetListener(INSTANCE);
        VibeGramSettingsRegistry.ensureChatsCategory();

        VibeGramSettingsRegistry.registerSectionItem(
                VibeGramSettingsRegistry.CATEGORY_CHATS,
                "vibegram_chats_ads",
                VibeGramStrings.text("Реклама", "Ads"),
                VibeGramStrings.text(
                        "Скрывает спонсируемые сообщения в каналах, видеорекламу и рекламные карточки в ленте без перезапуска Telegram.",
                        "Hides channel sponsored messages, video ads, and feed ads without restarting Telegram."
                ),
                VibeGramSettingItem.toggle(
                        PREF_KEY,
                        VibeGramStrings.text("Скрывать рекламу в каналах", "Hide channel ads"),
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
