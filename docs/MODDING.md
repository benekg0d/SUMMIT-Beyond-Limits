# Tworzenie modów (0.3.2, aktualizacja 0.3.4)

Mod to **dane**, nie kod: gra nigdy nie wykonuje skryptów ani klas z moda.

## Struktura
```
mods/<id>/
  mod.json
  data/items/*.json          (przedmioty, zob. ITEM_FORMAT.md)
  assets/textures/items/*.png  (ścieżka w grze: <id>:textures/items/x.png)
  localization/pl.properties, en.properties, ru.properties   (UTF-8)
```

## `mod.json`
```json
{
  "schemaVersion": 1,
  "id": "alpine_extras",
  "name": "Alpine Extras",
  "version": "1.0.0",
  "author": "ja",
  "description": "…",
  "modFormat": 1,
  "supportedGameVersions": ["0.3.*"],
  "dependencies": [{ "id": "inny_mod", "minVersion": "1.2" }],
  "conflicts": ["zly_mod"]
}
```
- `id`: `a-z 0-9 _`, 2–32 znaki; `summit`, `user` są zarezerwowane.
- `modFormat` musi wynosić `1`. `supportedGameVersions` dopuszcza `*` (np. `0.3.*`).
- Brakująca zależność, zbyt niska wersja, cykl lub konflikt = mod w stanie **błąd** (z opisem w menu *Mody*), reszta gry działa dalej. Mod deklarujący konflikt z aktywnym modem sam się wyłącza.
- Kolejność ładowania: z `config/mods.json` (przyciski ▲▼ w menu), z poprawką, by zależności były przed zależnymi.

## Przykład
Skopiuj `examples/mods/alpine_extras` do folderu `mods/` (Opcje → Dane gry → Otwórz folder modów), w menu **Mody** kliknij *Zastosuj*. Z włączonym debugiem `F8` dodaje przedmioty moda do plecaka.

## Zapisy i mody
Zapis zapamiętuje użyte mody (`mods.json`). Gdy moda brakuje – gra ostrzega, przedmioty zostają jako zastępniki i wracają po włączeniu moda. Zapis z modem bez moda nie traci danych.

## Bezpieczeństwo / limity
Manifest ≤ 64 KB, plik przedmiotu ≤ 64 KB, lokalizacja ≤ 256 KB, ≤ 1000 przedmiotów na mod; ścieżki z `..`, ścieżki bezwzględne i dowiązania symboliczne są odrzucane. Tryb awaryjny: `--safe-mode`.

## Lokalizacja
Gra obsługuje `pl`, `en` i (od 0.3.4) `ru`. Brak tekstu w aktywnym języku → polski → angielski → nazwa wyliczona z id. Walidator (`validateGameData`) zgłasza INFO „brak tłumaczenia … dla: ru”, gdy mod ma tylko część języków – przykład `alpine_extras` ma wszystkie trzy. Cyrylica jest rysowana czcionką zapasową gry.

## Grafika, czcionki i dźwięki gry
Mod może podmieniać tylko zasoby ze **swojej** przestrzeni nazw (`<id>:…`). Wygląd gry (tekstury `summit:`, czcionki `summit:fonts/…`, dźwięki `summit:sounds/…`) zmienia się **paczką zasobów** – zob. RESOURCE_PACKS.md.

Czego mod **nie może** (0.3.4): dodawać kodu, zmieniać generatora świata, nadpisywać przedmiotów `summit:`, dodawać modeli 3D ani nowych dźwięków odtwarzanych przez grę (zarezerwowane).
