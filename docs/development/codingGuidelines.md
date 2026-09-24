## Code quality

**`.editorconfig`** (repo root) sets basic whitespace rules - indentation, charset, line endings, trailing whitespace - for
every non-Java file type across the whole monorepo (`root = true`), with per-filetype sections (Gradle, TS/HTML/SCSS, YAML,
Markdown).

**Backend (`reddit-api`, `notification-service-api`)** - [Checkstyle](https://checkstyle.org/) with Google's ruleset
(`config/checkstyle/checkstyle.xml` in each service, customized: 4-space indentation instead of Google's default 2-space,
no mandatory javadoc). Configured independently in each service's `build.gradle`, with `maxWarnings = 0` so a normal
`./gradlew check` (or `build`) fails on any violation. Checkstyle only reports violations - it doesn't auto-fix, so fix
formatting by hand or via your IDE.

```bash
cd backend/reddit-api
./gradlew checkstyleMain checkstyleTest
```

##Frontend
**(`reddit-app`)** - [ESLint](https://eslint.org/) via `@angular-eslint/schematics and Prettier for formatting.

```bash
cd frontend/reddit-app
npm run lint
```
