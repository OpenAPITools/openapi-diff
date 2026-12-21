# Guidelines For Contributing

## Tips
- Smaller changes are easier to review
- Add test case(s) to cover the change
- Document the fix in the code to make the code more readable
- Make sure test cases passed after the change
- File a PR with meaningful title, description and commit messages
- Make sure the option "Allow edits from maintainers" in the PR is selected so that the maintainers can update your PRs with minor fixes, if needed.
- Recommended git settings
   - `git config core.autocrlf input` to tell Git to convert CRLF to LF on commit but not the other way around 
- To close an issue (e.g. issue 1542) automatically after a PR is merged, use keywords "fix", "close", "resolve" in the PR description, e.g. `fix #1542`. (Ref: [closing issues using keywords](https://help.github.com/articles/closing-issues-using-keywords/))

## Generated code notice

Using AI tools is fine, as long as you own the result: you understand what the change does, why it's right, and you've checked that it works. We follow the [Slop Manifesto](https://www.slopmanifesto.com/): don't ask reviewers to spend more effort understanding a PR than went into making it. PRs that look generated and unreviewed, or that arrive in bulk, are closed without review.

## Releasing (maintainers)

Versions are never edited by hand for a release. `pom.xml` only holds the branch's version line in `<revision>`, e.g. `2.1-SNAPSHOT`; every push to `master` or `2.x` publishes that snapshot (the **CI** workflow).

To release, run the **Release** workflow from the Actions tab on the branch to release. With no input it releases the next patch of the line (after tag `2.1.7` comes `2.1.8`); you can also type the version. The workflow tags the commit, builds, tests and deploys to Maven Central (removing the tag if that fails), creates the GitHub release with generated notes and publishes the Docker image. The image is tagged `latest` only when it is the newest release overall. If only the Docker step fails, use **Re-run failed jobs** on the run.

To start a new minor or major line, change `<revision>` in `pom.xml` (e.g. to `2.2-SNAPSHOT` or `3.0-SNAPSHOT`) in a normal PR.
