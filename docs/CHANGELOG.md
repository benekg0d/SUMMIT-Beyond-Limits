# Changelog

Format oparty na [Keep a Changelog](https://keepachangelog.com/pl/1.1.0/), wersjonowanie [SemVer](https://semver.org/lang/pl/).

## [Unreleased]

### Dodano
- **Nowe ikony PNG przedmiotów** (z `resources/game/icons`, skopiowane do `assets/summit/textures/items/` i podpięte polem `icon` w `data/summit/items/*.json`):
  - `tent.png` → Namiot (`summit:tent`)
  - `backpack.png` → Mały plecak (`summit:pack_small`)
  - `big_backpack.png` → Plecak wyprawowy (`summit:pack_large`)
  - `rope.png` → Lina 60 m (`summit:rope`)
  - `screw.png` → Śruba lodowa (`summit:ice_screw`)
  - `pils.png` → Diamox (`summit:diamox`); Deksametazon (`summit:dexamethasone`) dostał wariant tej ikony z niebieską butelką, żeby oba leki dało się odróżnić w ekwipunku.
  - `first_aid.png` → Apteczka (`summit:first_aid`)
  - `kitchen.png` → Kuchenka gazowa (`summit:stove`, plik `stove.png`)
- Wszystkie przedmioty gry mają teraz ikony PNG; rysunki z prymitywów w `ItemIcons` zostają jako zapas dla brakujących plików i przedmiotów z modów.

## [0.3.4] – 2026-12-10 – Interfejs ekwipunku, miniatury zapisów, zasoby i język rosyjski

### Dodano
- **Miniatura zapisu** `thumbnail.png` (320×180): klatka sceny 3D bez HUD i menu, przechwytywana przy `F5`, autozapisie, *Zapisz grę* w pauzie i przy wejściu do pauzy (dla „Zapisz i wyjdź” z menu głównego). Podgląd obok listy w *Wczytaj grę* i *Zarządzaj zapisami* (nazwa, wysokość, czas gry, data). Miniatura jest w kopiach zapasowych, ale poza sumami kontrolnymi – jej uszkodzenie nie blokuje wczytania.
- **Ekwipunek – obsługa myszą:** przeciągnij i upuść w plecaku i depozycie (przeniesienie, łączenie, zamiana), między plecakiem a depozytem (z udźwigiem, częściowy transfer), na sloty wyposażenia (tylko pasujące) i z nich (na wybrany slot), na pasek szybkiego dostępu; zamiana slotów paska przeciąganiem, usunięcie przypisania przez upuszczenie poza panelami; `Shift`+LPM – szybki transfer; przyciski *Podziel ½* / *Oddziel 1*; *Sortuj* dla plecaka i depozytu; liczniki stosów na zakładkach kategorii; filtr przyciemnia niepasujące przedmioty w depozycie; duch przeciąganego przedmiotu i zielona/czerwona ramka celu.
- **Czcionki i dźwięki przez ResourceManager:** `summit:fonts/ui.ttf` (Barlow Condensed), `summit:fonts/ui_fallback.ttf` (Fira Sans SemiBold, SIL OFL – cyrylica), `summit:sounds/…` (MP3, a z paczki także WAV o tej samej nazwie; opcjonalny `ambient/avalanche`). Kontrola znaków czcionek (ASCII + polskie / cyrylica), limit długości dźwięku z paczki (64 MB PCM), powrót do zasobów gry z wpisem w diagnostyce. Zmiana paczek działa bez restartu (atlas czcionki i dźwięki wczytywane ponownie).
- **Język rosyjski** w przełączniku języka (pl → en → ru): pełne tłumaczenie wszystkich 383 kluczy, cyrylica w atlasie czcionki (dopasowana wysokością i szerokością do Barlow Condensed); przykładowy mod `alpine_extras` ma `ru.properties`.
- **Pomiar wydajności:** `gradlew cpuBenchmark` (generowanie świata, siatki chunków, klatka symulacji – bez okna i GPU), `scripts/BENCHMARK.bat`; `--benchmark` zapisuje `benchmark_<data>.txt` i `.csv` (czas każdej klatki) oraz informacje o CPU/RAM.
- Walidator danych sprawdza w paczkach i modach także czcionki (parsowanie, wymagane znaki) i dźwięki (dekodowanie, długość).
- Testy: 24 nowe (razem 153) – `InventoryActionsTest`, `ThumbnailTest`, `SaveThumbnailIntegrationTest`, `FontAndSoundResourcesTest`, `LangConsistencyTest`.

### Zmieniono
- `Game.java` podzielony (1079 → ok. 580 linii): `GameWindow` (okno, pełny ekran), `LoadingFlow` (intro i ładowanie), `MenuScene` (tło menu), `PlayController` (rozgrywka, utrata przytomności, autozapis), `BenchmarkRunner`. Kod przeniesiony bez zmian logiki; zapis z `F5`/autozapisu/pauzy wykonuje się teraz na końcu tej samej klatki (po przechwyceniu miniatury).
- Atlas czcionki wydzielony do `FontAtlas` (czysto AWT, rozmiar dobierany do liczby znaków; dodano `«»№×÷½↑↓←→` i cyrylicę).
- Zasoby przeniesione: `sounds/` → `assets/summit/sounds/`, `fonts/BarlowCondensed-SemiBold.ttf` → `assets/summit/fonts/ui.ttf`, licencje czcionek → `licenses/`.
- Zrzuty ekranu (`F12`) i wyniki `--benchmark` trafiają do katalogu danych gry (`screenshots/`, `logs/`), a nie do katalogu roboczego.
- Ekwipunek: podpowiedź sterowania między panelami a paskiem szybkiego dostępu; przy otwartym depozycie zakładki *Wyposażenie / Depozyt* zastępują tytuł panelu (długi tytuł nachodził na zakładki).
- HUD: nazwa miejsca w panelu parametrów mieści się między tytułem a aklimatyzacją (skracana „…” zamiast nachodzenia).
- Stosy łączą się tylko przy tym samym ładunku i zużyciu (`Inventory.canStack`; dotyczy tylko przedmiotów z modów – przedmioty gry z ładunkiem mają `maxStack` 1).

### Naprawiono
- „Kontynuuj” po wyjściu do menu przywracał kamerę z przelotu nad menu zamiast kierunku patrzenia gracza; „Zapisz i wyjdź” z menu głównego zapisywał kierunek kamery menu.
- Dekodowanie długich dźwięków bez potrójnego zużycia pamięci (bufor PCM bez kopiowania).

### Technicznie
- Build: toolchain **Java 21 LTS** dla kompilacji, testów, `run` i jpackage (kod nadal `--release 17`); plugin `foojay-resolver-convention` pobiera JDK 21, gdy go brak. Powód: na Javie 27 LWJGL 3.3.4 ostrzega „Unsupported JNI version detected, this may result in a crash”.
- Build: naprawione zadania `regressionSurvival/Gameplay/Region` (`this.args = args` w domknięciu ustawiało właściwość projektu – zadania nie dawały się utworzyć).
- Benchmark na docelowym sprzęcie (RTX 5050 Laptop, 1080p, Ultra): 793–1084 FPS średnio, 1% low 482–578 FPS, 99,9% klatek ≤ 3,1 ms – szczegóły w TESTING.md.
- Format zapisu zgodny wstecz: `SAVE_FORMAT` 4, nowe opcjonalne pole `thumbnail` w `metadata.json`. Generator świata bez zmian (`WORLD_GEN` 3).
- W środowisku deweloperskim nie uruchomiono gry na GPU ani dekodera MP3 – zob. TESTING.md (lista do ręcznego sprawdzenia); benchmark na GPU przeszedł na docelowym laptopie.

## [0.3.3] – 2026-12-10 – Postać gracza i walidacja danych

### Dodano
- **Model postaci gracza** (`PlayerModel`): głowa, korpus (miednica + tułów), ręce (ramię, przedramię, dłoń), nogi (udo, podudzie) i stopy w stylu low poly. Widok pozostaje FPS – postać jest rysowana bez głowy; patrząc w dół widać tułów, ręce, nogi i buty.
- **Animacja postaci** zsynchronizowana z bujaniem kamery: marsz i bieg (naprzemienne nogi i ręce), wspinaczka (sięganie rękami w górę), zabezpieczenie `Ctrl` (przysiad), lot i poślizg. Przejścia między pozami są wygładzane.
- **Strój z ekwipunku:** kolory kurtki, rękawic, butów, kasku i plecaka z noszonych przedmiotów (`color` w JSON); raki pod butami, gdy są założone.
- **Walidacja danych:** spójne komunikaty `[POZIOM] [KATEGORIA] źródło: pole: przyczyna` dla przedmiotów, modów i paczek zasobów; zadanie `./gradlew validateGameData` (raport `build/reports/data-validation/report.txt` i `.json`, kod ≠ 0 przy błędach, podpięte pod `check`).

### Zmieniono
- Ścisła kontrola typów i `schemaVersion` w przedmiotach, `mod.json` i `pack.json`; nieznane pola dają ostrzeżenie.
- Mod zależny od moda wyłączonego (konflikt, cykl, błąd) jest również wyłączany, z opisem przyczyny; wzajemne konflikty nie zależą od kolejności ładowania.
- Dokumentacja przeniesiona do `docs/`, skrypty do `scripts/`; dodano `LICENSE`.

### Naprawiono
- `pack.json` lub `assets/` paczki zasobów będące dowiązaniem symbolicznym pozwalały czytać pliki spoza katalogu paczki.
- Błędny typ pola tekstowego przedmiotu (np. `"category": 5`, `"actions": "drop"`) był po cichu zamieniany na wartość domyślną.

### Technicznie
- `DynamicMesh` (VBO `GL_STREAM_DRAW` z osieroceniem), `MeshBuilder.reset()` i `orientedBox()` bez alokacji; model przebudowywany co klatkę (ok. 500 wierzchołków), ten sam shader co świat (mgła, barwa światła).
- Format zapisu i generator świata bez zmian (`SAVE_FORMAT` 4, `WORLD_GEN` 3).

## [0.3.2] – 2026-12-10 – Core Architecture & Modding Update

### Dodano
- **Przedmioty sterowane danymi:** wszystkie 25 przedmiotów 0.3.1 są w `data/summit/items/*.json` (przestrzeń nazw `summit:`, `schemaVersion`, walidacja, diagnostyka). `ItemType` jest teraz stabilnym uchwytem budowanym z JSON zamiast enumem; właściwości fizyczne (izolacja, hamowanie, pojemność plecaka, zużycie…) czytane z `properties`, nie z kodu.
- **Rejestr przedmiotów** (`ItemRegistry`) z przeładowaniem w locie, mapowaniem starych nazw enumów (`ICE_AXE` → `summit:ice_axe`), przedmiotem-zastępnikiem dla nieznanych id (dane nie giną po wyłączeniu moda).
- **Ekwipunek:** unikalne id instancji, przenoszenie/łączenie/dzielenie stosów, transfery atomowe (wszystko albo nic), sortowanie, walidacja (NaN/ujemne/duplikaty), limity udźwigu.
- **Przedmioty w świecie:** upuszczone przedmioty są trwałe, zapisywane (`dropped_items.json`), niezależne od chunków, limit 2000; `E` podnosi.
- **Zapisy JSON:** katalog na zapis (`saves/expedition_NNN/`), wiele slotów, tworzenie/zmiana nazwy/usuwanie z potwierdzeniem, autozapis (opcja, domyślnie 5 min), zapis atomowy (staging + sumy SHA-256), kopie zapasowe (5 generacji), odzyskiwanie po uszkodzeniu, bez zapisywania terenu.
- **Import zapisu 0.3.1** (`slot1.properties`): oryginał kopiowany do `backups/`, zapisy z innym generatorem świata nie są wymuszane.
- **ResourceManager:** kolejność paczki → użytkownik → mod → zasoby gry; limity rozmiaru i wymiarów, tekstura-zastępnik, cache.
- **Mody danych** (`mods/<id>/mod.json`): zależności, konflikty, kolejność, wersje gry, tryb awaryjny; bez wykonywania kodu.
- **Paczki zasobów** (`resourcepacks/<nazwa>/pack.json`): podmiana grafik; nie zmieniają rozgrywki.
- **Bezpieczeństwo:** walidacja id i ścieżek, blokada `..` i symlinków, limity rozmiarów, własny parser JSON z limitami.
- **UI:** ekrany Zapisy, Zarządzanie zapisem, Mody, Paczki zasobów, Dane gry (w stylu 0.3.1).
- Własny, bezzależnościowy parser JSON (`game.util.Json`).
- **Testy JUnit 5** (81 przypadków) + przeniesione programy regresyjne (`./gradlew regression`).
- Dokumentacja: ARCHITECTURE, MODDING, ITEM_FORMAT, SAVE_FORMAT, RESOURCE_PACKS, TESTING, ROADMAP; przykładowy mod i paczka.

### Zmienione
- Ustawienia w `config/settings.properties` (starszy plik obok gry jest wczytywany jako zapas); logi i raporty awarii w katalogu danych.
- `exp.dropped` informuje o możliwości podniesienia (`E`).
- Wersja zapisu `SAVE_FORMAT` = 4. Wersja generatora świata (`WORLD_GEN` = 3) i balans przedmiotów bez zmian.

### Usunięto
- `game/ItemType.java` (enum) – zastąpiony przez `game/items/ItemType`; stary format zapisu `.properties` służy już tylko do migracji.

### Znane ograniczenia
Zob. TESTING.md i ROADMAP.md (m.in. brak miniatury zapisu, czcionka i dźwięki nie przechodzą jeszcze przez ResourceManager, drag&drop/filtry ekwipunku dostępne w API, jeszcze nie w UI) – uzupełnione w 0.3.4.

## [0.3.1] – 2026-12-10 – Survival & Equipment

### Dodano
- **Ekwipunek i plecak** – siatka 6×3 z limitem udźwigu (duży plecak 35 kg, mały 20 kg), stackowanie, zakładanie/zdejmowanie, upuszczanie, szybki dostęp 1–5; ekran w stylu makiety (pasek statystyk, panel ekwipunku z zakładkami, panel wyposażenia, karta przedmiotu).
- **Tlen, woda, żywność, paliwo** – butelki (łyki), batony/czekolada/liofilizaty, kuchenka i paliwo, topienie śniegu (czynność wymagająca postoju), butle tlenowe z maską (2/4 l/min).
- **Sprzęt wspinaczkowy** – czekan, raki, uprząż, kask, okulary, rękawice, kurtki (lekka/puchowa), buty; zużycie sprzętu wpływa na poślizg, wspinaczkę, hamowanie i chłód. Liny i śruby lodowe: własne linie asekuracyjne (G/H).
- **Obozy** – rozstawianie i zwijanie namiotu (T), schronienie, depozyty zapasów w namiotach i wioskach/obozach (E), zapis w save.
- **Aklimatyzacja i choroba wysokościowa** – AMS → łagodna/umiarkowana/HAPE/HACE, Diamox, deksametazon, tlen, zejście leczy.
- **UI** – parametry (kondycja, temperatura, tlen, nawodnienie, głód, wytrzymałość) przeniesione z ekwipunku do górnego paska HUD wg makiety; dolny panel zawiera miejsce, aklimatyzację, chorobę i siłę rąk. Nowy HUD (pasek szybkiego dostępu, panel wyprawy, postęp czynności, podpowiedzi), teksty PL/EN.

### UI wg nowych makiet (0.3.1)
- **HUD** rozmieszczony wg `hud_placement.png`: kołowa minimapa w prawym górnym rogu (pierścień N/E/S/W, trasa, obozy, przyciski zoomu; klawisze +/-), panel danych (wysokość, tempo wznoszenia m/h, dystans trasy, współrzędne GPS liczone z rzeczywistej geografii regionu); u dołu pośrodku panel „Szybki dostęp” 1–5 nad paskiem stanu (kondycja, temperatura, tlen, nawodnienie, głód, wytrzymałość).
- **Wysokościomierz** z wykresem wysokości (lewy górny róg), pogoda i parametry poniżej; usunięto pasek kompasu i pionowy wysokościomierz.
- **Powiadomienia** w 4 kolorach (sukces/ostrzeżenie/błąd/info) z ikoną i tytułem; automatyczne ostrzeżenie o chorobie wysokościowej i zmianie pogody.
- **Ekran mapy** (klawisz M, `map_eq.png`): zakładki Mapa/Cele/Misje/Obozy/Punkty/Filtry, teren regionu, trasa z etykietami wysokości, namioty gracza, zoom.
- **Motyw z makiet:** nieprzezroczyste zaokrąglone panele w kolorach próbkowanych z makiet, ikony parametrów (`resources/game/ui`) wycięte z `player_stats.png`, pierścień minimapy z orange znacznikami i plakietkami N/E/S/W.
- **Czcionka gry: Barlow Condensed SemiBold** (SIL OFL, `resources/fonts/`, licencja w `OFL.txt`) – atlas UI budowany z pliku TTF (`Ui.loadFont`, skala `FONT_SCALE`), z awaryjnym sans-serif. Zawiera wszystkie polskie znaki atlasu.
- **Ikony PNG** przedmiotów z makiety (`resources/game/icons`), ekran ekwipunku bez HUD pod spodem.
- `tests/survival/UiPreview.java` + `SoftUi.java`: programowy podgląd HUD/ekwipunku/mapy do PNG bez OpenGL.

### Zmienione
- Format zapisu: dodane klucze `exp.*`, `acclimAlt`, `ams`; zapisy 0.3.0 wczytują się z zestawem startowym. Teren (`WORLD_GEN=3`) bez zmian.

## [0.3.0] – 2026-12-10 – Region Mount Everestu

### Dodano
- **`EverestRegion`** – proceduralny region Himalajów: stała trasa Lukla → Phakding → Namche → Tengboche → Dingboche → Lobuche → Gorak Shep → EBC → Icefall → C1 → Western Cwm → C2 → Lhotse Face → C3 (wysokości docelowe z zadania, błąd 0.00 m w wioskach i obozach), prawdziwe szczyty na stałych miejscach (Everest 8849 m, Lhotse, Nuptse, Ama Dablam…).
- Ziarno wpływa na: meandry ścieżki, szczeliny i ich mosty z drabin, rozmieszczenie namiotów/domów/czortenów, głazy, drzewa, lód i szczegóły gór. Geografia, kolejność trasy, położenie obozów i wysokości są STAŁE.
- Korytarz trasy gwarantuje przejezdność (wysokość = docelowa, rdzeń wolny od drzew, skał, namiotów i szczelin poza mostami).
- `Rock`, `CampMesh`: głazy i obozowiska (namioty, domy, namiot mesy, czortenie) w siatce chunków; kolizje w `World.hitsTree`.
- Nowe podłoże `SurfaceType.GROUND` (grunt poniżej granicy śniegu, ok. 4900 m).
- Start gry w Lukli; po utracie przytomności gracz budzi się w ostatnio odwiedzonym obozie/wiosce (`Session.lastCampX/Z`); wioski i obozy są strefami schronienia (zapasy, brak lawin).
- Dokumentacja: `EVEREST_REGION.md`; testy w `tests/everest`.

### Zmieniono
- `WorldGenerator.heightAt` – nowy model terenu (podłoga regionu + góry + korytarz trasy + szczeliny); `MIN_TERRAIN` −60.
- `Version.WORLD_GEN = 3` – stare zapisy są odrzucane z komunikatem (inny teren). `Version.GAME = 0.3.0`.
- HUD: wysokościomierz od 2500 m, marker obozu = ostatni obóz, kolory mapy dla gruntu/skał; tło menu: Camp II.

## [0.2.4] – 2026-12-10 Redesign interfejsu, intro i ładowania

### Dodano
- Intro (STIFF SOCKS STUDIO → logo SUMMIT), pomijane Esc/Spacją/Enterem/klikiem, opcja wyłączenia, `--no-intro`.
- Ekran ładowania z prawdziwym postępem (`Loader`): start gry oraz nowa gra / wczytanie zapisu; praca CPU w wątku tła, OpenGL w wątku renderującym.
- Nowy wygląd menu głównego, pauzy i opcji (przewijana lista), nowy HUD wg makiety (pionowy wysokościomierz, panel parametrów, sloty zapasów).
- Lokalizacja PL/EN (`Lang`, `resources/lang/*.properties`), przełącznik języka w opcjach.
- Dokumentacja: `UI_SYSTEM.md`.

### Naprawiono
- Po powrocie do menu / „Wznów grę" teren nie był odbudowywany po zwolnieniu siatek (`World.markAllDirty()`).

## [0.2.3] – 2026-12-08 – Advanced Climbing

Cel: wspinaczka jako główna mechanika gry.

### Dodano
- **`SurfaceType`** – trzy rodzaje podłoża o różnej fizyce: świeży śnieg (zapada się, słabe chwyty, amortyzuje upadki, max. nachylenie 1.6), twardy śnieg (najlepsza przyczepność i chwyty, max. 2.6), lód (poślizg od 0.45, kruche chwyty, bardzo słabe hamowanie, twardy przy upadku, max. 2.3) oraz drabina mostu. Rodzaj podłoża jest wspólnym źródłem prawdy dla koloru terenu i fizyki (`WorldGenerator.surfaceOf/surfaceAt`; zgodność siatki z fizyką sprawdzona na 4608 trójkątach, 0 niezgodności).
- **`SlipSystem`** – miernik ryzyka poślizgu (nachylenie względem progu podłoża, jakość podparcia, podmuchy, zmęczenie; impulsy z potknięć, urwanych chwytów i lądowania) oraz sam zsuw: przyspieszenie `g·(sin − μ·cos)`, tarcie zależne od podłoża, faza rozbiegu (ok. 1.2 s na reakcję), hamowanie czekanem/rękami (Ctrl) zależne od podłoża, wytrzymałości rąk i prędkości, koniec zsuwu po uderzeniu w przeszkodę lub po 25 s.
- **`BalanceSystem`** – równowaga jako sprężyna tłumiona wychylana przez wiatr (∝ v², modulowany podmuchem), zmęczenie, niedotlenienie, zimno i chwiejny most; po przekroczeniu limitu stabilności potknięcie (impuls, utrata sił, wzrost ryzyka poślizgu). Kucanie (Ctrl) obniża siłę wiatru i podnosi limit.
- **`ClimbingSystem`** – system chwytów i punktów podparcia: 4 kontakty (ręce, stopy) z jakością z deterministycznej mapy chwytów, rytm wspinaczki, urywanie chwytów, pozycja odpoczynkowa (3 dobre punkty), lina stała jako pewny chwyt i asekuracja, ryzyko puszczenia przy niskich rękach.
- **Osobna wytrzymałość rąk** (`Vitals.arms`): koszt wiszenia i wspinania zależy od nachylenia, chwytów, podłoża, wiatru i zimna; maksimum zależy od tlenu, zimna, nawodnienia i jedzenia; zapisywana w zapisie gry. Wspinaczka mniej męczy nogi (ciężar przejęły ręce).
- **Kontrolowane schodzenie:** Ctrl + ruch w dół stromego stoku; bez Ctrl na stromym zboczu grozi poślizg. Nowe stany: Kontrolowane schodzenie, Poślizg, Utrata równowagi.
- **Fizyka lądowania i upadków:** pęd poziomy w powietrzu i po zsuwie, ograniczone sterowanie w locie, siła uderzenia z prostopadłej do stoku składowej prędkości, amortyzacja przez podłoże, przewrót (Ctrl, −25%), twarde lądowanie ogłusza, na stoku energia przechodzi w zsuw, na lodzie pęd trwa dłużej.
- **Reakcje kamery:** przechył i pochylenie z wychylenia, sprężynowe szarpnięcia po potknięciu, urwanym chwycie i uderzeniu, wstrząsy zsuwu (inne na lodzie, inne na śniegu) z poszerzeniem FOV, drżenie przy zmęczonych rękach, opuszczenie wzroku przy kucaniu, rozmycie i winieta po ogłuszeniu.
- **HUD:** panel „podłoże / ręce / chwyty / równowaga / poślizg", duża podpowiedź podczas poślizgu, rozszerzony wiersz debug (F3).
- `Input.setSimulated` i `Player.debugLift` (testy automatyczne).

### Zmieniono
- Rozkład podłoża: świeży śnieg na łagodnych płaskich fragmentach, twardy na stokach, lód na ścianach i w lodospadach. W kolorach terenu pojawiło się zróżnicowanie świeży/twardy śnieg.
- Na moście poręcze przejmują część obciążenia wiatrem (kucanie w ≤19 m/s jest bezpieczne, powyżej ok. 25 m/s nawet kucający spada).
- Świeży śnieg: prędkość ×0.88, wysiłek ×1.2.

### Zbalansowane na podstawie symulacji (60 Hz, seed 8848)
- Lód 0.7: poślizg po ok. 1–3 s marszu w poprzek; twardy śnieg 0.7: brak. Zabezpieczenie (Ctrl) wydłuża czas do poślizgu ok. 2×, lina stała eliminuje.
- Wiatr 22 m/s: ok. 13 potknięć/min stojąc, 0 w kucki; 30 m/s: ok. 27/min stojąc, ≤1 w kucki.
- Upadek na lód z 30 m jest śmiertelny, na twardy śnieg nie; z 60 m na lód zawsze.
- Koszt `Player.update` + `Vitals.update`: ok. 88 µs/klatka.

### Znane ograniczenia
- Brak wyposażenia (raki, czekan, liny własne) – hamowanie i chwyty działają „gołymi rękami"; to temat następnych wersji.
- Brak dedykowanych dźwięków poślizgu i potknięcia.
- Mechanika nie była testowana na GPU ani z prawdziwym graczem: strojenie wartości wymaga testów (patrz TESTERS.md).

## [0.2.2] – 2026-12-06

Wydanie przygotowujące grę do testów zewnętrznych (bez zmian w rozgrywce i terenie).

### Dodano
- **Dziennik `logs/latest.log`** (poprzedni → `logs/previous.log`): nagłówek ze środowiskiem (Java, system, pamięć, GPU, wersja OpenGL/GLSL, opcje), cały `System.out`/`System.err`, wyjątki ze stosem wywołań (także z innych wątków), błędy kompilacji i linkowania shaderów z nazwą pliku, brakujące zasoby, błędy OpenGL (`glGetError`, maks. 20 wpisów).
- **F12 – zrzut ekranu** do `screenshots/` (z HUD); nazwa zawiera datę i ziarno, a wpis w logu współrzędne.
- **Rozszerzony F3:** FPS, „1% low", czas klatki (śr./p99/maks.), chunki załadowane i rysowane, wierzchołki i szacunkowa pamięć siatek, XYZ, wysokość, nachylenie, stan, ziarno i generator, wiatr (lokalny, ekspozycja, podmuch), pogoda, cząstki, lawiny (odległość i prędkość głowy), nazwa GPU.
- **Ziarno w menu pauzy** (+ wersja i generator); klawisz `C` kopiuje ziarno do schowka.
- **Wersjonowanie zapisów:** zapis zawiera `worldGen` i `gameVersion`. Zapis z innego generatora świata (np. z 0.2.0) nie jest wczytywany na ślepo – menu pokazuje komunikat, a opis zapisu ostrzeżenie „STARA WERSJA ŚWIATA". Plik zapisu nie jest kasowany. Zapisy z 0.2.1 są zgodne.
- **Opcje jakości:** preset (Niska / Średnia / Wysoka / Ultra / Własna), gęstość cząstek (0–150%), detal lodu i śniegu (zasięg wzoru w shaderze, 0 = wył.), animacja wiatru (liny, flagi, drzewa – wył. oszczędza pracę vertex shadera). Lista opcji ma zwarty układ, żeby mieściła się w 720p.
- **Tryb `--benchmark`:** 3 fazy po 20 s (czyste niebo, zamieć, zamieć + lawina), stała trasa kamery, seed 8848, VSync wył.; wyniki (śr. FPS, 1% low, najgorsza klatka, wierzchołki, cząstki, ocena) w logu i `logs/benchmark.txt`. `Esc` przerywa.

### Zmieniono
- Wersja 0.2.1 → 0.2.2 (`Version`); numer wersji w menu i tytule okna pochodzi z jednego miejsca.
- Komunikaty `System.err` dotyczące zapisu i opcji przechodzą przez `Log`.

## [0.2.1] – 2026-12-05

### Dodano

**System cząstek (`ParticleSystem`, shadery `particle.*`)**
- Padający śnieg w świecie 3D (zamiast płatków rysowanych na ekranie): płatki znoszone wiatrem, w silnym wietrze zamieniają się w smugi.
- Efekt wiejącego wiatru: smugi powietrza widoczne od ok. 8 m/s, liczba zależna od siły wiatru.
- Efekt wiatru śnieżnego: śnieg unoszony tuż nad gruntem (spindrift), gęstszy w zamieci.
- Cząstki lawin: kleby pyłu i odłamki lodu odbijające się od terenu.

**Teren**
- Cały teren pokryty śniegiem lub lodem: świeży śnieg na płaskim, lód na stromiznach, plamy lodu lodowcowego. Kamień i trawa usunięte z palety; drzewa zasypane śniegiem, liściaste oszronione.
- Proceduralny wzór lodu w shaderze (żyłki pęknięć, głębia błękitu, błyski) i subtelne iskierki śniegu; zanikają z odległością.
- Generowane lodospady między szczytami: tarasowe seraki i głębokie szczeliny na średnich wysokościach masywów.
- Mosty z drabin nad szczelinami (szyny, szczeble, poręcze z lin, słupki z chorągiewkami); gracz może po nich chodzić, pod mostem (w szczelinie) nie są brane pod uwagę.
- Liny stałe z pikietami i chorągiewkami na stromych stokach.
- Przy szczytach kopce z masztem, czerwoną chorągwią i trzema sznurami kolorowych flag modlitewnych.
- Liny, mosty, flagi i drzewa reagują na wiatr (animacja w vertex shaderze: kierunek i siła wiatru, podmuchy).
- Generowane lawiny śnieżne i lodowe (`AvalancheSystem`): ruch po linii największego spadku, grzmot ostrzegawczy, pył i odłamki, uderzenie spycha i odbiera siły; dłuższy kontakt = zemdlenie. `F6` wymusza lawinę (test).

**Wiatr a wspinaczka i postać**
- Lokalna ekspozycja (`Wind`): grzbiety i szczyty są bardziej wietrzne, zawietrzne kotły osłonięte; HUD pokazuje „osłonięty/odsłonięty".
- Silny wiatr zmniejsza maksymalną pokonywalną stromiznę (do −40%), zwiększa koszt wytrzymałości przy wspinaczce i mocniej spycha (także w powietrzu).
- Kamera: pochylenie postaci w wiatr, głowa w dół pod wiatr, śnieg w twarz.

### Zmieniono
- Doliny mniejsze względem powierzchni szczytów: udział dolin (<34 j.) spadł z ok. 55% do ok. 33% powierzchni, obszarów szczytowych (>105 j.) wzrósł z ok. 20% do ok. 37%; wolumen dolin względem szczytów ok. 5 razy mniejszy.
- Format wierzchołka siatki: 6 → 11 floatów (animacja wiatrowa + materiał).
- Paleta mapy GPS dopasowana do pokrywy śnieżnej. Wersja 0.2.0 → 0.2.1.

### Usunięto
- `Snowfall` (płatki 2D) – zastąpione cząstkami 3D.

### Uwagi
- Teren zmienił się względem 0.2.0, więc stare zapisy (to samo ziarno) dają inny świat; pozycja gracza zostanie dopasowana do terenu.
- Brak osobnego nagrania lawiny: używany jest `ice_shattering.mp3`; po dodaniu `sounds/ambient/avalanche.mp3` zostanie użyty automatycznie.

## [0.2.0] – 2026-12-04

### Dodano

**Teren – Himalaje**
- Nowy generator wysokości: zaburzenie domeny (domain warp), maska masywów górskich i wielooktawowy szum grzbietowy (*ridged multifractal*) – ostre granie, głębokie doliny polodowcowe i wielkie szczyty.
- Szczyty do ok. 310 jednostek świata (≈ 9 000 m n.p.m.; przelicznik: `3500 m + wysokość × 18`).
- Nowa paleta terenu: łąki alpejskie → tundra → osypiska → skała warstwowa → śnieg i lód lodowcowy (linia śniegu ok. 5 400 m, granica lasu ok. 4 100 m).
- Obóz bazowy wyszukiwany deterministycznie dla danego ziarna (płaska, niska dolina blisko środka świata); gra zaczyna z widokiem na najwyższy szczyt w okolicy.
- Zasięg widzenia zwiększony z 10 do 14 chunków (konfigurowalny 6–20), dalszy plan renderowania 1400 jedn.
- Niebo procedularne (gradient, słońce, chmury), mgła zależna od pogody i wysokości.

**HUD (pierwsza wersja interfejsu)**
- Kompas – taśma z kierunkami świata i odczytem azymutu.
- Wysokość – m n.p.m., ciśnienie atmosferyczne, pasek do 8 849 m.
- Wytrzymałość, tlen, temperatura ciała, nawodnienie, kalorie – paski z kolorami ostrzegawczymi i miganiem w stanie krytycznym.
- Pogoda – ikona, opis, temperatura powietrza i odczuwalna.
- Prędkość wiatru – km/h, kierunek „z", strzałka względem kierunku patrzenia.
- GPS – mapa topograficzna z cieniowaniem i poziomicami, ślad trasy, strzałka z stożkiem widzenia, marker obozu bazowego, współrzędne.
- Status wspinaczki – aktualny stan, nachylenie zbocza, poziom ryzyka, prędkość.
- Opady śniegu rysowane na ekranie, znoszone wiatrem względem kamery.

**Symulacja przetrwania**
- Moduł `Vitals`: tlen zależny od wysokości, wysiłku i aklimatyzacji; temperatura ciała z uwzględnieniem wiatru (wind chill); nawodnienie i kalorie; wytrzymałość i wyczerpanie.
- Zapasy: woda (`Q`) i jedzenie (`F`), uzupełniane w obozie bazowym.
- Zemdlenie przy długotrwałym stanie krytycznym lub śmiertelnym upadku – powrót do obozu.
- Moduł `Weather`: automat stanów (bezchmurnie, zachmurzenie, pochmurno, opady śniegu, zamieć) z płynnymi przejściami, podmuchy i dryf kierunku wiatru, wpływ na ruch gracza.
- Wspinaczka: strome zbocza spowalniają i kosztują wytrzymałość, pionowe ściany są nie do przejścia, lądowanie z wysokości odbiera siły.

**Efekty kamery**
- Bujanie przy chodzie/biegu/wspinaczce, oddech zależny od zmęczenia i wysokości, „uderzenie" po lądowaniu (tłumiona sprężyna), przechył i zmiana FOV przy sprincie.
- Drżenie od wiatru i zamieci, dreszcze przy wychłodzeniu, chwianie przy niedotlenieniu, opuszczona głowa przy wyczerpaniu.
- Post-processing (FBO): winieta, aberracja chromatyczna, rozmycie, desaturacja, szron na krawędziach, ziarno filmowe, wybielenie w zamieci, chłodna tonacja.
- Sekwencja zemdlenia z zaciemnieniem ekranu.

**Menu i opcje**
- Menu główne: Nowa gra, Wczytaj grę, Opcje, Zapisz i wyjdź (plus „Wznów grę", gdy sesja jest w pamięci). Tło: powolny przelot nad masywem.
- Menu pauzy (`Esc`): Wznów, Opcje, Wyjdź (do menu głównego).
- Opcje: czułość myszy, FOV, zasięg widzenia, siła efektów kamery i ekranowych, skala interfejsu, VSync, pełny ekran, debug. Zapis do `settings.properties`.
- Zapis/odczyt gry (`saves/slot1.properties`), szybki zapis `F5`.

**Technika**
- Własny renderer 2D (`Ui`) z atlasem czcionki generowanym przez Java AWT (pełne polskie znaki).
- Rozszerzony `Input` (zdarzenia klawiszy i myszy, kursor, kółko).
- Kodowanie UTF-8 w `build.gradle`.

### Zmieniono
- Wersja gry: 0.1.0 → 0.2.0. Pasek tytułu nie pokazuje już FPS i pozycji – służy do tego HUD (`F3`).
- `Esc` otwiera pauzę zamiast zamykać grę.
- `World.LOAD_RADIUS` zastąpiono konfigurowalnym promieniem instancji.
- `Main` przyjmuje opcjonalne ziarno tylko dla pierwszej „Nowej gry"; bez niego ziarno jest losowe.
- Gracz może wspinać się po zboczach do ok. 69° (wcześniej limit 51° blokował teren).

### Znane ograniczenia
- Brak dźwięku.
- Jeden slot zapisu.
- Mapa GPS pokazuje tylko okolicę ok. ±216 jednostek.
- Zbocza powyżej progu wspinaczki są po prostu nieprzekraczalne (brak ześlizgiwania).

## [0.1.0]
- Teren low poly z szumu Perlina, drzewa (sosny i liściaste), chunki generowane wokół gracza.
- Kamera FPS, ruch, sprint, skok, kolizje z drzewami, mgła.
