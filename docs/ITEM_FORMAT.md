# Format przedmiotu (`schemaVersion` 1)

Plik JSON = jeden przedmiot. Bazowe: `src/main/resources/data/summit/items/*.json` (lista w `index.json`).
Mody: `mods/<id>/data/items/*.json`. Użytkownik: `data/items/*.json` (przestrzeń nazw `user`).

```json
{
  "schemaVersion": 1,
  "id": "alpine_extras:merino_jacket",
  "name": "item.alpine_extras.merino_jacket.name",
  "description": "item.alpine_extras.merino_jacket.desc",
  "category": "clothes",
  "weight": 0.9,
  "maxStack": 1,
  "maxDurability": 120,
  "equipmentSlot": "jacket",
  "color": "#8A5A3C",
  "icon": "alpine_extras:textures/items/merino_jacket.png",
  "actions": ["equip", "unequip", "drop"],
  "properties": { "insulation": 0.45, "wear": { "cold": 0.02 } }
}
```

## Pola
| Pole | Typ | Opis |
|---|---|---|
| `schemaVersion` | int | musi być `1` |
| `id` | `ns:nazwa` | wymagane; `ns` = id moda (`summit` tylko dla gry, `user` dla `data/items`); małe litery, cyfry, `_` |
| `legacyNames` | string[] | stare nazwy enumów (migracja zapisów 0.3.1) |
| `name`, `description` | klucz lokalizacji | teksty w `localization/pl|en|ru.properties`; brak tekstu → nazwa wyliczona z id |
| `category` | `climb` `clothes` `survival` `food` `tools` | zakładka/filtr w ekwipunku |
| `weight` | kg | ≥ 0 |
| `maxStack` | int | 1 = niestackowalny; stosy łączą się tylko przy tym samym ładunku i zużyciu, a przedmiotów z `chargeType` ≠ `none` nie da się dzielić w UI (0.3.4) |
| `maxDurability` | float | 0 = brak |
| `chargeType` | `none` `oxygen` `water` `fuel` `rope` | licznik ładunku |
| `maxCharge`, `chargeWeightKg` | float | pojemność i waga na jednostkę ładunku |
| `equipmentSlot` | `helmet goggles jacket gloves backpack harness boots crampons axe` | |
| `use` | `none drink eat cook melt pitch oxygen heal dex diamox` | akcja po użyciu |
| `color` | `#RRGGBB` | kolor zastępczej ikony i znacznika w świecie |
| `icon` | `ns:ścieżka.png` lub `null` | `null` = ikona rysowana z prymitywów |
| `model` | `null` | zarezerwowane (brak modeli 3D do 0.3.4) |
| `actions` | string[] | dozwolone akcje: `equip unequip drop …` |
| `properties` | obiekt | patrz niżej |

Liczby spoza zakresu, NaN, złe typy i zduplikowane pola są odrzucane z komunikatem (zakładka **Dane gry → diagnostyka**, log).

## `properties` (znane klucze – tylko te wpływają na grę)
`insulation`, `impactMultiplier`, `packCapacityKg`, `harness`, `iceAxe`, `brakingMultiplier`, `cramponsGrip`, `iceScrew`, `oxygenMask`, `stove`, `calories`, `staminaBoost`, `warmth`, `fuelCost`, `requiresStove`, oraz zużycie `wear.moving`, `wear.ice`, `wear.climbing`, `wear.arresting`, `wear.cold`.
Nieznany klucz jest zachowany, ale ignorowany, z ostrzeżeniem.

Jak działają: izolacja sumuje się dla ubrań (× jakość), `impactMultiplier` mnoży się, `packCapacityKg` ustala udźwig, `iceAxe`+`brakingMultiplier` – hamowanie, `cramponsGrip` – przyczepność (skalowana zużyciem), `calories/staminaBoost/warmth` – efekt jedzenia i picia, `wear.*` – ubytek wytrzymałości na jednostkę danej czynności.

## Reguły
- Przedmiot bazowy (`summit:`) nie może zostać nadpisany przez mod; przy konflikcie id wygrywa pierwsze źródło.
- Mod może definiować tylko id ze swojej przestrzeni nazw.
- Brakujący mod w zapisie: przedmiot staje się zastępnikiem z zachowanym id, liczbą i wytrzymałością i wraca po włączeniu moda.
