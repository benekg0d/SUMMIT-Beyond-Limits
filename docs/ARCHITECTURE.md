# Architektura 0.3.3

Pakiet `game` (rozgrywka, UI, render) pozostaje; logika danych wydzielona stopniowo (tylko tam, gdzie było to uzasadnione):

| Pakiet | Rola |
|---|---|
| `game.util` | `Json` (parser/zapis z limitami), `ResourceId` (`ns:ścieżka`), `SafeFiles` (zapis atomowy, odczyt z limitem, blokada traversal/symlinków), `GameDirs` (katalogi użytkownika) |
| `game.items` | `ItemType` (uchwyt przedmiotu), `ItemDefinition`, `ItemLoader` (parsowanie + walidacja), `ItemRegistry`, `ItemSource`, `ChargeType` |
| `game.resources` | `ResourceManager` (kolejność wyszukiwania, limity, cache tekstur) |
| `game.save` | `SaveStore` (katalogi zapisów, staging, sumy, kopie, odzyskiwanie) |
| `game.modding` | `ModManager`, `ModInfo`, `ResourcePacks`, `Bootstrap` |
| `game.validation` | `DataValidator` (walidacja danych bez okna i GL, zadanie `validateGameData`), `ValidationReport` |

## Przepływ startu
`Main` → `GameDirs.ensure()` → `Bootstrap.init(safeMode)`: skan modów/paczek → `ItemRegistry.reload(źródła)` → `ResourceManager.configure(...)`. Zmiana modów/paczek w menu wywołuje `Bootstrap.apply()` bez restartu.

## Przedmioty
`ItemType` to końcowa klasa z polami wypełnianymi z JSON; stałe (`ItemType.ICE_AXE`) są stabilnymi uchwytami, więc istniejący kod działa dalej. Przeładowanie rejestru **aktualizuje uchwyty w miejscu**; usunięte stają się zastępnikami (`isMissing()`). `Expedition.recomputeGear` oblicza efekty sprzętu z `properties`, nie z nazw przedmiotów.

## Zapis
`SaveGame` buduje migawkę (`Snapshot`) w wątku gry, `SaveStore` zapisuje ją atomowo (także asynchronicznie przy autozapisie). Zob. SAVE_FORMAT.md. `LegacySave` tylko importuje stary format.

## Zasoby
`ItemIcons`, `UiAssets` pobierają tekstury przez `ResourceManager`. Tekstury GL są tworzone/zwalniane wyłącznie w wątku GL (zwalnianie leniwe po `reload()`).

## Postać gracza (0.3.3)
`PlayerModel` (czysto CPU) liczy pozę z `Player` i `Camera` (stawy w układzie ciała: bok / góra / przód) i zapisuje prostopadłościany części ciała do `MeshBuilder` w układzie świata. `Renderer` co klatkę czyści własny `MeshBuilder`, buduje model **bez głowy** (kamera FPS jest w oczach) i wysyła go do `DynamicMesh` (`GL_STREAM_DRAW`); rysowanie tym samym shaderem `block` po chunkach. Ciało jest odsunięte 0,10–0,16 m za oczy (więcej przy patrzeniu w dół), tak by żaden wierzchołek nie znalazł się bliżej oka niż 0,14 m (płaszczyzna near = 0,1 m). Brak alokacji w `update`/`build`/`upload` w stanie ustalonym. Menu i benchmark rysują świat bez postaci.

## Decyzje
- Własny JSON zamiast biblioteki: brak nowej zależności i pełna kontrola limitów (głębokość 48, 16 M znaków, odrzucanie duplikatów kluczy i NaN).
- Mody tylko dane – brak powierzchni ataku wykonywania kodu.
- Generator świata i jego wersja nie zostały zmienione, więc zapisy 0.3.1 zachowują ten sam teren.
- `Game.java` nadal jest duży; dalsze rozbicie w ROADMAP (nie robiono go „na siłę”, bez możliwości uruchomienia GL).
