# Chess opening positions

Generated from the five opening volumes in [lichess-org/chess-openings at 48a8c0e733fa](https://github.com/lichess-org/chess-openings/tree/48a8c0e733facfdc9a3723fe882e51ec28014074). The source data is distributed under CC0 1.0, whose text is included in `OPENING_DATA_CC0.txt`.

The generator uses python-chess 1.11.2 to read the PGN column of each TSV and
replay all 3865 main lines from the initial position. It adds the
initial position and the position after every move to a set, sorts the
resulting 7982 keys, and writes one ASCII key per LF-terminated line.
Each key preserves the FEN board, side to move and castling rights and uses
`-` for the en-passant field. This conservatively excludes positions that
differ from a catalogued opening only in their en-passant rights. The key
matches transpositions as well as positions reached by the original line.

SHA-256 `1211ea70b08ce6c14e353d272884e6e5e6ec579ac26466f48c7b798ffda250be`
