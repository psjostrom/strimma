# Contributing to Strimma

Strimma is a medical app, so reliability is non-negotiable. Every contribution, no matter how small, is held to that standard.

## Quick Start

```bash
git clone https://github.com/psjostrom/strimma.git
cd strimma
git config core.hooksPath .githooks
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

**Requirements:** Java 21 (Zulu recommended) and the Android SDK version that `compileSdk` in `app/build.gradle.kts` names. Tests run on the JVM with Robolectric, so they need no emulator.

## Project Rules

[`AGENTS.md`](AGENTS.md) holds the architecture, the conventions and the testing rules. Coding agents read the same file, so it applies whether or not you use one. `CLAUDE.md` is a symlink to it.

The repo layout outside the app code:

```
app/src/test/   Unit and integration tests (JVM, Robolectric)
config/detekt/  Static analysis config
scripts/        Emulator, screenshot and release helpers
.github/        CI, issue templates, PR template
docs/           User documentation, published at strimma.org
```

## Adding a Data Source

Data sources are the most natural contribution point. Each source is a receiver or follower class plus a value in the `GlucoseSource` enum.

1. Add a value to `GlucoseSource` in `data/GlucoseSource.kt`, with label and description strings.
2. Create the class that gets the data. A broadcast receiver goes in `receiver/`, and `XdripBroadcastReceiver` is the simplest complete example. A polling follower goes in `network/`, and `LibreLinkUpFollower` is the example. Convert values to mg/dL and validate them with `GlucoseReading.isValidSgv`.
3. In `StrimmaService`, start and stop the new class where the existing sources start and stop.
4. Write tests for valid data, invalid data, out-of-range values and edge cases. `GlucoseParserTest.kt` shows the pattern.
5. Add a page under `docs/data-sources/` and link it in `mkdocs.yml`.

## Quality Gates

### Local hooks

The local hooks catch signing issues before a commit, and they reject a push that contains unsigned or unverifiable commits. Set them up once:

```bash
git config core.hooksPath .githooks
```

### CI

`.github/workflows/ci.yml` runs on every PR, and a PR merges only when CI passes. Run the Gradle checks and the build locally before you push:

```bash
./gradlew testDebugUnitTest lintDebug detekt assembleDebug
```

Do not disable lint or Detekt rules, and do not edit their baselines, to make code pass. If a rule flags your code, fix the code.

## Pull Request Process

1. Fork the repo and create a feature branch.
2. Make your changes with tests.
3. Run `./gradlew testDebugUnitTest lintDebug detekt assembleDebug` locally.
4. Test every behaviour change on a real device or an emulator before you open the PR. On an emulator, `scripts/emulator-bg.sh` feeds fake readings, and the `emulator-e2e` skill in `.claude/skills/` describes the steps.
5. For every user-visible change, update the pages in `docs/` that describe it. Retake each screenshot that no longer matches the app with `scripts/capture_doc_screenshot.py`. `AGENTS.md` describes this gate in full.
6. Open a PR against `main` and fill out the template checklist honestly.

### PR requirements

- **Signed commits** (GPG or SSH)
- **Linear history** (squash or rebase merge only)
- **All CI checks pass**
- **All review conversations resolved**

## Filing Issues

Use the issue templates:

- **Bug report.** Include the device, Android version, Strimma version, data source and steps to reproduce. Attach the debug log if you can (Settings > Debug Log > Share).
- **Feature request.** Describe the problem it solves and the alternatives you've considered.

## What Makes a Good Contribution

- **Bug fixes with tests.** Write a failing test first, then fix the bug.
- **New data sources.** Follow the steps above.
- **Test coverage.** Tests for untested paths are welcome.
- **Documentation.** If something confused you during setup, improve this guide.

## What to Avoid

- Drive-by refactors outside the scope of your PR
- Disabling lint or Detekt rules
- Changes to Nightscout data formats or endpoints without discussion
- Behaviour changes without a test on a real device or an emulator
- Large PRs that mix several concerns

## License

By contributing, you agree that your contributions will be licensed under the [GNU General Public License v3.0](LICENSE).
