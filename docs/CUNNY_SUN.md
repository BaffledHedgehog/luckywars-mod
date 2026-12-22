# Плита XVIII: солнце

Native-client repair (2026-12-22): the original zero-area item face was invisible
in literal vanilla 26.3. A tiny nonzero-area south face with unchanged alpha128
and full UVs renders the intended sphere. A clean same-entity/model-only test
keeps Glowing64 and all other state identical. The precise later native pipeline
stage that rejects the degenerate face has not been identified.

The original end-of-frame pass also illegally referenced `minecraft:entity_outline`,
rejecting the entire chain. The repair preserves authored Sobel/Bloom/time passes,
relays the inside flag through the ordinary outline blit into main, and captures
it in a legal private 1x1 target before the other effects. Literal client capture
verifies white world and first-person hand inside, with GUI still readable;
native logs have no inaccessible-target or shader errors. Missing model particle
reference is fixed too. Overlay: `cunny_sun_repair_2026_12_22`.

Earlier standalone GPU qualification was insufficient to detect these two native
integration errors. Current evidence includes actual Minecraft window captures
under `build/verification/cunny-sun-repair-2026-12-22`.

ПКМ расходует одну плиту и создаёт неподвижное солнце радиусом 100 блоков
на текущей позиции владельца в его измерении. Солнце не принадлежит создателю,
не исчезает от его смерти и сохраняется до завершения игры. Отдельных звуков,
притяжения и разрушения блоков нет.

Каждый обычный серверный тик проверяются загруженные сущности в радиусе нагрева.
Расстояние берётся до ближайшей точки хитбокса, поэтому крупная сущность,
пересекающая поверхность, тоже получает соответствующий урон.

| Область | Попытка урона за тик |
| --- | --- |
| Внутри радиуса 100 | 100 000 000, нативный тип lava |
| От поверхности до 50 блоков включительно | 5, нативный тип in_fire |
| Далее до 100 блоков от поверхности включительно | 2, нативный тип in_fire |

Вызывается обычный `hurtServer`. HurtTime не сбрасывается, обычные огнестойкость,
броня, поглощение, защита от смерти и остальные обработчики сохраняются.
Создатель, союзники и существа не получают исключений. Источники урона не содержат
ссылку на создателя. Проверка не запрашивает новые чанки.

На каждое солнце создаётся один общий виртуальный `item_display` в настоящем
центре. Он вручную отправляется всем клиентам соответствующего измерения.
`view_range = Float.MAX_VALUE`, `width = height = 0`: обычный ванильный порог
дистанции покрывает весь мир, отсечение по рамке отключено. Копии возле камер
не нужны, перемещение и поворот игроков не создают обновлений самого солнца.
Ручной трекинг решает отдельную серверную задачу доставки, не загружая центр.

Процедурный шейдер расширяет служебный квад в экранную геометрию, рисует сферу,
свечение и радиальные выбросы с быстрым стартом, замедлением и сокращением хвостов.
Частицы не отправляются серверными пакетами. На экстремальной дальности остаётся
маленькая светящаяся точка. Внутри включается белый проход до захвата кадра
остановки времени: мир и предметы в руках скрыты, замороженный кадр сохраняет
прежний приоритет. Нормальные препятствия перекрывают вид снаружи.

Дополнение ресурспака: `resourcepack_template/updates/cunny_sun_2026_12_22`.
Оно содержит дополненные существующие шейдеры, изолированную текстуру-маркер,
модель и белый проход. Исходные текстуры или шейдеры Noita не копировались.

Проверки разделены: нативный сервер проверяет использование, урон, HurtTime,
смерть создателя, трекинг и откат; настоящий отдельный GPU-рендер проверяет GLSL,
отсечение граней, OIT, глубину, разные размеры кадра и дальность 30 миллионов.
Это не запись из запущенного Minecraft и не замер игрового FPS.


Vanilla distant-display initialization: one shared entity ID is retained.
A new Display in an unloaded client chunk cannot initialize its cached render
state. Far viewers first receive it hidden with recipient-only view_range=0
inside their loaded camera chunk. An ordered Ping/Pong followed by two client
end-ticks precedes relocation to the true center and restoration of unlimited
view_range. Camera movement restarts this one-time barrier; frozen ticks do not
count and unfreeze uses a fresh Ping. No persistent near-camera displays or
per-frame packets are used. Native checks cover stale/duplicate Pongs, early
end-ticks, camera relocation, freeze/unfreeze and the actual native Pong handler.

Final native suites cunny-sun, cunny-vitality, chessroom and chessroom-lifecycle
all passed with normal fixture shutdown. Twenty spatial damage passes took
5,363 microseconds total in this small fixture (993 accumulated damage attempts);
this is not a loaded-server benchmark. The exact final GLSL was rendered on a
GPU with native backface culling, all three OIT phases, both viewport Y signs,
block occlusion, inside white-out, time-stop priority and very distant suns.
No physical Minecraft capture or live-client FPS measurement was performed.
