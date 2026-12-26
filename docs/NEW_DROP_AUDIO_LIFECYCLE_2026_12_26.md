# New Drop: private sounds, settlement and saved Santofacts

The accepted attempt already contains the frozen result. Escape/Close now settles
that result immediately through the same transaction used by the normal wheel.
Starting a match settles pending attempts before lobby state changes and again
before loadout/statistics application. Neither path draws another result. A save
failure retains the journal and prevents the match-start boundary from proceeding.

An accepted deposit removes the old identity from inventory, shared upgrade slots
and every saved build in the same atomic debit. Failed persistence restores all
three. Removing references preserves unknown saved-build fields. New output has
its own identity and is not automatically equipped in place of the consumed item.
Build capture/load uses currently owned IDs; shared ordinary upgrade limits still
apply. Native build save rows contain the actual artifact icon/hover, and build
previews include its effects, quality and statistic lines.

When a visible completed attempt leaves no inputs, Cases opens. Closing a pending
attempt settles it first; if that leaves no inputs it also returns to Cases. A
settlement never reopens an already closed viewer. Empty/stale Cases buttons remain
inert. Disconnect/rejoin preserves the frozen journal without rerolling it.

Only the owner's connection receives the scoped `skywars2:ui.new_drop.*` sounds:
one opening cue per entry, a private mournful violin cue after durable loss, and
short ratchet clicks at the eased wheel's peg crossings. Selection/render refresh
does not replay the opening cue. Closing or starting a match stops opening/spin
audio; Time Stop pauses wheel clicks. No world-wide sound broadcast or gameplay
RNG is used. See the [manual pack overlay](../resourcepack_template/updates/new_drop_audio_keys_2026_12_26/README.md)
for source provenance, processing and the restored seasonal key quantity textures.

Verification on Java 25 with one bounded low-priority native JVM:

- `santofacts-native`: actual native attributes/mana, loss removes bonuses and
  selected slots, atomic rollback of inventory/selection/saved references, private
  owner/audience sound packets, no loss cue before commit, Time Stop, Close outcomes,
  visible exhausted return, match-start save-failure guard and successful retry,
  100-tick frozen outcome, old 40-tick compatibility, reconnect/replay idempotence.
- `build-manager`: native dialog codec, real artifact icon/lore in save rows,
  saved preview effects, exact identity capture/load, shared caps, durable loss
  cleanup and inability to restore a lost artifact.
- `lobby-menu-corrections`: all three Pandora/Jack quantity models and preserved
  North styling/counts/prices; empty/stale entry remains inert.
- `cases-native`, `perk-statistics`: passed existing payout/ownership and durable
  statistics regression scenarios.
- Production launched without Carpet and exposes no native check command; fixture
  world restored, child processes exited normally. Archive separation: 12,768
  shared entries identical; Java layout: 1,716 files / 4,758 named types.
- Three final OGGs decoded as 48 kHz stereo with nonempty channels, no clipping and
  faded edges. All 295 existing font/shader files, 3,556 existing sound events and
  six original seasonal-key assets were preserved. No listening/graphical proof
  is claimed; in-game sound quality still needs audition.

Evidence: `build/verification/upgrader-audio-2026-12-26/` (`native-results.json`,
`audio-pack.json`, native/production logs, qualification and installation receipt).
No client patch or server pack distribution. The local server JAR was updated
without starting, stopping or restarting the user's server.
