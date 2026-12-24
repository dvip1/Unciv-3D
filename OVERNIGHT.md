# Overnight work

**Status:** ACTIVE 2026-12-25 01:59 IST

## Done
- Setup: `renderer-3d/dev/software.sh` (virtual screen with software rendering), harness fixes for slow machines, and a real bug: with several background threads, terrain heights of an older map could replace the newer ones, so clicks and units were placed by outdated ground until the next change (`BackgroundField`, with test).
- **A. Cities**: 7 building kits (ancient, classical, medieval, renaissance, industrial, modern, future), 4 sizes, palisades, walls or bastions, harbour with jetty or quay towards the coast. Old cities have rings of houses, modern ones blocks with parks. Sandbox: `--showcase --views=cit`. Picture: `docs/overnight/cities.jpg` (rows: ancient, classical, medieval, renaissance, industrial, modern, future; columns: size, 2 and 4 with walls).

- **B. Sound** (3D map only, so 2D sounds as before): 8 ambience loops (wind, forest, jungle, sea, river, town, industry, traffic) mixed by what is in view and zoom, following the "City sounds" volume; 8 movement and 4 impact sounds, and a soft click, following the effects volume. All cut from CC0 recordings (`docs/Credits.md`, "Sounds of the 3D map"). Unexplored land is silent, cities are only heard in sight. Checked by analysis (loudness, clipping, loop seams, ends) and by recording the output of a game: ambience plays steadily, pauses in menus, never clips. **Nobody has listened to them yet.**
- **C. Animation**: melee, bow, gun, cannon, rocket, catapult and trebuchet attacks; arrows, stones, cannonballs, rockets and torpedoes in the air; muzzle smoke, dust, splashes, explosions; units walk up to their enemy, and figures fall when the blow lands, not before; wrecks and sinking ships; ship wakes, dust when marching; idle breathing, banners, bobbing ships, turning rotors, working workers (only with continuous rendering on). Units now take 0.65 to 1.5 s for a move in 3D rather than 0.5 s. Sandbox: `--showcase --battle`. Pictures: `docs/overnight/battle-*.jpg`.
- **D. World wonders**: 38 original models (all with a physical form; not Great Firewall and Hubble), at the edge of their city, or inside it where there is no level ground around. Everybody who has explored a city can look its wonders up in the wonder overview, so the map shows them by the same rule. Up to 14 per city. Sandbox: `--showcase --views=world`. Pictures: `docs/overnight/wonders-*.jpg`.

## In progress
- E: graphics settings

## Next
- E to L

## Decisions
- Cities: size steps are population 1-4, 5-9, 10-16, 17+. Population, defense strength and era are visible to everybody on the 2D map (city button, tile images), also in fog, so the 3D city uses these three and nothing else. Buildings other than walls are not public and not shown. Atomic uses the modern look, information the future one.
- Cities: every coastal city from size 2 has a small harbour, whether or not it built one, as that building is not public.

- Sound: what differs from 2D only plays in 3D, as the 2D game must stay the same. The existing city ambience loops are short, so 3D has longer ones of its own.
- Music: not touched yet. Unciv ships none and plays what is in a local `music` folder.
- Attacks: the result of an attack is known at once, but the 3D map keeps showing the units as they were until the blow (at most a second or two longer than in 2D). Nothing of the rules or saves changes.
- Bombarding cities only show shots if the player knows the city, so shots never give away where one is.

## Needs a human
- Listening to the sounds: ambienceWind, ambienceForest, ambienceJungle, ambienceSea, ambienceRiver, ambienceTown, ambienceIndustry, ambienceTraffic, moveMarch, moveHorses, moveWheels, moveEngine, moveHelicopter, moveSail, moveOars, moveSteamer, impactArrows, impactBlast, impactSplash, impactFall, select (`android/assets/sounds`). Are they too loud, too quiet, annoying after an hour?
- **Pushing is refused** (403: the Claude GitHub App has no access to dvip1/unciv-3d). Everything is committed locally; git bundles are sent in the session instead. To take one over: `git fetch <file> claude/overnight`.

## Environment notes
- Maven Central rate-limits this container, so a user-level Gradle init script points to Google's official mirror. Nothing in the repo changed for that.
- Blender works as the `bpy` 5.3.1 module in a Python venv.
- Sites reachable: download.blender.org, polyhaven.com, freesound.org, opengameart.org, archive.org. Refused: musopen.org, kenney.nl.
- Baseline on renderer-3d (9918045): 47 + 1089 tests, 25 skipped, 0 failures.
- A 3D harness run takes about 8 minutes at 1000x650 in software. Its map is random, so runs differ.
