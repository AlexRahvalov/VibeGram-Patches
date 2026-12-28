import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import app.vibegram.extension.settings.VibeGramLog;
import app.vibegram.extension.settings.VibeGramSettingsStore;
import app.vibegram.extension.settings.VibeGramStrings;
import java.lang.reflect.Method;

/**
 * Low-priority Foreground Service that keeps the Telegram process alive in the
 * background when either Background Notifications or Edit History keep-alive is enabled.
 */
public final class VibeGramKeepAliveService extends Service {
    private static final String CHANNEL_ID = "vibegram_keep_alive";
    private static final int NOTIFICATION_ID = 915009;
    private static final int FGS_TYPE_SPECIAL_USE = 0x40000000;

    public static void sync(Context context) {
        if (context == null) {
            return;
        }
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
            start(context);
        } else {
            stop(context);
        }
    }

    static void start(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, VibeGramKeepAliveService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.start", t);
        }
    }

    static void stop(Context context) {
        if (context == null) {
            return;
        }
        try {
            Intent intent = new Intent(context, VibeGramKeepAliveService.class);
            context.stopService(intent);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.stop", t);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        promoteToForeground();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        try {
            stopForeground(true);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.stopForeground", t);
        }
    }

    private void promoteToForeground() {
        try {
            VibeGramLocale.install();
            ensureChannel();
            Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Notification.Builder(this, CHANNEL_ID)
                    : new Notification.Builder(this);

            Notification notification = builder
                    .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                    .setContentTitle("VibeGram")
                    .setContentText(VibeGramStrings.pick(
                            "Фоновая работа уведомлений и истории",
                            "Background notifications & history"
                    ))
                    .setOngoing(true)
                    .build();

            if (Build.VERSION.SDK_INT >= 34) {
                try {
                    Method m = Service.class.getMethod(
                            "startForeground",
                            int.class,
                            Notification.class,
                            int.class
                    );
                    m.invoke(this, NOTIFICATION_ID, notification, FGS_TYPE_SPECIAL_USE);
                    return;
                } catch (Throwable t) {
                    VibeGramLog.warn("keepalive.startForeground34", t);
                }
            }
            startForeground(NOTIFICATION_ID, notification);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.promote", t);
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        try {
            NotificationManager nm =
                    (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) {
                return;
            }
            NotificationChannel existing = nm.getNotificationChannel(CHANNEL_ID);
            if (existing != null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    VibeGramStrings.pick("Фоновая работа VibeGram", "VibeGram background"),
                    NotificationManager.IMPORTANCE_MIN
            );
            channel.setShowBadge(false);
            channel.enableVibration(false);
            channel.setSound(null, null);
            nm.createNotificationChannel(channel);
        } catch (Throwable t) {
            VibeGramLog.warn("keepalive.channel", t);
        }
    }
}
