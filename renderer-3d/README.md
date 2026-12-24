# renderer-3d

Experimental desktop-only 3D map renderer. Nothing in the game uses it yet: this module holds the renderer plus a standalone
look-dev sandbox. `:core`, `:android` and `:web` must not depend on it.

    ./gradlew :renderer-3d:sandbox
    ./gradlew :renderer-3d:sandbox -Psandbox.args="--capture=/tmp/shots --width=2560 --height=1440"
    ./gradlew :renderer-3d:test

Options: `--columns=66 --rows=42 --wrap` (larger, wrapping map), `--quality=low|medium|high|ultra`, `--msaa=0|2|4`, `--shadows=1024|2048|4096`,
`--preset=file.json`, `--drawer` (open sliders), `--seconds=N` (measurement time per view when capturing, 0 to skip).

## Assets

`resources/models3d` and `resources/textures3d` are generated, so change the scripts rather than the files:

    python3 assets-src/make_textures.py <folder with Poly Haven maps>     # needs numpy and Pillow
    blender --background --factory-startup --python assets-src/make_models.py

- Models: made by `make_models.py` (Blender 5.3). Occlusion is baked into vertex colors; `_lod1` is the version for far away.
- Leaves, needles and grass: drawn by `make_textures.py`.
- Surfaces: [Poly Haven](https://polyhaven.com) scans, CC0, 1k JPG. The script expects `<name>.diff.jpg`, `<name>.nor.jpg` (OpenGL) and
  `<name>.disp.jpg`. Ground: grass_ground, withered_grass, aerial_beach_01, aerial_grass_rock, snow_02, rock_face_03, forrest_ground_01,
  sand_01. Props (color only): bark_brown_02, white_plaster_02, clay_roof_tiles_02, stone_wall, brown_planks_03, thatch_roof_angled,
  brown_mud_dry, cobblestone_floor_04, rustic_stone_wall_02, rock_face_03.

## Rules to keep

- **Fog of war:** `RenderMap.get` returns `null` for unexplored tiles *and* for coordinates outside the map. All geometry derives from
  it alone, so hidden information cannot leak. `ChunkMesherTest` compares the output for different hidden contents.
- **No seams:** `TerrainField` is a pure function of position. Never add anything to it that depends on the chunk or tile being built.
- **GL context:** request OpenGL 3.0. That gives a compatibility context, where Unciv's GLSL 1.x sprite batches still compile. Asking for
  3.2+ gives a core profile on Mesa.
- **Look:** no bloom, natural ground roughness 0.78 to 0.95, neutral tonemapping.

`FastNoiseLite.java` is vendored from https://github.com/Auburn/FastNoiseLite (MIT).
