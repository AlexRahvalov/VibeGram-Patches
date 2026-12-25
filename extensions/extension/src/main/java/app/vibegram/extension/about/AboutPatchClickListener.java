package app.vibegram.extension.about;

import android.view.View;
import org.telegram.ui.ActionBar.e;

/** Opens the About screen from the native Telegram settings row. */
public final class AboutPatchClickListener implements View.OnClickListener {
    private final e host;

    public AboutPatchClickListener(e host) {
        this.host = host;
    }

    @Override
    public void onClick(View view) {
        host.presentFragment(new AboutPatchScreen(null));
    }
}
