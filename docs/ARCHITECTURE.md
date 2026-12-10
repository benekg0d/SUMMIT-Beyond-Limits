# Architektura 0.3.4

Pakiet `game` (rozgrywka, UI, render) pozostaje; logika danych wydzielona stopniowo (tylko tam, gdzie było to uzasadnione):

| Pakiet | Rola |
|---|---|
| `game.util` | `Json` (parser/zapis z limitami), `ResourceId` (`ns:ścieżka`), `SafeFiles` (zapis atomowy, odczyt z limitem, blokada traversal/symlinków), `GameDirs` (katalogi użytkownika) |
| `game.items` | `ItemType` (uchwyt przedmiotu), `ItemDefinition`, `ItemLoader` (parsowanie + walidacja), `ItemRegistry`, `ItemSource`, `ChargeType` |
| `game.resources` | `ResourceManager` (kolejność wyszukiwania, limity, cache tekstur), `UiFonts` (czcionki UI z kontrolą znaków), `AssetValidator` (pliki paczek/modów: obrazy, czcionki, dźwięki) |
| `game.save` | `SaveStore` (katalogi zapisów, staging, sumy, kopie, odzyskiwanie), `Thumbnail` (miniatura zapisu: zmniejszanie klatki, PNG, odczyt z limitami) |
| `game.modding` | `ModManager`, `ModInfo`, `ResourcePacks`, `Bootstrap` |
| `game.validation` | `DataValidator` (walidacja danych bez okna i GL, zadanie `validateGameData`), `ValidationReport` |

## Pętla i stany gry (0.3.4)
`Game` jest już tylko maszyną stanów (INTRO → LOADING → MENU ↔ PLAYING / PAUSED / INVENTORY / MAP) i spina moduły:

| Klasa | Odpowiedzialność |
|---|---|
| `GameWindow` | okno GLFW i kontekst GL, rozmiar framebuffera/okna, pełny ekran, VSync, kursor → jednostki UI |
| `LoadingFlow` | intro, plan ładowania po starcie (shadery, efekty, tekstury, dźwięki, teren menu, siatki) i ładowanie świata (nowa gra / zapis / import 0.3.1); zgłasza `Host.bootFinished/sessionLoaded/loadAborted` |
| `MenuScene` | świat w tle menu (seed 8848, Obóz II), kamera przelotowa |
| `PlayController` | klawisze rozgrywki, ruch, parametry, pogoda, lawiny, utrata przytomności i powrót do obozu, efekty kamery, model postaci, autozapis; przejścia ekranów i zapis zleca przez `Host` |
| `BenchmarkRunner` | `--benchmark`: 3 fazy, statystyki, raport TXT + CSV w `logs/` |

**Zapis z miniaturą:** `PlayController`/pauza zgłaszają `requestSave(kind)`; `Game.renderGame` po narysowaniu sceny 3D (przed HUD i menu) robi `ThumbnailCapture.capture` (glReadPixels → `Thumbnail.downscale` 320×180) do `Session.thumbnail`, a po klatce wykonuje zapis (`SaveGame.save`/`saveAsync`). Wejście do pauzy też odświeża miniaturę (na wypadek „Zapisz i wyjdź” z menu głównego, gdzie w tle jest już scena menu). PNG kodowany jest w wątku zapisu.

## Przepływ startu
`Main` → `GameDirs.ensure()` → `Bootstrap.init(safeMode)`: skan modów/paczek → `ItemRegistry.reload(źródła)` → `ResourceManager.configure(...)`. Zmiana modów/paczek w menu wywołuje `Bootstrap.apply()` bez restartu.

## Przedmioty
`ItemType` to końcowa klasa z polami wypełnianymi z JSON; stałe (`ItemType.ICE_AXE`) są stabilnymi uchwytami, więc istniejący kod działa dalej. Przeładowanie rejestru **aktualizuje uchwyty w miejscu**; usunięte stają się zastępnikami (`isMissing()`). `Expedition.recomputeGear` oblicza efekty sprzętu z `properties`, nie z nazw przedmiotów.

## Zapis
`SaveGame` buduje migawkę (`Snapshot`) w wątku gry, `SaveStore` zapisuje ją atomowo (także asynchronicznie przy autozapisie). Zob. SAVE_FORMAT.md. `LegacySave` tylko importuje stary format.

## Zasoby
`ItemIcons`, `UiAssets` pobierają tekstury przez `ResourceManager`. Tekstury GL są tworzone/zwalniane wyłącznie w wątku GL (zwalnianie leniwe po `reload()`).

**Czcionki (0.3.4):** `UiFonts.load` czyta `summit:fonts/ui.ttf` (główna; musi mieć ASCII i polskie znaki) i `summit:fonts/ui_fallback.ttf` (zapasowa; musi mieć cyrylicę) przez `ResourceManager`. Plik z paczki, który się nie parsuje albo nie ma wymaganych znaków, jest odrzucany (`ResourceManager.report` → diagnostyka) i używana jest wersja bazowa (`loadBase`). `FontAtlas.build` (czysto AWT) składa atlas: znaki spoza czcionki głównej bierze z zapasowej, dopasowanej wysokością wersalików i zwężeniem; wspólna linia bazowa. `Ui.begin` przebudowuje atlas, gdy zmieni się `ResourceManager.generation()` (zmiana paczek w menu).

**Dźwięki (0.3.4):** `SoundManager.resolve` szuka `summit:sounds/<ścieżka>` (dla `.mp3` także `.wav` o tej samej nazwie z paczki), dekoduje do PCM (`decode`, limit `MAX_PCM_BYTES` dla plików spoza gry) i otwiera `Clip` z gotowego bufora. `syncResources()` (co klatkę) po zmianie generacji zasobów zwalnia klipy i wznawia ambient/oddech z nowych plików.

## Postać gracza (0.3.3)
`PlayerModel` (czysto CPU) liczy pozę z `Player` i `Camera` (stawy w układzie ciała: bok / góra / przód) i zapisuje prostopadłościany części ciała do `MeshBuilder` w układzie świata. `Renderer` co klatkę czyści własny `MeshBuilder`, buduje model **bez głowy** (kamera FPS jest w oczach) i wysyła go do `DynamicMesh` (`GL_STREAM_DRAW`); rysowanie tym samym shaderem `block` po chunkach. Ciało jest odsunięte 0,10–0,16 m za oczy (więcej przy patrzeniu w dół), tak by żaden wierzchołek nie znalazł się bliżej oka niż 0,14 m (płaszczyzna near = 0,1 m). Brak alokacji w `update`/`build`/`upload` w stanie ustalonym. Menu i benchmark rysują świat bez postaci.

## Ekwipunek (0.3.4)
`InventoryActions` – operacje bez myszy i GL (przeciągnij i upuść między strefami PACK / DEPOT / WORN / QUICK, szybki transfer, dzielenie, pasek szybkiego dostępu), testowane w `InventoryActionsTest`. Niskopoziomowo: `Inventory.transferTo` (na konkretny slot, częściowy transfer wg udźwigu, zamiana z kontrolą udźwigu obu stron), `Inventory.canStack` (łączenie tylko przy tym samym ładunku i zużyciu), `Expedition.equipFrom` / `unequipInto`. `InventoryScreen` tylko tłumaczy mysz na te wywołania i rysuje (duch przeciąganego przedmiotu, zielone/czerwone podświetlenie celu).

## Lokalizacja
`Lang.CODES = {pl, en, ru}`; brakujący klucz → polski → sam klucz. `LangConsistencyTest` wymaga identycznych kluczy i znaczników formatu we wszystkich językach oraz glifu w atlasie dla każdego znaku.

## Decyzje
- Własny JSON zamiast biblioteki: brak nowej zależności i pełna kontrola limitów (głębokość 48, 16 M znaków, odrzucanie duplikatów kluczy i NaN).
- Mody tylko dane – brak powierzchni ataku wykonywania kodu.
- Generator świata i jego wersja nie zostały zmienione, więc zapisy 0.3.1 zachowują ten sam teren.
- 0.3.4: `Game.java` rozbity (1079 → ok. 580 linii + 5 klas) przez przeniesienie kodu bez zmian logiki; jedyne celowe różnice opisuje CHANGELOG (zapis po klatce z miniaturą, kierunek kamery przy „Kontynuuj” / „Zapisz i wyjdź”). Nie było możliwości uruchomienia GL – wymaga testu w grze.
- Miniatura nie wchodzi do sum kontrolnych zapisu: jej uszkodzenie nie może zablokować wczytania gry.
- Rosyjska czcionka zapasowa (Fira Sans SemiBold, OFL) zamiast zmiany czcionki głównej – Barlow Condensed nie ma cyrylicy, a zmiana wyglądu polskiego UI nie była celem.
