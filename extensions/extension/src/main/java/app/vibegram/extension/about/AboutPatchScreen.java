package app.vibegram.extension.about;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.ui.ActionBar.e;

/** Empty About screen skeleton. Content and navigation are intentionally deferred. */
public final class AboutPatchScreen extends e {
    public AboutPatchScreen(Bundle arguments) {
        super(arguments);
    }

    @Override
    public View createView(Context context) {
        FrameLayout root = new FrameLayout(context);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        return root;
    }
}
