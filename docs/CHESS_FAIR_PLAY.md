# Chess fair-play analysis

From the mod checkout, run `python tools/install_chess_stockfish.py` on a
Windows or Linux x86-64 server. The installer verifies the pinned upstream
Stockfish 19 universal archive and installs the executable and upstream license
files in `runtime/chess` under the server directory, which is the parent of the
checkout. It keeps the original archive and receipt under `build/verification`.
The server finds `runtime/chess/stockfish.exe` on Windows and
`runtime/chess/stockfish` on Linux relative to its working directory.
[Stockfish 19 release](https://github.com/official-stockfish/Stockfish/releases/tag/sf_19)

For a different engine installation, set
`-Dskywars2.chess.stockfish=/absolute/path/to/stockfish` before `-jar` in the
server startup command, or set `SKYWARS2_CHESS_STOCKFISH` in the environment.
The JVM property takes precedence over the environment variable and the default
runtime location. Analysis returns `UNAVAILABLE` if the server cannot find an
engine or establish a UCI session.
[Official Stockfish downloads](https://stockfishchess.org/download/)

The worker uses a single engine process and a 24-entry queue. Each search uses
one engine thread, 8 MiB of hash, three candidate lines and limits of 140,000
nodes, 450 ms and depth 14. The worker abandons a search after 1.2 seconds
without a result. An exited or unresponsive engine can be restarted after a
30-second backoff. Linux uses `/usr/bin/nice -n 15` when available. On Windows
the engine has the OS launcher's default priority. The Minecraft server thread
only submits the move snapshot. [Stockfish UCI commands](https://github.com/official-stockfish/Stockfish/wiki/UCI-Protocol-and-Stockfish-Commands)

The opening catalog contains the starting position and every prefix of the
named Lichess opening lines, including transpositions. An optional
`-Dskywars2.chess.openingBook=/absolute/path/to/positions.epd` points to a file
with one four-field FEN position per line. The first 12 moves, sampled positions
in the catalog, checks, positions with fewer than 12 legal moves, and positions
with 10 pieces or fewer are excluded. [Lichess opening catalog](https://github.com/lichess-org/chess-openings)

A counted position needs competitive alternatives, a clear favorite at two
consecutive deeper searches and a different favorite in the depth-5 result.
The report includes the played move, the engine choices and depths, the
centipawn evaluations and the server-observed move time. Where the played move
is in the top three, it also shows the estimated centipawn loss. Position
deduplication and a minimum six-ply gap reduce correlated samples.

A review flag requires at least 18 counted positions, with at least four in
each of three distinct games and at least 90 percent agreement with Stockfish.
It only writes a review log. High suspicion requires at least 24 counted
positions, at least six in each of three distinct games, and at least 95 percent
agreement. At the user's request, a high result automatically starts the falling
Banhammer and kicks that player after the original sound interval. It does not
write a persistent server ban. The coordinator accepts a result only for the
same active party and participant. Duplicate results cannot spawn another hammer
or change its target; cancelled, unavailable and lower-level results never punish.

These are heuristic policy thresholds, not a calibrated probability or proof of
external assistance. Engine agreement measures move quality and tactical search
behavior rather than the source of a player's decisions. Reports have
session-local history. [Lichess accuracy guidance](https://lichess.org/page/accuracy), [Chess.com fair-play process](https://www.chess.com/cheating)
