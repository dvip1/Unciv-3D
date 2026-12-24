# Overnight work

**Status:** ACTIVE 2026-12-25 01:00 IST

## Done
- Setup: `renderer-3d/dev/software.sh` (virtual screen with software rendering), harness fixes for slow machines, and a real bug: with several background threads, terrain heights of an older map could replace the newer ones, so clicks and units were placed by outdated ground until the next change (`BackgroundField`, with test).

## In progress
- A: cities

## Next
- B sound, C animation, then D to L

## Decisions

## Needs a human
- **Pushing is refused** (403: the Claude GitHub App has no access to dvip1/unciv-3d). Everything is committed locally; git bundles are sent in the session instead. To take one over: `git fetch <file> claude/overnight`.

## Environment notes
- Maven Central rate-limits this container, so a user-level Gradle init script points to Google's official mirror. Nothing in the repo changed for that.
- Blender works as the `bpy` 5.3.1 module in a Python venv.
- Sites reachable: download.blender.org, polyhaven.com, freesound.org, opengameart.org, archive.org. Refused: musopen.org, kenney.nl.
- Baseline on renderer-3d (9918045): 47 + 1089 tests, 25 skipped, 0 failures.
- A 3D harness run takes about 8 minutes at 1000x650 in software. Its map is random, so runs differ.
