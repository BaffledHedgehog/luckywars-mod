# Sun native visual/post repair - qualified in Minecraft 26.3

Native GameRenderer allows only minecraft:main in end-of-frame post effects.
The original Sun pass referenced minecraft:entity_outline and rejected the entire
post chain. Preserve the existing outline Sobel shader with one Sun-only branch
that relays its inside flag through the native outline blit. A first end-of-frame
pass snapshots the flag into a private 1x1 target before the existing Bloom/time
passes change main; the inside-white pass reads that legal private target.
The original non-Sun passes and all original Sobel logic are retained.
The model also receives its missing particle texture reference and a tiny nonzero-area
quad. Native FaceBakery/VertexConsumer source does not explicitly reject zero-area
quads, but the literal client comparison proves geometry area changes visibility;
the precise later pipeline rejection stage has not been identified.

No existing core shaders change. The isolated addon was subsequently merged by the root agent after qualification.
Literal Minecraft outside capture now confirms a visible sphere with the tiny nonzero-area
south face (from [7.999,7.999,8], to [8.001,8.001,8]), alpha128 unchanged.
The original zero-area face was invisible. The carrier is about 0.000125 blocks
wide; this preserves native translucent routing and the full marker UV rectangle.
Literal combined client captures verify outside visibility, white world and first-person
held sword inside, and a legal post chain without shader/target errors. A clean
zero-area + Glowing64 comparison is invisible, while changing only the item model
to the tiny face makes it visible. Evidence and exact final asset hashes are in
build/verification/cunny-sun-repair-2026-12-22/qualification.json and
build/verification/chess-mesh-2026-12-22/combined-native-validation.json.
