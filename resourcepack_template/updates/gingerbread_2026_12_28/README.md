# Пряники

Пак для клиента 26.3. Файлы языков в `assets/minecraft/lang` и `assets/skywars2/sounds.json` содержат только новые ключи. При переносе их нужно объединить с существующими словарями. В локальном паке они уже объединены.

## Сцена

События отсчитываются от начала OGG. Фрагмент получен из предоставленной записи с 361,660 до 421,660 секунды. Серверный класс `GingerbreadVictory` хранит 45 моментов смены фильтра. Длительность составляет 1200 тиков при 20 TPS. На медленном сервере визуальные события могут отставать от звука.

| Тик | Событие |
| --- | --- |
| 0–24 | Плавное затемнение поверхности и неба |
| 24–42 | На месте солнца и луны появляются пряники |
| 47, 56, 66 | Первые три смены фильтра |
| 89–151 | Поэтапная смена материала, превращение мобов, 21 запрос на деревенские дома |
| 170 | Панорама пряников |
| 204 | Первый особняк |
| 255 | Закрытие меню и диалогов, удаление компасов меню |
| 299 | Второй особняк на крыше первого |
| 1200 | Окончание сцены, если победитель не пропустил её раньше |

Дома используют штатные шаблоны игры на сервере. Они строятся порциями без обитателей и без наполнения сундуков. Отложенные работы отменяются при выходе из финала. Нажатие ПКМ предметом в последнем слоте победителя завершает сцену досрочно.

## Графика

На время сцены служебная модель передаёт матрицу камеры, возраст сцены и углы светил через 57 пикселей строки 95 буфера контуров. Этот диапазон следует за строками 75–94. В проходе `lbc:post/zone_border` шейдер восстанавливает положение видимых поверхностей по глубине и проецирует на них пряничный материал в мировых координатах. Изображение неба замыкается смешиванием краёв. Фильтры нот используют существующие шейдеры `signed_effect` и `signed_blindness_fried` под отдельными идентификаторами.

Модели и пиксельные спрайты воспроизводятся скриптом `tools/gingerbread_assets.py`. При изменении `gingerbread_tile.png` синхронизируйте его с `skywars2/textures/effect/ginger_tile.png`.

### Исходные запросы ImageGen

Встроенный ImageGen, исходная фотография из сообщения пользователя. Вторая генерация использовала результат первой как образец.

`assets/skywars2/textures/effect/ginger_sun.png`

> Edit target: the user's attached photograph of a single round Russian pryanik spice cake with mottled cracked white sugar icing on wood. Extract just the large central cake. Preserve the actual photograph's almost spherical contour, orientation, detailed natural golden and dark brown patches and marbled white icing as accurately as possible. Remove neighboring cakes, table, all shadows outside the cake. Reconstruct only tiny clipped areas at the perimeter if necessary. One high resolution photorealistic cake, centered in a square with 3% genuinely transparent clear margin on all four sides. No text, no glow, no border.

`assets/skywars2/textures/effect/ginger_sky.png`

> Create a very wide 2:1 full spherical equirectangular skydome photo texture, 360 degree wraparound environment map for a surreal videogame. The entire universe in every direction is filled with hundreds of tightly stacked huge round domed Russian pryanik gingerbread spice cakes like this reference image, each with a different marbled cracked chalk white sugar coating on glossy caramel brown dough. A towering rugged mountain ridge of cakes all around the viewer. Some large ones close enough to touch, many smaller and more distant rolling hills and valleys behind, dramatic warm side lighting on the icing and deep chocolaty shadows in between, subtle hazy golden light from top. Hyper detailed glorious food photography. Fill the image edge to edge, no empty sky, no table, no text, no people. Seamless horizontal wrap, left and right edges connect, spherical distortion at poles.
