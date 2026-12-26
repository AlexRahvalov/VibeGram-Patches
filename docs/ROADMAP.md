# Дорожная карта

**Статус:** ориентир по этапам; текущее подтверждённое состояние фиксируется в [CONTEXT.md](./CONTEXT.md).

## Срез 0 — скелет и CI (завершён)

- [x] Зафиксировать upstream-модель Morphe по публичной документации.
- [x] Создать Gradle-скелет и подпроекты `patches/` и `extensions/`.
- [x] Добавить metadata-only no-op `VibeGram Build Check` (`default = false`).
- [x] Настроить GitHub Actions `Build MPP` (сборка `.mpp`, SHA-256, загрузка артефакта).
- [x] Подтвердить ручной импорт `.mpp` в Morphe Manager и слить PR #2 в `main`.

## Срез 1 — базовые настройки и AMOLED-тема (завершён на `13.4.6 / 74211`)

- [x] Провести read-only DEX-анализ Telegram `13.4.6` (build `74211`): `SettingsActivity` (`Lh7a`), `UniversalFragment` (`Ls4c`), `UItem` (`Lh3c`), `Ld7a`, `Theme` (`Lhjb`), `ResourcesProvider` (`Ldjb`), `Lcve.a()`.
- [x] Реализовать многоуровневый раздел **«Настройки VibeGram»** с категориями, отдельными экранами групп и расширяемым реестром `VibeGramSettingsRegistry` + `VibeGramSettingsStore` (PR #11, PR #12).
- [x] Реализовать патч **`AMOLED Theme`** во всём приложении и в разделе VibeGram с живым тумблером и защитой светлой темы (PR #12).
- [x] Добавить автоматический вывод версии патча (`BuildConfig.VIBEGRAM_VERSION`) в экране «О патче».
- [x] Проверить цепочку `CI прошёл` → `MPP загрузился` → `APK пропатчился` → `работает на телефоне` на `13.4.6 (74211)` через Morphe Manager и ADB (`v0.1.0-dev.4`).
- [x] Запустить канал предрелизов на ветке `dev` (`patches-bundle.json` + `CHANGELOG.md`).

## Следующие этапы — по отдельному заданию владельца

1. **Автоматизация релизного конвейера.** Workflow для предрелизов/релизов (сборка `.mpp`, публикация Release, обновление `patches-bundle.json` и `CHANGELOG.md`).
2. **Новые функциональные патчи** (по одному на ветку/PR с проверкой на устройстве):
   - Приватность / Ghost Mode (отдельная категория в `VibeGramSettingsRegistry`);
   - Анти-ограничения и доработки UI (реклама/спонсируемые посты, защита от копирования и др.).
3. **Стабильный релиз на `main`.** Только по отдельному решению владельца (версия, тег, `main/patches-bundle.json`, `CHANGELOG.md`).
