# New Drop sounds and original seasonal key variants

Manual resource pack additions for the active 26.3(1) installation. No server
resource pack distribution or client mod is required. Reload the pack with F3+T.

`assets/skywars2/sounds.json` contains **only the three added events**; merge its
members into an existing sounds.json instead of replacing that file. The build
tool preserves every existing event and all authored font/shader files.

Opening: user-supplied recording, cropped to 1.14–4.97 seconds, filtered and
denoised conservatively, with short edge fades and metadata removed. Stereo
48 kHz Vorbis; original recording retained unchanged outside the repository.

Loss: an original Sound-generated, non-melodic mournful violin slide, edited to
1.1 seconds. Spin: an original Sound-generated casino ratchet transient, edited
to about 0.12 seconds. The server schedules it on the wheel's eased peg crossings
over its 100 active ticks (5 seconds at 20 TPS); it pauses with Time Stop and
stops on close. Closing the dialog or starting a match settles the already frozen
result immediately instead of waiting for the remainder of the animation.
No protected meme melody or external recording was copied.
Sound originals and generation sidecars are retained privately outside the repo.
Waveform, levels, stereo decoding and cue routing were checked; listening quality
still needs an in-game audition.

Pandora uses its original `minecraft:item/unknown_key` art; Jack uses its original
`minecraft:item/halloween_key` art. Editable exact copies are alongside those
quantity PNGs in `assets/minecraft/textures/item/`:

- `unknown_key_x1.png`, `unknown_key_x5.png`, `unknown_key_x10.png`
- `halloween_key_x1.png`, `halloween_key_x5.png`, `halloween_key_x10.png`

Each shop quantity has its own generated model/item definition referencing its
PNG. Original art is retained in the quantity files. Duplicate base PNGs were
retired; old item/model IDs now reference `_x1`. All seven misleading
`case_key_*.png` placeholders were retired after comparison with their generated
originals. Old model identities remain compatible aliases. The four ordinary key
families now use `classic_x<n>`, `kits_x<n>`, `skills_x<n>`, `cosmetics_x<n>`, and
the North key uses `north_x<n>`, in the same Minecraft item texture directory.
Existing repainted quantity textures are preserved on tool reruns.

Rebuild with `tools/build_new_drop_audio.py --help`, supplying the three local
source recordings, intended manual pack and report destination explicitly.
