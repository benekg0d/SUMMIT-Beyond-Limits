# Paczki zasobów

```
resourcepacks/<nazwa>/
  pack.json
  pack.png                     (opcjonalnie)
  assets/summit/textures/items/ice_axe.png   (nadpisuje zasób gry o id summit:textures/items/ice_axe.png)
  assets/<id_moda>/…           (można podmieniać też grafiki modów)
```
`pack.json`:
```json
{ "schemaVersion": 1, "name": "Warm Icons", "description": "…", "version": "1.0", "author": "…", "packFormat": 1 }
```
- Włączanie i kolejność: menu **Paczki zasobów** (▲ = wyższy priorytet), zapis w `config/resourcepacks.json`.
- Kolejność wyszukiwania: aktywne paczki (od góry) → `assets/` użytkownika → mody → zasoby gry.
- **Paczka nie zmienia rozgrywki:** pliki danych (`data/…`, JSON przedmiotów) w paczce są ignorowane; liczą się tylko `assets/`.
- Limity: PNG ≤ 4 MB i ≤ 2048×2048 px, czcionka ≤ 8 MB, inne ≤ 16 MB. Zbyt duży/uszkodzony plik → użyty zasób bazowy + wpis w diagnostyce. Brak tekstury → magentowa szachownica.
- W 0.3.2 przez ResourceManager przechodzą ikony przedmiotów i ikony statystyk UI. Czcionka i dźwięki są jeszcze ładowane bezpośrednio z zasobów gry (zob. ROADMAP).

Przykład: `examples/resourcepacks/Warm_Icons`.
