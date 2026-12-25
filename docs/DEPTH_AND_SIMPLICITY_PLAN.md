# Plan: Civ VI–Level Depth and Simplicity

> **Status:** Finalized (code-verified across 3 review rounds with GPT Astra 6.3 High)
> **Goal:** Make Unciv-3D feel as **deep** as Civ VI (meaningful strategic choices, spatial planning, era momentum, active trade & navies, strong AI) and as **simple** to play (predictable inputs, self-explanatory numbers, calm unified HUD, low late-game friction), while preserving 2D mode, saves, mods, fog-of-war guarantees, localization, and `:core` / `:renderer-3d` separation.
> **Relation to [PHASES.md](PHASES.md):** Project phases 1–8 track high-level milestones; the six **Implementation Stages** below provide the concrete execution order and technical gates spanning Phases 4–8.

---

## Part 1: Verified Harshness Audit — What Feels Very Harsh Right Now

Every item below has been verified directly against the `renderer-3d` codebase. Central finding: **Unciv already contains far more strategic and UI machinery than first meets the eye, but hides it behind poor discoverability, inconsistent input paths, and legacy full-screen detours.**

### P0 — Correctness & Player Trust (Fix First)

1. **Fog-of-war leakage across both renderers and tile breakdowns:**
   - [TileView.kt:188-204](../core/src/com/unciv/view/TileView.kt#L188-L204) exposes live pillage and road state, consumed by [MapSnapshot.kt:129-137](../renderer-3d/src/com/unciv/renderer3d/game/MapSnapshot.kt#L129-L137) (mixing remembered `getShownImprovement()` with live `improvementIsPillaged`, rendered as rubble in `Scenery.kt:541-542`), [TileDescription.kt:56-86](../core/src/com/unciv/ui/objectdescriptions/TileDescription.kt#L56-L86), and 2D [TileLayerMisc.kt:220-248](../core/src/com/unciv/ui/components/tilegroups/layers/TileLayerMisc.kt#L220-L248).
   - [TileStatFunctions.kt:39-50,57-69,310-316](../core/src/com/unciv/logic/map/tile/TileStatFunctions.kt#L39-L69) reads live improvements, roads, percentage calculations, and adjacent-tile bonuses on explored-but-unseen tiles. Hidden pillaging/rebuilding in fog can therefore leak information, violating [CLAUDE.md](../CLAUDE.md).
2. **Canceling online multiplayer auth can advance an unuploaded turn:**
   - In [WorldScreen.kt:634-705](../core/src/com/unciv/ui/screens/worldscreen/WorldScreen.kt#L634-L705), closing [AuthPopup.kt:45-47](../core/src/com/unciv/ui/popups/AuthPopup.kt#L45-L47) completes `authResult` with `false`, exits the retry loop without throwing, and falls through to `startNewScreenJob(gameInfoClone, autoPlay)`, advancing the local turn even though the upload never happened.
3. **Inconsistent combat execution across input paths:**
   - The Battle button ([BattleTable.kt:371-384](../core/src/com/unciv/ui/screens/worldscreen/bottombar/BattleTable.kt#L371-L384)) clears undo and refreshes consistently, while right-click attack ([WorldMapHolder.kt:259-303](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapHolder.kt#L259-L303)) returns early if `tryMovePreparingAttack` fails (leaving `worldScreen.shouldUpdate = false` even after moving) and does not clear undo consistently.
4. **Silent bugs in previews & trade counteroffers:**
   - **City tile-placement evaluation bug:** [CityScreen.kt:297-313](../core/src/com/unciv/ui/screens/cityscreen/CityScreen.kt#L297-L313) calls `getStatDiffForAlternative(setImprovement = improvement)` using the *existing* improvement against itself — usually yielding a zero diff (non-zero only when clearing pillage state at [TileImprovementFunctions.kt:322](../core/src/com/unciv/logic/map/tile/TileImprovementFunctions.kt#L322)), falsely flagging existing improvements orange as "valuable". Clicking an invalid tile silently cancels placement mode ([CityScreen.kt:535-549](../core/src/com/unciv/ui/screens/cityscreen/CityScreen.kt#L535-L549)).
   - **Combat preview hides city defense modifiers:** [BattleTable.kt:236-251](../core/src/com/unciv/ui/screens/worldscreen/bottombar/BattleTable.kt#L236-L251) passes `listOf()` for city defense modifiers even though [BattleDamage.kt:59-63,284-286](../core/src/com/unciv/logic/battle/BattleDamage.kt#L59-L63) applies them, and also forecasts unavailable attacks from the current tile.
   - **Trade counteroffer dead removal bug:** [TradeAutomation.kt:122-168](../core/src/com/unciv/logic/automation/civilization/TradeAutomation.kt#L122-L168) collects removable gold offers in `toRemove`, never removes them from `counterofferAsks`, and adds all `counterofferAsks.keys` back into the counteroffer.

### P1 — Everyday Friction, Hidden Depth & Inconsistent Consequences

5. **Opaque top-bar numbers & buried explanations:**
   - [WorldScreenTopBarStats.kt](../core/src/com/unciv/ui/screens/worldscreen/topbar/WorldScreenTopBarStats.kt) has **zero hover tooltips** on Gold, Science, Happiness, Culture, and Faith — clicking yanks you out of the 3D map, and clicking Happiness misleadingly opens `EmpireOverviewCategories.Resources`.
   - [BasicTileInfo.kt:86-102](../core/src/com/unciv/ui/components/widgets/BasicTileInfo.kt#L86-L102) has click-to-open yield breakdowns and defense bonuses, but lacks hover access, contextual movement cost for the selected unit, and accurate percentage accounting.
6. **City screen hides consequential actions & misleads on queue timing:**
   - Stat icons silently change city focus ([CityStatsTable.kt:468-488](../core/src/com/unciv/ui/screens/cityscreen/CityStatsTable.kt#L468-L488)); specialist assignment disappears at zero free population and silently flips manual allocation ([SpecialistAllocationTable.kt:82-107](../core/src/com/unciv/ui/screens/cityscreen/SpecialistAllocationTable.kt#L82-L107)); bulk tile buying lives in a context menu and partial failures only log to debug ([CityScreenTileTable.kt:148-166](../core/src/com/unciv/ui/screens/cityscreen/CityScreenTileTable.kt#L148-L166)).
   - [CityProductionPanel.kt:175-178,358-365,433-438](../core/src/com/unciv/ui/screens/cityscreen/CityProductionPanel.kt#L433-L438) drops fractional/percentage effects in summaries, shows individual item turns instead of cumulative queue completion, and excludes tile-creating buildings from prerequisite auto-queueing (which also requires atomic placement/cancellation support in [CityConstructions.kt:1008-1016](../core/src/com/unciv/logic/city/CityConstructions.kt#L1008-L1016) and [CityView.kt:227-232](../core/src/com/unciv/view/CityView.kt#L227-L232)).
7. **Group movement exists, but is hidden and fails silently partway through:**
   - Shift-click multi-selection ([UnitTable.kt:282](../core/src/com/unciv/ui/screens/worldscreen/unit/UnitTable.kt#L282)) and escort movement ([UnitMovement.kt:92-99](../core/src/com/unciv/logic/map/mapunit/movement/UnitMovement.kt#L92-L99)) exist, but right-click moves only the first unit ([WorldMapHolder.kt:297-299](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapHolder.kt#L297-L299)), sequential movement aborts all remaining units when one fails to advance ([WorldMapHolder.kt:333-385](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapHolder.kt#L333-L385)), each unit records a separate undo checkpoint, and there is no formation-aware destination spreading.
8. **Competing turn-decision queues & modal interruptions:**
   - Automatic popups interrupt before the turn button updates ([WorldScreen.kt:485-525](../core/src/com/unciv/ui/screens/worldscreen/WorldScreen.kt#L485-L525)), [NextTurnAction.kt](../core/src/com/unciv/ui/screens/worldscreen/status/NextTurnAction.kt) exposes only one blocker at a time, and [NextTurnMenu.kt:21-34](../core/src/com/unciv/ui/screens/worldscreen/status/NextTurnMenu.kt#L21-L34) can bypass most pending decisions.
9. **Fragmented HUD, screen whiplash & inconsistent chrome:**
   - World screen scatters floating clusters (`TechPolicyDiplomacyButtons`, top-center `TutorialTaskTable` whose cramped fallback overlaps buttons, draggable `TileInfoTable`).
   - Secondary screens (`PickerPane`, `DiplomacyScreen`, `EmpireOverviewScreen`, `VictoryScreen`, `CivilopediaScreen`, `EspionageScreen`) still use old Unciv layouts (`PickerPane` puts Close at bottom-left instead of top-right and squeezes descriptions into `150f`).
   - `UnitActionsTable.kt` (`showAsIcons`) already has tooltips, keybinds, and blocked reasons, but lacks visual grouping (primary tactical vs secondary/destructive) and relies on the `isDisabled = false` hack (`UnitActionsTable.kt:172-194`) to keep upgrade menus reachable.
   - `MainMenuScreen.kt` still renders a flat 2D map behind the 3D menu (note: Quick Start already exists at `MainMenuScreen.kt:184,430-442`, while `NewGameScreen.kt:139-229` uses late, serial popup validation instead of inline field errors).
10. **Other inconsistent entry points & 3D ergonomics:**
    - **Espionage differs by entry point:** List view warns about broken diplomatic promises; map movement uses different eligibility checks and moves directly ([EspionageScreen.kt:390-405](../core/src/com/unciv/ui/screens/espionage/EspionageScreen.kt#L390-L405), [OverlayButtonData.kt:188-200](../core/src/com/unciv/ui/screens/worldscreen/worldmap/OverlayButtonData.kt#L188-L200)).
    - **Victory milestones** look like clickable colored buttons with no action ([Victory.kt:194-199](../core/src/com/unciv/models/ruleset/Victory.kt#L194-L199)); broken Civilopedia mod links fail silently ([CivilopediaScreen.kt:246-266](../core/src/com/unciv/ui/screens/civilopediascreen/CivilopediaScreen.kt#L246-L266)).
    - **Trade negotiation** forces modal gold-entry popups (`OfferColumnsTable.kt`) and turn-delay ping-pong instead of an explicit on-demand suggestion.
    - **3D input & readability:** Modded units without 3D models bypass flag collision spreading and hit targets ([WorldMapProjection3D.kt:403-434,503-524](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapProjection3D.kt#L403-L434)); wheel zoom anchors viewport center instead of cursor tile ([ZoomableScrollPane.kt:137-157,272-277](../core/src/com/unciv/ui/components/widgets/ZoomableScrollPane.kt#L137-L157)); hill relief and explored-fog contrast need live visual verification at 3 zoom levels ([TerrainField.kt:121-137](../renderer-3d/src/com/unciv/renderer3d/terrain/TerrainField.kt#L121-L137), [common.glsl:55-58](../renderer-3d/resources/shaders3d/common.glsl#L55-L58)).

### P2 — Strategic Depth & AI Measurement Gaps vs. Civ VI

11. **Limited spatial planning & naval/trade stakes:** Unciv has adjacency/placement primitives (Moai, `CreatesOneImprovement`, harbor blockades in `CapitalConnectionsFinder.kt:95`), but trade routes are invisible capital links, leaving navies with few economic targets to escort or raid, and city layouts with narrow terrain-adjacency puzzles.
12. **Flat era pacing:** Without Civ VI–style research/policy boosts or a crisp turn recap, mid-game turns can feel passive between wars.
13. **AI measurement & heuristic gaps:** [Simulation.kt:98-115](../core/src/com/unciv/logic/simulation/Simulation.kt#L98-L115) shuffles player order and resets `seed = 0` every run, and [GameStarter.kt:32-48,575](../core/src/com/unciv/logic/GameStarter.kt#L32-L48) generates random game IDs (which [GameContext.kt:121-147](../core/src/com/unciv/models/ruleset/unique/GameContext.kt#L121-L147) mixes into gameplay randomness) — preventing deterministic A/B AI testing. Concrete AI heuristic weaknesses sit in production conversion, road cleanup, Great Person timing, gold purchasing, diplomacy offers/denunciations, multi-front defense, and strategic-resource trade valuation.

---

## Part 2: Refined Plan — Civ VI Depth & Simplicity (Sequenced & Gated)

### Architecture & Compatibility Rules (Common Gate for Every Stage)
- **Strict `:core` / `:renderer-3d` boundary:** All gameplay rules, fog-of-war visibility, trade legality, AI decisions, and turn-recap capture live in `:core`. `:renderer-3d` consumes only sanitized viewer-safe data via [WorldMapRenderer3D.kt](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapRenderer3D.kt). Renderer availability never alters game rules, trade offers, or AI strength.
- **UI gating & localization:** `Hud3D.isActive` (3D map + default skin) and `MenuFrame` size thresholds (`1000x600`, stricter for New Game) remain strictly enforced. Every new UI string goes into `template.properties` and must pass `TranslationTests` ([CLAUDE.md:29-30](../CLAUDE.md#L29-L30)).
- **Compatibility boundary (resolving [IMPROVEMENT_PLAN.md:42](IMPROVEMENT_PLAN.md#L42)):**
  - *Universal fixes:* Correctness/bug fixes only (fog leaks, auth-cancel bug, combat/espionage/group-order consistency, `CityScreen` placement comparison, `BattleTable` city defense modifiers, `TradeAutomation` dead `toRemove`).
  - *Optional AI heuristics:* Strategic AI & trade valuation improvements (preserving mod `AiWillBuyAt` overrides) live behind an optional AI setting / expansion profile and must pass paired-seed simulation benchmarks.
  - *Optional depth rules:* Expansion mechanics live in one cohesive optional expansion ("Unciv-3D Expanded") so classic Civ V games stay unchanged.
- **Persistence, fog, 2D & performance gate:** Every persistent mechanic requires tests for old-save loading, JSON round-trip serialization, `GameInfo.clone()`, undo checkpoints, multiplayer sync, missing-mod handling, viewer-safe fog invariance, 2D presentation, and real GPU-inclusive 1440p frame timing (`p95 <= 16.7 ms` on late-game maps, beyond `LateGame.kt`'s draw-suppressed CPU loop).

---

### Stage 1: Correctness, Player Trust & Measurement Baselines (P0)
*Fix silent betrayals of trust and build deterministic measurement rigs before changing UX or rules.*

1. **One Viewer-Safe Tile Presentation Model (Close All Fog Leaks):**
   - Separate authoritative gameplay tile queries from viewer-safe presentation queries in `:core`.
   - Route `TileView` presentation getters, `TileDescription.kt`, 2D `TileLayerMisc.kt`, 2D road edges ([TileLayerFeatures.kt:35-39](../core/src/com/unciv/ui/components/tilegroups/layers/TileLayerFeatures.kt#L35-L39)), pillaged terrain artwork ([TileLayerTerrain.kt:55-58](../core/src/com/unciv/ui/components/tilegroups/layers/TileLayerTerrain.kt#L55-L58)), defensive bonuses ([Tile.kt:645-657](../core/src/com/unciv/logic/map/tile/Tile.kt#L645-L657)), 3D `MapSnapshot.kt`, and explored-tile `TileStatFunctions` (including percentage and adjacent-tile bonuses) through the viewer-safe model so unseen pillaging, road changes, or neighbor changes never leak.
   - Add hidden-mutation invariance tests in both `:tests` and `MapSnapshotTest`, explicitly covering 2D road edges, pillaged terrain art, defensive bonuses, and spectator-selected AI perspectives (where AI viewers currently bypass remembered improvements at [Tile.kt:398-400](../core/src/com/unciv/logic/map/tile/Tile.kt#L398-L400)).
2. **Fix Online Multiplayer Auth-Cancel Turn Advance:**
   - In `WorldScreen.kt:634-705`, treat closed/cancelled `AuthPopup` (`false`) as a failed upload (preserve original turn, set `failedUpload = true`, never fall through to `startNewScreenJob`).
3. **Unify Combat, Espionage & Group-Order Execution:**
   - Unify `BattleTable` attacks and right-click map attacks into one execution path (consistent undo clearing, `shouldUpdate` refresh, and movement-preparation handling).
   - Unify `EspionageScreen` list moves and map-overlay spy moves through one shared validation & diplomatic-promise warning path.
   - Fix `WorldMapHolder.moveUnitToTargetTile` + right-click dispatch: honor all `selectedUnits`, record one grouped undo checkpoint, continue remaining units if one cannot advance, and report stranded units clearly.
4. **Fix Preview & Counteroffer Bugs (Strictly Correctness Only):**
   - Fix `CityScreen.isExistingImprovementValuable` (compare `improvementToPlace`, not existing `improvement`), preserve placement mode with a clear reason notice on invalid tile clicks.
   - Show city defense modifiers in `BattleTable` and avoid forecasting unreachable attacks from the current tile.
   - Fix `TradeAutomation.kt:122-168` to actually remove `toRemove` entries from `counterofferAsks` before assembling the counteroffer. *(Valuation repricing moves to Track AI below.)*
5. **Fix 3D Modded-Unit Clicks & Build Deterministic Baselines:**
   - Route model-less modded unit flags through `MapLabels` collision spreading and `WorldMapProjection3D` hit targets; add cursor-anchored wheel zoom (`ZoomableScrollPane`).
   - **Deterministic AI Benchmark Harness:** Extend `Simulation.kt` to generate each starting `GameInfo` once and restore independent snapshots (serialized round-trip + initialized transients) rather than relying on shallow `GameInfo.clone()`, which shares `gameParameters` ([GameInfo.kt:220-244](../core/src/com/unciv/logic/GameInfo.kt#L220-L244)) and mutable `neutralRoads` ([Civilization.kt:349](../core/src/com/unciv/logic/civilization/Civilization.kt#L349)). Preserve `gameId` and seat order, seed unseeded gameplay randomness (including [AirInterception.kt:51](../core/src/com/unciv/logic/battle/AirInterception.kt#L51)), verify identical normalized gameplay-state replays on baseline-vs-baseline runs before comparing AI variants, and persist the optional AI toggle per game (`GameParameters`) for multiplayer consistency.
   - **Real 1440p GPU Frame-Time Baseline + Visual Readability Check:** Add a GPU-inclusive 1440p frame-time capture alongside `LateGame.kt`, and visually inspect 3D hill relief and explored-fog contrast across forests, snow, farms, and crowded armies at 3 zoom levels.

**Exit criteria:** All P0 bugs have regression tests; baseline-vs-baseline simulation replays are bit/outcome-identical; 1440p GPU frame-time baseline and hill/fog screenshot audit recorded.

> **Stage 1 Measured Baseline (2560×1440, Mesa GL 4.6, 40 cities / 222 units / 4,880 tiles, `--late` GPU-inclusive `glFinish`):**
> - **Near:** `p50 = 10.18 ms`, `p95 = 11.48 ms` (393 draw calls, 1,623k triangles)
> - **Middle:** `p50 = 11.57 ms`, `p95 = 12.93 ms` (661 draw calls, 2,000k triangles)
> - **Far:** `p50 = 10.96 ms`, `p95 = 12.21 ms` (1,087 draw calls, 2,375k triangles)
> - **Visual Audit (`--late` 3-zoom + `--hud` explored-fog captures):** Unexplored parchment, muted explored fog, and live-sight tiles separate cleanly; hill relief reads well at near/middle zoom and slightly flattens on farmed grassland at far zoom; `--hud` at 1100×800 shows duplicate notifications piling up and validates the overflow-safe top bar plan for Stage 2.

---

### Parallel Track AI (Optional AI Workstream — Runs Alongside Stages 2–4 Once Stage 1 Baselines Exist)
*Gated behind an optional AI improvement toggle (and enabled in the optional expansion), with every change A/B-tested on paired cloned starts in the Stage 1 simulator.*

| Target | Code Location & Concrete Scope |
|---|---|
| **Production conversion vs weak builds** | [ConstructionAutomation.kt:127-138](../core/src/com/unciv/logic/automation/city/ConstructionAutomation.kt#L127-L138): choose Wealth/Research conversion over low-value filler buildings/units. |
| **Road cleanup & stable planning** | [RoadBetweenCitiesAutomation.kt:54-55,161](../core/src/com/unciv/logic/automation/unit/RoadBetweenCitiesAutomation.kt#L54-L55): stabilize pathing independent of worker position, rely on coastal harbors instead of redundant roads, and remove obsolete roads. |
| **Great Person timing & caps** | [CivilianUnitAutomation.kt:100-112,157](../core/src/com/unciv/logic/automation/unit/CivilianUnitAutomation.kt#L100-L112): save Great Scientists/Writers for peak mid/late value, route Great Merchants to best city-states, and cap Great General spam. |
| **Gold reserves & purposeful purchasing** | [UseGoldAutomation.kt:182-196](../core/src/com/unciv/logic/automation/civilization/UseGoldAutomation.kt#L182-L196): replace rough gold-spending heuristics with threat-aware upgrades, emergency defense, and high-ROI infrastructure/CS investment. |
| **Diplomacy offers & denouncement weight** | [DiplomacyAutomation.kt:479,638](../core/src/com/unciv/logic/automation/civilization/DiplomacyAutomation.kt#L479): include gold offers in diplomatic deals and weigh alliance/trade fallout before denouncing. |
| **Multi-front defense & targeting** | [MotivationToAttackAutomation.kt:58-61](../core/src/com/unciv/logic/automation/civilization/MotivationToAttackAutomation.kt#L58-L61) + unit/war automation: improve combined-arms targeting (siege + escort + naval cover) alongside the existing `-20` per-war penalty. |
| **Trade valuation smoothing** | [TradeEvaluation.kt:204-226](../core/src/com/unciv/logic/trade/TradeEvaluation.kt#L204-L226): smooth the hard `<= 2` / flat-`50` strategic-resource valuation cliff while strictly preserving mod-defined `AiWillBuyAt` overrides. |

**Exit criteria per AI change:** Measured win-rate / victory-diversity / survival / turn-time improvement on paired cloned seeds with zero regression on classic benchmarks.

---

### Stage 2: Accurate Explanations & Responsive Calm HUD (Simplicity Core)
*Make existing depth immediately legible on the 3D map with an explicit, width-safe layout.*

1. **Top-Bar Hover Breakdowns & Unified Tile Inspector:**
   - Add itemized hover tooltips to Gold, Science, Happiness, Culture, Faith, and Strategic Resources in `WorldScreenTopBarStats` / `WorldScreenTopBarResources` (and fix Happiness click to open Stats/Happiness instead of Resources).
   - Upgrade `BasicTileInfo` / `TileInfoTable` into one progressive-disclosure Tile Inspector powered by Stage 1's viewer-safe model: hover reveals accurate yield breakdown (including percentage accounting), defense bonus, and — when a unit is selected — contextual movement cost from that unit's tile; click pins/expands detail.
2. **Fix City Screen Clarity & Queue Mechanics:**
   - Make city focus toggles visually obvious (not hidden behind raw stat icons); keep specialist controls visible (with disabled reasons) at 0 free population and never silently flip manual mode; expose bulk tile buying with user-facing partial-failure feedback.
   - Show cumulative queue completion turns and fractional/percentage effects in `CityProductionPanel`.
   - Support tile-creating buildings in prerequisite auto-queueing with atomic tile-reservation & queue-cancellation cleanup in `CityConstructions.kt:1008-1016` and `CityView.kt:227-232`.
3. **Responsive Two-Sided World Screen HUD (Reconciling [PHASES.md:27](PHASES.md#L27) & [HudLayout3D.kt:9-16](../core/src/com/unciv/ui/screens/worldscreen/hud3d/HudLayout3D.kt#L9-L16)):**
   - **Canonical Layout Decision:** Keep the proven two-sided desktop layout established in `HudLayout3D.kt:9-16` (and update `PHASES.md:27` wording so the repo has one consistent spec):
     - **Top Bar (width-budgeted, height-safe):** Keep Civ/Menu, Stats, Resources, and Overview in the bar; compact secondary screen buttons (`Policies`, `Diplomacy`, `Espionage`, `Undo`, `Civilopedia`, plus spectator `Fog of War` control when spectating) fit cleanly into the bar at wide desktop resolutions (sized to fit inside `slimHeight = 42f`) and **automatically collapse into a labeled overflow menu** whenever measured widths + padding would exceed `stage.width` (preventing `updateSlimLayout` overflow at `1000x600`, `1280x720`, crowded resources, long translations, or unit-supply warnings). Retain the existing multi-row fallback ([WorldScreenTopBar.kt:115-140](../core/src/com/unciv/ui/screens/worldscreen/topbar/WorldScreenTopBar.kt#L115-L140)) whenever even collapsed controls cannot fit on one row.
     - **Left Edge (nothing floating):** Active Research strip at top-left; Minimap + docked Tile Inspector at bottom-left (no detached draggable tile box in 3D; contextual tutorial tips docked cleanly without overlapping buttons).
     - **Right Edge:** Readable, deduplicated Notification feed (keeping legible text and grouping duplicates — no mystery icon-only circles) above the bottom-right **Turn + Unit Dock**, with explicit reserved clearance for the Battle Forecast (`BattleTable`).
   - Group `UnitActionsTable` 3D icons into **Primary tactical** vs **Secondary/Manage** rows and replace the `isDisabled = false` upgrade hack with a clean disabled-with-context-menu mechanism.
   - Add explicit `1000x600` and `1280x720` crowded-resource captures to [GameHarness.kt:457-497](../renderer-3d/test/com/unciv/renderer3d/dev/GameHarness.kt#L457-L497).

**Exit criteria:** Every top-bar stat, tile, city queue, and combat forecast explains itself accurately on hover; zero HUD overflow/collision in `1000x600`, `1280x720`, 1440p, upright, crowded-resource, spectator, and `--2d` harness captures; `TranslationTests` passes.

---

### Stage 3: Unified Turn Flow, Low-Friction Decisions & Group Orders
*Cut clicks, eliminate modal interruptions, and make late-game turns smooth.*

1. **Single Turn-Decision Model:**
   - Classify turn items once in `:core` into **Mandatory blockers** (trade response, free GP), **Deferrable decisions** (city production, tech, policy, idle units, spies), and **Informational recap**.
   - Drive both the Turn Button + expandable **Turn Checklist** (click any pending item directly) and `NextTurnMenu` from this single model. Stop informational popups from interrupting before the HUD updates.
2. **Bounded, Viewer-Safe Turn Recap (Recap by Default, Replay on Demand):**
   - Capture a bounded list of strictly viewer-safe events during turn processing on the clone (validating full viewer visibility — never leaking unseen endpoints from partial-visibility attack history).
   - Show a compact dismissible **Turn Recap** at turn start; clicking an entry pans smoothly on demand (no forced automatic camera pans). Preserve existing ruleset-driven tutorial events.
3. **Reliable Group & Escort Orders:**
   - Surface Shift-click multi-selection in `UnitTable` (selected count + roster pills), add formation-aware destination spreading so grouped moves fan into valid adjacent hexes instead of colliding on one tile, and preview planned destinations before confirming.
4. **Inline Setup Validation & Actionable Milestones:**
   - Replace serial popups in `NewGameScreen` with inline validation next to offending fields (keeping Main Menu Quick Start intact).
   - Wire incomplete `VictoryScreen` milestones to open the relevant screen/overview, and display a clear message on broken Civilopedia mod links.

**Exit criteria:** One unified turn checklist, zero surprise informational popups, working formation-aware group orders, and fog-safe turn recap verified in tests and harness runs.

---

### Stage 4: Contextual Pickers, Fair-Deal Assistant & Remaining Phase 4 Screens
*Finish "one look for all screens" while keeping map-bound choices on the map.*

1. **Shared Contextual Drawer Pattern:**
   - Create one reusable side/docked drawer following `Hud3D` / `MenuFrame` rules (falling back cleanly in 2D and narrow windows) so `if (Hud3D.isActive)` stops scattering across screens.
   - **Worker Improvement Drawer:** Reuses existing `ImprovementPickerScreen` logic (yield diff, maintenance, research shortcut, and **existing** one-click terrain removal + build at [ImprovementPickerScreen.kt:63-75,368-369](../core/src/com/unciv/ui/screens/pickerscreens/ImprovementPickerScreen.kt#L63-L75), surfaced much more prominently) right beside the 3D map, with live tile yield preview.
   - **Promotion Drawer + Full Tree Toggle:** Compact drawer showing immediately pickable promotions beside the unit, with a 1-click toggle to the full `PromotionTree` for planning, ambiguous multi-step paths, and modded promotion trees.
2. **Diplomacy & Negotiation Upgrade (`MenuFrame`):**
   - Redesign `DiplomacyScreen` & `TradeTable` into a clean 2-column layout with inline gold +/- controls (removing modal `AskNumberPopup` friction) and exposed existing modifier deltas & per-turn decay ([DiplomacyTurnManager.kt:295-312](../core/src/com/unciv/logic/civilization/diplomacy/DiplomacyTurnManager.kt#L295-L312)).
   - Add an explicit **"Suggest Fair Deal"** button in single-player vs AI (default on; disabled in multiplayer/strict rules): proposes a balanced counter-adjustment via `TradeEvaluation` without exposing raw internal valuation numbers, preserving normal submission and revalidation.
3. **Remaining Phase 4 Screens (`MenuFrame`):**
   - Unify `TechPickerScreen` (add search/filter + clearer prerequisite/queue hints on top of existing path-queueing), `PolicyPickerScreen`, `EmpireOverviewScreen`, `VictoryScreen`, `EspionageScreen`, and `CivilopediaScreen`.
   - *Deferred to later polish:* 3D rotating diorama behind `MainMenuScreen` and 3D model viewport in `CivilopediaScreen`.

**Exit criteria:** All Phase 4 screens pass `--menus`, `--hud`, `--city`, `--screens`, `--reasons`, `--2d`, `1000x600`, `1280x720`, upright harness checks, and `TranslationTests`.

---

### Stage 5: Optional Expansion — Slice 1 (Spatial Adjacency & Curated Tech Boosts)
*First depth slice, delivered as one cohesive optional expansion ("Unciv-3D Expanded") backed by minimal, well-tested `:core` primitives where needed.*

1. **Spatial Planning via Adjacency First (Side-Effect-Free Net Multi-Tile Previews):**
   - Build terrain-synergy bonuses for improvements, Wonders, and coastal sites using Unciv's existing adjacency and `CreatesOneImprovement` uniques.
   - **Required `:core` preview support:** Because [TileView.kt:264-280](../core/src/com/unciv/view/TileView.kt#L264-L280) evaluates only the changed tile and a cloned tile retains its original map and owning city ([Tile.kt:114-120,230-235](../core/src/com/unciv/logic/map/tile/Tile.kt#L230-L235)), add a **side-effect-free hypothetical tile lookup** for neighbor evaluation ([TileStatFunctions.kt:310-316](../core/src/com/unciv/logic/map/tile/TileStatFunctions.kt#L310-L316)) that substitutes the proposed improvement consistently without mutating authoritative state. Wire the resulting net yield delta (target tile + affected neighbors) into city/worker placement previews and AI tile valuation.
   - *Playtest gate:* Verify players make meaningfully different placement decisions before ever designing a multi-building district subsystem.
2. **Curated Tech Boosts (Eurekas) — Explicit Engine Contract (Tech-Only for Slice 1):**
   - **Scope decision:** Commit Slice 1 to **Tech Boosts only**; defer target-specific Policy cost discounts because [PolicyManager.kt:235-269](../core/src/com/unciv/logic/civilization/managers/PolicyManager.kt#L235-L269) uses a shared culture pool and global adoption cost.
   - **What already exists:** Named tech percentage boosts ([UniqueType.kt:939](../core/src/com/unciv/models/ruleset/unique/UniqueType.kt#L939), [UniqueTriggerActivation.kt:894-919](../core/src/com/unciv/models/ruleset/unique/UniqueTriggerActivation.kt#L894-L919)), city founding & improvement triggers ([UniqueType.kt:1019-1020](../core/src/com/unciv/models/ruleset/unique/UniqueType.kt#L1019-L1020)), and owned improved tile counts ([Countables.kt:358-366](../core/src/com/unciv/models/ruleset/unique/Countables.kt#L358-L366)).
   - **Minimal `:core` additions required (preserving existing repeatable mod triggers):**
     1. Generic camp-clearing trigger hook in [MapUnit.kt:1100-1138](../core/src/com/unciv/logic/map/mapunit/MapUnit.kt#L1100-L1138).
     2. Persisted, deep-cloned **once-per-tech boost tracker** for Eureka-tagged boosts (leaving existing repeatable mod triggers untouched): off-queue boosts bank progress without bypassing prerequisites; boosting the currently researched tech triggers immediate `TechManager.updateResearchProgress()` ([TechManager.kt:316-323](../core/src/com/unciv/logic/civilization/managers/TechManager.kt#L316-L323)) and completes through existing overflow logic.
     3. Both human UI and AI research selection ([NextTurnAutomation.kt:244-262](../core/src/com/unciv/logic/automation/civilization/NextTurnAutomation.kt#L244-L262)) account for banked progress when calculating turns remaining and choosing techs.
     4. Ruleset-derived 1-line boost hints displayed directly in Tech tooltips + Turn Recap entry when triggered.
   - Curated non-circular Civ V examples: settling on coast -> *Sailing*; clearing a barbarian camp -> *Bronze Working*; improving 3 tiles -> *Masonry* / *Construction* (never circular like Inca Slinger -> Archery).

**Exit criteria:** Full persistence/clone/undo/multiplayer/missing-mod/2D tests pass; paired-seed AI plays the expansion cleanly without regression; `TranslationTests` passes.

---

### Stage 6: Optional Expansion — Slice 2 (Automated Raidable Trade Routes & Naval Stakes)
*Highest depth-per-complexity Civ VI addition — built on an explicit `:core` + 2D + 3D contract, AI-first and performance-budgeted.*

1. **Minimal Engine Contract (Abstract Route Entities — No 1UPT Unit-Slot Jams):**
   - **Core state & lifecycle:** Ruleset-enabled, serialized `TradeRouteManager` on `Civilization` storing stable route IDs, origin/destination city IDs, domain (`Land` / `Sea`), cached hex path, progress, remaining duration, and computed yields; deep-cloned via [Civilization.kt:323-374,993-1024](../core/src/com/unciv/logic/civilization/Civilization.kt#L323-L374), with **foreign-city references resolved after all civilizations initialize** ([GameInfo.kt:831-836,892-895](../core/src/com/unciv/logic/GameInfo.kt#L831-L836)). Explicitly revalidate city ownership on load and turn boundaries because captured cities retain their IDs ([CityConquestFunctions.kt:315-325](../core/src/com/unciv/logic/city/managers/CityConquestFunctions.kt#L315-L325)).
   - **Deterministic simulation & yield accounting:** Define one single owner-turn settlement point in [TurnManager.kt:283-341](../core/src/com/unciv/logic/civilization/managers/TurnManager.kt#L283-L341); keep trade-route income strictly separate from existing capital-connection income ([CityStats.kt:462](../core/src/com/unciv/logic/city/CityStats.kt#L462)); recompute derived yields on save restoration without double-paying. Handle turn advancement, plunder eligibility during war (granting gold/pillage reward to raiding units on the route's current tile), escort/warship protection, port blockade effects, and clean invalidation/renewal on city capture, razing, or war declaration. Abstract route entities avoid unit-stacking conflicts while still interacting physically with tiles.
   - **UI:** One clean destination-picker drawer/panel showing exact Gold / Food / Production / Science yields and route safety/duration.
   - **2D presentation:** Viewer-filtered route segments and active caravan/cargo-ship markers rendered through [TileGroup.kt:50-73](../core/src/com/unciv/ui/components/tilegroups/TileGroup.kt#L50-L73).
   - **3D presentation:** Immutable, strictly viewer-safe visible route segments and vehicle positions passed through [WorldMapRenderer3D.kt:25-35,81-82](../core/src/com/unciv/ui/screens/worldscreen/worldmap/WorldMapRenderer3D.kt#L25-L35) — cleared on viewer/game changes, animated from logical route state without per-frame pathfinding, and **never** exposing hidden endpoints or interpolating across unseen tiles.
2. **AI Competence First:**
   - Teach AI to pick profitable/safe destinations, defend/escort sea lanes during war, and raid exposed enemy trade routes — proven in paired-seed `Simulation` tournaments before expanding scope.
3. **Explicitly Deferred (Parked Until Stages 5–6 Pass Real Playtests & Profiling):**
   - Multi-building Districts/Quarters, Policy-card deck swapping, Golden Age dedications, privateers & new ship classes, embarked transport redesign, dynamic commodity markets, mercenaries, replacement grievance systems, and river boats.

**Exit criteria:**
- **Persistence & compatibility:** Old-save loading, JSON round-trip, `clone()`, undo, multiplayer sync, missing-mod handling, and 2D route rendering all tested.
- **Fog safety:** Hidden-endpoint and unseen-segment invariance tests pass in both 2D and 3D.
- **AI competence:** Paired-seed AI tournament shows AI actively uses, protects, and raids routes without victory-balance or turn-time regression.
- **Performance:** Real GPU-inclusive 1440p late-game frame timing stays `p95 <= 16.7 ms` with active trade routes on map.

---

### Summary of Resolved Design Decisions
1. **Rules divergence:** One cohesive optional expansion ("Unciv-3D Expanded"); classic Unciv stays unchanged.
2. **Spatial planning:** Adjacency + net multi-tile yield previews on existing primitives first; prove impact before any district subsystem.
3. **Fair deal assistant:** On by default in single-player vs AI as an explicit suggestion (preserving submission/revalidation and hiding raw internal valuations); off in multiplayer/strict mode.
4. **Replay & performance:** Viewer-safe Turn Recap by default + on-demand pan (no forced camera pans); abstract trade routes animated from logical state; GPU-inclusive 1440p `p95 <= 16.7 ms` gate.
5. **HUD layout:** Keep the two-sided `HudLayout3D` architecture with a responsive, overflow-safe Top Bar and update `docs/PHASES.md:27` so the repo has one canonical spec.
6. **AI boundary:** Universal bugfixes in Stage 1; optional heuristic & valuation upgrades in Track AI measured via cloned-start deterministic simulations.

---

### Cross-Stage Audit Log (Claude Opus 5.6 Medium — Stages 1–4)

After Stage 4 (`351a7aff7`), a read-only theory & implementation audit by **Claude Opus 5.6 Medium** reported **0 P0s, 5 P1s, and P2 items** to remediate before Track AI, Stage 5, and Stage 6:

- **P1-1 (Movement range & turn estimate mismatch):** `GroupMovementPlanner.viewerSafeStepCost` re-implemented `MovementCost` without last-movement-point entry, `ignoresTerrainCost`, double movement, rough-terrain penalty, railroads, road speed, embarking/disembarking, or enemy territory penalties. **Fix:** Unify all movement costs in `MovementCost` with `viewerSafe: Boolean = false` and drive `GroupMovementPlanner`, `WorldMapTileUpdater`, and `TileInfoTable` from that single model.
- **P1-2 (Distant moves lose "Move here" button):** `GroupMovementPlanner` capped search at 600 nodes (`MAX_PREVIEW_SEARCH_NODES`), returning `null` around 20 tiles while `canReach` remained true. **Fix:** Replace capped A* with full-map turn-by-turn viewer-safe pathing matching `UnitMovement.getShortestPath`.
- **P1-3 (Visible attacker reported as "Unknown" on lethal hit):** `Battle.postBattleNotifications` checked `attackerTile in defenderCiv.viewableTiles` after `takeDamage()` removed the killed lone defender's sight. **Fix:** Snapshot `attackerVisibleToDefender` before damage is applied and pass it through notifications and improvement-destruction hooks.
- **P1-4 (Turn Recap replays abandoned timeline on reload & drops mid-turn alerts):** `TurnRecapSessionCache` keyed on `(gameId, turn, civID)` without clearing on save reload, and deleted `popupAlerts` on cache hits. **Fix:** Key cache by `WeakHashMap<GameInfo, ...>` instance identity + `(turn, civID)` and never mutate alerts on cache hits.
- **P1-5 (Hidden enemies named in combat text):** `AirInterception.kt` (`:160,164,261,262`) and `Battle.kt` (`:843` withdrawal, `:867` destroyed improvement) redacted icons but leaked unseen unit names in notification text. **Fix:** Redact unseen unit names consistently in all combat/interception notification text.
- **P2 Remediations:**
  - Eliminate Tech / Wonder / Golden Age duplication in Turn Recap by matching existing localized notifications; provide a dismissible popup fallback when `TurnRecapTable.reopen()` runs in a narrow `<180px` layout.
  - Unify `TileInfoTable` movement cost with `MovementCost(..., viewerSafe = true)` and display `"All remaining movement"` for `>= 100f`.
  - Move Spy current-city rejection from `Spy.canMoveTo` (which broke AI `EspionageAutomation`) into UI-only `SpyView.canMoveTo`.
  - Soften `TradeFairDealAssistant` with a fair buffer above the AI's exact reservation limit so one click does not oracle the hidden floor/ceiling.
  - Add missing `Undo` key to `template.properties` and remove synthetic untranslated recap strings.
  - *Note on pre-existing upstream fog model:* Terrain feature chopping and city-size changes in fog (plus remembering fogged road/pillage state) predate this plan; full per-civ terrain/city fog snapshots are tracked separately so save sizes stay bounded, while all new systems strictly honor viewer-safe boundaries.
