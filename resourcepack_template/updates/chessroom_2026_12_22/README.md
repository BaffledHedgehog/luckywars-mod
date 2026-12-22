# Staunton chess room addon

Twelve vanilla item models converted from the **actual STL meshes** of
[clarkerubber/Staunton-Pieces](https://github.com/clarkerubber/Staunton-Pieces),
source commit `cef2c79445380c5bffec461a80c7c91caf89b3b2`. The upstream
[MIT license](https://github.com/clarkerubber/Staunton-Pieces/blob/master/LICENSE)
permits modification and redistribution with its copyright/permission notice.
The originals and license are retained in `source/`; the resource assets include
`assets/skywars2/chessroom-CREDITS.txt` so merging only `assets/` preserves notice.
This is a cuboid adaptation, not a claim that Minecraft can display STL meshes or
an exact reproduction of curved geometry. Kenney's Board Game Pack was considered
but is a 2D asset collection, not the source of these models.

## Move sound

`skywars2:chess.move` uses Kenney Impact Sounds `impactWood_light_000.ogg`
([source](https://kenney.nl/assets/impact-sounds), CC0). The shipped version is
**one-channel mono Vorbis**, 44100 Hz, approximately 0.266 seconds. Leading silence
was removed so its attack follows the landing event. Original, license, download
receipt and conversion hashes are in `source/sound/`.

Merge `assets/skywars2/sounds.json` by event key into the existing file; do not
replace other sound events. The server animates a 12-tick parabolic hop with
one-tick display interpolation. Its apex is 1.5 times the actual model height.
The sound follows the final interpolation interval, including on the mating move.

## Item model IDs

Assign the `minecraft:item_model` component to one of:

| White | Black |
| --- | --- |
| `skywars2:chess/white_pawn` | `skywars2:chess/black_pawn` |
| `skywars2:chess/white_rook` | `skywars2:chess/black_rook` |
| `skywars2:chess/white_knight` | `skywars2:chess/black_knight` |
| `skywars2:chess/white_bishop` | `skywars2:chess/black_bishop` |
| `skywars2:chess/white_queen` | `skywars2:chess/black_queen` |
| `skywars2:chess/white_king` | `skywars2:chess/black_king` |

These are new-format `assets/skywars2/items/chess/*.json` definitions. They resolve
to `skywars2:item/chess/<color>_<piece>` geometry. No item registry is required.
Merge `assets/` into the existing pack; this addon intentionally has no pack.mcmeta.

## Placement contract

All geometry is centered at model XZ `(8,8)` = block XZ `(0.5,0.5)`, with feet at
model Y=0. King top is model Y=32. The source meshes are normalized with one common
scale `32/78` from millimeters to model units; relative source piece sizes survive.
The knight source is rotated 180 degrees around Y so its muzzle faces **+Z**.

Use an `item_display` with `ItemDisplayContext.FIXED`, external transformation
scale `(1.25,1.25,1.25)`, and its position at the square center and board surface Y.
The model's fixed translation `(0,8,0)` model units cancels the vanilla item origin
shift: feet lie exactly on the display entity Y. Actual 26.3 merged client sources
confirm ItemDisplayRenderer applies an additional Y=180 rotation after entity
orientation. With identity external rotations, billboard FIXED and entity pitch0,
use **white entity yaw180, black entity yaw0**. This produces model-space white
yaw0 / black yaw180 as shown in the software preview. No extra vertical correction
is needed. Native inspection evidence is in `native_renderer_and_sound.json`.
A board surface at Y=1 therefore
puts feet at Y=1 and the tallest king top at Y=3.5.

| Piece | World height | Maximum X/Z footprint | Cuboids | Baked quads |
| --- | ---: | ---: | ---: | ---: |
| Pawn | 1.435546875 | 0.87890625 | 74 | 319 |
| Rook | 1.611328125 | 0.99609375 | 122 | 509 |
| Knight | 1.904296875 | 0.99609375 | 90 | 379 |
| Bishop | 1.904296875 | 0.99609375 | 83 | 348 |
| Queen | 2.197265625 | 0.99609375 | 126 | 527 |
| King | 2.5 | 0.99609375 | 125 | 521 |

All fit comfortably inside a 2x2 square. Both starting armies total **2,866
cuboids / 12,144 baked quads / 24,288 triangles**, before view-facing rejection.
Fully enclosed cuboid faces are omitted. Partially exposed faces retain their
whole rectangle; the figure above conservatively counts those complete quads.
No element rotation, nonstandard mesh support, emissive shader, or PBR extension
is used. Textures are 16x16 solid ivory/charcoal ceramic colors with vanilla shading.

## Conversion, visual inspection, and limits

`python tools/chessroom_models.py` converts the source STL files with trimesh,
numpy/scipy and Pillow, using 0.75-model-unit voxels, hole filling, and greedy solid
cuboid merging. Source knight mesh is not watertight; voxel filling closes its
interior. This intentionally simplifies fine details for a 32-piece room.
`verification.json` records source SHA256s, bounds, counts and conversion scale.

`preview_board.png` is a literal software z-buffer render of the final exported
JSON geometry, visually inspected using view_image. All 32 pieces are centered,
rest on the board, and face the opposing army. `preview_pieces.png` shows all twelve
variants and was also inspected. The 16x16-block board spans XZ [-8,8]; squares are
2 blocks wide, centers X/Z = -7,-5,-3,-1,1,3,5,7; surface Y=0, border outside8.4.
White back rank is Z=-7, white pawns=-5; black back rank=7, black pawns=5. The back
rank from -X to +X is rook, knight, bishop, queen, king, bishop, knight, rook.
To match a game board with surfaceY1, add1 to all preview worldY coordinates.

`preview_board_highres_comparison.png` preserves the earlier 0.25-unit render for
comparison. That denser geometry is deliberately not shipped. The previews use
orthographic projection and flat directional lighting; they prove geometry and
alignment, not physical-client performance. No OpenGL/GPU or in-game frame timing
was measured. The live resource pack, Java code and worlds were not changed.
