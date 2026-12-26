# Santofact effect tooltip fallback

The New Drop screenshot showed the raw `skywars2.santofact.perk_effect` key in
place of all three effects. RU/EN translations exist in the source and live manual
pack, but a client without that translation loaded discarded the effect arguments
while rendering the untranslated key.

The shared artifact formatter now supplies the translatable fallback `> %s: %s`.
Attribute labels remain translatable and signed values retain their original
calculation. This also covers collection/case/build-manager projections; it does
not reveal a future upgrade's hidden output stats.

`NewDropGuiChecks` now decodes the real native dialog packet before inspecting its
hover. It verifies all three effect keys preserve the fallback and both arguments,
and checks that an absent translation still renders the label/value separator and
signed amount. `santofacts-native`, `build-manager` and `lobby-menu-corrections`
passed. No new graphical client capture is claimed. Evidence is under
`build/verification/key-texture-names-2026-12-26/`.
