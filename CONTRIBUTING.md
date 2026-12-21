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

## Breaking changes

A change is breaking when someone who upgrades can get a different result, a failing build or a
compile error without changing anything on their side. That includes: a different verdict for
the same two documents (also a changed default of a configuration property), changed or removed
CLI options, Maven plugin parameters or public Java API, and changed output of a renderer that
others parse.

If your pull request is breaking:

- Add the `breaking-change` label. If you cannot set labels, say in the description that the
  change is breaking and a maintainer adds it. Labelled pull requests are listed under "Breaking
  changes" in the release notes.
- Add an entry to [MIGRATION.md](MIGRATION.md) under the heading of its area, in the same form
  as the existing ones (what changed, who is affected, what to do), and a row in the table at the
  top of the version section.
- Breaking changes go to `master` (the next major version), not to a maintenance branch.

## Labels

The release notes are grouped by pull request label. Give a pull request one of these, or say in
the description which applies if you cannot set labels:

- `enhancement` for a new feature or an improvement (listed under "Features");
- `bug` for a fix (listed under "Fixes");
- `dependencies` for a dependency update made by hand (Dependabot sets it on its own);
- `breaking-change` as described above, in addition to whichever of the three applies.

Anything else (build, CI, documentation, tests) needs no label and is listed under "Other changes".

## Generated code notice

Using AI tools is fine, as long as you own the result: you understand what the change does, why it's right, and you've checked that it works. We follow the [Slop Manifesto](https://www.slopmanifesto.com/): don't ask reviewers to spend more effort understanding a PR than went into making it. PRs that look generated and unreviewed, or that arrive in bulk, are closed without review.
