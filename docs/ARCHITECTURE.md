# Архитектура системы патчей VibeGram

**Состояние:** полноценная модульная система патчей для Telegram Android `org.telegram.messenger` `13.4.6 (74211)` реализована и подтверждена на устройстве; актуальная таблица статусов — в [CONTEXT.md](./CONTEXT.md).

## Структура репозитория

- `patches/` — Kotlin-определения патчей Morphe (`app.vibegram.patches.*`), упаковываемые в `patches-<version>.mpp`:
  - `settings/VibeGramSettingsPatch.kt` — базовая интеграция в `SettingsActivity` (`Lh7a`) и упаковка `extensions/extension.mpe`;
  - `theme/AmoledThemePatch.kt` — перехват цветовых ключей `Theme` (`Lhjb`) и карточек настроек (`Lz39`);
  - `privacy/GhostModePatch.kt` — фильтр исходящих запросов в `ConnectionsManager.sendRequestInternal` и локальный статус профиля (`Ln76.d0`, `ProfileActivity.o4`);
  - `chats/HideSponsoredMessagesPatch.kt` — отключение спонсируемых сообщений (`Lx87.J2`, `Lx87.N1`, `VideoAds.load`, `Lni7.F1`);
  - `chats/UnlockContentRestrictionsPatch.kt` — снятие `noforwards` (`Lx87.E2`, `Lx87.m2`, `Lx87.Q2`) и `FLAG_SECURE` (`Lly3.a`, `Lfyc.c`, `Luyb.J0`);
  - `chats/HideStoriesPatch.kt` — скрытие панели и колец историй (`Lp1b.H/I/J/K`);
  - `auth/CustomApiCredentialsPatch.kt` — опциональная подмена `api_id` / `api_hash` при патчинге (`default = false`);
  - `buildcheck/BuildCheckPatch.kt` — диагностический no-op патч (`default = false`).
- `extensions/extension/` — Java-расширение (`extensions/extension.mpe`):
  - `app.vibegram.extension.settings.*` — декларативный многоуровневый реестр (`VibeGramSettingsRegistry`), модели категорий/секций/элементов (`TOGGLE`, `ACTION`, `INFO`), хранилище `SharedPreferences` с защитой изолированных процессов (`VibeGramSettingsStore`) и живой сброс настроек (`ResetListener`);
  - корневой экран `VibeGramSettingsScreen` и экраны групп (`VibeGramPrivacyGroupScreen`, `VibeGramChatsGroupScreen`, `VibeGramAppearanceGroupScreen`, `VibeGramAboutGroupScreen`), наследующие `UniversalFragment` (`Ls4c` → `org.telegram.ui.ActionBar.e`);
  - рантайм-контроллеры патчей (`VibeGramAmoledTheme`, `VibeGramGhostMode`, `VibeGramSponsoredMessages`, `VibeGramContentRestrictions`, `VibeGramHideStories`).
- `stubs/telegram-api/` — `compileOnly`-заглушки классов Telegram `13.4.6 (74211)` (гарантированно исключаются из DEX расширения).
- `extensions/proguard-rules.pro` — `-dontobfuscate` и явные `-keep` правила для всех точек входа расширения (исключают коллизии коротких имён с DEX Telegram).
- `scripts/verify_mpp.py` — автоматическая проверка собранного `.mpp` (валидность ZIP и `META-INF/MANIFEST.MF`, совпадение версии, 0 утечек заглушек `Lorg/telegram/*` и обфусцированных классов, 0 коротких имён классов в `extension.mpe`, генерация `patches-list.json`).

## Навигация и контракты настроек

1. **Уровень 1 (`VibeGramSettingsScreen`):** отображает категории в фиксированном порядке (`Приватность` → `Чаты` → `Оформление` → `О патче`) через нативные строки `Ld7a.i(...)` с иконками Telegram и динамическими подзаголовками.
2. **Уровень 2 (`VibeGramSettingsGroupScreen`):** открывается через `presentFragment(...)` на стандартном стеке фрагментов Telegram (работают ActionBar, «Назад», свайп-назад и активная тема).
3. **Модульность:** каждый функциональный патч зависит от `vibeGramSettingsPatch`, инициализируется в `ApplicationLoader.onCreate()` (`Lorg/telegram/messenger/a;`), регистрирует свой модуль, секции и `ResetListener` в `VibeGramSettingsRegistry`. Отключение патча при сборке APK автоматически убирает его элементы из меню без поломки остальных модулей.

## Сборка, верификация и релизы (CI-only)

- **`.github/workflows/build-mpp.yml`:** на каждый PR и push в `main` (кроме `docs/**` и релизных JSON/CHANGELOG) собирает `:patches:buildAndroid`, запускает `scripts/verify_mpp.py`, считает `SHA256SUMS` и загружает артефакт.
- **`.github/workflows/release.yml`:** по `workflow_dispatch` валидирует SemVer (`X.Y.Z` для `stable`, `X.Y.Z-dev.N` для `dev`), собирает `.mpp` с `-Pversion=<version>` (версия автоматически попадает и в `META-INF/MANIFEST.MF`, и в `BuildConfig.VIBEGRAM_VERSION`), проверяет бандл через `verify_mpp.py`, публикует GitHub Release и обновляет `patches-bundle.json`, `patches-list.json` и `CHANGELOG.md` на целевой ветке (`main` или `dev`).

## Upstream-контракт Morphe и лицензирование

Проект использует публичный Morphe Patches Gradle Plugin (`software.morphe.patches` `2.3.1`, `morphe-patcher` `2.9.0`) без копирования кода сторонних проектов. Код репозитория распространяется по `GPL-3.0-only`; лицензия не распространяется автоматически на Telegram, Morphe и сторонние зависимости.
