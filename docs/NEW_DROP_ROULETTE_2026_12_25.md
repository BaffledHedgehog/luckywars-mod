# Native New Drop roulette ? 25.12.2026

Replaces the text-only progress bar with a pixel circle, gold success sector and
moving pointer, directly inside the vanilla dialog. Reference for the interaction:
https://www.curseforge.com/minecraft/mc-mods/upgrader-items . Geometry and textures
are authored here; no mod assets, code or balancing formula were imported.

The preview appears once an input and target are selected. Gold covers the success
share of the circle (rasterized to whole degrees with a minimum covered pixel);
the adjacent percentage quotes the unchanged exact server probability. The pointer
makes at least three turns with cubic deceleration, then holds its final position.
New attempts last 100 active ticks (five seconds at 20 TPS). Time Stop continues to
pause the committed timeline. Existing version1 journals retain their40-tick
lifetime; new journals use version2 without renaming any saved-data fields.

The accepted outcome and hidden artifact are still committed before animation.
Only sector and pointer angle enter the displayed canvas: no result stats, shape,
color or outcome flag are sent. Cosmetic endpoint placement derives from the
existing token; successful outcomes stop inside gold, failures outside. Projection
never consumes gameplay RNG or rerolls the journal. Closing/Escape uses the native
NoticeDialog cancellation action to remove the viewer, not the attempt. It stays
closed; explicit reopening resumes the current phase. Unchanged frames are skipped.

The manually installed pack has a dedicated `skywars2:new_drop_roulette` item model.
Three PNG textures (base plus two atlases) and flat one-quad model layers implement
the entire canvas using native composite/range dispatch and two custom-model floats.
No shader, font, existing16x16NewDrop icon or editable key texture was replaced.
`oversized_in_gui` is required: ItemDisplayWidget reserves layout dimensions but
still renders a16pxitem; model scale/translation supply the80pxcanvas and offset.
The large-model flag prevents vanilla from clipping it to the ordinary item cell.

Regenerate with `tools/build_new_drop_roulette.py --pack PATH --server-languages`.
The script refuses to overwrite a differing authored roulette asset; existing
font and shader hashes must remain equal. Resource pack stays separate/manual;
server auto-host remains disabled. No client mod is required.

Verification: actual native dialog codec, animated frame delivery, eased movement,
both final gold-boundary outcomes, Close/Escape, current-phase resume, legacy40-tick
completion and original debit/replay/disk-rollback checks in `santofacts-native`.
`lobby-menu-corrections` checks the preview without reintroducing a header item.
Production/test archives must remain physically separated. The vanilla graphical
fixture is `tools/new_drop_roulette_client_fixture.py`, using an owned desktop2
window, exact PID checks and physical-pixel capture; its world is restored on exit.
Evidence: `build/verification/new-drop-roulette-2026-12-25`.

Final release: both native suites PASS, production without Carpet PASS,
archive separation PASS (12,753 shared entries byte-identical), Java layout PASS.
The full80pxwheel, native Close button and changing pointer are visible in
`roulette-{20,60,90,120}.png`; `roulette-native.gif` records25actual client frames.
The verified owned window was on desktop2; both native worlds were restored.
Production SHA-256: `48a4fcfd62d0983b705bf3c97df2e115a0fd6b30245c927572e57ad0083ecea8`.
Installed into local `../mods/skywars2.jar`; previous8f0dca01kept as rollback.
Main server was not started or restarted; active manual26.3(1)pack is updated.
