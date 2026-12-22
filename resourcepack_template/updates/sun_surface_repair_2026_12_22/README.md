# Sun world surface and cloud repair

The surface noise previously sampled a view-space normal. Camera rotation thus
rotated the plasma. Body normals and corona angular coordinates now return to
world axes before evaluating the original animated artwork.

Native non-OIT translucent items write depth, and clouds draw after them. The
transparent Sun corona previously wrote a center plane into scene depth. The
item shader now draws only the opaque body with its original analytic depth.
The outline shader rasterizes corona records instead, and a new entity-outline
post pass composites them after clouds against the completed scene depth.
This preserves glow over terrain behind the Sun and rejects foreground terrain.
It does not use the rejected far-depth workaround.

Records reuse the established native Exoperso transport: separate tagB, 16-bit
logarithmic reverse depth, 8-bit opacity and 4-bit orange-to-cream color mix.
Sun R is always1, and its G/B lie on the same one-dimensional color ramp.
Existing tagA rune transport, invisible data rows, inside flags, Sobel, Bloom,
phone/crosshair/chess shaders and end-of-frame time capture remain supported.
The new pass has legal access to the outline target in the outline post chain;
end_of_frame and its private1x1 inside gate are unchanged.

There are no per-Sun parameter slots or source-count/nearest-Sun limits. As with
other native outline data, overlapping corona records share a pixel and the
last rasterized record wins. This approximates additive overlapping halos;
opaque bodies retain ordinary native depth ordering. RGB quantization is limited
to the corona ramp. Native qualification and exact asset hashes are recorded in
build/verification/sun-surface-repair-2026-12-22/qualification.json.

Only this new addon is edited; the main resource pack is protected by70 hashes.
