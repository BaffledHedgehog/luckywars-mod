# One-screen native New Drop GUI

Replaces the separate text-button input and target selectors with one native
dialog canvas. The left panel contains a bounded window into the entire owned
artifact collection (six columns, three rows, eighteen icons). Local arrows in
the fourth panel row change only that window, retaining the chosen input and
target. Arrow hover includes the visible range and total count. Empty cells have
no graphic, tooltip or action.

Each owned icon retains its saved crystal form and color. Hover shows the same
name, quality and three effects as the ordinary Santofact item. A green border
selects the input. The right column offers artifact icons with x2, x5, x10 and MAX
labels; they become actionable after input selection. Target hover contains only
quality and exact chance, with no generated result statistics. One target remains
selected even when several multipliers reach the quality cap.

The middle column holds the existing gold-sector roulette. Its font projection
uses the original authored pixel geometry and server-controlled frame. Selection,
the committed spin, and the result retain the same inventory/target arrangement.
During a spin those controls have no actions. After settlement the collection
refreshes; a successful result can be inspected through its icon's tooltip.

`NewDropCanvas` uses a new scoped font and independent crystal/border layers, so
the green border never tints the saved crystal. Font-map characters remain escaped
in JSON. The read-only reference was the author's `ArmorConfigurator` in the
separate govnozhevanie project: native clickable glyphs, hover text and selection
states. No changes were made to that project. The conceptual layout reference is
[Upgrader items](https://www.curseforge.com/minecraft/mc-mods/upgrader-items);
its code/assets were not imported.

Native dialog actions remain open until the server supplies the refreshed view.
Upgrade and Close are pinned native footer actions, using Confirmation/Notice
dialogs instead of a scrolling multi-action list. Close sends the native
clear-dialog packet, including after gameplay becomes temporarily restricted.
Failed acceptance saves restore the input and refresh the view with a new nonce.
Nonces and epoch checks still protect
each view; the input is checked against current ownership before an atomic debit.
The accepted output, persistence, rollback, disconnect/rejoin and legacy timeline
contracts are unchanged. Displaying the canvas does not draw gameplay RNG.

Assets are generated with `tools/build_new_drop_gui.py`. The update overlay is
`resourcepack_template/updates/new_drop_gui_2026_12_26`. It adds a dedicated font
without replacing the 278 previously authored font/shader files. The active
26.3(1) launcher resource pack is updated separately; no server pack distribution
or client mod is introduced. Existing client patch version is therefore unchanged.

`NewDropGuiChecks`, called by `santofacts-native`, verifies bounded paging through
73 artifacts, owned hover effects, disabled/enabled targets, green selection,
quality-cap behavior and selection without inventory mutation. Existing native
checks exercise actual packet codecs, capabilities, both roll outcomes, unchanged
100-tick animation, old40-tick replay and atomic disk failures.

The graphical fixture `tools/new_drop_gui_client_fixture.py` renders exact native
codec exports in vanilla26.3 on owned Windows desktop2. It restores its private
world on exit and never injects operating-system input. Pointer-driven hover is
not claimed as graphical evidence; hover components and actions are checked by
the native scenario. Final evidence is under
`build/verification/new-drop-gui-2026-12-26`.

Final verification: `santofacts-native`, `lobby-menu-corrections`, `cases-native`
and `new-year-drop-requests` passed. Production without Carpet booted and refused
test commands. Production/test archives retain12,767 byte-identical shared entries;
Java layout verifies1,715 files and4,757 named types. Six literal vanilla scenes
were inspected at480x270 GUI space: idle, input selected, ready, final inventory
window, spin start and spin middle. Columns align, selection borders are green,
the native footer is visible and the rendered pointer moves. No new resource
errors; both fixture worlds restored and the user's active desktop unchanged.

Qualified production SHA256:
`a1a0993ad61f61a0e27d0a0208636b8ba4854f4aa44478401fbc0bd4c26ac6f7`.
Installed locally into `../mods/skywars2.jar`; previous3e376918 retained as rollback.
The normal server was never started or restarted. Reload the separately installed
launcher pack with F3+T to load the new font.
