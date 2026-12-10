# Budowanie SUMMIT: Beyond Limits (Windows)

Projekt używa Gradle Wrapper, Java 17, LWJGL 3.3.4 i klasy startowej `game.Main`.

## Wymagania

- 64-bitowy Windows 10/11
- JDK 17 (nie samo JRE); `JAVA_HOME` powinien wskazywać katalog JDK
- WiX Toolset 3.x dostępny w `PATH` (wymagany przez `jpackage` do utworzenia instalatora EXE)
- Połączenie z internetem przy pierwszym buildzie, aby Gradle pobrał zależności

## Polecenia PowerShell

```powershell
# Kompilacja, testy JUnit, JAR (instalator EXE tylko przez packageInstaller)
.\gradlew.bat clean build

# Sam JAR
.\gradlew.bat jar

# Przenośna dystrybucja ZIP (launcher + biblioteki + natives)
.\gradlew.bat distZip

# Sam instalator EXE
.\gradlew.bat packageExe

# Uruchomienie z Gradle
.\gradlew.bat run
```

## Wyniki

- `build/libs/SUMMIT-Beyond-Limits-<wersja>.jar` — plik aplikacji; samodzielnie nie zawiera zewnętrznych bibliotek.
- `build/distributions/SUMMIT-Beyond-Limits-<wersja>.zip` — przenośna dystrybucja z launcherem i zależnościami.
- `build/installer/SUMMIT Beyond Limits-<wersja>.exe` — instalator Windows z prywatnym runtime Java.

`build` automatycznie uruchamia `packageExe` po zakończeniu standardowego builda na Windows. Na Linux/macOS zadanie EXE jest pomijane; konfiguracja natywnych bibliotek w tym projekcie jest obecnie przeznaczona dla Windows x64.

## Uwagi

- Zasoby z `src/main/resources` (shadery, dźwięki) są automatycznie umieszczane w JAR.
- Ustawienia i zapisy to dane użytkownika (katalog użytkownika, zob. README), nie są pakowane do JAR.
- Jeśli zmienisz nazwę lub pakiet klasy startowej, zaktualizuj `mainClassName` w `build.gradle`.
- Instalator EXE wymaga WiX Toolset. Samo posiadanie JDK 17 nie wystarczy.
- Pierwsze uruchomienie EXE przetestuj na komputerze bez zainstalowanej Javy.

## Testy (0.3.2)
```powershell
.\gradlew.bat test          # JUnit 5, bez okna i OpenGL
.\gradlew.bat regression    # programy regresyjne (survival, gameplay, region Everest)
```
Zależności testowe (`junit-bom 5.10.2`) są pobierane z Maven Central przy pierwszym uruchomieniu.

## Pakiety Windows
`packageExe` (aplikacja z własnym JRE), `packageInstaller` (instalator EXE, WiX 3.x), `packageTesterZip`. Dane gry (zapisy, mody, ustawienia) leżą w `%APPDATA%\StiffSocksStudio\SUMMIT\`, więc **aktualizacja lub odinstalowanie programu ich nie usuwa**. Tryb przenośny: plik `portable.flag` obok `.exe`.
Do paczki trafiają dane bazowe z `src/main/resources` (JSON przedmiotów, tekstury, lokalizacja); `examples/` nie jest pakowane do JAR – kopiuje się je ręcznie do `mods/` i `resourcepacks/`.
