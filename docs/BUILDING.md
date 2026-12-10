# Budowanie SUMMIT: Beyond Limits (Windows)

Projekt używa Gradle Wrapper, LWJGL 3.3.4 i klasy startowej `game.Main`. Kod jest zgodny z Java 17 (`--release 17`), a kompilacja, testy, `run` i paczki jpackage używają **toolchaina Java 21 LTS** (0.3.4) – niezależnie od tego, jakim JDK uruchomisz Gradle. Brakujący JDK 21 Gradle pobierze sam (plugin `foojay-resolver-convention` w `settings.gradle`). Powód: na Javie 27 LWJGL 3.3.4 zgłasza „Unsupported JNI version detected, this may result in a crash”.

## Wymagania

- 64-bitowy Windows 10/11
- JDK 17 lub nowszy do uruchomienia Gradle (`JAVA_HOME`); JDK 21 do budowania jest pobierany automatycznie, jeśli go brak
- WiX Toolset 3.x dostępny w `PATH` (wymagany przez `jpackage` do utworzenia instalatora EXE)
- Połączenie z internetem przy pierwszym buildzie, aby Gradle pobrał zależności

## Polecenia PowerShell

```powershell
# Kompilacja, testy JUnit, walidacja danych (check), JAR
.\gradlew.bat clean build

# Sam JAR
.\gradlew.bat jar

# Przenośna dystrybucja ZIP (launcher + biblioteki + natives)
.\gradlew.bat distZip

# Aplikacja z własnym JRE (folder z .exe) / instalator EXE (WiX 3.x)
.\gradlew.bat packageExe
.\gradlew.bat packageInstaller

# Uruchomienie z Gradle
.\gradlew.bat run
.\gradlew.bat run --args="--benchmark"     # pomiar wydajności w grze (zob. TESTING.md)
```

## Wyniki

- `build/libs/SUMMIT-Beyond-Limits-<wersja>.jar` — plik aplikacji; samodzielnie nie zawiera zewnętrznych bibliotek.
- `build/distributions/SUMMIT-Beyond-Limits-<wersja>.zip` — przenośna dystrybucja z launcherem i zależnościami.
- `build/dist-exe/SUMMIT Beyond Limits/SUMMIT Beyond Limits.exe` — aplikacja z prywatnym runtime Java (`packageExe`).
- `build/installer/SUMMIT Beyond Limits-<wersja>.exe` — instalator Windows (`packageInstaller`).

`build` nie uruchamia pakowania EXE – to osobne zadania. Konfiguracja natywnych bibliotek (`lwjglNatives`) jest ustawiona na Windows x64; na Linuksie/macOS zmień ją w `build.gradle` (zob. README).

## Uwagi

- Zasoby z `src/main/resources` (shadery, dane, lokalizacja, `assets/summit/` – tekstury, czcionki, dźwięki; licencje czcionek w `licenses/`) są automatycznie umieszczane w JAR.
- Ustawienia i zapisy to dane użytkownika (katalog użytkownika, zob. README), nie są pakowane do JAR.
- Jeśli zmienisz nazwę lub pakiet klasy startowej, zaktualizuj `mainClassName` w `build.gradle`.
- Instalator EXE wymaga WiX Toolset. Samo posiadanie JDK nie wystarczy.
- `packageExe`/`packageInstaller` biorą `jpackage` i dołączane JRE z JDK toolchaina (Java 21), więc testerzy dostają Javę 21, a nie wersję, na której działa Gradle.
- Pierwsze uruchomienie EXE przetestuj na komputerze bez zainstalowanej Javy.

## Testy i pomiary
```powershell
.\gradlew.bat test              # JUnit 5, bez okna i OpenGL (153 testy w 0.3.4)
.\gradlew.bat validateGameData  # walidacja danych bazowych i examples/ (podpięta pod check/build)
.\gradlew.bat regression        # programy regresyjne (survival, gameplay, region Everest)
.\gradlew.bat cpuBenchmark      # pomiar części CPU (bez okna i GPU)
scripts\BENCHMARK.bat            # cpuBenchmark + benchmark w grze
```
Zależności testowe (`junit-bom 5.10.2`) są pobierane z Maven Central przy pierwszym uruchomieniu.

## Pakiety Windows
`packageExe` (aplikacja z własnym JRE), `packageInstaller` (instalator EXE, WiX 3.x), `packageTesterZip`. Dane gry (zapisy, mody, ustawienia) leżą w `%APPDATA%\StiffSocksStudio\SUMMIT\`, więc **aktualizacja lub odinstalowanie programu ich nie usuwa**. Tryb przenośny: plik `portable.flag` obok `.exe`.
Do paczki trafiają dane bazowe z `src/main/resources` (JSON przedmiotów, tekstury, lokalizacja); `examples/` nie jest pakowane do JAR – kopiuje się je ręcznie do `mods/` i `resourcepacks/`.
