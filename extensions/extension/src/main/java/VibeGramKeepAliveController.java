import android.content.Context;
import app.vibegram.extension.VibeGramKeepAliveService;
import app.vibegram.extension.settings.VibeGramSettingsStore;

/**
 * Coordinates starting and stopping {@link VibeGramKeepAliveService} solely when the user
 * explicitly enables Edit History's optional "Keep alive in background" toggle.
 */
public final class VibeGramKeepAliveController {
    private VibeGramKeepAliveController() {
    }

    public static void sync(Context context) {
        if (context == null) {
            return;
        }
        VibeGramLocale.install();
        boolean editHistoryKeepAlive = VibeGramSettingsStore.getBoolean(
                context,
                VibeGramEditHistory.PREF_KEY,
                false
        ) && VibeGramSettingsStore.getBoolean(
                context,
                VibeGramEditHistory.PREF_KEEP_ALIVE_KEY,
                false
        );
        if (editHistoryKeepAlive) {
            VibeGramKeepAliveService.start(context);
        } else {
            VibeGramKeepAliveService.stop(context);
        }
    }
}
