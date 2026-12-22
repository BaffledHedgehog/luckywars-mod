# Chess pieces and selection marker for 26.3

Merge only the 39 files beneath `assets/`. The resource IDs stay under
`skywars2:chess/`. The ordinary vanilla models use opaque, painted cuboids.
No shader changes or special material tint are required.

| Piece | Closed cuboids | Native quads | Height in blocks |
| --- | ---: | ---: | ---: |
| Pawn | 5 | 30 | 1.435546875 |
| Rook | 8 | 48 | 1.611328125 |
| Knight | 8 | 48 | 1.904296875 |
| Bishop | 6 | 36 | 1.904296875 |
| Queen | 10 | 60 | 2.197265625 |
| King | 7 | 42 | 2.5 |

The 32 starting pieces total 1,212 quads or 2,424 triangles. This counts all
six faces of each box, including hidden faces. The marker adds 12 quads when
visible. Heights use FIXED with external scale 1.25, feet at Y=0. The V uses
NONE and a center billboard.

## Shared palettes

`PALETTES.json` is the exported table of authored sRGB colors. White uses
ivory, gold, jade and walnut. Black uses obsidian, gold and ruby. Gold is
shared. Each ramp has six distinct shades. The two sides use 24 and 18
colors respectively. Individual pieces use subsets. The 12 RGB atlases
contain 196,608 pixels including gutters and backing. The separate yellow
selection marker uses one color. Ordinary Minecraft lighting changes the
apparent colors on screen.

## Verification

Run `python tools/build_chess_astra.py` from the repository root to regenerate
the assets and palette table. Run `python tools/check_chess_astra.py` for
texture histograms, reference checks, exact heights and a watertight Boolean
union of each model. The latter requires Pillow, NumPy, SciPy, trimesh,
manifold3d and ModernGL. The GPU check compares front and back coverage in
72 orthographic views per model. The 13 models passed all 936 views.

`AUTHOR_BASE_SHA256.json` identifies 24 original item definitions and models
plus 70 protected shader and Sun resources. `NEW_ASSETS.json` identifies
15 additions. `ASSET_SHA256.json` lists the 39 approved output hashes.
The generator preserves the original merge manifests.

The final vanilla client fixture is `tools/chess_astra_clock_fixture.py`.
It uses the private launcher supplied by `tools/chess_astra_client_fixture.py`.
Run `prepare` to build the isolated local scene. Run `client` only with an
exclusive JVM slot. Final evidence is in
`build/verification/chess-astra-clock-2026-12-22/native.json`. Geometry and
palette histograms are in `build/verification/chess-astra-2026-12-22/`.
The earlier native screenshots in the latter directory predate palette
unification.

The private spectator scene duplicates the two 19 by 7 concrete panels
using the Java font, the board and walls. Uniform level-15 light blocks
approximate the mod dimension's ambient lighting. All four unobstructed
clock images matched all 133 projected cell centers each at 10:00 and
09:59. From the entry, the near king and queen partly cover the opposite
clock. The client images verify legibility of static displays. The native
server checks cover the match timer and flag fall separately.
