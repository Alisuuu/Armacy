# AGENTS.md

## Commit & Push Rules

- **Always commit and push** after finishing work (unless the user says otherwise).
- **Never commit `.md` files** (PRODUCT.md, DESIGN.md, and other agent-generated docs — they are gitignored).
- **Never commit skill/plugin files or folders** (`.impeccable/`, `.opencode/`, `.claude/` skill artifacts).

## Build Rules

- **Build locally is allowed** — run `sh gradlew <task>` (the wrapper has no exec bit on this filesystem) whenever a build/test is needed. GitHub Actions still builds on push.

## Localization & Dynamic Data Rules

- **No hardcoded UI strings**: Every user-facing string (titles, buttons, hints, filters, status/error messages, toasts) MUST be defined in `core/resources/src/main/res/values/strings.xml` and `core/resources/src/main/res/values-pt-rBR/strings.xml` (using `stringResource(strings.<key>)` / `strings.<key>.getString()`). Never hardcode Portuguese or English UI text in Kotlin/Compose files.
- **No hardcoded fake/static app catalogs**: Always load real apps, packages, and updates dynamically from their actual sources (e.g. Flathub API v2 / `flatpak`, `apt-cache` / `apt`, `WidgetStore` remote catalogs, and installed apps on disk).
