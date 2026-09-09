## Code quality

**`.editorconfig`** (repo root) sets the baseline for every editor/IDE regardless of file type - indentation, charset, line endings,
trailing whitespace. One file for the whole monorepo (`root = true`), with per-filetype sections (Java, Gradle, TS/HTML/SCSS, YAML,
Markdown).

**Backend (`reddit-api`, `notification-service-api`)** - [Spotless](https://github.com/diffplug/spotless) with
`google-java-format` in **AOSP style**.
Configured independently in each service's `build.gradle`. `check` depends on `spotlessCheck`, so a normal `./gradlew check` (or `build`) fails on unformatted code.

```bash
cd backend/reddit-api
./gradlew spotlessCheck   # fails the build if formatting is off
./gradlew spotlessApply   # auto-fixes it
```

**Frontend (`reddit-app`)** - [ESLint](https://eslint.org/) via `@angular-eslint/schematics and Prettier for formatting.

```bash
cd frontend/reddit-app
npm run lint
```
