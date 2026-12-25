# NoCiv

A fork of [Unciv](https://github.com/yairm210/Unciv) with a 3D world map and a new interface for desktop. Aim for the look, depth and simplicity of Civ VI.

**Current focus: a first release**, step by step in [docs/RELEASE_PLAN.md](docs/RELEASE_PLAN.md). Nothing that isn't in there.

## About this file

- Keep it brief: rules and links only. **Details always go in `docs/`**, with a link from the right section here.
- One section per kind of change. A new kind of work gets its own section and its own document.
- After finishing something, tick it off in [docs/IMPROVEMENT_PLAN.md](docs/IMPROVEMENT_PLAN.md), and update [docs/PHASES.md](docs/PHASES.md) when a phase moves on.

## Always

- 2D mode, existing saves and mods keep working.
- 3D code lives in `:renderer-3d`. `:core`, `:android` and `:web` never depend on it; keep changes to `:core` small.
- Fog of war never leaks: show only what the player may know.
- Never use or change the player's real saves and settings for testing.
- One improvement at a time: build it, look at it, test it, then commit.

## Design (current)

Details: [docs/DESIGN.md](docs/DESIGN.md)

- Reuse the shared look (`Hud3D`, `PanelShape`, `MenuFrame`, `OptionRow`) instead of styling a screen by itself.
- The new look only applies while `Hud3D.isActive`. 2D mode and other skins keep theirs.
- Gold is for headings and for what is selected or important, nothing else.
- Disabled buttons say why.
- Look at pictures of every change, also in small and upright windows and in 2D.
- New texts go into `template.properties`. Name, version and links of the app come from `AppInfo`.

## Simplicity (depth without clutter)

Details: [docs/SIMPLICITY.md](docs/SIMPLICITY.md), [plan, section 3](docs/IMPROVEMENT_PLAN.md#3-easier-to-understand)

- Depth comes from meaningful choices, not from extra clicks, hidden math or busywork.
- Show only what matters right now; put detail in a hover tooltip or one click deeper.
- Remove or merge clutter before adding new buttons, popups or options.
- Every number, modifier and disabled control should explain itself in plain words.
- Keep new mechanics easy to grasp in one turn, with automation or group orders for repetitive chores.

## 3D map and models

Details: [renderer-3d/README.md](renderer-3d/README.md)

- No bloom, no glossy materials, calm colors.
- Models and textures are generated: change the scripts in `renderer-3d/assets-src`, not the files.
- Only use assets with an open license, and list them in [docs/Credits.md](docs/Credits.md).
- Target: 60 frames per second, also on weak computers ([release plan, step 4](docs/RELEASE_PLAN.md#step-4-fast-on-weak-computers)). Compare the cost before and after larger changes.

## Sound and music

Details: [plan, section 4](docs/IMPROVEMENT_PLAN.md#4-feel)

- Real recordings with an open license only.

## Gameplay and AI (later)

Details: [plan, sections 5 and 7](docs/IMPROVEMENT_PLAN.md#5-ai-and-depth-of-play-biggest-effort-needs-its-own-plan)

- Needs its own plan before any code. Changes to the rules are optional or a mod, and the AI must be able to use them.

## Testing

Details: [docs/DESIGN.md](docs/DESIGN.md#checking-a-change), [renderer-3d/README.md](renderer-3d/README.md)

    ./gradlew :desktop:run
    ./gradlew :tests:test :renderer-3d:test :desktop:classes --parallel --continue
    ./gradlew :renderer-3d:newPlayerCheck -Pharness.args="--out=/some/dir"

## Git

- `renderer-3d` is the default branch, on `dvip1/Unciv-3D`, which is public. There is no `main`.
- Push only when asked. GitHub Actions stay off.
