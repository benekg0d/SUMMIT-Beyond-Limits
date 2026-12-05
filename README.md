# SUMMIT: Beyond Limits

Symulator wspinaczki wysokogórskiej w stylu low poly. Zaczynasz w obozie bazowym wśród himalajskich dolin i próbujesz dotrzeć jak najwyżej – pilnując tlenu, temperatury ciała, wody, jedzenia i pogody.

Wersja: **0.2.1** (zob. [CHANGELOG.md](CHANGELOG.md)).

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
| `F3` | informacje debug |
| `F5` | szybki zapis |
| `F6` | (test) wywołaj lawinę na stoku nad Tobą |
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

## Nowości 0.2.1
- **Teren:** cały pokryty śniegiem lub lodem (shader dorysowuje wzór lodu), lodospady ze szczelinami i serakami, węższe i płytsze doliny względem szczytów.
- **Rekwizyty:** mosty z drabin nad szczelinami (można po nich chodzić), liny stałe z pikietami na stromych stokach, kopce z masztem i sznurami kolorowych flag przy szczytach. Liny, flagi, mosty i drzewa poruszają się na wietrze.
- **Wiatr:** lokalna ekspozycja (grzbiet mocniej, kocioł słabiej), gorszy chwyt na stromiznach, większy koszt wytrzymałości przy wspinaczce, pochylenie postaci w wiatr, podmuchy spychają w powietrzu.
- **Lawiny:** co kilka minut na stokach nad graczem; ok. 3 s grzmotu ostrzega, potem pył i odłamki lodu. Uderzenie odbiera siły i spycha, dłuższy kontakt zakopuje (zemdlenie).

## Efekty kamery
Bujanie kroków, oddech, uderzenie po lądowaniu, przechył i FOV przy biegu, drżenie od wiatru, dreszcze, chwianie przy niedotlenieniu oraz post-processing (winieta, aberracja chromatyczna, rozmycie, desaturacja, szron, ziarno). Siłę efektów regulujesz w Opcjach (0–150%).

## Pliki
- `settings.properties` – opcje (tworzony obok miejsca uruchomienia)
- `saves/slot1.properties` – zapis gry (zwykły plik tekstowy)

## Struktura kodu (`src/main/java/game`)
| Plik | Rola |
|---|---|
| `Main`, `Game` | start, okno, pętla, stany MENU / PLAYING / PAUSED |
| `Session`, `SaveGame`, `Settings` | dane rozgrywki, zapis, opcje |
| `WorldGenerator`, `Noise`, `World`, `Chunk`, `Tree`, `MeshBuilder`, `Mesh` | teren i świat |
| `Player`, `Vitals`, `Weather`, `Atmosphere` | gracz, parametry życiowe, pogoda, niebo |
| `Camera`, `CameraEffects`, `PostProcess`, `Renderer`, `Shader` | kamera i renderowanie |
| `Ui`, `Hud`, `Menu`, `Input` | interfejs i wejście |
| `ParticleSystem` | cząstki 3D: śnieg, wiatr, wiatr śnieżny, pył i odłamki lawin |
| `AvalancheSystem` | generowane lawiny śnieżne i lodowe |
| `Wind` | lokalna ekspozycja na wiatr (osłonięte kotły vs. odsłonięte grzbiety) |
| `Props`, `PropMesh` | mosty z drabin, chorągiewki przy szczytach, liny stałe |

Shadery: `src/main/resources/shaders` (`block`, `sky`, `post`, `ui`).

## Balans i strojenie
Stałe do zabawy: `Vitals.update` (drenaż, regeneracja), `Weather.Type` (wiatr, widoczność), `Player` (progi nachylenia), `WorldGenerator.PEAK_SCALE` i `SNOW_LINE` (wysokość i wygląd gór).

## Status testów
Kod 0.2.0 i 0.2.1 został napisany bez możliwości uruchomienia okna OpenGL: sprawdzono kompilację (z atrapami API LWJGL/JOML) oraz logikę terenu, mostów, lawin, cząstek i wiatru w symulacjach tekstowych. Shadery GLSL (`block`, `particle`) nie były kompilowane na GPU. Wygląd shaderów, układ HUD i odczucie efektów kamery wymagają testu na Twoim komputerze – zgłoś, co wymaga poprawek.
