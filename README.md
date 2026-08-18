# Ghost Cost

**[English](#english)** | **[Русский](#russian)**

---

## <a id="english"></a> English

The mod is available on NexusMods: https://www.nexusmods.com/mindustry/mods/4

# Ghost Cost

A Mindustry overlay mod that shows in the corner of the screen a list of blocks queued for construction but not yet finished (ghosts), along with their total resource cost.

## Features

- Counts all construction-placed blocks: blueprint plans and buildings already under construction.
- Shows the total cost of each resource across all pending blocks, sorted by amount.
- "Reset" button — forces the list to be recalculated.

## Installation

1. Download `ghost-cost.jar` from the releases.
2. Place it in the Mindustry mods folder (`~/.local/share/Mindustry/mods/`).
3. Launch the game.

## Building from source

```bash
javac --release 17 -encoding UTF-8 -cp /path/to/mindustry.jar -d build/classes src/ghostcost/GhostCostMod.java
jar cf ghost-cost.jar mod.json -C build/classes .
```

## Compatibility

Requires Mindustry v159 (build 214+). The mod uses reflection to access the player's internal plan lists, so it may break when class structure changes in new game versions.

## Debugging

The mod writes a diagnostic log to `~/.local/share/Mindustry/ghost-cost-debug.log` (rotated when it exceeds 3 MB).

---

## <a id="russian"></a> Русский

Этот мод доступен на NexusMods: https://www.nexusmods.com/mindustry/mods/4

# Ghost Cost

Оверлей для Mindustry, который показывает в углу экрана список блоков, поставленных на постройку, но ещё не законченных (призраков), и их суммарную стоимость в ресурсах.

## Возможности

- Считает все блоки, поставленные на постройку: витрин-планы и уже строящиеся здания.
- Показывает суммарную стоимость каждого ресурса по всем ожидающим блокам, отсортированную по количеству.
- Кнопка «Сброс» — принудительный пересчёт списка.

## Установка

1. Скачайте `ghost-cost.jar` из релизов.
2. Поместите его в папку модов Mindustry (`~/.local/share/Mindustry/mods/`).
3. Запустите игру.

## Сборка из исходников

```bash
javac --release 17 -encoding UTF-8 -cp /path/to/mindustry.jar -d build/classes src/ghostcost/GhostCostMod.java
jar cf ghost-cost.jar mod.json -C build/classes .
```

## Совместимость

Требуется Mindustry v159 (build 214+). Мод использует рефлексию для доступа к внутренним спискам планов игрока, поэтому может сломаться при смене структуры классов в новых версиях игры.

## Отладка

Мод пишет диагностический лог в `~/.local/share/Mindustry/ghost-cost-debug.log` (ротация при превышении 3 МБ).
