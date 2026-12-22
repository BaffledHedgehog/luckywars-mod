# Cunny XVIII Sun resource-pack overlay

Original procedural artwork inspired by the Noita New Sun visual reference:
[Uusi Aurinko](https://noita.wiki.gg/wiki/New_Sun). No game images, shaders,
textures or audio were copied. The browser tool could not open the wiki page;
the root agent fetched the actual wiki reference image through ordinary HTTP:
`https://noita.wiki.gg/images/thumb/New_Sun.png/500px-New_Sun.png?aaf200`.
Both root and resource agent opened and inspected that reference image at
`build/verification/cunny-sun-2026-12-22/noita-reference.png`. It informed the
creamy yellow/white sphere, orange glow and outward surface streaks. The reference
image remains verification evidence and is not included in the resource pack.

## Carrier contract

- Item model component: `lbc:cunny_sun` (item definition resolves model
  `lbc:item/cunny_sun`). No custom tint, foil or item animation.
- Native item-display context `NONE`, fixed billboard, identity display rotations,
  scale `(1,1,1)`, zero entity rotations, interpolation and teleport duration zero.
- One shared display sits at the true sun center, manually tracked by every
  player in the same dimension. Display translation is zero, view range is
  `Float.MAX_VALUE`, and display width/height are zero to disable native frustum
  culling. Native range checks square `view_range*64*getViewScale`, so no
  permanent per-viewer proxy or camera-anchor updates are needed. There is no shader slot
  allocation or nearest-sun limit.
- Vanilla Display initializes its cached render/model state only on its entity
  tick. A newly delivered display in an unloaded chunk stays tracked but unticked.
  Far recipients therefore receive the SAME entity ID briefly at their loaded
  camera position, with recipient-only `view_range=0` (generic invisibility alone
  does not hide Display rendering). An ordered common Ping follows the spawn
  bundle. Only its matching Pong and two subsequent client end-ticks allow a
  same-ID position packet to the true center and restoration of the original
  range/glow flags. Normal viewers get the true center immediately.
  Camera movement during initialization restarts that barrier; frozen ticks
  never count, and unfreezing requires a new Ping. Disconnect, dimension changes
  and holder destruction cancel pending initialization. There is no timer-based
  reveal, persistent camera proxy, new entity per frame or chunk loading.
- Set glowing true and outline color `0xF6B411`. Main shader activation requires
  the private texture signature, independent of vertex color or glow color.
- Model has one degenerate south face at model coordinate `(8,8,8)`.
  Native model centering turns that point into local zero. Display TRS is
  multiplied before ItemDisplayRenderer's extra Y-pi rotation; the centered point
  is invariant under that rotation. Native FaceBakery retains the four UV corners:
  null facing skips winding recalculation and falls back to the UP face normal.
- Texture `lbc:item/cunny_sun_marker` is 16x16, RGBA at `(x,y)` is
  `(197,64+x,96+y,128)`. Alpha128 requests a translucent material, allowing the
  smooth corona. Vertex detection tries all four neighboring texels at an atlas
  boundary and validates all four coordinate-coded sprite corners.
- `item.vsh` reserves material18 and reuses existing varyings. Source vertices
  encode one identical center; shader-generated geometry fills the viewport.
  Radius is physically100. At extreme distances the apparent radius has a
  minimum two-pixel footprint so the sun remains a luminous point.
  Expanded quad corners use CCW clip-space winding, matching the native
  translucent-item and OIT pipelines with backface culling enabled. The native
  OpenGL backend retains default CCW front faces; Vulkan's clockwise front-face
  selection accounts for its framebuffer coordinate convention.
- The main fragment shader analytically intersects the sphere, writes its true
  depth, clamps beyond-far depth to the sky plane, and bypasses lighting/fog.
  Native OIT helpers receive analytic depth through a scoped coordinate alias.
  Ordinary items retain their original coordinate and output behavior.
- For an inside camera (`length(centerView)<100`), the outline shader writes
  invisible `(83,85,78,0)` bytes into the rightmost two framebuffer pixels on
  one edge row. The white pass accepts either vertical edge convention.
  Ordinary outlines reserve both right corner strips to protect the flag.
  Cached native26.3 sources confirm both outline pipelines inherit
  `ColorTargetState.DEFAULT`: `Optional.empty()` blending, RGBA8_UNORM, write
  mask15. RGB bytes therefore survive alpha0 without premultiplication or blending.
- One new fullscreen white pass runs immediately before existing `time_capture`.
  Its vertex shader clips the draw unless the exact inside packet is present.
  It hides world and first-person hands; existing time-stop presentation runs
  afterwards and preserves its previously frozen frame.

384 procedural angular emitters start at the sphere surface limb. Their outward
travel follows an exponential approach, with very high initial speed and a tail
that becomes shorter with age. The turbulent surface and corona use shader time;
there are no tick particles, gameplay effects, uniforms added to vanilla blocks,
new sounds, or fixed nearest-N sun limits.

## Evidence and integration

`tools/build_cunny_sun_resourcepack.py` builds this overlay against the current
author pack. `AUTHOR_BASE_SHA256.json` records exact originals of all five
overridden files. Merge only `assets/`, after verifying those hashes. Use the
resource pack's existing Git history for reversibility, without separate backups.
This folder contains merged full shaders,
with additions to the existing code rather than standalone replacements.

Run the bounded offscreen fixture at low priority before installation:

```powershell
$env:LW_LOW_LOG='D:/servers_mew/skywars2_last/luckywars-mod/build/verification/cunny-sun-2026-12-22/shader-check.log'
python build/verification/media-genie-2026-12-21/low_run.py python tools/check_cunny_sun_shader.py
```

The fixture reads the author pack without writing it. Its original-hash and
regression assertions intentionally require the pre-installation author files.
GPU evidence is under `build/verification/cunny-sun-2026-12-22/`:

- Ten native GLSL variants compile; all three real OIT phases execute offscreen.
  The center-ray OIT bound is230 blocks for a sun centered330 blocks away.
  Native item culling (backfaces, CCW front faces) is enabled for every sun scene
  and every OIT phase; all three phases run with both viewport Y signs.
- Actual final shader renders at1920x1080,720x480 and odd853x479 have solid-sphere
  pixel extents respectively480x480,214x214 and213x213 with either Y sign.
- Inside white, outside, distances1,000,000 and30,000,000, twelve concurrent suns,
  animation, block occlusion, and beyond-far sky visibility pass.
- Actual outline-to-white post path passes, as does frozen-frame priority.
- Ordinary item pixels are byte-identical to the original shader; every original
  post pass remains in its exact relative order.
- Cached native CPU source checks confirm `ItemQuads.split` preserves a nonempty
  one-quad layer, `ItemFeatureRenderer` emits each quad, and
  `VertexConsumer.putBakedQuad` writes all four transformed vertices without
  testing triangle area. Degenerate source positions therefore reach the shader.
- Contact sheet, twelve-sun scene and actual OIT accumulation image were opened
  with `view_image` and visually inspected. Thumbnails preserve source aspect.

These are real offscreen GPU renders on an NVIDIA RTX4080 SUPER with a synthetic
background, not Minecraft screenshots. No client/server/JVM was launched by this
resource task. Native model baking, shared-display tracking and actual game
integration remain the root agent's checks. Offscreen tests cannot establish
in-game frame timing, transparent-block ordering, HUD order or compatibility with
unrelated third-party shader replacements. Rendering work grows with visible
sun count; no hard count cap has been added.
