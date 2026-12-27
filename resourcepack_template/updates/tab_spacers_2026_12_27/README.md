Packet-only TAB spacing
=======================

The server inserts empty spectator PlayerInfo records, using UPDATE_LIST_ORDER
to put a native nine-pixel row after each real player. Negative font advances
remain responsible for horizontal name-frame placement, not vertical row sorting.
Column height is padded to an even value; over 40 real players the fillers are
removed so vanilla's 80-entry limit never displaces a real name.

The sole asset hides vanilla's unknown-ping sprite (latency -1). Actual players
retain the existing custom ping score, including its unknown-value dash. Spectator
fillers do not render scores/hearts. No font or authored shader is overwritten.

Vanilla draws faces globally for encrypted connections. Empty names, showHat=false
and negative spaces cannot hide that face. Current local online-mode=false is
headless; this implementation does not claim invisible faces on an online-mode
server or an encrypted proxy connection. Native visual proof remains required.
