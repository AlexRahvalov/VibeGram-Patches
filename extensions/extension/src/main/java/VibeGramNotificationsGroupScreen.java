import app.vibegram.extension.settings.VibeGramStrings;

/**
 * Level-2 group screen "Уведомления" / "Notifications" (background delivery,
 * out-of-the-box sound/vibration/pop-up channels, and system permission wizard).
 */
public final class VibeGramNotificationsGroupScreen extends VibeGramSettingsGroupScreen {
    public VibeGramNotificationsGroupScreen() {
        super(
                VibeGramBackgroundNotifications.CATEGORY_NOTIFICATIONS,
                VibeGramStrings.pick("Уведомления", "Notifications")
        );
    }
}
