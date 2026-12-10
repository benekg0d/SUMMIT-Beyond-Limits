# Region Mount Everestu (0.3.0; bez zmian do 0.3.4, `WORLD_GEN` = 3)

## Idea
Teren to nadal czysta funkcja `heightAt(seed, x, z)`; chunki nie przechowują danych, generują się deterministycznie i sąsiadują bez szwów.
Region dodaje **stały szkielet geograficzny** i **zmienne szczegóły z ziarna**.

| Stałe (niezależne od ziarna) | Zależne od ziarna |
|---|---|
| współrzędne i wysokości 17 punktów trasy (Lukla 2860 … C3 7162 m) | meandry ścieżki między punktami |
| położenie szczytów (Everest, Lhotse, Nuptse, Ama Dablam …) | szczeliny na trasie (Icefall 7–9, Cwm 2–3) i ich mosty |
| kolejność trasy, lokalizacje wiosek i obozów | namioty, domy, czortenie, namiot mesy |
| profile wysokości wzdłuż trasy | drzewa, głazy, lodospady, rzeźba gór poza trasą |

Skala: 1 jednostka świata = 18 m (pion i poziom). Współrzędne geograficzne przeliczane są względem Lukli (północ = −Z).

## Warstwy `heightAt`
1. **Podłoga** – wygładzona (Catmull-Rom na rastrze 24 j.) średnia wysokości trasy z wagą Gaussa; daleko od regionu wraca do „dzikiej” wartości.
2. **Góry** – ridged multifractal (jak dawniej) rosnący od podłogi, z miękkim sufitem poniżej Everestu, plus prawdziwe szczyty na stałych miejscach.
3. **Korytarz trasy** – blisko ścieżki wysokość = wysokość docelowa (rdzeń `rc`, mieszanie do `rb`), platformy obozów są płaskie.
4. **Lodospad / szczeliny** – strefa lodu wzdłuż Icefall/Cwm, szczeliny wykopywane na końcu; każda szczelina na trasie ma most z drabin (`Props.findRouteBridges`).

## Ładowanie i wydajność
Sektory (chunki 16 j.) ładują się wokół gracza jak dotąd; struktury obozów są indeksowane per chunk (`structuresIn`), głazy i drzewa liczone z komórek (`ROCK_CELL`, `TREE_CELL`). Zapytania o trasę korzystają z siatki przestrzennej (`query`), `heightAt` ≈ 0.7–0.9 µs/próbkę.

## Zapisy
`Version.WORLD_GEN = 3`: zapisy ze starego generatora są odrzucane z komunikatem (inny teren). Format zapisu bez zmian.

## Testy (`src/test/java`, `./gradlew regression`)
- `RegionTest` – determinizm (wysokości, siatki chunków, szczeliny, obozy), różnice między ziarnami, wysokości obozów, szczyt Everestu, trasa bez przeszkód i skoków, nachylenia, mosty.
- `GameplayTest` – symulowany marsz Lukla → C3 z `Player` (kolizje, wspinaczka, poślizgi), zapis/odczyt, odrzucenie starego zapisu.
Wymagają prawdziwych bibliotek LWJGL/JOML (lub zaślepek) na classpath.
