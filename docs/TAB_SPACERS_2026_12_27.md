# Server-side TAB gaps

`TabSpacers` sends one packet-only spectator entry before each real player through
`UPDATE_LIST_ORDER`. They have no world entities, profile-store records, inventory,
gameplay teams or score values. Existing name frames retain their font geometry.
Each column starts with an empty row, including a one-player roster. The first
player follows it and each subsequent player has exactly one gap above them.
Columns have even row counts; padding handles cases such as eleven players.
Above forty real players, fillers are removed rather than consuming vanilla's
eighty visible entries. Stable rosters send no additional per-tick packets.
Connection identity controls initialization, including a reconnect with the same
player UUID. Roster changes remove surplus synthetic UUIDs.

The manual resource-pack addition is a transparent `icon/ping_unknown` sprite.
Existing custom ping scores still display a dash for real players with unknown
latency. Spectator filler records suppress score/heart rendering. Authored fonts,
shaders, name frames and all other ping sprites are preserved.

This does not require the media client. Its unwanted TAB mixin has been removed
from source, and the installed client was restored to the exact previous 0.1.4
release (SHA-256 `6f2ff7b8f73fc7afe8be301595e011a408ad1ddc4e3a010b24e808fc4b1bd72f`).
Released 0.1.5 artifacts remain unchanged as historical evidence. Source version
0.1.6 is reserved for a future client release; it was not built or installed here.

The original native qualification is in `build/verification/server-tab-spacers-2026-12-27`.
`tab-spacers`, `new-year-frames` and `cosmetics-native` passed on the exact final
JAR. The spacer scenario round-trips native PlayerInfo packets for populations
0–41, applies vanilla's column-sizing loop as an independent layout oracle,
checks unique ordered UUIDs/all real entries, verifies quiet unchanged ticks and
same-UUID connection replacement. The production JAR also starts without Carpet.
Both fixture runs exited normally and restored their world. Production/test
archive separation passed with 12,781 shared ZIP entries byte-identical.

The leading-row check in `build/verification/tab-leading-gap-2026-12-27/native2`
also checks the first row in each column and each real player's original order
after a native packet round trip. The same three scenarios passed on this revision.

Rendering limit: vanilla draws faces globally for encrypted connections. Empty
names, negative font advances and `showHat=false` do not hide those faces. The
current local server is offline-mode; direct unencrypted multiplayer connections
are headless. Invisible filler faces behind an encrypted proxy/online-mode server
are not implemented or claimed. No physical TAB screenshot was verified here.
