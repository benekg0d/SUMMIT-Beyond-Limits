# Format zapisu (`SAVE_FORMAT` 4, `schemaVersion` 1)

```
saves/expedition_001/
  metadata.json       nazwa, daty, wersja gry, ziarno (string), generator, czas gry, wysokość, wymagane mody,
                      sumy SHA-256 i generacje pozostałych plików (zapisywany OSTATNI)
  world.json          ziarno, generator (summit:everest) + wersja, pogoda, ostatni obóz, czas gry
  player.json         pozycja, kamera, parametry życiowe, aklimatyzacja
  inventory.json      stosy: id, count, charge, durability, uid
  equipment.json      założone przedmioty wg slotów
  camps.json          obozy i depozyty
  dropped_items.json  przedmioty upuszczone w świecie
  mods.json           lista wymaganych modów
  thumbnail.png       (0.3.4, opcjonalnie) miniatura 320×180 – klatka sceny bez HUD z chwili zapisu
  backups/gen-N/      do 5 poprzednich kompletów (z miniaturą)
```
Teren **nie** jest zapisywany – wynika z ziarna i wersji generatora (`WORLD_GEN` = 3, bez zmian względem 0.3.1).

## Spójność
Zapis idzie do katalogu `.staging`, każdy plik pisany atomowo (plik tymczasowy + przeniesienie), `metadata.json` na końcu. Przy wczytaniu sprawdzane są sumy; przy niezgodności gra odtwarza zapis z najnowszej poprawnej kopii `backups/gen-N` i ostrzega. Przerwany zapis (np. wyłączenie prądu) zostawia poprzedni komplet nietknięty.

## Wersjonowanie i zgodność
- Zapis z nowszym `schemaVersion`/innym generatorem jest odrzucany z komunikatem (nie jest zmieniany).
- Nieznane przedmioty (z niedostępnego moda) są zachowane jako zastępniki.
- Wartości NaN/ujemne/ponad limit są naprawiane przy wczytaniu z ostrzeżeniem (z wyjątkiem przedmiotów-zastępników, których nie przycinamy).

## Migracja 0.3.1 → 0.3.2
`slot1.properties` widoczny jest w menu *Zapisy* jako „zapis 0.3.1”; import:
1. kopiuje oryginał do `backups/slot1.properties.0.3.1`,
2. mapuje nazwy enumów na `summit:…`,
3. tworzy nowy zapis JSON, a oryginał zmienia nazwę na `slot1.properties.imported` (nic nie jest kasowane),
4. odmawia importu, gdy `worldGen` ≠ 3 (inny teren) – plik zostaje nietknięty.

## Miniatura (0.3.4)
- Przy zapisie (`F5`, autozapis, *Zapisz grę* w pauzie) gra przechwytuje klatkę sceny 3D **przed** narysowaniem HUD i menu, zmniejsza ją do 320×180 (przycięcie do 16:9, uśrednianie pikseli) i zapisuje jako PNG. Przy wejściu do pauzy miniatura jest odświeżana – „Zapisz i wyjdź” z menu głównego używa właśnie jej. W trakcie zaciemnienia ekranu (utrata przytomności) zostaje poprzednia.
- `metadata.json` dostaje pole `"thumbnail": {"file": "thumbnail.png", "generation": N}` (generacja, z której pochodzi obraz). Pole jest opcjonalne – zapisy 0.3.2/0.3.3 bez miniatury działają bez zmian, a 0.3.3 ignoruje nieznane pole.
- Miniatura **nie** wchodzi do sum kontrolnych: uszkodzona, za duża (> 1 MB lub > 640 px) albo brakująca miniatura nie blokuje wczytania – menu pokazuje wtedy „Brak miniatury”.
- `SAVE_FORMAT` pozostaje 4 (zmiana zgodna wstecz).
