# Never obfuscate extension classes into short top-level names (e.g. La;) that collide with Telegram's DEX.
-dontobfuscate

# Keep the VibeGram Settings bridge, native UniversalFragment screen, and extensible settings API.
-keep class VibeGramSettingsBridge { *; }
-keep class VibeGramSettingsScreen { *; }
-keep class app.vibegram.extension.settings.** { *; }
