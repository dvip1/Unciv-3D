# renderer-3d

Experimental desktop-only 3D map renderer, plus a standalone look-dev sandbox. Players enable it with Options > Graphics >
"Show the world map in 3D". `:core`, `:android` and `:web` must not depend on it.

    ./gradlew :renderer-3d:sandbox
    ./gradlew :renderer-3d:sandbox -Psandbox.args="--capture=/tmp/shots --width=2560 --height=1440"
    ./gradlew :renderer-3d:test
    ./gradlew :renderer-3d:gameHarness -Pharness.args="--data-dir=/tmp/unciv-data --out=/tmp/shots"
    ./gradlew :renderer-3d:newPlayerCheck -Pharness.args="--out=/tmp/shots"

`newPlayerCheck` builds the jar and starts it like somebody new would, in a home folder made up for this.
`gameHarness` plays a scripted game in a window, with its own settings and saves. It overwrites the settings in `--data-dir`, so never
use a real one. Its options are described in `GameHarness`. As always when running from source, the game may repack atlases in
`android/assets`.

`dev/headless.sh <command>` runs any of these in an invisible session of its own (needs mutter), so no windows pop up.
Without a GPU, `dev/software.sh <command>` does so on a virtual screen with software rendering (needs xvfb). Judge looks there, not speed.

Sandbox options: `--columns=66 --rows=42 --wrap` (larger, wrapping map), `--quality=low|medium|high|ultra`, `--msaa=0|2|4`, `--shadows=1024|2048|4096`,
`--preset=file.json`, `--overlays` (borders, highlights and arrows), `--showcase --battle` (all units attacking, as series of pictures), `--drawer` (open sliders), `--views=text` (capture only views with that in their name), `--seconds=N` (measurement time per view when capturing, 0 to skip).

## In the game

- `:core` only knows the interface `WorldMapRenderer3D`; `:desktop` provides `GameMapRenderer3D`. If anything fails, the game goes on in 2D.
- Borders, highlights and arrows: `WorldMapOverlays3D` reads what the 2D layers would show, `OverlayGrid` packs it into a small texture,
  and `overlay.glsl` paints that onto ground, water and props. Changes need no new meshes.
- `WorldMapHolder` still works in the flat coordinates of the 2D map. `WorldMapProjection3D` derives the camera from its scroll position
  and zoom, and projects the Scene2D actors (icons, flags, buttons...) onto the landscape.
- `MapSnapshot` is the immutable copy of what the viewing civ knows. `ChunkHashes` tells which chunks look different from before, and
  `ChunkScheduler` has these built by background threads. If `ChunkMesher` starts to read tiles from farther away, or anything new
  from a tile, `ChunkHashes` must follow - `MapSnapshotTest` checks that.

## Assets

`resources/models3d` and `resources/textures3d` are generated, so change the scripts rather than the files:

    python3 assets-src/make_textures.py <folder with Poly Haven maps>     # needs numpy and Pillow
    blender --background --factory-startup --python assets-src/make_models.py       # likewise make_structures.py, make_cities.py, make_styles.py, make_resources.py, make_wonders.py, make_units.py

- Models: made by `make_models.py` (Blender 5.3). Occlusion is baked into vertex colors; `_lod1` is the version for far away.
- Cities: `make_cities.py` makes the buildings by era, `CityPlan` decides what stands where. Size (4 steps by population), era of the owner and
  walls come from `CityLook`, which only holds what the 2D map shows of any known city. All lots
  are laid out for the largest size, so growing only adds. `Scenery` gives it the surroundings (`CitySite`) and paints ground, streets and gardens. Walls are made of parts.
- Cities outside of Europe look different from the classical to the renaissance era: `make_styles.py`, `Culture`, and the nations in `MapSnapshot`. Mods can set `style` of a nation to one of those.
- Resources: `make_resources.py`, placed by `Scenery`. Only those the player has the technology for ever enter the snapshot.
- Fallout: the weights of the biomes in the terrain vertices then add up to less than 1, which the shader takes for ash.
- World wonders: `make_wonders.py`, placed by `CityPlan`. What a player may know of them follows the wonder overview.
- Improvements, natural wonders: `make_structures.py`. Units: `make_units.py`; which unit uses which model is in `UnitModel.kt`.
- Movement of units: `make_units.py` marks legs, arms, barrels, flags and rotors in the vertex colors, `UnitMotion` says how a model fights,
  and `unit.vert` moves them. `Fight` is the timeline of an attack, `UnitLayer` lets figures fall when they are hit, `BattleEffects` makes smoke,
  shots, dust and wakes out of the particles of `EffectLayer`. Idle movement comes with the setting "Animate the 3D map" (on by
  default), for which `FramePacer` asks for about 30 frames per second as long as somebody can see the map. Everything else ends by itself, and
  without the setting the GPU is idle then. The harness counts frames. Idle movement must not change instance data (see `UnitLayer.hasChanged`),
  or shadows are drawn anew each frame; let `u_idle` do it in the shader.
- Light by region: `ClimateGrid` is a small blurred texture of how warm, humid and cold explored land is, used by `finish` in `common.glsl`.
- Flags and city labels: `MapLabels` (core) keeps them apart. Icons of resources that `Scenery.hasModel` knows shrink when zoomed in.
- Cost: `--late` plays a crowded late game and prints draw calls, triangles by kind and CPU time without drawing. Compare before and after larger changes.
- Atmosphere: cloud shadows are part of `sunlight()` in `common.glsl`. `Atmosphere` adds birds and smoke, only over what the player sees and only
  with "Animate the 3D map".
- Sounds: `make_sounds.py` cuts them from CC0 recordings, which are listed in `docs/Credits.md`. `Soundscape` decides what is to be heard from
  what is in view, `WorldAmbience` in `:core` mixes that.
- Leaves, needles and grass: drawn by `make_textures.py`.
- Surfaces: [Poly Haven](https://polyhaven.com) scans, CC0, 1k JPG. The script expects `<name>.diff.jpg`, `<name>.nor.jpg` (OpenGL) and
  `<name>.disp.jpg`. Ground: grass_ground, withered_grass, aerial_beach_01, aerial_grass_rock, snow_02, rock_face_03, forrest_ground_01,
  sand_01. Props (color only): bark_brown_02, white_plaster_02, clay_roof_tiles_02, stone_wall, brown_planks_03, thatch_roof_angled,
  brown_mud_dry, cobblestone_floor_04, rustic_stone_wall_02, rock_face_03.

## Decisions

- Cities show their population, defense and era, which everybody can see in 2D as well. Other buildings are not public, so every coastal city from size 2 has a small harbour whether or not it built one.
- What sounds different from 2D only plays in 3D. For the ancient to medieval eras no fitting music with an open license was found, so these keep Unciv's.
- The result of an attack is known at once, but the map shows the units as they were until the blow. Shots at a city only show if the player knows it.
- Unciv leaves an old font atlas in graphics memory for every loaded game (`Fonts.resetFont`). That is the same in 2D, and left alone.

## Rules to keep

- **Fog of war:** `RenderMap.get` returns `null` for unexplored tiles *and* for coordinates outside the map. All geometry derives from
  it alone, so hidden information cannot leak. `ChunkMesherTest` compares the output for different hidden contents.
- **No seams:** `TerrainField` is a pure function of position. Never add anything to it that depends on the chunk or tile being built.
- **GL context:** request OpenGL 3.0. That gives a compatibility context, where Unciv's GLSL 1.x sprite batches still compile. Asking for
  3.2+ gives a core profile on Mesa.
- **Look:** no bloom, natural ground roughness 0.78 to 0.95, neutral tonemapping.

`FastNoiseLite.java` is vendored from https://github.com/Auburn/FastNoiseLite (MIT).
