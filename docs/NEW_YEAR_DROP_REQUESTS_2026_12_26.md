# New Year manual Drop Requests and North key color - 26 December 2026

The three North key shop lots now use aqua names (non-italic). Their quantities,
prices, descriptions, models and purchase logic are preserved.

New Year manual requests use new identities: new_year/drop_request_1 awards
swrg:rewards/drop_4, request_2 awards drop_5, request_3 awards drop_6. Each uses a
separate drop_N_requested completion flag. The item name is translatable through
skywars2.case.new_year_drop_request, with Russian and English manual-pack additions.
The existing manual-prize icon and legendary rarity are reused.

New case4 openings use select_new_year during the Santa event and select_active
otherwise. The New Year legendary pool contains the previous non-request reward
and three fresh requests, at the existing equal inner weights and55/35/10/1outer
weights. The Santa50percent artifact branch is unchanged. The non-New-Year live
legendary pool excludes the retired requests as well.

Original case4/select, case4/legendary and request1..3loot definitions remain
immutable replay resources. Already accepted openings store a source table and
seed; rewriting those tables would invalidate their frozen journals. New openings
never route to the legacy request catalog. Old earned/unfulfilled requests remain
administerable; retiring a reward from future rolls never deletes an existing claim.

LbcDropRequests is still the single request service. Its finite catalog now covers
IDs1..6. The existing owner-only list and made/unmade commands, exact known-name
resolution, native criterion-based imports, offline files, profile transactions,
explicit unmade authority, rejoin projection repair and failure rollback apply to
all six IDs. No separate New Year administration engine or automatic external prize
fulfillment was introduced. Generic manual-unlock commands still exclude all drop
request flags; unrelated tournament trophies remain exactly1..3.

Commands stay the same: /skywars droprequests and
/skywars droprequest made NAME ID or /skywars droprequest unmade NAME ID.
/advancement query NAME swrg:rewards/drop_N and the matching _requested key retain
the existing online/offline semantics. Made requires an earned request. Pending
requires earned and unfulfilled; a bogus saved done field without the real criteria
never fabricates ownership. New Year IDs4..6 are independent of Halloween1..3.

The request behavior is the same as the legacy manual prizes: one permanent earned
flag per ID, with existing legendary duplicate compensation and a separate completion
state. These are not accumulating Santofact inventory items or upgrader inputs.
No external messages or prize delivery are performed; the existing in-game contact hints are shown.

Native verification: new-year-drop-requests covers all three new IDs, live catalog
routing, old accepted payout replay, durable awards, duplicates, owner-only online
and offline made/unmade, list/presence/completion query, reload, stale completion
repair and injected disk failure. Existing admin-commands, cases-native,
santofacts-native and lobby-menu-corrections are regression scenarios; the last
checks all three actual North key name components are aqua. Evidence lives in
build/verification/new-year-requests-2026-12-26. Resource pack additions are manual
in launcher instance26.3(1), with278authored font/shader files unchanged.

Final qualification: all five native scenarios passed, production startup without
Carpet passed, archive separation passed (12,766 shared entries identical), Java
layout passed (1,713 files /4,755 named types). Fixture worlds were restored and
owned JVMs exited normally. No client graphics claim is needed for these text/style
changes; all three real key name components are checked as aqua and non-italic.

Production SHA256: 3e376918c0eb09c5afd80721791adbcf8743425c74d5aab83773f976a1ab148d.
Installed into local ../mods/skywars2.jar; prior057242be saved as rollback. The main
server was not started or restarted. Manual pack languages are already merged;
reload resources to see the localized new prize name. No server pack was enabled.
