# Phases

Where the project stands. What each phase contains in detail is in the [improvement plan](IMPROVEMENT_PLAN.md).

| Phase | What | Status |
|---|---|---|
| 1 | 3D world map: terrain, water, fog, borders, camera | Done |
| 2 | Models: units, cities, improvements, resources, wonders | Done |
| 3 | Combat animations, sounds, music | Done, small things left ([4](IMPROVEMENT_PLAN.md#4-feel)) |
| **4** | **Design: one look for all screens** | **Nearly done, see below** |
| **5** | **A first release others can build on** | **In progress, see the [release plan](RELEASE_PLAN.md)** |
| 6 | Easier to understand: tooltips, guided start | Partly done ([rules](SIMPLICITY.md), [plan](IMPROVEMENT_PLAN.md#3-easier-to-understand)) |
| 7 | Sea and trade, beginning with trade routes | Idea ([7](IMPROVEMENT_PLAN.md#7-sea-and-trade-idea-optional-rules)) |
| 8 | AI | Needs its own plan ([5](IMPROVEMENT_PLAN.md#5-ai-and-depth-of-play-biggest-effort-needs-its-own-plan)) |

What comes after phase 5 depends on what players ask for. First work on the AI and on optional rules is parked on the branch `experimental`.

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
