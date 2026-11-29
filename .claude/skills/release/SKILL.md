---
name: release
description: Prepare and tag a Strimma release -- checks commit history, determines version bump, updates versionName in app/build.gradle.kts, creates release branch and PR
disable-model-invocation: true
---

# Strimma Release

Prepare a release for the Strimma Android app. This is a mechanical process -- follow every step.

## Context

- Strimma is an Android CGM companion app (Kotlin, Jetpack Compose)
- Version lives in `app/build.gradle.kts` as `versionName` (line ~41)
- CI builds a signed APK and creates a GitHub Release when a `v*` tag is pushed
- Branch protection requires PRs to merge into `main`

## Hard Rules

- **NEVER bump versionCode.** Strimma is not on Google Play. Only bump `versionName`.
- **NEVER use `gh release create`.** CI does this automatically when a version tag is pushed (`.github/workflows/release.yml`).
- **NEVER assume the latest commit is all that changed.** Always check the full commit log since the last tag.

## Process

### 1. Determine what changed

```bash
LAST_TAG=$(git tag --sort=-v:refname | grep '^v' | grep -v '\-rc\.' | head -1)
echo "Last release: $LAST_TAG"
git log ${LAST_TAG}..main --oneline
```

Read every commit. Categorize each as:
- **Feature** -- new user-facing capability
- **Fix** -- bug fix
- **Improvement** -- enhancement to existing feature
- **Internal** -- refactor, test, CI, docs

### 2. Determine version bump

Based on ALL commits (not just the latest):
- **Major** (1.0.0): Breaking changes, fundamental redesign
- **Minor** (0.X.0): New features or significant enhancements present
- **Patch** (0.0.X): Bug fixes only, zero new features

A single bug fix on top of multiple features is a **minor** bump, not a patch.

Present the categorized commits and proposed version. Wait for approval before proceeding.

### 3. Check docs staleness

Check docs for staleness against the release changes:

```bash
git diff --name-only ${LAST_TAG}..main -- docs/
```

For every user-visible change in the release, grep `docs/` for references to the changed feature or behavior. Update affected docs, and retake every screenshot that no longer matches the app.

### 4. Run what the merged PRs left untested

Every PR is tested end to end before it merges, so this step usually runs nothing. Read the Test plan of every PR merged since `${LAST_TAG}`. A PR needs a run here when its Test plan has an unchecked item. A PR also needs a run when it changes behaviour and has no checked end-to-end item. Run those checks on an emulator against `main`, with the `emulator-e2e` skill.

The release PR's Test plan lists only the checks this step ran, each as `[x]` with what was driven and what it showed. A check that an emulator cannot run stays `[ ]` and names what blocks it, such as a real third-party CGM app. When nothing needed a run, the Test plan lists no checks from this step.

### 5. Update versionName

Edit `app/build.gradle.kts` line ~41:
- Change `versionName = "X.Y.Z"` to the new version (no `v` prefix)
- Do NOT touch `versionCode` (line ~40)

### 6. Create release branch and PR

```bash
git checkout -b release/X.Y.Z
git add app/build.gradle.kts
```

Commit and push. Create a PR with two distinct sections:

1. Inside a ` ```markdown ` fenced block: release notes only, for end users. CI extracts this block as the GitHub Release body. Without the block, CI falls back to notes generated from PR titles.
2. Outside the fence: testing plan and release checklist. Checkboxes inside the fence render as code and cannot be ticked.

For a prerelease (`-rc.*` or `-beta.*`), CI prepends `**Test plan & verification:** [#PR](url)` to the release notes. Do not add that line yourself.

Example:

````markdown
```markdown
## vX.Y.Z

### Added
- User-facing release note.
```

## Testing

- [ ] CI passes
- [ ] Merge PR
- [ ] Tag from main: `git tag -a vX.Y.Z -m "vX.Y.Z" && git push origin vX.Y.Z`
````

### 7. After merge

Remind the user to tag from main:
```bash
git checkout main && git pull
git tag -a vX.Y.Z -m "vX.Y.Z"
git push origin vX.Y.Z
```

CI will build the signed APK and create the GitHub Release from the fenced release notes.
