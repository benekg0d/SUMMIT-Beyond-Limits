# SUMMIT: Beyond Limits

Symulator wspinaczki wysokogórskiej w stylu low poly. Zaczynasz w obozie bazowym wśród himalajskich dolin i próbujesz dotrzeć jak najwyżej – pilnując tlenu, temperatury ciała, wody, jedzenia i pogody.

Wersja: **0.3.2** – *Core Architecture & Modding Update* (zob. [CHANGELOG.md](docs/CHANGELOG.md)).

## Wymagania
- JDK 17 lub nowszy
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
| `Q` | łyk wody |
| `F` | batonik energetyczny |
| `E` | podnieś upuszczony przedmiot w pobliżu / otwórz depozyt obozu |
| `F8` | (tylko z włączonym debugiem) dodaj przedmioty modów do plecaka |
| `F3` | informacje debug |
| `F5` | szybki zapis |
| `F6` | (test) wywołaj lawinę na stoku nad Tobą |
| `Ctrl` (przytrzymaj) | pozycja zabezpieczona: kucanie w wietrze, hamowanie podczas poślizgu, kontrolowane schodzenie, przewrót przy lądowaniu |
| `F12` | zrzut ekranu (`screenshots/`, z HUD) |
| `C` (w pauzie) | kopiuj ziarno świata do schowka |
| `Esc` | pauza / wstecz w menu |

## Menu
- **Menu główne:** Nowa gra, Wczytaj grę, Opcje, Zapisz i wyjdź. Gdy w pamięci jest trwająca sesja (po „Wyjdź" z pauzy), pojawia się też „Wznów grę"; „Zapisz i wyjdź" zapisuje wtedy postęp.
- **Pauza (`Esc`):** Wznów, Opcje, Wyjdź (do menu głównego – postęp zostaje w pamięci do zamknięcia gry).
- Menu obsługuje mysz (klik, przeciąganie suwaków) oraz klawiaturę (`W/S`, `Enter`, `A/D` dla suwaków).

## HUD
| Element | Co pokazuje |
|---|---|
| Kompas (góra, środek) | azymut i kierunek świata (N = −Z, E = +X) |
| Wysokość (lewy górny róg) | m n.p.m., ciśnienie, postęp do 8 849 m |
| Pogoda | stan, temperatura powietrza i odczuwalna |
| Prędkość wiatru | km/h, kierunek „z", strzałka względem Twojego spojrzenia |
| GPS (prawy górny róg) | mapa topograficzna, ślad trasy, obóz bazowy, współrzędne |
| Wytrzymałość | zużywana przez bieg, skoki i wspinaczkę |
| Tlen | spada z wysokością i wysiłkiem; poprawia go aklimatyzacja |
| Temp. ciała | spada na zimnie i wietrze; poniżej ~35 °C dreszcze, poniżej 30 °C zemdlenie |
| Nawodnienie | spada z czasem i wysiłkiem; uzupełniaj `Q` |
| Kalorie | spadają z wysiłkiem; uzupełniaj `F` |
| Status wspinaczki (dół, środek) | stan, kąt nachylenia, ryzyko |

## Mechaniki
- **Wysokość:** `m n.p.m. = 3500 + wysokość_świata × 18`. Szczyty sięgają ok. 9 000 m.
- **Wspinaczka:** do ~43° zwykły marsz, 43–69° wspinaczka (wolno, kosztem wytrzymałości), powyżej ~69° ściana nie do przejścia. Wyczerpany gracz nie podejmie stromych zboczy.
- **Tlen** maleje wykładniczo z ciśnieniem; wysoko regeneracja sił jest słaba, a maksymalna wytrzymałość niższa.
- **Pogoda** zmienia się co 1,5–3,5 min: zamieć ogranicza widoczność, wzmaga wiatr (spycha i spowalnia) i wychładza.
- **Obóz bazowy** (pomarańczowy znacznik na GPS): ciepło i uzupełnianie zapasów.
- **Zemdlenie:** długotrwały stan krytyczny (niedotlenienie, hipotermia, odwodnienie, brak energii) albo upadek z bardzo dużej wysokości odsyła do obozu.

## Budowanie paczki dla testerów
```
./gradlew.bat packageExe        # build/dist-exe/SUMMIT Beyond Limits/SUMMIT Beyond Limits.exe (z własnym JRE)
./gradlew.bat packageTesterZip  # build/distributions/SUMMIT-Beyond-Limits-<wersja>-windows.zip
```
Wymaga JDK 17+ (jpackage). `-PwinConsole=false` ukrywa okno konsoli. Instalator: `packageInstaller` (potrzebny WiX 3.x).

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

Struktura: `data/ assets/ localization/ mods/ resourcepacks/ config/ saves/ screenshots/ logs/ crash-reports/`.
W menu: **Opcje → Dane gry** otwiera te foldery i pokazuje diagnostykę. Szczegóły: [SAVE_FORMAT.md](docs/SAVE_FORMAT.md), [MODDING.md](docs/MODDING.md), [RESOURCE_PACKS.md](docs/RESOURCE_PACKS.md), [ITEM_FORMAT.md](docs/ITEM_FORMAT.md).

Uruchomienie z `--safe-mode` wyłącza wszystkie mody.

## Dokumentacja
[ARCHITECTURE.md](docs/ARCHITECTURE.md) · [BUILDING.md](docs/BUILDING.md) · [TESTING.md](docs/TESTING.md) · [MODDING.md](docs/MODDING.md) · [ITEM_FORMAT.md](docs/ITEM_FORMAT.md) · [SAVE_FORMAT.md](docs/SAVE_FORMAT.md) · [RESOURCE_PACKS.md](docs/RESOURCE_PACKS.md) · [ROADMAP.md](docs/ROADMAP.md) · [CHANGELOG.md](docs/CHANGELOG.md)

Przykłady: `examples/mods/alpine_extras` (mod) i `examples/resourcepacks/Warm_Icons` (paczka zasobów) – skopiuj do folderów `mods/` i `resourcepacks/`.

## Struktura kodu (`src/main/java/game`)
| Plik | Rola |
|---|---|
| `Main`, `Game` | start, okno, pętla, stany MENU / PLAYING / PAUSED, autozapis |
| `items/`, `resources/`, `save/`, `modding/`, `util/` | system przedmiotów z JSON, ResourceManager, zapisy JSON, mody i paczki, JSON/ścieżki/katalogi (patrz [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)) |
| `Session`, `SaveGame`, `LegacySave`, `Settings` | dane rozgrywki, zapis JSON, import zapisu 0.3.1, opcje |
| `WorldGenerator`, `Noise`, `World`, `Chunk`, `Tree`, `MeshBuilder`, `Mesh` | teren i świat |
| `Player`, `Vitals`, `Weather`, `Atmosphere` | gracz, parametry życiowe, pogoda, niebo |
| `Camera`, `CameraEffects`, `PostProcess`, `Renderer`, `Shader` | kamera i renderowanie |
| `Ui`, `Hud`, `Menu`, `Input` | interfejs i wejście |
| `ParticleSystem` | cząstki 3D: śnieg, wiatr, wiatr śnieżny, pył i odłamki lawin |
| `AvalancheSystem` | generowane lawiny śnieżne i lodowe |
| `Wind` | lokalna ekspozycja na wiatr (osłonięte kotły vs. odsłonięte grzbiety) |
| `ClimbingSystem`, `SlipSystem`, `BalanceSystem`, `SurfaceType`, `ClimbFx` | zaawansowana wspinaczka: chwyty i podparcie, poślizgi, równowaga, rodzaje podłoża, reakcje kamery |
| `Log`, `Version`, `Screenshot`, `PerfStats`, `DebugInfo` | dziennik, wersje, zrzuty ekranu, statystyki klatek i panel F3 |
| `Props`, `PropMesh` | mosty z drabin, chorągiewki przy szczytach, liny stałe |

Shadery: `src/main/resources/shaders` (`block`, `sky`, `post`, `ui`).

## Balans i strojenie
Stałe do zabawy: `Vitals.update` (drenaż, regeneracja), `Weather.Type` (wiatr, widoczność), `Player` (progi nachylenia), `WorldGenerator.PEAK_SCALE` i `SNOW_LINE` (wysokość i wygląd gór).

## Status testów
Kod 0.2.0 i 0.2.1 został napisany bez możliwości uruchomienia okna OpenGL: sprawdzono kompilację (z atrapami API LWJGL/JOML) oraz logikę terenu, mostów, lawin, cząstek i wiatru w symulacjach tekstowych. Shadery GLSL (`block`, `particle`) nie były kompilowane na GPU. Wygląd shaderów, układ HUD i odczucie efektów kamery wymagają testu na Twoim komputerze – zgłoś, co wymaga poprawek.

## Licencja

Wszelkie prawa zastrzeżone – STIFF SOCKS STUDIO. Szczegóły: [LICENSE](LICENSE).
