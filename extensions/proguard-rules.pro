# Never obfuscate extension classes into short top-level names (e.g. La;) that collide with Telegram's DEX.
-dontobfuscate

# Keep VibeGram extension entry points, multi-level screens, and extensible settings API.
-keep class VibeGramSettingsBridge { *; }
-keep class VibeGramSettingsBridge$* { *; }
-keep class VibeGramSettingsScreen { *; }
-keep class VibeGramSettingsGroupScreen { *; }
-keep class VibeGramAppearanceGroupScreen { *; }
-keep class VibeGramAboutGroupScreen { *; }
-keep class VibeGramAmoledTheme { *; }
-keep class VibeGramAmoledTheme$* { *; }
-keep class app.vibegram.extension.settings.** { *; }
