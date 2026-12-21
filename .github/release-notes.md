**Хотфикс 0.9.22: UI-хуки для плагинов**

- **Свои вкладки** в нижней панели YouTube (`tabs`, `onTab`).
- **Свои пункты и страницы** в меню настроек мода (`menuItems`, `onMenu`).
- **Плагины общаются друг с другом** (`host.send`, `onMessage`).
- **Кнопки в «Поделиться».** Плагин называет свои кнопки (`shareActions`), и в меню «Поделиться» появляется пункт «Плагины KitsuTube». Без таких плагинов пункта нет.
- **Диалоги и нижние панели YouTube.** `onDialog` отдаёт плагину окно панели сразу после показа.
- Пример плагина: [`plugins/share-button`](https://github.com/siggmaez/KitsuTube/tree/claude/changes/plugins/share-button). Описание — в [README](https://github.com/siggmaez/KitsuTube#плагины).

Старые плагины работают без изменений. Всё остальное из [0.9.21](https://github.com/siggmaez/KitsuTube/releases/tag/v0.9.21).

Мод YouTube для Android 12+ на основе YouTube **21.35.448**. Установка: скачайте `KitsuTube-0.9.22-yt21.35.448.apk` и поставьте поверх, либо обновите через KitsuStore.
