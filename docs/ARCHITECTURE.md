# Архитектура: текущая модель и границы знания

**Статус:** базовый скелет Slice 0 добавлен в ветке `feat/slice-0-skeleton-ci`; его сборка ожидает подтверждения GitHub Actions. Ни патчинг APK, ни проверка на устройстве не выполнялись.

## 1. Upstream-модель Morphe

### 1.1 Gradle-проект патчей

Публичный Morphe Patches Gradle Plugin описывает три компонента:

- settings plugin — конфигурирует репозитории и подпроекты;
- patches plugin — применяется к подпроекту патчей;
- extension plugin — применяется к подпроектам расширений.

По умолчанию upstream-плагин ожидает каталог `patches/` для подпроекта патчей и `extensions/` для расширений. Это контракт upstream-плагина, а не уже существующая структура VibeGram.

Источник: https://github.com/MorpheApp/morphe-patches-gradle-plugin

### 1.2 Сборка MPP и применение

Документация Morphe Patches указывает Gradle task `buildAndroid`; шаблон Morphe генерирует MPP в `patches/build/libs/patches-*.mpp`.

Документация Patcher описывает MPP как JAR- или DEX-контейнер, из которого загружаются классы патчей. Patcher применяет выбранные патчи к APK и возвращает изменённые компоненты, включая DEX и ресурсы, которые затем могут быть упакованы в APK.

Источники:
- https://github.com/MorpheApp/morphe-patches-template
- https://github.com/MorpheApp/morphe-patcher/blob/main/docs/1_patcher_intro.md
- https://github.com/MorpheApp/morphe-patcher/blob/main/docs/2_1_setup.md

**Не следует смешивать этапы:** создание MPP — это сборка набора патчей; патчинг конкретного APK — отдельная операция Morphe Patcher/Manager. Успех первой операции не подтверждает успех второй.

### 1.3 Источник патчей в Manager

Документация Manager описывает удалённые источники GitHub/GitLab и локальный импорт MPP. Локальный источник обновляется вручную выбором нового файла; удалённые источники обновляются по механизму Manager.

Manager предупреждает, что источник патчей определяет, что попадёт в модифицируемое приложение, поэтому добавлять следует только доверенные источники.

Источник: https://github.com/MorpheApp/morphe-manager/blob/main/docs/patch-sources.md

## 2. Метаданные источника и релиза

Upstream template содержит `patches-bundle.json` с полями:

- `created_at`
- `description`
- `download_url`
- `signature_download_url`
- `version`

Это наблюдаемый формат конкретного шаблона на момент исследования. Не считать его окончательной схемой VibeGram до проверки совместимости с целевой версией Manager.

Шаблон также содержит `patches-list.json`, который генерируется Gradle-задачей `generatePatchesList` и release workflow. Шаблон прямо предупреждает не редактировать generated files вручную. В VibeGram эти файлы пока не создавались и не должны появляться без отдельного релизного задания.

Источник: https://github.com/MorpheApp/morphe-patches-template

## 3. CHANGELOG для Manager

Владелец установил локальный контракт оформления:

- язык: английский;
- заголовок записи: `## X.Y.Z (YYYY-MM-DD)`;
- секции: `Added`, `Fixed`, `Changed`;
- короткие простые предложения;
- история stable/dev ведётся согласно отдельным правилам релиза.

Это правило проекта. Оно не утверждает, что Morphe Manager upstream использует именно такой заголовок или набор секций: текущий upstream CHANGELOG имеет собственные заголовки и категории. До первого релиза необходимо проверить совместимость описания bundle и changelog с целевой версией Manager.

Источник для сравнения upstream: https://github.com/MorpheApp/morphe-manager/blob/main/CHANGELOG.md

## 4. Предлагаемые границы VibeGram

Пока создана только документационная часть:

- `AGENTS.md` — рабочие ограничения;
- `docs/` — контекст, архитектура, roadmap;
- `docs/research/` — вопросы и результаты исследования;
- `docs/reports/` — отчёты срезов.

В Slice 0 добавлены `settings.gradle.kts`, `patches/`, `extensions/` и `.github/workflows/build-mpp.yml`. Workflow выполняет `:patches:buildAndroid`, проверяет наличие одного `patches-*.mpp`, считает SHA-256 и загружает MPP вместе с checksum как Actions artifact. Gradle запускается только на GitHub-hosted runner; Gradle wrapper не добавлялся, поскольку workflow устанавливает закреплённый Gradle через `gradle/actions/setup-gradle`. Signing material и release metadata отсутствуют.

## 5. Неизвестное

- Совместимость конкретной версии Morphe Gradle Plugin и Patcher с Telegram 13.4.6 build 74211.
- Реальные точки входа и контракт патч-классов для целевого APK.
- Порядок выполнения и поведение конкретных хуков.
- Совместимость формата bundle с установленной у владельца версией Manager.
- Условия безопасного приватного APK-тестирования.
- Рабочая сборка MPP, успешное патчинг APK и установка на устройстве.

Все пункты выше — **не проверено**.

## 6. Реализация Slice 0 (ожидает CI)

- Gradle plugin: `software.morphe.patches` version `2.3.1` из Gradle Plugin Portal.
- Gradle distribution для CI: `9.9.4`; JDK: Temurin 21.
- `patches/src/main/kotlin/app/vibegram/patches/buildcheck/BuildCheckPatch.kt` объявляет `VibeGram Build Check`: metadata-only no-op patch без execution block.
- `extensions/extension` — пустой extension scaffold с namespace `app.vibegram.extension`.
- Workflow `Build MPP` запускается на push в `main`/feature branch, pull request в `main` и вручную.
- MPP artifact и `SHA256SUMS` хранятся как workflow artifact 14 дней; GitHub Release не создаётся.
- Источники контракта: [Morphe Patches Gradle Plugin](https://github.com/MorpheApp/morphe-patches-gradle-plugin), [Morphe Patches template](https://github.com/MorpheApp/morphe-patches-template), [Gradle Plugin Portal](https://plugins.gradle.org/plugin/software.morphe.patches). Исходный код этих проектов не копировался.

**Не подтверждено до CI:** успешная конфигурация проекта, упаковка MPP, совместимость no-op patch с Manager и любое применение к APK.
