# Testy

## Co faktycznie uruchomiono przy 0.3.4 (środowisko: Linux, 2 wątki Xeon 2.1 GHz, bez GPU, bez Gradle i bez Maven Central)
- **Kompilacja** całego kodu (`src/main`, `src/test`, `tools/`) przez `javac` (JDK 21, także z `--release 17`) z uproszczonymi atrapami API LWJGL i JOML – bez błędów. Nie przez Gradle.
- **153 testy JUnit 5 – 153/153 zaliczone**, tym razem na **prawdziwym JUnit 5.10** (pakiet systemowy `junit5`, konsola `junit-platform-console-standalone`), a nie na zamienniku. Nowe w 0.3.4 (24 testy):
  - `InventoryActionsTest` – przeciąganie w plecaku (przeniesienie, łączenie do limitu stosu, zamiana), plecak ↔ depozyt z udźwigiem (częściowy transfer, odrzucona zamiana przeciążająca plecak), zakładanie tylko pasujących przedmiotów, zdejmowanie na wybrany slot, zmiana udźwigu po zdjęciu plecaka, pasek szybkiego dostępu (przypisanie, unikalność typu, zamiana slotów, usunięcie), dzielenie (zachowanie liczby sztuk, brak dzielenia przedmiotów z zawartością, brak miejsca), Shift+klik, liczniki kategorii;
  - `ThumbnailTest`, `SaveThumbnailIntegrationTest` – zmniejszanie klatki (odwrócenie wierszy, przycięcie proporcji), zapis/odczyt `thumbnail.png`, zachowanie poprzedniej miniatury, kopia w `backups/`, uszkodzona/za duża miniatura nie blokuje wczytania, zapis w tle z miniaturą;
  - `FontAndSoundResourcesTest` – czcionki bazowe (polskie znaki, cyrylica), atlas z wszystkimi znakami, podmiana czcionki przez paczkę, odrzucenie czcionki bez wymaganych znaków i uszkodzonej (z diagnostyką), dźwięki przez ResourceManager, WAV z paczki zamiast MP3, nowy dźwięk `avalanche`, odrzucenie zepsutego pliku, limit długości PCM, walidator plików paczki;
  - `LangConsistencyTest` – pl/en/ru: te same klucze, te same znaczniki formatu, brak pustych tekstów, każdy znak ma glif w atlasie; przełącznik języka.
- **Regresja:** `Exp031Test 42`, `GameplayTest 42`, `RegionTest` – OK (uruchomione jako programy `main`).
- **Walidacja danych** (`DataValidator` bezpośrednio, jak `validateGameData`): dane bazowe + `examples/` – PASSED, 0 błędów, 0 ostrzeżeń, 0 informacji.
- **Pomiar CPU** (`CpuBenchmark 42 5`, ten sam program co `gradlew cpuBenchmark`) – wyniki niżej. To **nie** jest docelowy sprzęt ani pomiar GPU.
- **Podgląd UI** (`tools/UiPreview` + `tools/SoftUi`, Java2D zamiast OpenGL): ekwipunek PL i RU (przeciąganie, przyciski, liczniki), lista zapisów z miniaturą, HUD po rosyjsku – obrazy w `tools/ui_preview/`. Pokazuje układ i teksty, nie wygląd z GPU.

### Czego NIE uruchomiono w 0.3.4
- Gry z prawdziwym LWJGL/OpenGL: nowej pętli po podziale `Game.java`, przechwytywania klatki (`glReadPixels`) do miniatury, atlasu czcionki z cyrylicą na GPU, przeciągania myszą w oknie, podglądu miniatur w menu.
- Dekodowania **MP3** (MP3SPI nie było dostępne) – dźwięki gry po przejściu na `ResourceManager` są dekodowane z bajtów zamiast z URL; testy dźwięku użyły WAV. Sprawdź, czy w grze słychać wiatr, kroki i oddech.
- `./gradlew build/test/validateGameData/cpuBenchmark`, `packageExe`, instalatora, Windows i `%APPDATA%`.
- **Benchmarku na GPU** tutaj – wykonał go autor na docelowym laptopie (wyniki niżej).

### Do ręcznego sprawdzenia w grze (0.3.4)
1. Start, intro, ekran ładowania, menu, nowa gra, pauza, wyjście do menu, „Wznów grę”, „Zapisz i wyjdź” (po podziale `Game.java`).
2. `F5`, autozapis, „Zapisz grę” w pauzie → w *Wczytaj grę* obok listy pojawia się miniatura bez HUD; „Zapisz i wyjdź” z menu głównego → miniatura z chwili wejścia do pauzy.
3. Ekwipunek: przeciąganie w plecaku, do/z depozytu (Lukla), na sloty wyposażenia (zła kurtka na kask = czerwona ramka), zdjęcie plecaka przeciągnięciem, pasek szybkiego dostępu (przypisanie, zamiana, upuszczenie poza panelem), Shift+klik, Podziel ½ / Oddziel 1, Sortuj, liczniki zakładek.
4. Opcje → Język → Русский: menu, HUD, ekwipunek (cyrylica ostra, wyrównana z łacińskimi znakami).
5. Paczka zasobów z `fonts/ui.ttf` lub `sounds/...` – po włączeniu w menu tekst/dźwięk zmienia się bez restartu.

## Pomiar CPU 0.3.4 (Xeon 2.1 GHz, 2 wątki, Java 21, zasięg 14 chunków)
| Pomiar | Wynik |
|---|---|
| Nowa gra (`Session`: region + teren startowy) | mediana 47 ms (min 33, max 64), n=5 |
| Siatki 49 chunków startowych | mediana 18,6 ms (≈0,38 ms na chunk) |
| Klatka symulacji (zamieć, cząstki ~4200, lawina, model postaci) | mediana 0,53 ms, 99. percentyl 1,30 ms |

Wniosek: logika gry zajmuje ok. 1–2 ms klatki nawet na słabym CPU – o płynności zdecyduje GPU (renderowanie terenu, cząstek, post-processing). Tego nie dało się zmierzyć tutaj.

## Benchmark na GPU 0.3.4 (docelowy sprzęt, 2026-12-10)
Laptop: NVIDIA GeForce RTX 5050 Laptop GPU (sterownik 621.40), 12 wątków CPU, Windows 11, Java 27.0.1, 1920×1080 pełny ekran, preset **Ultra** (zasięg 20 chunków, cząstki 150%, detal lodu 150%, animacja wiatru), VSync wyłączony. Dwa przebiegi (20:12 i 21:16); liczby z plików CSV (czas każdej klatki):

| Faza | Śr. FPS (przebieg 1 / 2) | 1% low FPS | Mediana klatki | 99. percentyl | 99,9. percentyl | Najgorsza klatka |
|---|---|---|---|---|---|---|
| Czyste niebo (~840 chunków, 0,74 M wierzch.) | 1062 / 1084 | 571 / 578 | 0,86 / 0,84 ms | 1,75 / 1,73 ms | 3,0 / 2,8 ms | 4,5 / 5,2 ms |
| Zamieć (~6400 cząstek) | 858 / 887 | 506 / 482 | 1,11 / 1,06 ms | 1,98 / 2,07 ms | 2,7 / 3,1 ms | 4,1 / 11,6 ms |
| Zamieć + lawina (~7100 cząstek) | 793 / 813 | 484 / 492 | 1,22 / 1,18 ms | 2,07 / 2,03 ms | 2,9 / 2,8 ms | 4,7 / 13,2 ms |

Wnioski:
- Ogromny zapas: nawet 99,9% klatek mieści się w ~3 ms (budżet 60 FPS = 16,7 ms). Ocena benchmarku: „płynnie”.
- Zamieć i lawina kosztują razem ok. 0,35 ms na klatkę (mediana).
- Przebiegi powtarzalne (średnie FPS różnią się o ~3%). Klatki 11,6 i 13,2 ms w przebiegu 2 to pojedyncze zdarzenia (1 na ~17 000 klatek, brak w przebiegu 1) – najpewniej GC/system, nie gra.
- Powtarzalne drobne skoki (4–5 ms) w obu przebiegach: ok. 9,55 s oraz dokładnie przy 20,0 s (przełączenie pogody na zamieć) – jednorazowa praca przy zmianie stanu, nieszkodliwa.
- Przy > 800 FPS benchmark mierzy głównie narzut CPU/sterownika; karta nie jest nasycona. Aby sprawdzić realny limit GPU – rozdzielczość 1440p/4K lub większy zasięg.
- W logu: `[LWJGL] Unsupported JNI version detected, this may result in a crash` – skutek Javy 27 z LWJGL 3.3.4. Od tej poprawki build używa toolchaina **Java 21** (zob. BUILDING.md); kolejny benchmark warto powtórzyć na nim.

## Jak zmierzyć wydajność na docelowym sprzęcie
1. `scripts\BENCHMARK.bat` (albo `gradlew cpuBenchmark` i `gradlew run --args="--benchmark"`).
2. Benchmark w grze: 3 fazy po 20 s (czyste niebo, zamieć, zamieć + lawina), pierwsze 4 s rozgrzewki bez pomiaru, VSync wyłączony, ustawienia jakości z opcji (zmień preset w grze przed uruchomieniem, żeby porównać).
3. Wyniki w `%APPDATA%\StiffSocksStudio\SUMMIT\logs\`: `benchmark.txt` (ostatni), `benchmark_<data>.txt` i `benchmark_<data>.csv` (faza, czas, czas klatki w ms – do arkusza/wykresu). Ocena: 1% low ≥ 60 FPS – płynnie; 30–60 – zmniejsz preset; < 30 – preset Niska.

## Historia: 0.3.3 (to samo środowisko: bez GPU, bez Gradle, bez Maven Central)
- **129 testów jednostkowych** przez prosty zamiennik JUnit – **129/129 zaliczone** (w tym `PlayerModelTest`: części ciała, brak głowy w FPS, stopy na podłożu, odstęp od płaszczyzny near kamery, pozy marszu/wspinaczki/przysiadu, brak realokacji bufora; `DataValidatorTest` i rozszerzone testy walidacji).
- **Regresja:** `Exp031Test 42`, `GameplayTest 42`, `RegionTest` – OK.
- **Walidacja danych** (`DataValidator` uruchomiony bezpośrednio): dane bazowe + `examples/` – PASSED, 0 błędów, 0 ostrzeżeń.
- **Podgląd postaci** z kamery FPS wyrenderowany programowo (rasteryzer CPU, ta sama siatka i parametry kamery) – nie na GPU.
- Nie uruchamiano: gry z prawdziwym OpenGL (render postaci na GPU), `./gradlew test/validateGameData`.

## Historia: 0.3.2 (środowisko bez GPU, bez Gradle, bez Maven Central)
- **Kompilacja** całego kodu `javac` z uproszczonymi atrapami API LWJGL/JOML – bez błędów.
- **81 testów jednostkowych JUnit 5** (`src/test/java`) uruchomionych lokalnie przez *prosty zamiennik* JUnit (własny runner z tymi samymi adnotacjami/asercjami) – **81/81 zaliczone**. Nie uruchamiano ich przez Gradle ani prawdziwy JUnit (brak dostępu do repozytorium). Pierwsze `./gradlew test` na Twoim komputerze to właściwa weryfikacja.
- **Regresja:** `Exp031Test` (seedy 42, 7, −777), `GameplayTest 42`, `RegionTest` – wszystkie OK (uruchomione jako programy `main`).

### Czego nie uruchomiono w 0.3.2
- Gry z prawdziwym LWJGL/OpenGL (okno, shadery, render znaczników przedmiotów, ikon, czcionki).
- Ekranów menu (Zapisy, Mody, Paczki, Dane gry) na prawdziwym GPU; zrobiono tylko podgląd programowy (Java2D) układów.
- `./gradlew build`, `packageExe`, instalatora (jpackage/WiX), działania na Windows z `%APPDATA%`.
- Otwierania folderów z menu (Desktop API), pisania znaków (zmiana nazwy zapisu), autozapisu w tle w prawdziwej grze, pomiarów wydajności na docelowym sprzęcie.
Lista do ręcznego sprawdzenia jest w raporcie wydania i w ROADMAP.md.

## Uruchamianie
```
./gradlew test              # JUnit 5 (153 testy, bez okna/GL)
./gradlew validateGameData  # walidacja danych bazowych i examples/ (raport w build/reports/data-validation)
./gradlew regression        # programy regresyjne: survival, gameplay, region Everest
./gradlew cpuBenchmark      # pomiar CPU (wynik: build/cpu-benchmark-home/logs/cpu_benchmark.txt)
```
## Pokrycie testów
JSON (parser, limity, duplikaty), `ResourceId` i `SafeFiles` (traversal, symlinki), ładowanie i walidacja przedmiotów, rejestr (konflikty, legacy, zastępniki, zgodność balansu z 0.3.1), ekwipunek (łączenie, dzielenie, transfery atomowe, udźwig, NaN), `SaveStore` (atomowość, sumy, kopie, odzyskiwanie), mody (zależności, cykle, konflikty, wersje, lokalizacja, zasoby), paczki (priorytet, limity, brak wpływu na dane), integracja sesji (zapis/odczyt, brakujący mod, wpływ modowego przedmiotu na rozgrywkę, migracja 0.3.1). Od 0.3.4: operacje ekranu ekwipunku, miniatury zapisów, czcionki i dźwięki z paczek, spójność lokalizacji pl/en/ru.

Zasada: testy zależne od GL nie są częścią JUnit; podgląd UI: `tools/UiPreview.java` + `tools/SoftUi.java` (kompilacja z klasami gry; zapisuje PNG do wskazanego katalogu).
