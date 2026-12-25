import app.vibegram.extension.about.AboutPatchClickListener;
import java.util.ArrayList;
import org.telegram.ui.ActionBar.e;

/** Bridge kept in the unnamed package so it can call Telegram's obfuscated row factory. */
public final class VibeGramAboutEntry {
    private VibeGramAboutEntry() {
    }

    public static void append(e host, ArrayList rows) {
        rows.add(h3c.t("О патче", "Открыть", new AboutPatchClickListener(host)));
    }
}
