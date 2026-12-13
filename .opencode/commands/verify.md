---
description: Run the appropriate MovieTime Tracker Android verification gate without editing source.
agent: qa-engineer
subagent: true
---

Verify the current MovieTime Tracker worktree. Scope: $ARGUMENTS

Do not edit files, commit or push. Inspect the current diff first. Run the relevant quick or full Gradle gate from `AGENTS.md`, run `git diff --check`, collect test/lint reports and return exact commands and exit statuses. Perform device checks only if a suitable emulator/device is connected and the user has authorized the interaction.
