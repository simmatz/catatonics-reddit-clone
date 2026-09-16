## Code quality

**`.editorconfig`** (repo root) sets basic whitespace rules - indentation, charset, line endings, trailing whitespace - for
every non-Java file type across the whole monorepo (`root = true`), with per-filetype sections (Gradle, TS/HTML/SCSS, YAML,
Markdown).

**Backend (`reddit-api`, `notification-service-api`)** - [Spotless](https://github.com/diffplug/spotless) with
`google-java-format` in **AOSP style** for Java. Configured independently in each service's `build.gradle`. `check` depends
on `spotlessCheck`, so a normal `./gradlew check` (or `build`) fails on unformatted code.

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
