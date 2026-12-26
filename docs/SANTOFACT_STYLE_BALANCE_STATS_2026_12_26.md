# Santofact styling, drop balance and shared perk statistics

Santofacts now use the ordinary character-upgrade presentation: white non-italic
names, gray non-italic effect lines prefixed with `>`, then gold/yellow quality
metadata. Equipped items reuse the ordinary selected label and glint. The collection
entry has the requested description. Without an owned artifact it uses the original
green `lbc:locked_case` model and the real `swrg:locked_kit_default` title modifier,
with a Santa-source description. Ranked/debug access does not invent ownership.

Both artifact cards and the collection entry finish with the same two pick/win
statistic rows as ordinary perks. Every played artifact has a stable UUID-based
category, while the collection sums all instances, including consumed ones. The
existing match-start snapshot, offline winner path, receipts, deferred writer and
version1 counter file are reused. Artifact choices contribute to the ordinary
upgrade denominator. Counts remain personal and rates global, matching existing
perks. No counters are allocated or incremented just by viewing or selecting a
menu item. Historical artifact use was not recorded before this patch; these new
counters begin with new matches, without inventing backfilled results.

Locked perk buttons retain their real pick/win rows. LBC locks reuse only the
authored statistic expressions from their unlocked source; they do not roll an
unlocked loot item. Ordinary kit/skill locks use the common formatter. Snowman and
Christmas Donkey are included in the existing ordinary-kit statistics family.

New Santa drops use a truncated inverse-square density proportional to
`1/(Q+2)^2` on0..1000. Its theoretical mean is10.4580786. A deterministic sample of
20,000 fully generated artifacts measured10.6705013. Negative coefficients use
`cbrt(U)` of their feasible maximum:87.52% of that sample were in the upper half
of the permitted penalty range. Exact requested quality is preserved; quality1000
still requires the original maximum anchors. The RNG upper edge is capped below1
to avoid a zero-quality0/0 split.

The quality formula, ordinary perk bases, upgrade probabilities, existing owned
artifacts and committed rewards are unchanged. Case journals store the complete
artifact and upgrade journals store the accepted output, so updating generation
does not reroll pending or already earned items.

Verification: one million numerical quantiles,20,000 actual generated artifacts,
boundary/penalty-edge checks, and native `santofacts-native`,
`lobby-menu-corrections`, `cases-native`, `new-year-drop-requests` and
`perk-statistics` all passed. Native checks compare actual artifact styles with
ordinary upgrade items, exercise both collection ownership states and ranked
settings, verify locked statistic rows and selected-item decoration, and test
instance/aggregate counters, reload and receipt deduplication. Production boot
without Carpet passed; production/test archive separation passed. Native worlds
were restored and owned server JVMs exited normally. This patch verifies native
components/codecs and behavior; it does not claim a new pointer-driven graphical
tooltip capture.

Evidence: `build/verification/santofact-menu-style-2026-12-26`.
The separately installed26.3(1) resource pack received only three new translations;
all295 existing font/shader files are byte-preserved. No client patch or server
resource-pack distribution was introduced. Reload the manual pack with F3+T.

Installed production SHA256:
`5b3a1a0c25312dfb758cb26d6e6f996703ddb0f4d96f80cf3c53df58d052b51d`.
Local `../mods/skywars2.jar` matches the qualified release. The previousa1a0993a
release is retained as rollback; the normal server was not started or restarted.
