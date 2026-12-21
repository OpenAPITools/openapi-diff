# Releasing

For maintainers. Releases are made by the **Release** workflow; versions are never edited by hand.

## Versions

`pom.xml` holds only the branch's version line in `<revision>`, e.g. `2.1-SNAPSHOT` on `2.x` or `3.0-SNAPSHOT` on `master`. Every push to `master` or `2.x` publishes that snapshot (CI workflow). To start a new minor or major line, change `<revision>` in a normal PR.

## Make a release

Actions → **Release** → Run workflow, on `master` or `2.x`. Leave the inputs empty: the version is the next patch of the line (after tag `2.1.7` comes `2.1.8`). You can also type a version on the line.

| Job | Does |
|---|---|
| Version | Works out and checks the version; refuses an existing tag or a version off the line |
| Tag | Tags the commit |
| Deploy to Maven Central | Builds the tag, runs the tests, deploys with `-Drevision=<version>` |
| GitHub release | Creates the release with notes generated from merged PRs |
| Docker image | Pushes `openapitools/openapi-diff:<version>`, and `:latest` if it is the newest release |

GitHub release and Docker image run in parallel after the deploy.

## When a job fails

Fix the cause, then **Re-run failed jobs** on the same run. Jobs that succeeded are kept, the version stays the same, and every job is safe to repeat.

To finish a release in a **new** run (the old run is over 30 days old, or a step needs doing by hand first), run Release with the **version** and **resume from** the first step still to do: `deploy`, `github-release` or `docker`. Resuming needs the tag to exist.

Never start a fresh run (resume from `start`) for a release that already has a tag: it would release the next patch instead.

If Maven Central published the release but the deploy job still failed (e.g. a timeout after upload), don't re-run the deploy: a version can't be published twice. Resume from `github-release`.
