# Overnight work

## Polish session

**Status:** FINISHED, 2026-12-25 07:02 to 07:55 IST, branch `claude/polish`. All six tasks are done, except for terrain transitions and cliffs in task 6.

**Look at first:** `docs/polish/cities.jpg`, `combat.jpg`, `late-game.jpg` and `regions.jpg`. Then play with 3D on and default settings: let the map stand still for a moment, zoom in on a city, attack something, and try "Fast combat animations on the 3D map".

**Tested**
- `:renderer-3d:test` 91 tests (77 before), `:tests:test` 1096 (1092 before, 25 skipped as before), 0 failures. `:desktop:classes` builds.
- Scripted games in 3D, `--2d` and `--hotseat`: 0 failures. `--late`: 0 failures, last run before task 6.
- Before and after pictures of every visual change, at least two rounds for cities, combat and light.

Two tests of cities were changed along with the new layout: gate pieces may stand in the gate, and "houses stay when a town grows" asks for 80% instead of 70% but no longer counts the trees at the edge.

**Not tested**
- Any real graphics card, so nothing is known about speed or smoothness.
- The cap of 30 frames per second in a running game: software rendering only reaches about 2. The logic is covered by `FramePacerTest`, and the harness shows that no frames are drawn without focus, behind another screen or with the setting off.
- A really minimized window (there is no window manager here; losing the focus was simulated), Windows and macOS, and fast combat in a running game (only the timeline has a test).

**Needs a human: measure on a laptop with a graphics card**
1. Idle animation, now on by default: GPU load, fan and battery with the map standing still, setting on and off.
2. Combat smoke: up to 4 texture reads per pixel instead of 1, denser and larger clouds. Attack with artillery and rockets, fully zoomed in.
3. Light by region: one more texture read for every pixel, two over jungles.
4. Moving the map fast in a crowded late game: both shadow maps are drawn each frame then, which is about 2.5 to 3.5 million triangles (estimated). Standing still it is 1.5 to 2.05 million, so the fully zoomed out view is slightly above the limit of 2 million.
5. Shadows of trees swaying in the wind are now redrawn every fourth frame while nothing else happens. Do they look jerky?
6. The resource button at the minimap now looks switched off by default in 3D, as icons are small there. Is that clear to players?

**Still open from the night before:** is piano music right for this game, and are cloud shadows worth their cost?

**What changed**

- **1. Living map by default**: new setting "Animate the 3D map" (Options > Display), on by default and independent of "Continuous rendering". Idle movement, banners, gulls, smoke and water get about 30 frames per second, by time (`FramePacer`), while nothing else needs frames. Input, camera, moves and attacks still run at full rate. No frames without focus, when minimized, behind another screen, or with the setting off; the harness counts them.

- **2. Less uniform cities**: every city has an outline of its own, main streets that meet its roads and harbour, a paved square in the middle, houses of different sizes along winding lanes (modern ones: a grid that lies differently in every city, with suburbs), and gardens, small fields and trees around. Walls consist of parts now, so they follow the outline and have gates where the main streets are, and make way for wonders. All lots are laid out for the largest size, so growing only adds. Coast, rivers and slopes limit the outline. Pictures: `docs/polish/cities.jpg`. Tests: closed walls, clear streets, outlines that are no circles, houses stay when a town grows. At most 36,000 triangles per city (limit in the test: 48,000).
- **3. Clearer map**: icons of resources that have a model shrink to 58% and get fainter when zoomed in, full size when zoomed out. The resource button at the minimap turns full size on in 3D, off by default; in 2D it does what it always did. Unit flags move apart and out from under city labels, by at most 1.7 radii so they stay with their units (`MapLabels`). Checked at three zoom levels with `--late`: `docs/polish/late-game.jpg`, before on the left.
- **4. Combat with more weight**: smoke has lumps lit by the sun and tears apart, explosions are fire that turns into soot, with a short uneven flash, sparks, a ring of dust, thrown-up earth and clods. Volleys are ragged: every figure walks, shoots and falls at its own moment, and all are done at the same time as before. New setting "Fast combat animations on the 3D map" (off by default) makes attacks 2.2 times as fast. Pictures: `docs/polish/combat.jpg`. Gunfire now hits 0.1 s after the first shot instead of at once.
- **5. Large late-game test**: `gameHarness --late`: 4880 tiles, 8 civilizations, 40 cities, 222 units, everything visible. It counts what is drawn and measures the time of a frame without the drawing itself (`CountingGL30`), lists triangles by kind and samples what the main thread does. Idle frames with animation, High quality, 1000x650, averages:

  | Zoom | Draw calls | Triangles, shadows included | CPU besides drawing (median) | Garbage per frame |
  |---|---|---|---|---|
  | near | 534 -> 382 | 2.91M -> 1.55M | 3.0 -> 1.5 ms | 115 -> 71 KB |
  | middle | 881 -> 594 | 4.00M -> 1.68M | 2.9 -> 1.6 ms | 150 -> 95 KB |
  | far | 1465 -> 987 | 3.86M -> 2.05M | 3.1 -> 1.7 ms | 255 -> 149 KB |

  Hot spots fixed: all units of the map were drawn in every pass (525,000 triangles); working units changed their data each frame, so both shadow maps were drawn each frame; the ground's height below every figure was computed anew each frame (a quarter to a third of all CPU time); trees kept full detail up to a distance where nobody sees it. Heap: 68 MB. Building all 96 chunks takes 10.7 s on one thread (median 108 ms each), spread over background threads. A map update without changes takes 6 to 7 ms. CPU times vary by some 10% between runs, and other programs were running.
- **6. Light by region**: warm light in deserts, deeper and bluer shadows in the snow, drifting vapor between the trees of jungles, on everything that stands there. A small blurred texture of the explored tiles (`ClimateGrid`); unexplored ones count as temperate, so it tells nothing about them. Pictures: `docs/polish/regions.jpg`, before on the left. Terrain transitions and cliffs were not touched.

## Morning report

**Status:** FINISHED 2026-12-25 04:15 IST

All tasks A to L are done. The branch was pushed to GitHub the next day, once access was granted.

**Look at first:** `docs/overnight/readme-map.jpg`, `cities.jpg`, `wonders-0.jpg`, `unique-units.jpg`, `battle-b.jpg`, `rotation.jpg` (all in `docs/overnight`). Then play a few turns with 3D on, try `[` and `]`, attack something, and listen.

**What changed:** see "Done" below, one entry per task.

**Tested**
- Unit tests: 77 in `:renderer-3d` (47 before) and 1092 in `:tests` (1089 before, 25 skipped as before), 0 failures.
- Scripted games in 3D, 2D and hotseat: 0 failures. They check clicks, moves, borders in fog, dragging and clicking from three sides, attacks, quality levels, switching 3D off and on, and that no frames are drawn when nothing happens.
- 50 turns: memory 32 to 34 MB, buffers and textures do not grow. Switching between 2D and 3D ten times leaves nothing behind.
- Screenshots were looked at for every visual feature.

**Not tested**
- Any real graphics card. Everything ran with software rendering, so speed is unknown. Views have 1.1 to 1.6 million triangles.
- Nobody has listened to any sound or music; only loudness, clipping, loops and length were analyzed.
- Windows and macOS, very large maps, long late games with many cities and units, online multiplayer, mods with their own units or nations.
- City bombardment and attacks across the seam of a wrapping map, other than by reading the code.

**New third-party assets** (author, link and license of each in `docs/Credits.md`)
- Sounds: 21 files in `android/assets/sounds`, cut from CC0 recordings.
- Music: 10 piano tracks in `android/assets/music3d`, CC0.
- Textures: nothing new, but the Poly Haven scans (CC0) used before are credited now.
- All new models are original, made by the scripts in `renderer-3d/assets-src`. New binary files: about 24 MB.

**Questions for the owner**
1. Is piano music right for this game? If not, delete `music3d` and `PeriodMusic.kt`.
2. Should continuous rendering be on by default in 3D? Without it there are no gulls, smoke, idle movement or waving banners.
3. Are cloud shadows worth their cost on your graphics card?

## Done
- Setup: `renderer-3d/dev/software.sh` (virtual screen with software rendering), harness fixes for slow machines, and a real bug: with several background threads, terrain heights of an older map could replace the newer ones, so clicks and units were placed by outdated ground until the next change (`BackgroundField`, with test).
- **A. Cities**: 7 building kits (ancient, classical, medieval, renaissance, industrial, modern, future), 4 sizes, palisades, walls or bastions, harbour with jetty or quay towards the coast. Old cities have rings of houses, modern ones blocks with parks. Sandbox: `--showcase --views=cit`. Picture: `docs/overnight/cities.jpg` (rows: ancient, classical, medieval, renaissance, industrial, modern, future; columns: size, 2 and 4 with walls).

- **B. Sound** (3D map only, so 2D sounds as before): 8 ambience loops (wind, forest, jungle, sea, river, town, industry, traffic) mixed by what is in view and zoom, following the "City sounds" volume; 8 movement and 4 impact sounds, and a soft click, following the effects volume. All cut from CC0 recordings (`docs/Credits.md`, "Sounds of the 3D map"). Unexplored land is silent, cities are only heard in sight. Checked by analysis (loudness, clipping, loop seams, ends) and by recording the output of a game: ambience plays steadily, pauses in menus, never clips. **Nobody has listened to them yet.**
- **C. Animation**: melee, bow, gun, cannon, rocket, catapult and trebuchet attacks; arrows, stones, cannonballs, rockets and torpedoes in the air; muzzle smoke, dust, splashes, explosions; units walk up to their enemy, and figures fall when the blow lands, not before; wrecks and sinking ships; ship wakes, dust when marching; idle breathing, banners, bobbing ships, turning rotors, working workers (only with continuous rendering on). Units now take 0.65 to 1.5 s for a move in 3D rather than 0.5 s. Sandbox: `--showcase --battle`. Pictures: `docs/overnight/battle-*.jpg`.
- **D. World wonders**: 38 original models (all with a physical form; not Great Firewall and Hubble), at the edge of their city, or inside it where there is no level ground around. Everybody who has explored a city can look its wonders up in the wonder overview, so the map shows them by the same rule. Up to 14 per city. Sandbox: `--showcase --views=world`. Pictures: `docs/overnight/wonders-*.jpg`.
- **E. Graphics settings**: Options > Display > "Quality of the 3D map" (low, medium, high, ultra), applied at once. Low also uses simpler models from closer up.
- **F. Less clutter**: icons of improvements are hidden in 3D where there is a model (60 down to 4 in the test map), with a setting to get them back. Pillaged ones keep theirs. Trees make room along borders, so these stay readable in forests. Pictures: `docs/overnight/icons.jpg`.
- **G. Unique units**: 28 new models (Samurai, Legion, Keshik, Ship of the Line, Panzer, Hoplite, Persian Immortal, Jaguar, Mohawk Warrior, Landsknecht, Berserker, Slinger, Chu-Ko-Nu, Musketeer, Janissary, Tercio, Minuteman, Norwegian Ski Infantry, Foreign Legion, Conquistador, Cataphract, Mandekalu Cavalry, Sipahi, Cossack, Hussar, Ballista, Hwach'a, Quinquereme). The common Swordsman and Spearman look plainer now, so Legion and Hoplite stand out. Pictures: `docs/overnight/unique-units.jpg`.
- **H. City styles, fallout, resources**: from the classical to the renaissance era cities look Western, Asian, Middle Eastern, Mesoamerican or like timber villages, by nation (`MapSnapshot.cultures`; mods can use the `style` of a nation). Fallout turns the ground to ash with dead trees and puddles. 33 of the 34 resources that lie on the map have models, wild and as part of their improvement (pearls have none; jewelry and porcelain are never on the map). Resources the player lacks the technology for never reach the renderer (tested). Pictures: `docs/overnight/city-styles.jpg`, `resources.jpg`, `fallout.jpg`.
- **I. Atmosphere**: soft cloud shadows over land and sea. Whitecaps were tried and removed again. The hard sun glints of the original water shader looked like litter on the sea, so they are now broad and dim. With continuous rendering on, gulls circle over coasts in sight and chimneys of industrial cities smoke. Without it nothing moves, so the GPU stays idle. Sandbox: `--atmosphere`. Picture: `docs/overnight/atmosphere.jpg`.
- **J. Camera rotation**: `[` and `]` turn the 3D map in eighths, dragging with the middle mouse button turns it freely, `\` or a click on the small compass on the minimap brings north up again (the compass only shows when the map is turned). Keys can be changed in the options. Dragging, keyboard panning, clicks, labels, move buttons and the frame on the minimap follow; the harness checks clicks and dragging from three sides. The direction is not saved.
- **Music** (belongs to B): 10 public domain piano recordings (Bach's Goldberg Variations for the renaissance era, Chopin from the industrial era on), chosen by era and by peace or war, added to the usual ambient tracks while the map is in 3D. 18 MB in `android/assets/music3d`, credits in `docs/Credits.md`.
- **K. Review**: read by me and by an independent reviewer. Fixed: gun units and tanks that take an enemy's place fired from that very place; icon order went stale on a turned, wrapping map; gulls survived a hotseat switch; a frame buffer was deleted twice after a quality change; forest clearings around units ignored the rotation; nothing is drawn for a window of size 0. New harness option `--soak=50` watches memory and OpenGL objects over many turns.
- **L. README**: introduction, pictures, how to build and run, credits and license; the original README follows below. Poly Haven textures are credited in `docs/Credits.md`.

## Decisions
- Cities: size steps are population 1-4, 5-9, 10-16, 17+. Population, defense strength and era are visible to everybody on the 2D map (city button, tile images), also in fog, so the 3D city uses these three and nothing else. Buildings other than walls are not public and not shown. Atomic uses the modern look, information the future one.
- Cities: every coastal city from size 2 has a small harbour, whether or not it built one, as that building is not public.

- Sound: what differs from 2D only plays in 3D, as the 2D game must stay the same. The existing city ambience loops are short, so 3D has longer ones of its own.
- Music: nothing openly licensed and fitting was found for the ancient to medieval eras, so these keep the usual music. The volume setting and the choice of tracks in 2D are unchanged.
- Attacks: the result of an attack is known at once, but the 3D map keeps showing the units as they were until the blow (at most a second or two longer than in 2D). Nothing of the rules or saves changes.
- Bombarding cities only show shots if the player knows the city, so shots never give away where one is.

## Needs a human
- Listening to the sounds: ambienceWind, ambienceForest, ambienceJungle, ambienceSea, ambienceRiver, ambienceTown, ambienceIndustry, ambienceTraffic, moveMarch, moveHorses, moveWheels, moveEngine, moveHelicopter, moveSail, moveOars, moveSteamer, impactArrows, impactBlast, impactSplash, impactFall, select (`android/assets/sounds`). Are they too loud, too quiet, annoying after an hour?
- Listening to the 10 music tracks in `android/assets/music3d`. Only loudness (-20 LUFS), clipping and silence were checked.
- With a small map that wraps around, zoomed out and turned by 90 degrees, a second copy of the landscape may be in view, without units and labels.
- Frame times on a real GPU: cloud shadows add one noise lookup per pixel. If that costs too much, set `LookPreset.cloudShadows` to 0.

- Found, but left alone as it is Unciv's own and the same in 2D: every loaded game leaves an old font atlas (1024 x 1024) in graphics memory (`Fonts.resetFont`).

## Environment notes
- Maven Central rate-limits this container, so a user-level Gradle init script points to Google's official mirror. Nothing in the repo changed for that.
- Blender works as the `bpy` 5.3.1 module in a Python venv.
- Sites reachable: download.blender.org, polyhaven.com, freesound.org, opengameart.org, archive.org. Refused: musopen.org, kenney.nl.
- Baseline on renderer-3d (9918045): 47 + 1089 tests, 25 skipped, 0 failures.
- A 3D harness run takes about 8 minutes at 1000x650 in software. Its map is random, so runs differ.
