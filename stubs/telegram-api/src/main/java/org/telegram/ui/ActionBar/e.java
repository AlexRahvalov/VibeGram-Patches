package org.telegram.ui.ActionBar;

import android.content.Context;
import android.os.Bundle;
import android.view.View;

/**
 * Compile-time-only shape of Telegram's obfuscated ActionBar fragment base.
 * This class must never be packaged into the extension DEX.
 */
public abstract class e {
    protected e(Bundle arguments) {
    }

    public abstract View createView(Context context);

    public boolean presentFragment(e fragment) {
        return false;
    }

    protected int getThemedColor(int key) {
        return 0;
    }

    public Ldjb getResourceProvider() {
        return null;
    }
}
