---
name: release
description: Prepare a Strimma release when the user asks for one. Checks the docs and runs the end-to-end checks that the merged PRs left undone, starts the Create release PR action, then writes the release notes and the Test plan. Use when asked to make, cut or prepare a release or a release candidate.
---

# Strimma Release

The `Create release PR` action (`.github/workflows/create-release-pr.yml`) bumps `versionName`, creates a verified commit on `release/X.Y.Z` from `main` and opens a PR titled `chore(release): bump versionName to X.Y.Z`. When that PR merges, `tag-release.yml` tags `vX.Y.Z` and starts `release.yml`, which builds the signed APK and creates the GitHub Release.

The action cannot choose the version, write release notes for users or test the release. This skill does those parts and starts the action.

## Hard Rules

- **Never merge the release PR.** The user merges it.
- **Never push a tag or run `gh release create`.** Merging the release PR tags the release, and `release.yml` creates the GitHub Release.
- **Never edit `versionName` or `versionCode` by hand.** The action owns the version bump. Strimma is not on Google Play, so `versionCode` never changes.
- **Never create the release branch or PR by hand.** `tag-release.yml` tags only a PR from `release/X.Y.Z` whose title the action wrote.
- **Read every commit since the last stable release**, not only the latest one.

## 1. Find what changed

```bash
git fetch origin --tags --force
LAST_STABLE=$(git tag --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -1)
echo "Last stable release: $LAST_STABLE"
git log --oneline "${LAST_STABLE}..origin/main"
REVIEWED=$(git rev-parse origin/main)
```

`--force` lets the fetch move the rolling `nightly` tag, which `nightly.yml` replaces every night. The range starts at the last stable tag, so a release candidate covers everything since the previous stable release. The `(#N)` at the end of each squash commit title names its PR. `REVIEWED` is the commit of `main` that steps 2 to 4 cover.

Read every commit and sort it into one of these categories:

- **Feature:** a new user-facing capability
- **Fix:** a bug fix
- **Improvement:** an enhancement to an existing feature
- **Internal:** a refactor, test, CI or docs change

## 2. Choose the version

If the user named a version, use it. Otherwise base the bump on all the commits:

- **Major** (X.0.0): breaking changes or a fundamental redesign
- **Minor** (x.Y.0): new features or significant enhancements
- **Patch** (x.y.Z): bug fixes only

A single bug fix on top of several features is a minor bump. A release candidate is the target version plus `-rc.N`, where N is one higher than the newest RC tag of that version.

Show the sorted commits and the proposed version. Wait for the user's approval before you go on.

## 3. Check the docs

The action branches from `main`, so every fix must be on `main` before step 5. Every PR updates its own docs, so this step usually changes nothing.

For every user-visible change in the release, grep `docs/` for the changed feature or behaviour. A page or screenshot that no longer matches the app gets fixed in a separate PR against `main`. A user-visible feature without docs gets its docs written in the same PR. Ask the user to merge that PR before you go on.

## 4. Run what the merged PRs left untested

Every PR is tested end to end before it merges, so this step usually runs nothing. Read the Test plan of every PR merged since `$LAST_STABLE`. A PR needs a run here when its Test plan has an unchecked item. A PR also needs a run when it changes behaviour and has no checked end-to-end item. Run those checks on an emulator with the `emulator-e2e` skill, on a debug build of `REVIEWED`. Build it from a checkout of that commit, such as `git worktree add --detach ../strimma-release "$REVIEWED"`, so the checks cover the code being released.

## 5. Start the action

Check that `main` has not moved since step 1:

```bash
git fetch origin
git log --oneline "${REVIEWED}..origin/main"
```

If that lists commits, such as a docs PR from step 3, set `REVIEWED=$(git rev-parse origin/main)` first. Sort the new commits as in step 1. If they change the version choice, propose the new version and wait for the user's approval. Then run steps 3 and 4 for the new commits, on a build of the new `REVIEWED`.

Dispatch the action and take the run ID from the URL that `gh workflow run` prints:

```bash
OUT=$(gh workflow run create-release-pr.yml --ref main -f version=X.Y.Z 2>&1)
echo "$OUT"
RUN_ID=$(printf '%s' "$OUT" | grep -oE 'runs/[0-9]+' | head -1 | cut -d/ -f2)
```

If `RUN_ID` is empty, find the run with `gh run list --workflow create-release-pr.yml --event workflow_dispatch --json databaseId,createdAt`, and set `RUN_ID` to the first run created after the dispatch. Never watch an older run.

```bash
gh run watch "$RUN_ID" --exit-status
gh pr list --head release/X.Y.Z --state open --json number,url
gh api repos/psjostrom/strimma/commits/release/X.Y.Z --jq '.parents[0].sha'
```

The last command prints the commit of `main` that the action branched from. If it differs from `REVIEWED`, a PR merged while the action ran, and the version bump may rest on an older `app/build.gradle.kts`. Handle the new commits as described above, then run the action again. The second run replaces the branch and updates the PR.

If the run fails, read `gh run view "$RUN_ID" --log-failed` and report the failure to the user.

Run the action again only before you edit the PR body. A second run force-updates the branch and overwrites the body.

## 6. Write the PR body

The action fills the release notes with sorted commit titles and leaves the Test plan empty. Rewrite the body with `gh pr edit <number> --body-file <file>`. The body has two sections:

1. **Release notes**, inside a ` ```markdown ` fenced block, for end users. `release.yml` extracts this block as the GitHub Release body. Keep the heading that the action wrote, and replace its entries with entries from the step 1 list. Put each Feature under `### Added`, each Fix under `### Fixed` and each Improvement under `### Changed`. Leave out Internal commits. Each entry says what changed for the user and ends with its PR number. Never put a line that is only ` ``` ` inside the notes, because `release.yml` stops extracting at the first such line.
2. **Test plan**, outside the fence, so its checkboxes can be ticked. List each check that step 4 ran as `[x]`, with what was driven and what it showed. A check that an emulator cannot run stays `[ ]` and names what blocks it, such as a real third-party CGM app. When step 4 found no PR that needed a run, write one sentence saying that every PR in the release was checked end to end before it merged. Never write that sentence when a check is left `[ ]`.

## 7. Hand over

GitHub holds the CI run of the release PR for a maintainer's approval, because a bot opened the PR. Find the CI run for the PR's head commit, so that an older run for another commit is never approved or watched:

```bash
HEAD_SHA=$(gh pr view <number> --json headRefOid --jq .headRefOid)
gh run list --workflow ci.yml --commit "$HEAD_SHA" --json databaseId,status --jq '.[0] // empty'
```

The run appears a few seconds after the PR is opened or updated. If the list is empty, look again every 10 seconds. If no run appears within 2 minutes, stop and tell the user. Set `CI_RUN` to the run's `databaseId`. If its status is `action_required`, approve it:

```bash
gh api -X POST "repos/psjostrom/strimma/actions/runs/$CI_RUN/approve"
```

Then wait for it:

```bash
gh run watch "$CI_RUN" --exit-status
```

If CI fails, read `gh run view "$CI_RUN" --log-failed` and report the failure to the user.

Give the user the PR link and the Test plan items that are still open. Say that merging the PR tags the release and builds the APK.

If the release fixes a critical issue, ask the user whether to raise `min_version` in `update.json`. `docs/guide/auto-update.md` describes that file.
