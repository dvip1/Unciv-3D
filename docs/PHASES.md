# Phases

Where the project stands. What each phase contains in detail is in the [improvement plan](IMPROVEMENT_PLAN.md).

| Phase | What | Status |
|---|---|---|
| 1 | 3D world map: terrain, water, fog, borders, camera | Done |
| 2 | Models: units, cities, improvements, resources, wonders | Done |
| 3 | Combat animations, sounds, music | Done, small things left ([4](IMPROVEMENT_PLAN.md#4-feel)) |
| **4** | **Design: one look for all screens** | **In progress** |
| 5 | Easier to understand: tooltips, group orders, end of turn | Started ([rules](SIMPLICITY.md), [plan](IMPROVEMENT_PLAN.md#3-easier-to-understand), [detailed plan](DEPTH_AND_SIMPLICITY_PLAN.md)) |
| 6 | Late-game test, other computers, a packaged download | Not started ([6](IMPROVEMENT_PLAN.md#6-still-to-be-tested)) |
| 7 | Sea and trade, beginning with trade routes | Idea ([7](IMPROVEMENT_PLAN.md#7-sea-and-trade-idea-optional-rules), [stages 5–6](DEPTH_AND_SIMPLICITY_PLAN.md#stage-5-optional-expansion--slice-1-spatial-adjacency--curated-tech-boosts)) |
| 8 | AI | Needs its own plan ([5](IMPROVEMENT_PLAN.md#5-ai-and-depth-of-play-biggest-effort-needs-its-own-plan), [track AI](DEPTH_AND_SIMPLICITY_PLAN.md#parallel-track-ai-optional-ai-workstream--runs-alongside-stages-24-once-stage-1-baselines-exist)) |

The order from phase 5 on is a proposal. For the concrete six-stage execution sequence spanning phases 4–8 (correctness baselines, HUD/explanations, turn flow, pickers/screens, and optional depth slices), see [DEPTH_AND_SIMPLICITY_PLAN.md](DEPTH_AND_SIMPLICITY_PLAN.md).

## Phase 4: design

How things should look is in [Design](DESIGN.md).

- [x] Shared colors, panels, buttons and lists
- [x] City screen inside the 3D world
- [x] Quick fixes on the game screen: readable notifications, gold only where it matters
- [x] Options
- [x] Pause menu, saving and loading, new game, main menu
- [x] Game screen: responsive two-sided HUD (`HudLayout3D`), compact top bar with overflow for small commands, nothing floating
- [ ] The 3D map behind the main menu
- [x] Technology tree and policies
- [x] Improvement, promotion and other pickers
- [x] Diplomacy and trade
- [x] Overview and victory screen
- [ ] Civilopedia with the 3D models (`MenuFrame` layout done; 3D model viewport deferred)
