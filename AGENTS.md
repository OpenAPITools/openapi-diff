# Agent Notes for this Repository (openapi-diff)
This file is written for agentic coding tools working in this repo. It captures the
project's build/test/format commands and the house style that the CI and formatter
expect.

## At-a-glance
- Tech: multi-module Maven (Java), source/target = 1.8 (see `pom.xml`).
- Modules: `core/` (library), `cli/` (shaded CLI jar), `maven/` (Maven plugin),
  `maven-example/` (example usage; install/deploy skipped).
- CI runs `./mvnw ... verify` on JDK 8/11/17/21 (see `.github/workflows/*.yml`).
- Formatting: `com.coveo:fmt-maven-plugin` (see `pom.xml`).
- Versions: POMs use `${revision}`, set once in `pom.xml` (the next version, e.g. `2.1.8-SNAPSHOT`);
  the Release workflow releases it and commits the next snapshot (see RELEASING.md).

## Cursor / Copilot rules
- Cursor rules: none found (no `.cursor/rules/` and no `.cursorrules`).
- Copilot rules: none found (no `.github/copilot-instructions.md`).

## Commands
Use the Maven wrapper (`./mvnw`) when possible to match CI.

### Build
```bash
# compile + run unit tests (all modules)
./mvnw test

# full CI-style verification (unit tests + packaging)
./mvnw verify

# clean build
./mvnw clean verify

# build just one module (and its deps)
./mvnw -pl core -am verify
./mvnw -pl cli -am package

# CI-style (adds some output + jacoco report)
./mvnw -V -B -ntp -ff verify jacoco:report
```

Notes:
- For faster local iteration, add `-DskipTests=true` when appropriate.

### Format / "lint"
```bash
# auto-format Java sources
./mvnw com.coveo:fmt-maven-plugin:format

# if the plugin supports it, fail if formatting differs (use in CI-like loops)
./mvnw com.coveo:fmt-maven-plugin:check
```

Git hook:
- A local pre-commit hook may run formatting (`.git/hooks/pre-commit` runs
  `./mvnw com.coveo:fmt-maven-plugin:format`). Don't rely on it; run format
  explicitly when you change Java files.

### Tests
```bash
# run all tests
./mvnw test

# run tests for a single module
./mvnw -pl core test
./mvnw -pl maven test

# run a single test class (Surefire)
./mvnw -pl core -Dtest=OpenApiDiffTest test

# run a single test method (JUnit 5 via Surefire)
./mvnw -pl core -Dtest=OpenApiDiffTest#testDiff test

# run the diff case suite (report: core/target/diff-report.md), or a subset of it
./mvnw -pl core -Dtest='Diff*' test
./mvnw -pl core -Dtest=DiffTest -Ddiff=fields/parameter/ test
```

Notes:
- Test classes must match Surefire includes (convention here is `*Test.java`).
- If you only changed `cli/`, tests likely live in `core/`; run `./mvnw -pl core test`.

### Docker-oriented build
The `docker` Maven profile disables tests/javadoc/sources and sets `fmt.skip`.

```bash
./mvnw -Pdocker package
docker build -t local-openapi-diff .
```

### Running the CLI from source

```bash
# build shaded jar
./mvnw -pl cli -am package

# run (jar name includes version; use the *-all classifier)
java -jar cli/target/openapi-diff-cli-*-all.jar --help
```

## Code style guidelines
### Formatting
- Always run `./mvnw com.coveo:fmt-maven-plugin:format` after editing Java.
- Don't fight the formatter; structure code so it reads well after formatting.
- Keep lines/blocks simple; prefer extracting helper methods over deeply nested
  ternaries or chained calls.

### Imports
- Let the formatter manage import ordering.
- Avoid wildcard imports.
- In tests, static imports are common and preferred for AssertJ:
  `import static org.assertj.core.api.Assertions.assertThat;`

### Java language level
- Code must compile with Java 8 (no `var`, records, text blocks, etc.).
- Avoid APIs added after Java 8 even if they compile on newer JDKs.

### Naming and structure
- Packages stay under `org.openapitools.openapidiff`.
- Classes: `PascalCase`; methods/fields: `lowerCamelCase`.
- Constants: `UPPER_SNAKE_CASE` and `static final`.
- Prefer "Diff" suffix for comparison components (`*Diff`, `*DiffResult`).
- Tests: `*Test` for unit tests; use descriptive test method names.

### Types, nulls, and collections
- Be explicit about ownership/mutability. Prefer returning empty collections over
  `null` when you control the API.
- When interacting with Swagger/OpenAPI models, expect nullable fields and guard
  accordingly.
- Prefer `final` for local variables/fields when it improves readability.

### Error handling and logging

- Library code: throw useful runtime exceptions for invalid input (see `OpenApiCompare.notNull(...)`).
- Avoid swallowing exceptions silently; log or rethrow.
- CLI / Maven plugin: prefer user-actionable messages; use SLF4J; use `MojoExecutionException`/`MojoFailureException`.

### Testing conventions
- Frameworks: JUnit Jupiter (JUnit 5) + AssertJ.
- Keep tests deterministic; avoid depending on network.
- Put fixtures in `*/src/test/resources/` and reference them in a way that works
  when Maven runs from the module directory.
- Diff behaviour is tested by adding a **case**, not a JUnit class: a folder with
  `old.yaml`, `new.yaml` and `expected.yaml` under
  `core/src/test/resources/diff/fields/<object>/<field>/`. Read `TESTING.md`.
  Do not add JUnit tests for diff behaviour; `TESTING.md` lists the few things a case cannot
  express.
- Cases state what a correct tool reports. If the tool disagrees, list the case under
  `skipped` in the object's `checklist.yaml` with a label (`not covered yet` or `bug`; `won't cover` is
  the maintainer's decision); never bend `expected.yaml` to current behaviour.
- Plain unit tests are for code that is not diff behaviour (CLI, Maven plugin, utilities).

## Breaking changes

Before you open or update a pull request, decide whether the change is breaking: can someone who
upgrades get a different result, a failing build or a compile error without changing anything on
their side? Typical cases in this project:

- the same two documents now get a different verdict or a different list of changes, including
  through a changed default in `BackwardIncompatibleProp`;
- a CLI option, a Maven plugin parameter or public Java API is removed, renamed or changes meaning;
- the output of a renderer changes in a way a parser of that output would notice;
- the minimum Java version or a required dependency changes.

A fix that makes a wrong verdict right is still breaking if a user's build can turn red because
of it. When unsure, say so in the pull request description and let the maintainer decide.

If it is breaking:

- create the pull request with the `breaking-change` label
  (`gh pr create --label breaking-change ...`, or `gh pr edit <number> --add-label breaking-change`
  on an existing one); the release notes list labelled pull requests under "Breaking changes";
- say in the first line of the description that the change is breaking; if you are not allowed
  to set labels, that line is what tells the maintainer to add the label;
- add a row to `MIGRATION.md` under the current major version, in the form described at the end
  of this section (name the configuration property that restores the old behaviour if there is
  one);
- target `master`; never put a breaking change on a maintenance branch such as `2.x`.

Do not add the label to changes that are not breaking: it puts them at the top of the release
notes.

Form of a `MIGRATION.md` entry. Keep it short:

- find the heading of its area under the current major version: Requirements, Command line,
  Maven plugin, Java API, Comparison results or Output. Add the heading if it is not there yet,
  in that order;
- add one row per change to the table under that heading: what changed, the old behaviour, the
  new one, and how to get the old behaviour back (or that it is not possible);
- write a paragraph below the table only when a row cannot explain what the user has to do,
  for example a code change in the Java API.

## Pull request labels

The release notes are grouped by label, so set one when you create a pull request:

- `enhancement` for a new feature or an improvement (title `feat: ...`);
- `bug` for a fix (title `fix: ...`);
- `dependencies` for a dependency update made by hand (Dependabot sets it on its own);
- no label for build, CI, documentation or test changes.

A breaking change gets `breaking-change` in addition, as described above. Example:
`gh pr create --label bug --label breaking-change ...`.

If you are not allowed to set labels (a pull request from a fork, for example), say in the
description which label applies and the maintainer sets it.

## Repository hygiene
- Line endings: contributors recommend `git config core.autocrlf input`
  (see `CONTRIBUTING.md`).
- Prefer small, reviewable changes; add tests with fixes.
- Do not commit generated artifacts (`target/`, shaded jars, etc.).
