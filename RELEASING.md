# Releasing

For maintainers. Releases are made by the **Release** workflow; versions are never edited by hand for a release.

## Versions

`pom.xml` holds the branch's next version in `<revision>`, e.g. `2.1.8-SNAPSHOT`. Every push to `master` or `2.x` publishes that snapshot (CI workflow), except pushes that only change `docs/` or `README.md`. To make the next release a new minor or major version, change `<revision>` in a normal PR, e.g. to `2.2.0-SNAPSHOT` or `3.0.0-SNAPSHOT`.

## Make a release

Actions → **Release** → Run workflow, on `master` or `2.x`, with the inputs left as they are. It releases the version in `pom.xml` without `-SNAPSHOT`.

| Job | Does |
|---|---|
| Version | Reads the version from `pom.xml`; refuses one whose tag already exists |
| Tag | Tags the commit |
| Deploy to Maven Central | Builds the tag, runs the tests, deploys with `-Drevision=<version>` |
| GitHub release | Creates the release with notes generated from merged PRs, grouped by label (`.github/release.yml`); breaking changes come first and are explained in `MIGRATION.md` |
| Docker image | Pushes `openapitools/openapi-diff:<version>`, and `:latest` if it is the newest release |
| Next snapshot version | Commits the next patch to the branch, e.g. `2.1.9-SNAPSHOT` |

The last three run in parallel after the deploy.

## Pre-releases

To publish an alpha, beta or release candidate, type its version in **version** when running Release, e.g. `3.0.0-alpha.1`, `3.0.0-beta.1` or `3.0.0-rc.1` (the `pom.xml` version plus `-alpha.N`, `-beta.N` or `-rc.N`). It is deployed to Maven Central like any release, but the GitHub release is marked as a pre-release, the Docker image gets only its own tag (never `latest`), and `pom.xml` is not bumped. Pre-releases never count as the newest release.

## When a job fails

Fix the cause, then **Re-run failed jobs** on the same run. Jobs that succeeded are kept, the version stays the same, and every job is safe to repeat.

To finish a release in a **new** run (the old run is over 30 days old, or a step needs doing by hand first), run Release with **resume from** `deploy` or `after-deploy` and the **version** of the release tag. `after-deploy` runs the GitHub release, Docker image and next snapshot jobs. Resuming needs the tag to exist.

If Maven Central published the release but the deploy job still failed (e.g. a timeout after upload), don't re-run the deploy: a version can't be published twice. Resume from `after-deploy`.

## Rebuilding a release locally

A release tag keeps `-SNAPSHOT` in `pom.xml`; the workflow passes the version at build time. To rebuild a tag with its real version, do the same: `./mvnw package -Drevision=2.1.8` (or `docker build --build-arg REVISION=2.1.8 .`).
