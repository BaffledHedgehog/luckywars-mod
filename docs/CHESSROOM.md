# XIV: Chessroom

Плита XIV переносит активировавшего игрока и ближайшего доступного игрока
в радиусе 16 блоков в отдельную свободную комнату. Активировавший играет белыми.
Если соперника нет, плита не расходуется. Комнаты независимы друг от друга.

Измерение `skywars2:chessroom` имеет один вертикальный раздел: Y=0..15.
Внутренняя площадка 20×20 содержит доску 16×16, клетки 2×2 и двухблочную
светло-серую окантовку. Серые внешние стены увеличивают период комнат до 22.
На Y=15 расположен потолок из светокамня. Небо чёрное, освещение максимальное.
Предметы, нанесение урона, изменение блоков и выбрасывание предметов запрещены.
Инвентарь при переносе не копируется и не заменяется.

ПКМ по своей фигуре выбирает её; повторный ПКМ снимает выделение. ПКМ по другой
своей фигуре меняет выбор. Доступные пустые клетки зелёные, взятия красные.
ПКМ по клетке назначения или фигуре противника выполняет ход. Превращение пешки
открывает выбор ферзя, ладьи, слона или коня. Движок учитывает шах, рокировку,
взятие на проходе, пат, повторения и правила 50/75 ходов. Автоматически
распознаются обычные случаи недостаточного материала; произвольные заблокированные
позиции не проверяются исчерпывающим поиском всех возможных продолжений.

Фигуры перемещаются за 12 тиков по параболе: высота прыжка равна 1,5 высоты
конкретной экспортированной модели. Подъём замедляется к вершине, спуск ускоряется.
Между серверными точками включена интерполяция длительностью один тик.
Следующий ход доступен после приземления; при рокировке прыгают и король, и ладья.
Звук `skywars2:chess.move` отправляется обоим участникам после завершения последнего
интервала интерполяции. Последний ход перед матом также успевает приземлиться.
Образец деревянного щелчка Kenney преобразован в OGG Vorbis, 44,1 кГц, **моно**.

Команды игрока:

- `/skywars chess resign` — сдаться;
- `/skywars chess draw` — предложить ничью или принять предложение соперника;
- `/skywars chess claim` — заявить доступную ничью;
- `/skywars chess claim e2e4` — заявить ничью с указанным намеренным ходом в UCI.

После мата или сдачи оба возвращаются на исходные позиции; проигравший погибает,
если на момент входа не было активно полномочие Жадности. При согласованной ничьей
оба остаются живы. Выход означает поражение, оставшийся возвращается. Возврат
вышедшего игрока сохраняется в хранилище мира и выполняется при следующем входе.
Завершение основной игры или смена карты отменяет незавершённые партии.

Анализ [fair play](CHESS_FAIR_PLAY.md) выполняется отдельно от основного тика.
Обычный сигнал остаётся записью для проверки. Высокое подозрение автоматически
запускает молот для соответствующего игрока в текущей партии: минимум 24 подходящих
решения, не менее 95% совпадений с глубоким поиском и минимум три партии, содержащие
по шесть подходящих решений. Дебютные и простые позиции не учитываются.
Оператор с уровнем прав 2 может после проверки выполнить
`/skywars chess adjudicate <player>`: молот падает примерно 5,160 секунды под
исходный звук, после чего кикает только указанного участника. Это кик, запись
постоянного бана не создаётся. Так же действует автоматический молот.
Повторные результаты анализа не создают второй молот, а результаты завершённой
партии не применяются к игрокам на других досках.

Модели, переводы и лицензия находятся в
`resourcepack_template/updates/chessroom_2026_12_22/assets/`. Переводы добавляются
в существующие lang JSON объединением ключей. Остальные файлы можно скопировать
с сохранением путей. Обновление не меняет шейдеры.

Presentation update (2026-12-22): `chess_presentation_2026_12_22` adds the
user-provided Aberrant Receptacle ambience as a stereo Vorbis stream. Only the
two participants receive it, at gain 0.25 and original pitch. A shared daemon
wall clock repeats the exact 101.142854-second recording independently of TPS;
fixed delay avoids catch-up bursts. Every party release cancels the loop and
sends a selective stop. The scheduler never reads player/world state.

Both participants receive hidden, infinite Night Vision I in Chessroom. The
ordinary per-tick effect cleanup preserves that effect, and existing return
tickets restore pre-entry effects instead of retaining room vision.

Current visual design is `chess_astra_2026_12_22`, authored by the explicitly
requested GPT-6.3 Astra. It uses 1,212 native quads for all 32 figures, plus a
12-quad selection chevron. Closed vanilla cuboid components, rotations, painted
bevels, trims and jewels produce the Minecraft style without STL voxelization.
The earlier 43,556-plane mesh design and rejected 10,352-plane intermediate
are superseded. Current core/Sun shaders are preserved unchanged.

Each side has one fixed shared authored palette, with at most six shades per
base color. White uses ivory, gold, jade and walnut; Black uses obsidian, gold
and ruby. Palette membership is validated for every texture pixel. Dynamic
vanilla lighting is separate from the authored texture palette.

Selection colors the active figure's outline and floor yellow and shows one
yellow V above it. The V uses one-tick interpolation and a cosine bob of 0.24
blocks over 40 ticks. Deselecting, reselecting, moving and all party cleanup
paths remove the old marker. A checked king's floor has red priority, while
selection still gives that king its yellow outline and V. Check plays the
Lichess piano check sound once on landing to the two session participants.

Both interaction attributes have raw base100 in the room. Native vanilla26.3
caps their effective value at64, covering the whole20x20 board. Entry captures
the original bases plus permanent/transient modifiers in the durable return
ticket; every return restores those exact values and modifier lifetimes.

Each side has600 seconds of monotonic real time. White's first decision is
untimed; Black's clock starts after the first White move lands. The active side
alone spends time; input-blocking move animations are paused. Time is stopped
at the accepted move timestamp, before computing the new board. At zero, the
existing mate-return/attributed-loss path handles the timeout, including Greed.

The two back-wall clocks are actual concrete blocks, never text displays:
white background/black digits at White's wall, reversed at Black's wall.
Each panel is19x7, glyph area17x5, one block per pixel, MM:SS with leading zeros.
Glyph top isY9, panelY4..10. The Black face reverses worldX to read correctly
from inside. Only changed displayed seconds repaint and only changed states
are written. Closing the party restores the gray terracotta wall. Bossbar turn
labels omit the former Chess prefix. Native fixtures verify block pixels,
mirroring, clocks, actual timeout death, selection cleanup and remote input.
