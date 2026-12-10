# Testy

## Co faktycznie uruchomiono przy 0.3.3 (to samo środowisko: bez GPU, bez Gradle, bez Maven Central)
- **129 testów jednostkowych** przez prosty zamiennik JUnit – **129/129 zaliczone** (w tym `PlayerModelTest`: części ciała, brak głowy w FPS, stopy na podłożu, odstęp od płaszczyzny near kamery, pozy marszu/wspinaczki/przysiadu, brak realokacji bufora; `DataValidatorTest` i rozszerzone testy walidacji).
- **Regresja:** `Exp031Test 42`, `GameplayTest 42`, `RegionTest` – OK.
- **Walidacja danych** (`DataValidator` uruchomiony bezpośrednio): dane bazowe + `examples/` – PASSED, 0 błędów, 0 ostrzeżeń.
- **Podgląd postaci** z kamery FPS wyrenderowany programowo (rasteryzer CPU, ta sama siatka i parametry kamery) – nie na GPU.
- Nie uruchamiano: gry z prawdziwym OpenGL (render postaci na GPU), `./gradlew test/validateGameData`.

## Co faktycznie uruchomiono przy 0.3.2 (środowisko bez GPU, bez Gradle, bez Maven Central)
- **Kompilacja** całego kodu `javac` z uproszczonymi atrapami API LWJGL/JOML – bez błędów.
- **81 testów jednostkowych JUnit 5** (`src/test/java`) uruchomionych lokalnie przez *prosty zamiennik* JUnit (własny runner z tymi samymi adnotacjami/asercjami) – **81/81 zaliczone**. Nie uruchamiano ich przez Gradle ani prawdziwy JUnit (brak dostępu do repozytorium). Pierwsze `./gradlew test` na Twoim komputerze to właściwa weryfikacja.
- **Regresja:** `Exp031Test` (seedy 42, 7, −777), `GameplayTest 42`, `RegionTest` – wszystkie OK (uruchomione jako programy `main`).

## Czego NIE uruchomiono
- Gry z prawdziwym LWJGL/OpenGL (okno, shadery, render znaczników przedmiotów, ikon, czcionki).
- Ekranów menu (Zapisy, Mody, Paczki, Dane gry) na prawdziwym GPU; zrobiono tylko podgląd programowy (Java2D) układów.
- `./gradlew build`, `packageExe`, instalatora (jpackage/WiX), działania na Windows z `%APPDATA%`.
- Otwierania folderów z menu (Desktop API), pisania znaków (zmiana nazwy zapisu), autozapisu w tle w prawdziwej grze, pomiarów wydajności na docelowym sprzęcie.
Lista do ręcznego sprawdzenia jest w raporcie wydania i w ROADMAP.md.

## Uruchamianie
```
./gradlew test              # JUnit 5 (129 testów, bez okna/GL)
./gradlew validateGameData  # walidacja danych bazowych i examples/ (raport w build/reports/data-validation)
./gradlew regression        # programy regresyjne: survival, gameplay, region Everest
```
## Pokrycie testów
JSON (parser, limity, duplikaty), `ResourceId` i `SafeFiles` (traversal, symlinki), ładowanie i walidacja przedmiotów, rejestr (konflikty, legacy, zastępniki, zgodność balansu z 0.3.1), ekwipunek (łączenie, dzielenie, transfery atomowe, udźwig, NaN), `SaveStore` (atomowość, sumy, kopie, odzyskiwanie), mody (zależności, cykle, konflikty, wersje, lokalizacja, zasoby), paczki (priorytet, limity, brak wpływu na dane), integracja sesji (zapis/odczyt, brakujący mod, wpływ modowego przedmiotu na rozgrywkę, migracja 0.3.1).

Zasada: testy zależne od GL nie są częścią JUnit; podgląd UI: `tools/UiPreview.java` + `tools/SoftUi.java`.
