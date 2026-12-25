# Improvement plan

What to improve next in Unciv-3D. Written on 25 December 2026 as a draft: the order is a proposal, and nothing in here has been started.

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
- [x] 91 tests of the renderer besides Unciv's 1096, and scripted games in 3D, 2D and hotseat

**Not done yet**
- **Every screen but the world map is still original Unciv.** Opening a city leaves the 3D world for a flat pixel map on a plain blue background.
- Rules and AI are unchanged from Unciv.

## Rules for all of this

- 2D mode, saves and mods keep working.
- Changes to the rules or the AI are optional, or go into a mod, so games stay compatible with Unciv.
- Fog of war never leaks. No bloom, no glossy materials.
- One improvement at a time: build it, look at it, play it, then commit.

## 1. City screen (first, as it is opened all the time)

- [ ] Stay in the 3D world: the camera moves to the city instead of switching to a flat map.
- [ ] Show worked tiles, yields and tiles for sale on the 3D ground, and keep them clickable.
- [ ] New look for the construction list, queue and city stats, matching the world screen.
- [ ] Make it clear why something can't be built, and what a building would bring.
- [ ] Reorder the queue by dragging.

*Done when:* a whole game can be managed without seeing the old city screen, and everything it could do still works.

## 2. One look for all screens

In order of how often they are used:

- [ ] Technology tree and policies
- [ ] Improvement, promotion and other pickers
- [ ] Diplomacy and trade
- [ ] Overview (cities, units, resources) and victory screen
- [ ] Main menu with a 3D backdrop, new game, saving and loading, options
- [ ] Civilopedia, showing the 3D models

Shared colors, panels and buttons come first, so that each screen after that is a small step.

*Done when:* no screen in a normal single-player game looks like it belongs to another game.

## 3. Easier to understand

- [ ] Greyed-out choices say what to do next. Example: on a forest tile early on, every improvement is grey, and it isn't obvious that researching Mining is the way forward. Offer "Research Mining" right there.
- [ ] Better tooltips: where a number comes from, in one hover.
- [ ] A short guided start for new players.
- [ ] Clearer end of turn: what still needs a decision, and jump to it.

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

- [ ] RTX 5060 Ti at 1440p, target 60 frames per second or more
- [ ] Windows
- [ ] A full game into the late eras: speed, readability, memory
- [ ] Battery use with the animated map
- [ ] Sounds of horses, ships, vehicles and explosions in a real game
- [ ] Mods with their own units and nations, online multiplayer
- [ ] A packaged download that runs without the source code

## Suggested order

1. City screen
2. Shared look, then technology tree, pickers and diplomacy
3. "Easier to understand", along with each screen
4. Full late-game test and a packaged download
5. AI, with its own plan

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

Research is running.

## Open questions

- Which "core things" are missed most? This list is a guess until there are more notes.
- Should gameplay stay identical to Unciv, or may this fork go its own way?
- Is Civ VI the model for the other screens too?
