# Menu follow-up - 26 December 2026

The first kit page contains Snowman (stable kit ID25) in slot24. The second page
contains Christmas Donkey (stable kit ID26) in slot0. Slot numbers start at0.
First-page slot26 opens the second page. On the second page, slot26 is empty:
there is no third page. The only Back button is slot18 and returns to the first
kit page. First-page Back18 returns to the hub. Reset remains in slot25.
Achievements, ordinary-kit toggles, selected IDs and native grants are preserved.

All nine seasonal shop lots (North/Pandora/Jack, each1/5/10) now prepend the same
quantity component as ordinary keys. Existing hint, price and balance remain.
Nine original loot leaves and six shared ordinary/Halloween component bindings
reuse the existing storage references and translations. New Year leaves use the
corrected native loot directly. Purchase quantities and prices did not change.

The New Drop entry has no active callback when no eligible input exists. Its
otherwise-enabled callback also rechecks the current inventory before sound or
navigation, so a stale menu remains inert after the last input is removed.
Reserved types are not eligible. Vanilla cursor/slot acknowledgements still run;
there is no dialog, sound, message or change to drop inventory or pending journal.
Accepted attempts and the existing animated roulette are preserved.

Four Santofact forms now use flat16x16RGBA PNGs and minecraft:item/generated:
assets/lbc/textures/item/santofact_{rhombus,cube,sphere,rod}.png.
Stable item-model IDs, saved forms and random color tint custom_model_data0 remain.
Generate with tools/build_santofact_assets.py --crystals-only --update-owned-models
--pack PATH. Only the four owned item/model/texture IDs are merged. Editable keys,
New Drop icon, all fonts and shaders are preserved. The active manual resource pack
is all_in_one_1.21.8 in launcher instance26.3(1); server auto-host stays disabled.

The five-part follow-up passed lobby-menu-corrections, christmas-snowman,
christmas-donkey and santofacts-native, plus production startup without Carpet and
physical production/test archive separation. The vanilla graphical fixture shows
four flat forms in two colors; its owned window was on desktop2, the active desktop
was preserved and both fixture worlds were restored. The512MiB fixture hit OOM
before scenarios; final verification passed at768MiB. User processes were untouched.

Evidence for that stage: build/verification/menu-followup-2026-12-26.
Production SHA256: efb32d272ffad175ddbbdd783550deaaca11b7ed341f2ead8d123ccb4de324b8.
That release is superseded by the small last-page navigation correction described
above; its verification evidence is build/verification/kit-last-page-2026-12-26.
The local installer waits for normal shutdown if the main server is running,
retains rollback and never starts the user's server. Read main-install.json in
the latest verification directory for the actual installation status.
