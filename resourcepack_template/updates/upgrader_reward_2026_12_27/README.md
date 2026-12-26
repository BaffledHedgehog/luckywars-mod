# Upgrader reward shimmer and supplied audio

Manual pack overlay for the user's active 26.3(1) installation. Reload with F3+T.
No client mod or server resource pack distribution is introduced.

The new scoped font `skywars2:new_drop_reward` contains 24 original 22px border
frames: pulsing gold, a circulating bright glint and corner sparkles. It is inspired
by the golden sparkle aesthetic of [Noita's Curse of Greed](https://noita.wiki.gg/wiki/Curse_of_Greed);
no Noita assets or shaders are copied. The 48-tick loop overlays the existing cell
without changing its advance or hiding the green source selection. Existing fonts,
crystal textures, user-repainted keys and shaders remain unchanged.

Only the exact newly won identity is marked. Its page opens automatically, and the
last surviving successful reward can be located again from the existing receipt.
Cosmetic refreshes reuse the same authenticated actions; paging never transfers
the border to another item. Offscreen marks do not refresh the dialog. A committed
next attempt retires the previous mark; Close/start/disconnect clear the viewer.

Audio is converted exclusively from the three local files supplied by the user:

- `false-sound-effect_tM7fJgw.mp3`: short loss cue, as explicitly confirmed.
- `true-sound-effect.mp3`: victory cue after a durable successful settlement.
- `Audio-Treasure_A_jingle.ogg.mp3`: roulette track. Active audio is cropped to
  0.015–8.435s and accelerated 1.684x with preserved pitch, giving exactly 5s PCM
  for the 100-tick timeline. Legacy 40-tick journals retain their 2s timeline.

Loss and victory preserve the supplied timing; all sources are left untouched.
Deliveries are stereo 48 kHz Vorbis with metadata removed. Native sound packets
cannot seek, so 100 current/40 legacy remaining-tail clips resume from the
committed phase after Time Stop or reconnect. They stream lazily and are not
preloaded as 140 decoded buffers. Normal frame updates never restart the music.
The retired `ui.new_drop.spin_tick` event is muted, including for old viewers.
The next accepted deposit stops both preceding result cues before starting music.

`sounds.json` contains only the owned event definitions: **merge its members** into
an existing pack, never replace the whole authored file with this partial overlay.
`tools/build_upgrader_reward_assets.py` performs the guarded merge and checks source
hashes, timings/stereo decoding, all existing PNGs and font/shader preservation.
No external audio or new music generation is used. In-game listening quality has
not been auditioned by the agent.
