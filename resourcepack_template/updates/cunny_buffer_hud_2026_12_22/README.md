# XV buffered-damage actionbar icon

Replace `assets/minecraft/textures/font/icons/cunny_damage_buffer.png` with your
9x9 RGBA artwork. Keep the filename; transparency is supported. Bitmap height9,
ascent8 match the existing actionbar icons. Glyph U+E177 is appended at the END
of the existing minecraft default.json providers. All earlier providers remain
unchanged; no separate font is used. The server appends the icon plus remaining
buffered HP damage while XV is active, including zero; red numbers use the same
normal Minecraft font, up to two decimals without trailing zeroes.

Copy assets/ into the main resource pack; merge the final new provider if your
default.json has newer edits. Do not copy this README into the pack.
