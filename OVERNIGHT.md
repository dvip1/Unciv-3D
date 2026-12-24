# Overnight work

**Status:** ACTIVE 2026-12-25 01:21 IST

## Done
- Setup: `renderer-3d/dev/software.sh` (virtual screen with software rendering), harness fixes for slow machines, and a real bug: with several background threads, terrain heights of an older map could replace the newer ones, so clicks and units were placed by outdated ground until the next change (`BackgroundField`, with test).
- **A. Cities**: 7 building kits (ancient, classical, medieval, renaissance, industrial, modern, future), 4 sizes, palisades, walls or bastions, harbour with jetty or quay towards the coast. Old cities have rings of houses, modern ones blocks with parks. Sandbox: `--showcase --views=cit`. Picture: `docs/overnight/cities.jpg` (rows: ancient, classical, medieval, renaissance, industrial, modern, future; columns: size, 2 and 4 with walls).

## In progress
- B: sound

## Next
- B sound, C animation, then D to L

## Decisions
- Cities: size steps are population 1-4, 5-9, 10-16, 17+. Population, defense strength and era are visible to everybody on the 2D map (city button, tile images), also in fog, so the 3D city uses these three and nothing else. Buildings other than walls are not public and not shown. Atomic uses the modern look, information the future one.
- Cities: every coastal city from size 2 has a small harbour, whether or not it built one, as that building is not public.

## Needs a human
- **Pushing is refused** (403: the Claude GitHub App has no access to dvip1/unciv-3d). Everything is committed locally; git bundles are sent in the session instead. To take one over: `git fetch <file> claude/overnight`.

## Environment notes
- Maven Central rate-limits this container, so a user-level Gradle init script points to Google's official mirror. Nothing in the repo changed for that.
- Blender works as the `bpy` 5.3.1 module in a Python venv.
- Sites reachable: download.blender.org, polyhaven.com, freesound.org, opengameart.org, archive.org. Refused: musopen.org, kenney.nl.
- Baseline on renderer-3d (9918045): 47 + 1089 tests, 25 skipped, 0 failures.
- A 3D harness run takes about 8 minutes at 1000x650 in software. Its map is random, so runs differ.
