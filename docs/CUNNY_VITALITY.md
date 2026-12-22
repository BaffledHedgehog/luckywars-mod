# Плиты XIII и XV

XIII при успешном использовании обнуляет текущую ману, сытость и насыщение всех
подключённых игроков, кроме владельца. Команда и измерение не ограничивают выбор.
Максимальная мана и базовая регенерация не меняются.

Владелец получает насыщение I и существующее усиление `effect_boost_mana`
(+50% регенерации маны). Оба действуют 600 секунд монотонного реального времени.
Повторное использование обновляет этот срок. Скорость тиков и остановка игрового
времени не превращают его в 12000 серверных тиков. Обычный независимый таймер
зелья регенерации маны сохраняется. Очистка эффектов и обычный сброс игрока
прекращают соответствующие усиления. Истёкшее насыщение не восстанавливается
из старого снимка остановки времени или шахматной комнаты.

XV включает сглаживание урона до конца текущей игры. Сначала применяется обычная
защита и поглощение; предназначенная для HP часть попадает в буфер. Первая выплата
может пройти сразу, затем между выплатами не меньше десяти серверных тиков.
Одна выплата составляет максимум 1 HP, последняя может быть дробной. При задержке
сервера накопленные интервалы не выплачиваются пачкой в одном тике.

Исходный удар сохраняет принятие, анимацию, отбрасывание, статистику и обработчики
попадания. Это относится и к удару, полностью ушедшему в буфер. Выплаты напрямую
меняют HP и не повторяют обработчики попадания. При смертельной выплате сохраняется
обычная проверка защиты от смерти, включая тотем. Новые удары добавляют долг;
повторная активация плиты его не стирает. Паузы предметных механик при остановке
времени и в специальных измерениях распространяются и на выплаты.

После сброса жизни старый долг удаляется, сама способность остаётся до конца игры.
Завершение игры очищает состояние. Снимок для отката сохраняет остаток долга,
задержку следующей выплаты, источник и остаток реального срока XIII.

Розовые строки описания заданы в `skywars2/cunny_items.json`, с `italic: false`.
Переводы дополнения: `resourcepack_template/updates/cunny_vitality_2026_12_22`.


XV actionbar: the shared HUD appends U+E177 plus remaining buffered HP damage
while XV is active and its pending buffer is positive. An empty buffer shows
neither the icon nor zero. Values are red normal-font text, rounded
to two decimal places without trailing zeroes. U+E177 is appended at the end of the existing default.json font providers;
all earlier entries remain unchanged and no separate font is used.
Artist placeholder: `assets/minecraft/textures/font/icons/cunny_damage_buffer.png`
(9x9 RGBA, bitmap height9/ascent8). Matching overlay is
`resourcepack_template/updates/cunny_buffer_hud_2026_12_22`.


XV bypass: native FELL_OUT_OF_WORLD, OUTSIDE_BORDER and GENERIC_KILL damage
never enters the buffer. Its full original damage passes through immediately,
without changing the existing debt, next payment time or retained source.
The shared direct-HP damage path uses the same exclusions.
