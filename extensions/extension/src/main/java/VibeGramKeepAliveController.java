import android.content.Context;
import app.vibegram.extension.VibeGramKeepAliveService;
import app.vibegram.extension.settings.VibeGramSettingsStore;

/**
 * Coordinates starting and stopping {@link VibeGramKeepAliveService} from unnamed-package
 * feature controllers without coupling the packaged Service class to unnamed-package types.
 */
public final class VibeGramKeepAliveController {
    private VibeGramKeepAliveController() {
    }

    public static void sync(Context context) {
        if (context == null) {
            return;
        }
        VibeGramLocale.install();
        boolean bgNotif = VibeGramSettingsStore.getBoolean(
                context,
                VibeGramBackgroundNotifications.PREF_KEY,
                true
        );
        boolean editHistoryKeepAlive = VibeGramSettingsStore.getBoolean(
                context,
                VibeGramEditHistory.PREF_KEY,
                false
        ) && VibeGramSettingsStore.getBoolean(
                context,
                VibeGramEditHistory.PREF_KEEP_ALIVE_KEY,
                false
        );
        if (bgNotif || editHistoryKeepAlive) {
            VibeGramKeepAliveService.start(context);
        } else {
            VibeGramKeepAliveService.stop(context);
        }
    }
}
