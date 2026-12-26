# Shop key texture names

This supersedes the old placeholder mapping in GUI_CORRECTIONS_2026_12_25.md.
There are no separate sound, cage or rare cases. Their misleading placeholder
names came from the earlier asset scaffolding, not from the actual shop types.

All editable shop key PNGs are together in the manual pack's
`assets/minecraft/textures/item/`. Each quantity has its own file:

| Actual shop key | PNG stem, with n = 1, 5, 10 |
| --- | --- |
| Classic | `classic_x<n>` |
| Kits | `kits_x<n>` |
| Skills | `skills_x<n>` |
| Cosmetics | `cosmetics_x<n>` |
| North | `north_x<n>` |
| Pandora | `unknown_key_x<n>` |
| Halloween / Jack | `halloween_key_x<n>` |

For shop keys, use the quantity PNGs. Duplicate `unknown_key.png` and `halloween_key.png`
were removed after exact comparison with `_x1`; their original art survives byte
for byte in `_x1`, `_x5` and `_x10`.

**`cosmetics.png` is the separate Cosmetics hub-tab icon. Keep it.** Hub slot 7
uses `lbc:cosmetics`, whose model references `minecraft:item/cosmetics`. It must
not reference `cosmetics_x1`: those quantity textures belong to shop keys and may
be repainted independently. The tab PNG was mistakenly retired during the earlier
cleanup; its original 482-byte drawing was restored on 2026-12-27. The user's
repainted `_x1`, `_x5` and `_x10` files were left byte-for-byte unchanged.
Matching base/quantity filenames alone do not prove that an image is redundant.
Quantities do not change balances, purchases, case identities, prices or unlock rules.

Seven old `assets/lbc/textures/item/case_key_*.png` files were removed from the live
manual pack and source overlay only after exact comparison with their generated
originals. All were unchanged. All other 1,434 existing live PNGs and all 295
font/shader files were hash-verified unchanged. No image was resampled or repainted.
The named families preserve their art; the Cosmetics tab has its own independent PNG.
Seven old item/model IDs remain as aliases to valid textures for compatibility.

`tools/build_santofact_assets.py` generates the correct names, retains existing
quantity textures, and no longer creates the retired PNGs. Isolated fresh-build
and modified-texture rerun checks passed. Native `lobby-menu-corrections` verifies
all 15 actual shop slots in all three seasons, including quantities and prices;
`cases-native` verifies purchases still feed the same cases. Verification evidence:
`build/verification/key-texture-names-2026-12-26/`.

The follow-up base deduplication preserved all 1,443 other existing PNGs and all
295 font/shader files. The restored `cosmetics.png` / `cosmetics_x1.png` pair is
intentional: the images serve different buttons. The restoration preserved every
existing live PNG, including all three subsequently repainted cosmetic keys.

No server pack distribution or client patch. Reload the manual pack with F3+T.
