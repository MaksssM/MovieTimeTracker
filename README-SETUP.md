# OpenCode parallel-development setup for MovieTime Tracker

This is a starter configuration pack. It does not include application source changes and does not create commits or push branches.

## Compatibility check first

This pack uses the current OpenCode configuration schema shown in the official OpenCode documentation (`opencode.jsonc`, `agents`, `permissions`, `mcp.servers`). Before installing, run:

```powershell
opencode --version
opencode mcp list
```

If your installed OpenCode build still uses the older V1 configuration schema, do not paste the V2 config unchanged. Update OpenCode or adapt the config to the documentation for your installed version.

## Files in this pack

- `opencode.jsonc` — project default agent, worktree folder, approval rules and Context7/GitHub/Appium MCP entries.
- `AGENTS.md` — persistent project-specific instructions and safety rules.
- `.opencode/agents/` — coordinator, Android implementer, UI auditor, QA and code reviewer.
- `.opencode/commands/` — `/phase-plan`, `/verify`, `/review` shortcuts.
- `.github/workflows/android-ci.yml` — CI checks on pushes and pull requests.

## Install safely

1. Finish or checkpoint any in-progress implementation task first. Do not copy the pack into a worktree while an agent is actively editing the same files.
2. Create a separate tooling branch from the latest accepted phase branch, for example `chore/opencode-workflow`.
3. Check `git status` and make sure the working tree is clean before copying files.
4. Copy the pack contents into the repository root, preserving the `.opencode` and `.github` directories.
5. Review `opencode.jsonc` and each agent's permission rules before starting OpenCode.
6. Start a new OpenCode session from the repository root so `AGENTS.md` and the custom agents are loaded.
7. Use `/phase-plan <task>` to obtain a read-only plan, `/verify` for a QA pass and `/review` for a separate read-only review.
8. Test the workflow on a small, non-destructive task before using it for Phase 2 implementation.

OpenCode's default worktree location is configured as a sibling directory: `../MovieTimeTracker-worktrees`. Relative worktree paths resolve from the canonical checkout. OpenCode has native worktree create/list/remove tools and its TUI can create worktrees from the project view.

## Context7 MCP

The config includes the official remote Context7 MCP endpoint. Remote MCP servers use OAuth by default in OpenCode. Run `opencode mcp list`; if it asks for authentication, run:

```powershell
opencode mcp auth context7
```

Context7 provides current library documentation. Use it for Android Gradle Plugin, Material Components, AndroidX and Kotlin API questions; do not use it as a substitute for reading the actual project source.

## Optional GitHub MCP

The GitHub MCP entry is disabled by default to avoid exposing a large tool catalog and adding unnecessary context. If you want the agent to manage PRs/issues through MCP:

1. Create a fine-grained GitHub token restricted to this repository and only the permissions required for the intended operations.
2. Set `GITHUB_PERSONAL_ACCESS_TOKEN` in the user environment. Never write the token in `opencode.jsonc` or commit it.
3. Enable the `github` server by changing `disabled` to `false`.
4. Restart OpenCode and run `opencode mcp list`.

The ordinary Git CLI remains preferable for local branches, diffs and worktrees. GitHub MCP is optional for repository/issue/PR operations.

## Optional Appium MCP for UI automation

The Appium MCP entry is also disabled by default. It can automate Android emulators and connected devices, including screenshots, element inspection, taps and text entry. It requires Node.js, Android Studio/SDK, `ANDROID_HOME`, `adb` on `PATH`, and a configured emulator or a USB-debugging-enabled device.

On Windows, check the SDK location in Android Studio > SDK Manager. The default is often `%LOCALAPPDATA%\Android\Sdk`, but use the actual configured path. Set `ANDROID_HOME` as a user environment variable and reopen the terminal/OpenCode. Then set `disabled` to `false` for the `appium` server and run `opencode mcp list`.

Only the QA workflow should use the connected device. Do not allow agents to clear app data, uninstall the app, reset the emulator or change system settings without explicit approval. Never run multiple Appium sessions against the same device concurrently. Appium MCP's current repository and installation details are documented at https://github.com/appium/appium-mcp.

## Parallel work: important distinction

OpenCode subagents are excellent for parallel read-only analysis and independent investigations. They do not automatically prove that code edits happen in separate Git worktrees.

For concurrent code-writing:

1. Create one worktree per independent coding lane.
2. Start a separate OpenCode session with that worktree directory as its project directory.
3. Select `android-dev` as the agent in that session.
4. Give each agent explicit file ownership and acceptance criteria.
5. Do not have two agents edit shared files such as `themes.xml`, `styles.xml`, common drawable resources or shared layout components simultaneously.
6. Review and integrate one branch at a time.

Example worktree lanes for Phase 2 (only after the component contracts are agreed):

- `phase2-buttons` — button style migration;
- `phase2-ripple` — Ripple and interaction states;
- `phase2-empty-state` — reusable empty state.

Do not create these three implementation lanes until the coordinator confirms that the files and dependencies are genuinely independent.

## Android verification commands

The checked public `main` branch currently declares Java/JVM 17, compileSdk 35 and minSdk 24. Verify the active worktree's Gradle files before relying on those values.

PowerShell from the repository root:

```powershell
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest assembleDebug
.\gradlew.bat --no-daemon --console=plain testDebugUnitTest lintDebug assembleRelease
```

`connectedDebugAndroidTest` is an optional device/emulator gate, not part of the default CI job until the test suite and emulator setup are ready.

The CI workflow intentionally runs `testDebugUnitTest`, `lintDebug` and `assembleRelease`. If lint has pre-existing failures, establish and review a baseline rather than silently ignoring them or weakening lint globally.

## Notes

- `README.md` can lag behind Gradle configuration; current Gradle files are the source of truth for toolchain versions.
- No model IDs are hard-coded in these agent definitions. Subagents inherit the active parent model unless you explicitly configure a model available in your provider account.
- MCP tools use context. Keep only the servers needed for the current development phase enabled.
- The pack does not auto-commit, auto-push or auto-merge.
