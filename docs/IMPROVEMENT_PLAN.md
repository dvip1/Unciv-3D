# Improvement plan

All ideas for Unciv-3D, in detail. What is being done now is in the [release plan](RELEASE_PLAN.md). The order and what is being worked on are in [Phases](PHASES.md), how things should look in [Design](DESIGN.md). Written on 25 December 2026 as a draft: sections 1 and 2 are nearly done, 3 is in progress, the others have not been started.

## Completed so far

**3D world map**
- [x] Continuous terrain with hills, mountains, rivers, coasts and animated water; forests, jungles and grass; parchment for unexplored land and faded colors for explored land out of sight
- [x] Borders, movement range, paths and arrows that follow the ground
- [x] Wrapping maps, clicks, dragging and undo; the classic 2D map can be switched back on at any time
- [x] Camera rotation, with a compass on the minimap
- [x] Light and haze by region, cloud shadows, gulls, chimney smoke

**Models** (all original, made by the scripts in `renderer-3d/assets-src`)
- [x] All units of the base game, 28 of them unique units with a look of their own
- [x] Improvements, roads, railroads, natural wonders, 33 resources, fallout
- [x] Cities that grow in 4 steps, change through 7 styles by era, differ by region, and have walls and harbors
- [x] 38 world wonders beside their city

**Combat, sound and music**
- [x] Attacks by kind of weapon, projectiles, smoke, explosions, falling figures, sinking ships; optional fast combat
- [x] Ambience of the landscape in view, sounds for movement and impacts, all from CC0 recordings
- [x] Ten public domain piano tracks from the renaissance era on

**Interface**
- [x] New look for the world screen: top bar, unit panel, minimap, notifications
- [x] Fewer and smaller icons where a model shows the same; unit flags and city labels keep apart
- [x] Options for quality (low to ultra), animation, fast combat and icons

**Speed and testing**
- [x] Normal view at 1440p on a Radeon 860M laptop: 12.5 ms per frame, about 80 frames per second, on the small test map
- [x] About 30 frames per second while nothing happens, none when the window is in the background
- [x] 91 tests of the renderer besides Unciv's 1114, and scripted games in 3D, 2D and hotseat

**Not done yet**
- Rules and AI are Unciv's, except for this: AI players drop from a trade offer what they meant to drop, buildings can be queued behind one they need, and messages, yields and defense shown to a player leave out what is out of sight.

## Rules for all of this

- 2D mode, saves and mods keep working.
- Changes to the rules or the AI are optional, or go into a mod, so games stay compatible with Unciv.
- Fog of war never leaks. No bloom, no glossy materials.
- One improvement at a time: build it, look at it, play it, then commit.

## 1. City screen

- [x] Stay in the 3D world: the camera moves to the city instead of switching to a flat map.
- [x] Show worked tiles, yields and tiles for sale on the 3D ground, and keep them clickable.
- [x] New look for the construction list, queue and city stats, matching the world screen.
- [x] Make it clear why something can't be built, and what a building would bring.
- [x] Reorder the queue by dragging.
- [x] Queue a building behind one that it needs, for example a University behind a Library.

*Done when:* a whole game can be managed without seeing the old city screen, and everything it could do still works.

## 2. One look for all screens

In order of how often they are used:

- [x] Technology tree and policies
- [x] Improvement, promotion and other pickers
- [x] Diplomacy and trade
- [x] Overview (cities, units, resources) and victory screen
- [x] Options: pages at the left, aligned rows with explanations, search, reset per page; everything sorted anew
- [x] Pause menu, saving and loading, new game and main menu in the same frame: close at the top right, main button at the bottom right. Small windows, upright ones and the 2D mode keep the old arrangement.
- [x] Game screen: small commands in the top bar, panels at both sides, nothing floating
- [ ] Main menu with a 3D backdrop: the menu is new, but the old flat map is still behind it
- [ ] Civilopedia, showing the 3D models: the layout is done, the models are not in it

- [x] Shared colors, panels, buttons, check boxes, lists and sliders

*Done when:* no screen in a normal single-player game looks like it belongs to another game.

## 3. Easier to understand

- [x] Greyed-out buttons say why. For improvements there is a button right there to research what is missing, or to remove the forest first. Some rarely used ones are left: map editor, mod manager.
- [ ] Better tooltips: where a number comes from, in one hover. Done for the top bar and tiles.
- [ ] A short guided start for new players.
- [x] Orders for a group of units: move together, keep formation (Shift and click).
- [ ] Show why other leaders like or hate you, and what led to a war.
- [ ] Replay what the others did during their turn, on the 3D map ([proposed for Unciv](https://github.com/yairm210/Unciv/discussions/15951)).
- [x] Clearer end of turn: what still needs a decision, and jump to it. Also a recap at the start of a turn.

## 4. Feel

- [ ] Button and queue sounds. These are Unciv's own; adding a unit to the queue uses the promotion sound. Replacements are easy to swap in, low priority.
- [ ] Moments worth noticing: founding a city, finishing a wonder, a new era, declaring war, winning.
- [ ] Music for the ancient to medieval eras, if something fitting with an open license turns up.
- [ ] Readability check of the 3D map: hills and explored land out of sight, a common complaint about Civ VI.
- [ ] Terrain transitions and cliffs, left over from the last session.

## 5. AI and depth of play (biggest effort, needs its own plan)

Collect examples from real games first, then pick. The code itself marks weak spots in:

- [ ] War: judging several enemies at once, choosing targets, bringing siege units and escorts.
- [ ] Workers and roads: roads that are no longer needed, coastal connections.
- [ ] Great people: saving them for the right moment, too many great generals.
- [ ] Diplomacy: consequences of denouncing, better offers.
- [ ] Spending gold sensibly.

Measure each change by letting AI players play many games against the old version.

## 6. Still to be tested

- [x] RTX 5060 Ti on Fedora: played without trouble, not measured yet
- [ ] Weak computers and Windows ([release plan, step 4](RELEASE_PLAN.md#step-4-fast-on-weak-computers))
- [ ] A full game into the late eras: speed, readability, memory
- [ ] Battery use with the animated map
- [ ] Sounds of horses, ships, vehicles and explosions in a real game, and whether piano music fits
- [ ] Is it clear that the resource button at the minimap looks switched off in 3D, as the icons are small there?
- [ ] Mods with their own units and nations, online multiplayer
- [ ] A packaged download that runs without the source code

## 7. Sea and trade (idea, optional rules)

Each step should be fun without the next one, and the AI must be able to use it.

1. Trade routes with caravans and cargo ships that are visible, earn good money and can be raided.
2. A reason for navies: escorts, pirates, blockades, vulnerable transports. Then more kinds of ships.
3. Things worth spending gold on, a market with changing prices.
4. Banking: loans, interest, investments.
5. Boats on rivers, as a project of its own.

## Notes from playing

Add whatever feels missing, slow or clumsy, with the turn or a screenshot if possible.

- Buttons and queueing sound artificial (25 December, not urgent)
- The improvement screen seemed broken because everything was grey (25 December, see 3)

From other Civilization games (Civ VI), to look into for this one:

- Too few warships compared with land armies, which are really good
- Banking and trading matter too little as a way to earn money
- No boats on rivers

## What players dislike about Civ VI

Researched on 25 December 2026, mostly on CivFanatics and Steam. Reddit could not be reached. The order is a judgement, not a survey, and the linked threads are small samples.

**The three points above**

- **Weak navies: widely shared** ([2017](https://forums.civfanatics.com/threads/610378/), [2021](https://steamcommunity.com/app/289070/discussions/0/3046104336677386821), [2024](https://forums.civfanatics.com/threads/690681/)). Land units cross the sea too safely, few cities lie at the coast, and the AI ignores the sea. *Idea:* give ships something to protect or raid first (sea trade, helpless transports, blockades), then add more ships.
- **Trade and banking: some demand, opinions differ** ([2017](https://forums.civfanatics.com/threads/625211/)). Winning by "most gold" is seen as dull; cornering markets, debt or buying out rivals sound better. Hardly anybody asks for loans. Best received was Civ V: Brave New World, where trade routes were [the main source of gold](https://www.pcgamer.com/civilization-v-brave-new-world-review) and being hated could ruin an economy. *Idea:* trade routes that can be seen and raided, then a market, then loans.
- **Boats on rivers: few ask for it in Civ VI** ([2018](https://forums.civfanatics.com/threads/638690/)), **but the idea is liked in Civ VII** ([2025](https://forums.civfanatics.com/threads/696790/)), where rivers are criticized as too short and of little use. *Idea:* only with long rivers that reach the sea and matter for trade.

**Other complaints**

| Complaint | Sources | What to learn from it |
|---|---|---|
| The AI can't fight or take walled cities | [2019](https://forums.civfanatics.com/threads/643636/), [2020](https://forums.civfanatics.com/threads/664289/) | Add nothing the AI can't use |
| The late game is long and already decided | [2021](https://forums.civfanatics.com/threads/667370/), [2023](https://forums.civfanatics.com/threads/685294/) | Automate, orders for many at once, end won games sooner |
| The interface hides information | [most used mods](https://steamcommunity.com/workshop/browse/?appid=289070&browsesort=totaluniquesubscribers&section=readytouseitems): the first 7 are interface or planning aids | Cheapest win: build these in |
| World Congress feels random | [2019](https://forums.civfanatics.com/threads/648658/) | Let players propose what is voted on |
| Religion means moving crowds of units | [2019](https://forums.civfanatics.com/threads/651385/), [2021](https://forums.civfanatics.com/threads/666703/) | Fewer units, more passive spread |
| Units block each other, much clicking | [2019](https://forums.civfanatics.com/threads/646374/), [2021](https://forums.civfanatics.com/threads/673033/) | Move groups, swap places |
| Leaders like or hate you for odd reasons | [2020](https://forums.civfanatics.com/threads/664289/) | Show reasons |
| Map hard to read: faint hills, parchment that looks like land | [2016](https://forums.civfanatics.com/threads/600464/), [2020](https://forums.civfanatics.com/threads/665096/) | **Concerns our 3D map:** hills obvious at a glance, enough contrast out of sight |

**Loved, and worth borrowing:** cities that spread over the map (the look, not the management), city-states, unique great people, and an interesting decision on most turns ([2022](https://forums.civfanatics.com/threads/680808/)).

## What players dislike about Unciv

Researched on 25 December 2026, mostly from Unciv's GitHub issues and itch.io. Reddit could not be reached and Google Play only in excerpts. GitHub mostly shows what modders and people reporting bugs care about, so only the first few are well supported.

| Complaint | Sources | In Unciv today | For this fork |
|---|---|---|---|
| Parts of Civ V are missing | [#4697](https://github.com/yairm210/Unciv/issues/4697) (most reactions of all issues) | Nearly complete for Gods & Kings | Leave to Unciv, and take over its updates |
| The AI is weak at war | [#9085](https://github.com/yairm210/Unciv/issues/9085), [#16264](https://github.com/yairm210/Unciv/issues/16264) | Partly fixed; others call the AI well tuned | Section 5 |
| Late game: too many units to move one by one | [#6522](https://github.com/yairm210/Unciv/issues/6522) | Automation and escorts, no orders for groups | Section 3 |
| Slow turns on large maps | [#5435](https://github.com/yairm210/Unciv/issues/5435) | Already optimized a lot | Measure in the late-game test |
| Diplomacy seems erratic, war right after peace | [#10809](https://github.com/yairm210/Unciv/issues/10809), [#11380](https://github.com/yairm210/Unciv/issues/11380) | Partly misleading messages | Show reasons, section 3 |
| Trading with the AI is slow, no "what do you want for this?" | [#1925](https://github.com/yairm210/Unciv/issues/1925), [#9954](https://github.com/yairm210/Unciv/issues/9954) | Declined on principle | Could be an option here |
| City screen and queue | [#3137](https://github.com/yairm210/Unciv/issues/3137), [#10477](https://github.com/yairm210/Unciv/issues/10477) | No dragging; a building can't be queued behind one it needs | Section 1 |
| Feels like a phone app: big buttons, many clicks | [#2824](https://github.com/yairm210/Unciv/issues/2824), [#8304](https://github.com/yairm210/Unciv/issues/8304) | Partly | Section 2 |
| Greyed-out buttons don't say why, confusing tutorial | [#7002](https://github.com/yairm210/Unciv/issues/7002) | A clear proposal was invited | Section 3 |
| Automated workers walk into danger | [#10701](https://github.com/yairm210/Unciv/issues/10701) | Not planned | Section 5 |
| Science wins most games between AIs | [#15448](https://github.com/yairm210/Unciv/issues/15448), [#12407](https://github.com/yairm210/Unciv/issues/12407) | Open to debate | Section 5 |
| Multiplayer | [#8817](https://github.com/yairm210/Unciv/issues/8817), [#4178](https://github.com/yairm210/Unciv/issues/4178) | Weak, cheating is possible | Not now |

**The three points above, in Unciv**

- **Navy:** raised, but rarely. Without unique units there are about 12 warships and 36 land combat units. Transport ships were declined ([#14131](https://github.com/yairm210/Unciv/issues/14131)). The naval AI was improved in the last weeks. Civ V players say the same as those of Civ VI: ships matter little because there is no sea trade to fight over.
- **Trade and banking:** nobody was found asking for banks or loans. "Trade routes" are only connections between a city and the capital that pay by themselves. One player finds gold too plentiful late in the game, so new income needs new things to spend it on. The mod [RekMOD](https://github.com/ravignir/RekMOD) has caravans and cargo ships: study it first.
- **Boats on rivers:** a small wish of modders ([#3242](https://github.com/yairm210/Unciv/issues/3242)). Rivers run between tiles, so this needs either river tiles or units that travel along edges.

So these three are ideas of our own rather than common requests. Unciv itself would probably point them to mods.

**Praised, and not to be lost:** close to Civ V, free, small, runs on weak computers, many mods, frequent updates, simple and clear graphics. So 2D and low quality stay first-class.

## Open questions

- Which "core things" are missed most? This list is a guess until there are more notes.
- Should gameplay stay identical to Unciv, or may this fork go its own way?
- Is Civ VI the model for the other screens too?
