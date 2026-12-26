# Never obfuscate extension classes into short top-level names (e.g. La;) that collide with Telegram's DEX.
-dontobfuscate

# Keep VibeGram extension entry points, screens, and extensible settings API.
-keep class VibeGramSettingsBridge { *; }
-keep class VibeGramSettingsScreen { *; }
-keep class VibeGramAmoledTheme { *; }
-keep class app.vibegram.extension.settings.** { *; }
