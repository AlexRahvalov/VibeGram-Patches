package app.vibegram.extension.about;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.ui.ActionBar.e;

/** Minimal project information screen using the VibeGram AMOLED palette. */
public final class AboutPatchScreen extends e {
    private static final int BACKGROUND = Color.BLACK;
    private static final int PRIMARY_TEXT = Color.WHITE;
    private static final int SECONDARY_TEXT = 0xFFB3B3B3;

    public AboutPatchScreen(Bundle arguments) {
        super(arguments);
    }

    @Override
    public View createView(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.TOP);
        root.setBackgroundColor(BACKGROUND);
        int horizontal = dp(context, 24);
        int vertical = dp(context, 28);
        root.setPadding(horizontal, vertical, horizontal, vertical);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));

        TextView title = text(context, "VibeGram", 24, PRIMARY_TEXT, true);
        root.addView(title, matchWrap());

        TextView subtitle = text(context, "Независимый набор патчей для Telegram Android.",
                14, SECONDARY_TEXT, false);
        LinearLayout.LayoutParams subtitleParams = matchWrap();
        subtitleParams.topMargin = dp(context, 10);
        root.addView(subtitle, subtitleParams);

        TextView version = text(context, "Целевая версия: Telegram 13.4.6 (74211)",
                14, SECONDARY_TEXT, false);
        LinearLayout.LayoutParams versionParams = matchWrap();
        versionParams.topMargin = dp(context, 20);
        root.addView(version, versionParams);

        TextView status = text(context, "AMOLED: базовая чёрная палитра", 14, SECONDARY_TEXT, false);
        LinearLayout.LayoutParams statusParams = matchWrap();
        statusParams.topMargin = dp(context, 8);
        root.addView(status, statusParams);

        return root;
    }

    private static TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        }
        view.setGravity(Gravity.START);
        return view;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
