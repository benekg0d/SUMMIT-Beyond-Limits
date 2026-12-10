# Roadmap

## Zrobione w 0.3.4 (lista „do zrobienia po 0.3.2/0.3.3”)
- ✅ Miniatura zapisu (`thumbnail.png`) – przechwycenie klatki z GL, podgląd w menu *Wczytaj grę* (zob. SAVE_FORMAT.md).
- ✅ Czcionka (`summit:fonts/ui.ttf`, zapasowa `ui_fallback.ttf`) i dźwięki (`summit:sounds/…`) przez `ResourceManager` – paczki zasobów mogą je podmieniać, z walidacją i powrotem do zasobów gry.
- ✅ UI ekwipunku: przeciąganie myszą, przyciski dzielenia stosu, filtr kategorii z licznikami, sortowanie, zmiana przypisania paska szybkiego dostępu.
- ✅ Odchudzenie `Game.java` (1079 → ok. 580 linii): `GameWindow`, `LoadingFlow`, `MenuScene`, `PlayController`, `BenchmarkRunner`.
- ✅ Narzędzia pomiaru wydajności: `gradlew cpuBenchmark`, `--benchmark` z raportem CSV w katalogu danych gry, `scripts/BENCHMARK.bat`. Zmierzono CPU oraz **GPU na docelowym laptopie** (RTX 5050 Laptop, 1080p Ultra: 790–1080 FPS średnio, 1% low ≥ 480 FPS – TESTING.md).
- ✅ Build na toolchainie Java 21 LTS (Java 27 dawała ostrzeżenie LWJGL o nieobsługiwanej wersji JNI); naprawione zadania `regression*` w `build.gradle`.
- ✅ Lokalizacja rosyjska znów utrzymywana: pełny zestaw kluczy, cyrylica w atlasie czcionki, `ru` w przełączniku języka, test spójności języków.

## Do zrobienia
- Benchmark na GPU: powtórzyć na Javie 21 (toolchain) i w 1440p/4K – przy 1080p karta nie jest nasycona; pomiar na słabszym sprzęcie (zintegrowane GPU) z presetem Niska/Średnia.
- Ewentualnie: aktualizacja LWJGL (3.3.4 → nowsza) po sprawdzeniu zgodności z najnowszą Javą.
- Sprawdzenie w prawdziwej grze zmian 0.3.4, których nie dało się tu uruchomić (lista w TESTING.md: pętla po podziale `Game`, miniatury z GL, przeciąganie w oknie, cyrylica na GPU, dekodowanie MP3 z bajtów).
- Przegląd tłumaczenia rosyjskiego przez native speakera (tłumaczenie 0.3.4 nie było weryfikowane przez osobę rosyjskojęzyczną). Jednostki w HUD (km/h, m/s, kg) nie są jeszcze lokalizowane.
- `blizzard_ambience.mp3` (21,7 MB, ok. 11 min) po zdekodowaniu zajmuje ok. 130 MB RAM – warto skrócić do pętli 1–2 min.
- Dźwięki modów (`<id>:sounds/…`) i odtwarzanie ich przez grę.
- Dalszy podział: `Hud.java` (~980 linii), `Expedition.java` (~1030 linii), `Menu.java` (~870 linii).

## Pomysły
- Definicje receptur, ekwipunku i regionów w `data/` (katalogi istnieją, loader jeszcze nie).
- Modele przedmiotów 3D (`model` w JSON).
- Weryfikacja podpisów/hashy modów, repozytorium modów.
- Podgląd miniatury także w zarządzaniu zapisem na wąskich ekranach (obecnie tylko, gdy obok panelu jest ≥ 220 jednostek miejsca – przy 16:9 zawsze).
