# MovieTime Tracker — instructions for coding agents

## Project identity

- This is a native Android application written in Kotlin.
- The UI is primarily Android XML layouts + ViewBinding + Material Components. Do not introduce Jetpack Compose for UI redesign tasks unless the user explicitly approves an architectural change.
- Architecture: MVVM + Repository + Hilt.
- Local persistence: Room. Networking: Retrofit/OkHttp and TMDB. Firebase social features are optional and the Google Services plugin is applied only when `app/google-services.json` exists.
- The project uses Android resources for themes, colors, dimensions, styles, drawables and layouts. Follow the existing resource conventions.
- The current public `main` checkout was inspected with AGP 9.3.1, Kotlin 2.4.10, Gradle wrapper 9.6.1, JDK/JVM target 17, compileSdk 35 and minSdk 24. The checked-out branch's Gradle files are authoritative: verify them before relying on these numbers.

## Source of truth

Before changing code, inspect the current branch and the actual implementation. Do not treat old README badges or earlier agent reports as more authoritative than the current Gradle files and source.

For UI redesign work, read `docs/UI_REDESIGN_CONCEPT.md` and preserve its phase boundaries. The accepted work so far is represented by the user's Git history and must not be recreated or reverted.

## Git and worktree policy

- Never work directly on `main` for implementation tasks.
- Start from the latest user-accepted phase branch/commit. Verify `git status`, current branch and parent commit first.
- Keep each independent code-writing task in its own Git worktree and branch.
- Never let two code-writing agents modify the same worktree or overlapping shared files at the same time.
- Read-only auditors/reviewers may inspect a worktree, but must not edit it.
- Before integration, compare each branch's diff with its declared task scope. Integrate one branch at a time and resolve conflicts deliberately.
- Never run `git commit`, `git push`, merge, rebase, reset, clean, cherry-pick or delete a worktree without the user's explicit approval.
- Never discard, reset, overwrite or stage unrelated user changes. If unexpected changes exist, stop and report them.
- Do not claim that a branch is clean or pushed unless Git confirms it.

## Parallel work rules

- Use subagents in parallel primarily for independent analysis: UI audit, test planning, and review.
- For parallel code implementation, create separate Git worktrees and start a separate OpenCode session in each worktree. A child subagent session is not, by itself, proof that it has a separate Git worktree.
- Establish shared component contracts and file ownership before parallel implementation.
- Only one agent should own a shared file such as `themes.xml`, `styles.xml`, a common `dimens.xml`, or a shared component layout at a time.
- Do not run concurrent Gradle builds against the same checkout. Prefer one QA owner for the final integrated verification.

## Android build and verification

Run commands from the repository root. On Windows PowerShell:

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
.\gradlew.bat lintDebug
.\gradlew.bat assembleRelease
```

Recommended quick gate:

```powershell
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug
```

Recommended full local gate:

```powershell
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest lintDebug assembleRelease
```

Only run `connectedDebugAndroidTest` when a configured emulator or connected device is available and the task exists. Before using an unfamiliar Gradle task, verify it with `.\gradlew.bat tasks --all`.

For every task:

1. Run `git diff --check`.
2. Run the relevant unit tests/build/lint checks.
3. Report exact commands and exit status.
4. Distinguish build success from real device/emulator visual verification.
5. Do not claim a screenshot or device check happened unless the screenshot/device evidence exists.

Do not automatically fix unrelated baseline lint warnings or tests. Report them separately.

## Protected local configuration and secrets

- Treat `local.properties`, `key.properties`, keystore files (`*.jks`, `*.keystore`), `google-services.json`, API keys and signing credentials as sensitive.
- Do not print their contents, copy them into reports, modify them, stage them or commit them.
- Do not commit local machine paths or secrets to project instructions or CI.
- The app has a TMDB placeholder fallback in the checked public branch, and Firebase configuration is optional; re-check the current branch before assuming this remains true.

## UI-specific rules

- Preserve the visual concept “Monochrome + Posters 2.0”.
- Do not change business logic, navigation, Room, repositories, Hilt, Firebase or network behavior during UI-only phases.
- Reuse the accepted theme/color tokens and design tokens before introducing new ones.
- Check both light and dark themes for UI resource changes.
- Preserve text scaling, long movie/series titles, touch target sizes, TalkBack descriptions and existing interactions.
- Use screenshots from the same device, density, font scale and theme for before/after comparisons.

## Required task report

Every implementation task must end with:

- branch and base commit;
- changed files and concise change summary;
- confirmation that changes stayed within scope;
- commands/tests run and results;
- device/emulator screenshots or an explicit statement that visual verification was not possible;
- unresolved issues;
- final `git status`.

Do not commit or push unless explicitly asked.
