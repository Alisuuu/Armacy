# AGENTS.md

## Commit & Push Rules

- **Always commit and push** after finishing work (unless the user says otherwise).
- **Never commit `.md` files** (PRODUCT.md, DESIGN.md, and other agent-generated docs — they are gitignored).
- **Never commit skill/plugin files or folders** (`.impeccable/`, `.opencode/`, `.claude/` skill artifacts).

## Build Rules

- **Build locally is allowed** — run `sh gradlew <task>` (the wrapper has no exec bit on this filesystem) whenever a build/test is needed. GitHub Actions still builds on push.
