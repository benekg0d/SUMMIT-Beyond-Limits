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
  backups/gen-N/      do 5 poprzednich kompletów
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

Ograniczenie 0.3.2: brak miniatury (`thumbnail.png`) zapisu.
