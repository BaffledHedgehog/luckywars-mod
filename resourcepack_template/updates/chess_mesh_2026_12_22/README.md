Original Staunton triangle surfaces, Minecraft 26.3
================================================

This overlay replaces the twelve existing `skywars2:chess/{side}_{piece}`
item definitions and models. Original MIT STL sources remain in the sibling
`chessroom_2026_12_22/source` directory; their hashes are in geometry.json.

The exporter clusters source SURFACE vertices and averages their original
positions. It never samples occupied volumes or creates voxel boxes. Each
retained scalene triangle becomes one native arbitrarily rotated planar face.
An exact float skew in opaque texture RGB channels provides barycentric clipping
in the item and outline shaders. Smooth source vertex lighting is interpolated
across that triangle. Side colors are explicit ivory and charcoal and therefore
do not enter the unrelated atlas palette glitch classifier. These are stylized
baked ceramic highlights, rather than a PBR or dynamic specular material.

Full starting army: 43,556 native planes (87,112 GPU carrier triangles before
fragment clipping). All six model heights exactly retain ChessMoveAnimation's
existing 1.25-scaled contract. Fixed context retains the base at Y=0, XZ origin
at the original circular-foot center. Identifiers and white180/black0 server yaw
remain unchanged. Textures contain only alpha255; data does not force native OIT.

The four complete core shader files were merged from CURRENT author files.
AUTHOR_BASE_SHA256.json is the required installation precondition. Do not copy
these complete files over a newer author revision without merging additions.
Sun, phone, bloom, crosshair, glint and other original branches are preserved.
This addon does not include or repair the Sun post chain.

Validation: `python tools/check_chess_mesh.py` draws actual final GLSL on the
GPU, compiles ten variants, executes all three OIT phases with both projection
Y signs, and compares ordinary-item old/new output byte for byte. It does not
claim that its standalone output is Minecraft. The separate private vanilla
26.3 client fixture was actually run, and its literal window screenshot shows
both sides. Evidence is under build/verification/chess-mesh-2026-12-22 and the
private fixture directory documented in native-validation.json. No live match,
user profile, authentication token, author pack or server was modified.

No live FPS or production multiplayer benchmark is claimed. The private client
was capped at 20 FPS and run at low CPU/I/O priority with a bounded 1536m heap.
