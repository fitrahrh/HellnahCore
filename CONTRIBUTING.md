Contributing to HellnahCore
===========================

HellnahCore is happy you're willing to contribute to the project. We are generally
welcoming to all submitted pull requests, and following the guidelines below will
help the review and merge process go smoothly.

## Use a Personal Fork and not an Organization

Maintainers may occasionally push small updates to your pull request, such as a
quick rebase or minor adjustments before merging. Often, it is faster to resolve
small conflicts directly than going back and forth in review comments.

If you open a pull request from an organization repository, maintainers cannot
push updates to your branch. To avoid this, please submit pull requests from a
**personal fork** rather than an organization fork.

## Requirements

To build and test HellnahCore locally, you will need:

- `git`
- A Java 25 JDK (or JRE/JDK 21+ with Gradle Toolchains enabled).
  - [Adoptium](https://adoptium.net/) provides builds for Windows, macOS, and Linux.
  - HellnahCore compiles against Java 25 and uses Gradle
    [Toolchains](https://docs.gradle.org/current/userguide/toolchains.html), so Gradle
    will automatically provision JDK 25 if it is not already installed.

If you prefer building inside Docker, you can use Adoptium's
[`eclipse-temurin`](https://hub.docker.com/_/eclipse-temurin/) image:

```console
$ docker run -it -v "$(pwd)":/data -w /data --rm eclipse-temurin:25-jdk bash
root@container:/data# ./gradlew clean build
```

## Building and Testing Changes

Assuming you have already forked the repository:

1. Clone your fork to your local machine.
2. Create a dedicated feature or bugfix branch from `main`:
   `git switch -c feat/my-change`
3. Make your changes and build the plugin:
   - Linux / macOS: `./gradlew clean build`
   - Windows (PowerShell): `.\gradlew.bat clean build`
4. Verify that all automated checks in `ComplianceAuditTest` pass (`./gradlew test`).
5. Find the compiled shaded jar in `build/libs/HellnahCore-1.0.jar` and test it on a Paper `26.3+` server before submitting your pull request.

## Rebasing PRs

To keep your pull request up to date with the latest commits on `main` (assuming `origin`
is your fork and `upstream` is the main HellnahCore repository):

1. Fetch the latest changes from upstream: `git fetch upstream`
2. Switch to your branch and rebase onto `main`:
   `git switch my-branch && git rebase upstream/main`
3. Resolve any merge conflicts if prompted, then continue with `git rebase --continue`.
4. Rebuild and verify tests with `./gradlew clean build`.
5. Force push your updated branch safely: `git push --force-with-lease`

## PR Policy

We accept changes that fit HellnahCore's scope as a **Survival Core** plugin and
justify their long-term maintenance cost. Please keep pull requests focused on a
single feature, bugfix, or improvement.

For major feature proposals or architectural changes, please discuss them first on
our [Discord Server](https://discord.gg/PMvhgpTQxe) or open an issue before investing
significant time.

### Contribution Ownership and AI Assistance

Tools that generate code or text can be helpful while working on a contribution,
but they are not a substitute for the contributor. You are responsible for every
part of what you submit. Only submit changes that you understand, have personally
reviewed, and have verified to the best of your ability. You should be able to
explain why the change is needed, how it works, and what tradeoffs it makes.

Project communication, including issues, pull request descriptions, comments, and
review responses, should be written in your own words. Validate any tool output
you rely on, and be prepared to answer questions about your reasoning during review.

### Branches and Target Versions

Pull requests should target the `main` branch, which tracks active development for
**Paper 26.3+ (Java 25)**. Please avoid submitting pull requests for unsupported legacy
Minecraft versions or unrelated gameplay modes (such as OneBlock/Island systems).

## Frequently Asked Questions

### My change only edits documentation, do I still need a full build?

For documentation-only pull requests (such as updates to `README.md`, `CONTRIBUTING.md`,
or `LICENSE`), a full server test is not required. Keep commits clean and clearly
describe the documentation update in your pull request description.

### Where can I ask questions before opening a PR?

Join our [Discord Server](https://discord.gg/PMvhgpTQxe) or open a GitHub issue to
discuss ideas, report bugs, or ask questions about the codebase.

## License

By contributing to HellnahCore, you agree that your contributions will be licensed
under the **GNU General Public License v3.0**. See [LICENSE](LICENSE) for details.
