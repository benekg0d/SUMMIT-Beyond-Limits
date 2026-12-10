# SUMMIT: Beyond Limits

Symulator wspinaczki wysokogórskiej w stylu low poly. Zaczynasz w obozie bazowym wśród himalajskich dolin i próbujesz dotrzeć jak najwyżej – pilnując tlenu, temperatury ciała, wody, jedzenia i pogody.

Wersja: **0.3.4** – *Interfejs ekwipunku, miniatury zapisów, zasoby i język rosyjski* (zob. [CHANGELOG.md](docs/CHANGELOG.md)).

Języki: polski (domyślny), angielski, rosyjski – przełącznik w **Opcje → Język**.

## Wymagania
- JDK 17 lub nowszy do uruchomienia Gradle; build używa toolchaina Java 21 (pobierany automatycznie, zob. [BUILDING.md](docs/BUILDING.md))
- Karta graficzna z OpenGL 3.3
- Domyślnie Windows. Na Linuksie/macOS zmień w `build.gradle`:
  `def lwjglNatives = "natives-linux"` albo `"natives-macos"` / `"natives-macos-arm64"`
  (na macOS dodatkowo uruchamiaj z `-XstartOnFirstThread`).

## Uruchomienie
```
./gradlew run                      # losowy świat
./gradlew run --args="12345"       # konkretne ziarno dla pierwszej „Nowej gry"
```
Ziarno może być też słowem (`--args="everest"`).

## Sterowanie
| Klawisz | Akcja |
|---|---|
| `W A S D` / strzałki | ruch |
| Mysz | rozglądanie się |
| `Shift` | bieg (kosztuje wytrzymałość) |
| `Spacja` | skok |
| `Ctrl` (przytrzymaj) | pozycja zabezpieczona: kucanie w wietrze, hamowanie podczas poślizgu, kontrolowane schodzenie, przewrót przy lądowaniu |
| `I` / `Tab` | ekwipunek |
| `E` | podnieś upuszczony przedmiot w pobliżu / otwórz depozyt obozu lub namiotu |
| `1`–`5` | użyj przedmiotu z paska szybkiego dostępu |
| `Q` / `F` | łyk wody / jedzenie |
| `V` | kuchenka: topienie śniegu, gotowanie |
| `T` | rozbij / zwiń namiot |
| `G` / `H` | wkręć śrubę lodową (własna lina) / wykręć ostatnią |
| `O` / `P` | tlen wł./wył. / zmiana przepływu (2 ↔ 4 l/min) |
| `M` | mapa regionu; `+` / `-` – zoom minimapy |
| `F3` | informacje debug |
| `F5` | szybki zapis (z miniaturą) |
| `F6` | (test) wywołaj lawinę na stoku nad Tobą |
| `F8` | (tylko z włączonym debugiem) dodaj przedmioty modów do plecaka |
| `F12` | zrzut ekranu (`screenshots/` w katalogu danych gry, z HUD) |
| `C` (w pauzie) | kopiuj ziarno świata do schowka |
| `Esc` | pauza / wstecz w menu |

## Ekwipunek (`I`)
- **Przeciągnij i upuść** (LPM): przenoszenie w plecaku i depozycie, łączenie stosów, zamiana miejscami, zakładanie na slot wyposażenia (tylko pasujący przedmiot), zdejmowanie na wybrane miejsce, przypisanie do paska szybkiego dostępu.
- **Pasek szybkiego dostępu:** przeciągnij przedmiot na slot 1–5, przeciągnij slot na inny slot (zamiana), upuść poza panelami (usunięcie przypisania); PPM na slocie – usunięcie, klik – użycie, klawisze `1`–`5` przy zaznaczonym przedmiocie – przypisanie.
- **Shift + LPM:** szybki transfer całego stosu plecak ↔ depozyt.
- **Dzielenie stosu:** przyciski *Podziel ½* i *Oddziel 1* na karcie przedmiotu (przedmioty z zawartością – butle, paliwo, woda – nie dzielą się).
- **Sortowanie:** przycisk *Sortuj* w nagłówku plecaka i depozytu (kategoria, nazwa; łączy niepełne stosy).
- **Filtr kategorii:** zakładki z liczbą stosów; w depozycie niepasujące przedmioty są przyciemnione.
- Udźwig plecaka jest pilnowany przy każdej operacji (częściowy transfer, gdy mieści się tylko część stosu); nic nie ginie ani się nie powiela.

## Menu
- **Menu główne:** Nowa gra, Wczytaj grę, Opcje, Mody i zasoby, Zapisz i wyjdź. Gdy w pamięci jest trwająca sesja (po „Wyjdź" z pauzy), pojawia się też „Wznów grę"; „Zapisz i wyjdź" zapisuje wtedy postęp.
- **Wczytaj grę:** lista zapisów; obok listy podgląd miniatury zaznaczonego zapisu (`thumbnail.png`) z wysokością, czasem gry i datą. *Zarządzaj zapisami* – zmiana nazwy, usuwanie.
- **Pauza (`Esc`):** Wznów, Zapisz grę, Opcje, Wyjdź (do menu głównego – postęp zostaje w pamięci do zamknięcia gry).
- Menu obsługuje mysz (klik, przeciąganie suwaków) oraz klawiaturę (`W/S`, `Enter`, `A/D` dla suwaków).

## HUD
| Element | Co pokazuje |
|---|---|
| Wysokościomierz (lewy górny róg) | m n.p.m., wykres wysokości, tempo wznoszenia, dystans |
| Pogoda | stan, temperatura powietrza i odczuwalna, wiatr (kierunek „z", prędkość) |
| Panel dolny-lewy | miejsce (wioska/obóz), aklimatyzacja, choroba wysokościowa, siła rąk |
| Minimapa (prawy górny róg) | kołowa mapa z pierścieniem N/E/S/W, trasa, obozy, zoom `+`/`-`; obok wysokość, tempo, dystans, współrzędne GPS |
| Status wspinaczki (dół, środek) | stan, ryzyko poślizgu, kąt nachylenia, prędkość |
| Szybki dostęp | sloty 1–5 nad paskiem parametrów |
| Pasek parametrów (dół) | kondycja, temperatura, tlen, nawodnienie, głód, wytrzymałość |

## Mechaniki
- **Region:** trasa Lukla (2860 m) → Namche → … → EBC → Icefall → C1 → C2 → C3 na stałej geografii (zob. [EVEREST_REGION.md](docs/EVEREST_REGION.md)); wysokość `m n.p.m. = 3500 + wysokość_świata × 18`, Everest 8849 m.
- **Wspinaczka:** do ~43° zwykły marsz, 43–69° wspinaczka (wolno, kosztem wytrzymałości), powyżej ~69° ściana nie do przejścia. Wyczerpany gracz nie podejmie stromych zboczy.
- **Tlen** maleje wykładniczo z ciśnieniem; wysoko regeneracja sił jest słaba, a maksymalna wytrzymałość niższa.
- **Pogoda** zmienia się co 1,5–3,5 min: zamieć ogranicza widoczność, wzmaga wiatr (spycha i spowalnia) i wychładza.
- **Wioski i obozy:** schronienie, depozyty zapasów (`E`), woda; własny namiot (`T`) to nowy obóz. Ekwipunek, tlen, aklimatyzacja i choroba wysokościowa: [SURVIVAL_EQUIPMENT.md](docs/SURVIVAL_EQUIPMENT.md).
- **Zemdlenie:** długotrwały stan krytyczny (niedotlenienie, hipotermia, odwodnienie, brak energii), lawina albo upadek z dużej wysokości – budzisz się w ostatnio odwiedzonym obozie/wiosce.

## Pomiar wydajności
```
./gradlew cpuBenchmark               # część CPU bez okna: generowanie świata, siatki chunków, klatka symulacji
./gradlew run --args="--benchmark"   # w grze (GPU): 3 fazy po 20 s, VSync wyłączony
scripts/BENCHMARK.bat                # oba pomiary po kolei (Windows)
```
Wyniki benchmarku w grze: `logs/benchmark.txt` oraz `benchmark_<data>.txt` i `.csv` (czasy wszystkich klatek) w katalogu danych gry. Zmierzone na RTX 5050 Laptop, 1080p Ultra: 790–1080 FPS średnio, 1% low ≥ 480 FPS. Zob. [TESTING.md](docs/TESTING.md).

## Budowanie paczki dla testerów
```
./gradlew.bat packageExe        # build/dist-exe/SUMMIT Beyond Limits/SUMMIT Beyond Limits.exe (z własnym JRE)
./gradlew.bat packageTesterZip  # build/distributions/SUMMIT-Beyond-Limits-<wersja>-windows.zip
```
jpackage i dołączane JRE pochodzą z toolchaina Java 21 (testerzy dostają Javę 21). `-PwinConsole=false` ukrywa okno konsoli. Instalator: `packageInstaller` (potrzebny WiX 3.x).

## Zaawansowana wspinaczka (0.2.3)
Wspinaczka jest główną mechaniką. Stok można pokonać na trzy sposoby: iść (do ok. 43°), wspinać się rękami (do 2.3–2.6 zależnie od podłoża) albo, na stromym, schodzić kontrolowanie.

**Podłoże** (kolor terenu = fizyka): *świeży śnieg* (najjaśniejszy) zapada się i nie trzyma chwytów, ale amortyzuje upadki; *twardy śnieg* (szaroniebieski) ma najlepszą przyczepność i trwałe chwyty; *lód* (niebieski) ślizga się już od ok. 24°, chwyty są kruche, nie da się na nim wyhamować i jest bardzo twardy przy upadku.

**Chwyty i podparcie:** cztery punkty (obie ręce i stopy) o jakości 0–100%, wymieniane co ok. 0,9 m w rytmie wspinaczki. Dobre podparcie przyspiesza ruch i chroni przed poślizgiem; trzy dobre punkty to pozycja odpoczynkowa, w której ręce się regenerują. Chwyty się urywają (szybciej w podmuchach i przy zmęczonych rękach). Lina stała daje pewny chwyt i asekurację.

**Ręce** mają osobną wytrzymałość (zimno, tlen i nawodnienie obniżają jej maksimum). Przy niskim stanie rośnie ryzyko puszczenia chwytu, a przy zerze spadasz.

**Poślizgi:** miernik ryzyka rośnie na oblodzonych i stromych stokach i po zdarzeniach (urwany chwyt, potknięcie, lądowanie). Po przekroczeniu zaczyna się zsuw; **Ctrl** hamuje (czekan/ręce): dobrze na twardym śniegu, słabo na świeżym, prawie wcale na lodzie. Po zsuwie lub upadku energia zostaje (pęd w powietrzu i na lodzie).

**Równowaga:** podmuchy, zmęczenie, zimno i chwiejny most wytrącają z równowagi (przechył kamery, potknięcie). W silnym wietrze kucnij (**Ctrl**).

**Schodzenie:** na stromym stoku w dół trzymaj **Ctrl** (zejście kontrolowane, wolniej, mały koszt rąk); bez niego grozi poślizg.

**Lądowanie:** liczy się składowa uderzenia prostopadła do stoku. Świeży śnieg amortyzuje, lód nie; Ctrl = przewrót (−25%); na stoku energia zamienia się w zsuw.

## Nowości 0.2.1
- **Teren:** cały pokryty śniegiem lub lodem (shader dorysowuje wzór lodu), lodospady ze szczelinami i serakami, węższe i płytsze doliny względem szczytów.
- **Rekwizyty:** mosty z drabin nad szczelinami (można po nich chodzić), liny stałe z pikietami na stromych stokach, kopce z masztem i sznurami kolorowych flag przy szczytach. Liny, flagi, mosty i drzewa poruszają się na wietrze.
- **Wiatr:** lokalna ekspozycja (grzbiet mocniej, kocioł słabiej), gorszy chwyt na stromiznach, większy koszt wytrzymałości przy wspinaczce, pochylenie postaci w wiatr, podmuchy spychają w powietrzu.
- **Lawiny:** co kilka minut na stokach nad graczem; ok. 3 s grzmotu ostrzega, potem pył i odłamki lodu. Uderzenie odbiera siły i spycha, dłuższy kontakt zakopuje (zemdlenie).

## Efekty kamery
Bujanie kroków, oddech, uderzenie po lądowaniu, przechył i FOV przy biegu, drżenie od wiatru, dreszcze, chwianie przy niedotlenieniu oraz post-processing (winieta, aberracja chromatyczna, rozmycie, desaturacja, szron, ziarno). Siłę efektów regulujesz w Opcjach (0–150%).

## Dane użytkownika
Gra trzyma wszystko poza folderem instalacji (aktualizacja nigdy nie kasuje zapisów, ustawień ani modów):
- Windows: `%APPDATA%\StiffSocksStudio\SUMMIT\`; Linux: `~/.local/share/StiffSocksStudio/SUMMIT/`; macOS: `~/Library/Application Support/StiffSocksStudio/SUMMIT/`
- tryb przenośny: plik `portable.flag` obok gry (albo `-Dsummit.portable=true`) → folder `SUMMIT/` obok gry
- `-Dsummit.home=<ścieżka>` wymusza dowolny katalog (używane przez testy)

Struktura: `data/ assets/ localization/ mods/ resourcepacks/ config/ saves/ screenshots/ logs/ crash-reports/`. Zrzuty ekranu (`F12`) i wyniki benchmarku trafiają tu od 0.3.4 (wcześniej do katalogu roboczego).
W menu: **Opcje → Dane gry** otwiera te foldery i pokazuje diagnostykę. Szczegóły: [SAVE_FORMAT.md](docs/SAVE_FORMAT.md), [MODDING.md](docs/MODDING.md), [RESOURCE_PACKS.md](docs/RESOURCE_PACKS.md), [ITEM_FORMAT.md](docs/ITEM_FORMAT.md).

Uruchomienie z `--safe-mode` wyłącza wszystkie mody.

## Dokumentacja
[ARCHITECTURE.md](docs/ARCHITECTURE.md) · [BUILDING.md](docs/BUILDING.md) · [TESTING.md](docs/TESTING.md) · [MODDING.md](docs/MODDING.md) · [ITEM_FORMAT.md](docs/ITEM_FORMAT.md) · [SAVE_FORMAT.md](docs/SAVE_FORMAT.md) · [RESOURCE_PACKS.md](docs/RESOURCE_PACKS.md) · [EVEREST_REGION.md](docs/EVEREST_REGION.md) · [SURVIVAL_EQUIPMENT.md](docs/SURVIVAL_EQUIPMENT.md) · [ROADMAP.md](docs/ROADMAP.md) · [CHANGELOG.md](docs/CHANGELOG.md)

Podgląd interfejsu 0.3.4 (render programowy, nie z gry): `tools/ui_preview/`.

Przykłady: `examples/mods/alpine_extras` (mod) i `examples/resourcepacks/Warm_Icons` (paczka zasobów) – skopiuj do folderów `mods/` i `resourcepacks/`.

## Struktura kodu (`src/main/java/game`)
| Plik | Rola |
|---|---|
| `Main`, `Game` | start, pętla, maszyna stanów (intro / ładowanie / menu / gra / pauza / ekwipunek / mapa), zapis z miniaturą |
| `GameWindow`, `LoadingFlow`, `MenuScene`, `PlayController`, `BenchmarkRunner` | (0.3.4, wydzielone z `Game`) okno i pełny ekran, intro i ekrany ładowania, świat w tle menu, rozgrywka/utrata przytomności/autozapis, `--benchmark` |
| `items/`, `resources/`, `save/`, `modding/`, `util/`, `validation/` | system przedmiotów z JSON, ResourceManager (tekstury, czcionki, dźwięki), zapisy JSON i miniatury, mody i paczki, JSON/ścieżki/katalogi, walidacja danych (patrz [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)) |
| `Session`, `SaveGame`, `LegacySave`, `Settings` | dane rozgrywki, zapis JSON, import zapisu 0.3.1, opcje |
| `Expedition`, `Inventory`, `InventoryActions`, `Stack`, `DroppedItems` | plecak, wyposażenie, depozyty, obozy, liny; operacje ekranu ekwipunku |
| `WorldGenerator`, `EverestRegion`, `Noise`, `World`, `Chunk`, `Tree`, `Rock`, `CampMesh`, `MeshBuilder`, `Mesh` | region Everestu, teren i świat |
| `Player`, `PlayerModel`, `Vitals`, `Weather`, `Atmosphere` | gracz i jego model, parametry życiowe, pogoda, niebo |
| `Camera`, `CameraEffects`, `PostProcess`, `Renderer`, `Shader`, `ThumbnailCapture` | kamera, renderowanie, przechwycenie klatki do miniatury zapisu |
| `Ui`, `FontAtlas`, `Hud`, `Menu`, `InventoryScreen`, `MapScreen`, `Input`, `Lang` | interfejs (atlas czcionki z cyrylicą), ekrany, wejście, lokalizacja |
| `ParticleSystem` | cząstki 3D: śnieg, wiatr, wiatr śnieżny, pył i odłamki lawin |
| `AvalancheSystem` | generowane lawiny śnieżne i lodowe |
| `Wind` | lokalna ekspozycja na wiatr (osłonięte kotły vs. odsłonięte grzbiety) |
| `ClimbingSystem`, `SlipSystem`, `BalanceSystem`, `SurfaceType`, `ClimbFx` | zaawansowana wspinaczka: chwyty i podparcie, poślizgi, równowaga, rodzaje podłoża, reakcje kamery |
| `SoundManager` | dźwięk (MP3/WAV przez ResourceManager) |
| `Log`, `Version`, `Screenshot`, `PerfStats`, `DebugInfo` | dziennik, wersje, zrzuty ekranu, statystyki klatek i panel F3 |
| `Props`, `PropMesh` | mosty z drabin, chorągiewki przy szczytach, liny stałe |

Shadery: `src/main/resources/shaders` (`block`, `sky`, `post`, `ui`, `particle`). Zasoby podmienialne przez paczki: `src/main/resources/assets/summit/` (tekstury, czcionki `fonts/`, dźwięki `sounds/`). Licencje czcionek: `src/main/resources/licenses/`.

## Balans i strojenie
Stałe do zabawy: `Vitals.update` (drenaż, regeneracja), `Weather.Type` (wiatr, widoczność), `Player` (progi nachylenia), `WorldGenerator.PEAK_SCALE` i `SNOW_LINE` (wysokość i wygląd gór).

## Status testów
Kod powstaje w środowisku bez GPU i bez dostępu do Maven Central. W 0.3.4 uruchomiono **153 testy JUnit 5** (prawdziwy JUnit 5.10 z pakietów systemu, kompilacja z atrapami API LWJGL/JOML – nie przez Gradle), programy regresyjne, walidację danych, pomiar CPU i programowy podgląd UI (Java2D). Gry z OpenGL ani dekodera MP3 (MP3SPI) nie uruchomiono w środowisku deweloperskim; benchmark na GPU wykonano na docelowym laptopie (gra działa po podziale `Game.java`). Szczegóły i lista rzeczy do ręcznego sprawdzenia: [TESTING.md](docs/TESTING.md).

## Licencja

Wszelkie prawa zastrzeżone – STIFF SOCKS STUDIO. Szczegóły: [LICENSE](LICENSE).
