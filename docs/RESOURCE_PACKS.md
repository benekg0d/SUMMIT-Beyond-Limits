# Paczki zasobów (aktualizacja 0.3.4)

```
resourcepacks/<nazwa>/
  pack.json
  pack.png                     (opcjonalnie)
  assets/summit/textures/items/ice_axe.png   (nadpisuje zasób gry o id summit:textures/items/ice_axe.png)
  assets/summit/fonts/ui.ttf                 (0.3.4: czcionka interfejsu)
  assets/summit/fonts/ui_fallback.ttf        (0.3.4: czcionka zapasowa – cyrylica)
  assets/summit/sounds/ambient/snow_fall.wav (0.3.4: dźwięk – MP3 albo WAV o tej samej nazwie)
  assets/<id_moda>/…           (można podmieniać też grafiki modów)
```
`pack.json`:
```json
{ "schemaVersion": 1, "name": "Warm Icons", "description": "…", "version": "1.0", "author": "…", "packFormat": 1 }
```
- Włączanie i kolejność: menu **Paczki zasobów** (▲ = wyższy priorytet), zapis w `config/resourcepacks.json`.
- Kolejność wyszukiwania: aktywne paczki (od góry) → `assets/` użytkownika → mody → zasoby gry.
- **Paczka nie zmienia rozgrywki:** pliki danych (`data/…`, JSON przedmiotów) w paczce są ignorowane; liczą się tylko `assets/`.
- Limity: PNG ≤ 4 MB i ≤ 2048×2048 px, czcionka ≤ 8 MB, dźwięk ≤ 32 MB (po zdekodowaniu ≤ 64 MB PCM, ok. 5–6 min stereo 48 kHz), inne ≤ 16 MB. Zbyt duży/uszkodzony plik → użyty zasób bazowy + wpis w diagnostyce. Brak tekstury → magentowa szachownica.
- Zmiana paczek w menu działa **bez restartu**: tekstury, atlas czcionki i dźwięki są wczytywane ponownie.

## Co można podmienić
| Zasób | Identyfikator | Wymagania |
|---|---|---|
| Ikony przedmiotów | `summit:textures/items/<nazwa>.png` | PNG |
| Ikony parametrów HUD | `summit:textures/ui/stat_*.png` | PNG |
| Czcionka interfejsu | `summit:fonts/ui.ttf` | TTF/OTF ze **wszystkimi znakami ASCII i polskimi** (ąćęłńóśźż ĄĆĘŁŃÓŚŹŻ) – inaczej odrzucona |
| Czcionka zapasowa | `summit:fonts/ui_fallback.ttf` | TTF/OTF z **cyrylicą** (А–я, Ёё); używana dla znaków, których nie ma czcionka główna |
| Dźwięki | `summit:sounds/ambient/*.mp3`, `summit:sounds/player/*.mp3` | MP3 albo WAV; dla WAV nazwa z rozszerzeniem `.wav` (np. `snow_fall.wav` zastępuje `snow_fall.mp3`) |
| Nowy dźwięk lawiny | `summit:sounds/ambient/avalanche.mp3` / `.wav` | gra odtwarza go, jeśli istnieje (domyślnie: pękający lód) |

Lista dźwięków gry: `ambient/` – `mountain_wind`, `winter_wind`, `blizzard_ambience`, `snow_fall`, `ice_shattering`; `player/` – `footstep1` … `footstep14`, `fast_breathing`, `panicked_breathing`.

Czcionka paczki jest skalowana jak czcionka gry (Barlow Condensed, wąska) – szeroka czcionka może się nie zmieścić w przyciskach. Licencje czcionek gry: `src/main/resources/licenses/` (SIL OFL 1.1). Dołączając czcionkę do paczki, sprawdź jej licencję.

`gradlew validateGameData -PvalidatePacks=KATALOG` sprawdza paczkę bez uruchamiania gry: obrazy, czcionki (parsowanie i wymagane znaki), dźwięki (dekodowanie i długość), nazwy plików, limity.

Przykład: `examples/resourcepacks/Warm_Icons`.
