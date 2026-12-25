# Improvement plan

What to improve next in Unciv-3D. Written on 25 December 2026 as a draft: the order is a proposal, and nothing in here has been started.

## Where we are

- The world map is in 3D: terrain, cities, units, wonders, combat, sound, camera rotation, quality settings.
- The world screen (top bar, unit panel, minimap, notifications) has the new look.
- **Every other screen is still original Unciv.** Opening a city leaves the 3D world for a flat pixel map on a plain blue background.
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

## Open questions

- Which "core things" are missed most? This list is a guess until there are more notes.
- Should gameplay stay identical to Unciv, or may this fork go its own way?
- Is Civ VI the model for the other screens too?
