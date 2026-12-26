package app.vibegram.extension.settings;

import android.content.Context;

/**
 * Declarative descriptor for a single row inside the VibeGram Settings screen.
 * Rendered using Telegram's native UItem (Lh3c) cells so layout and theme stay 100% native.
 */
public final class VibeGramSettingItem {
    public enum Type {
        TOGGLE,
        ACTION,
        INFO
    }

    public interface ValueProvider {
        CharSequence getValue(Context context);
    }

    public interface OnToggleListener {
        void onToggle(Context context, boolean newValue);
    }

    public interface OnActionClickListener {
        void onClick(Context context, Runnable refreshList);
    }

    private final Type type;
    private final String key;
    private final String title;
    private final boolean defaultBoolean;
    private final ValueProvider valueProvider;
    private final OnToggleListener toggleListener;
    private final OnActionClickListener actionClickListener;

    private VibeGramSettingItem(
            Type type,
            String key,
            String title,
            boolean defaultBoolean,
            ValueProvider valueProvider,
            OnToggleListener toggleListener,
            OnActionClickListener actionClickListener
    ) {
        this.type = type;
        this.key = key;
        this.title = title;
        this.defaultBoolean = defaultBoolean;
        this.valueProvider = valueProvider;
        this.toggleListener = toggleListener;
        this.actionClickListener = actionClickListener;
    }

    public static VibeGramSettingItem toggle(
            String key,
            String title,
            boolean defaultValue,
            OnToggleListener listener
    ) {
        return new VibeGramSettingItem(
                Type.TOGGLE,
                key,
                title,
                defaultValue,
                null,
                listener,
                null
        );
    }

    public static VibeGramSettingItem action(
            String key,
            String title,
            ValueProvider valueProvider,
            OnActionClickListener clickListener
    ) {
        return new VibeGramSettingItem(
                Type.ACTION,
                key,
                title,
                false,
                valueProvider,
                null,
                clickListener
        );
    }

    public static VibeGramSettingItem info(String key, String title, final String value) {
        return info(key, title, new ValueProvider() {
            @Override
            public CharSequence getValue(Context context) {
                return value;
            }
        });
    }

    public static VibeGramSettingItem info(
            String key,
            String title,
            ValueProvider valueProvider
    ) {
        return new VibeGramSettingItem(
                Type.INFO,
                key,
                title,
                false,
                valueProvider,
                null,
                null
        );
    }

    public Type getType() {
        return type;
    }

    public String getKey() {
        return key;
    }

    public String getTitle() {
        return title;
    }

    public boolean getDefaultBoolean() {
        return defaultBoolean;
    }

    public CharSequence getValue(Context context) {
        return valueProvider != null ? valueProvider.getValue(context) : null;
    }

    public OnToggleListener getToggleListener() {
        return toggleListener;
    }

    public OnActionClickListener getActionClickListener() {
        return actionClickListener;
    }
}
