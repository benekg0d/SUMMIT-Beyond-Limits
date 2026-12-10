# SUMMIT 0.3.1 – Survival & Equipment

## Sterowanie
| Klawisz | Akcja |
|---|---|
| I / Tab | ekwipunek (Esc zamyka) |
| E | depozyt (w obozie/wiosce) |
| Q / F | łyk wody / posiłek |
| 1–5 | szybki dostęp (w ekwipunku: przypisanie slotu) |
| T | rozstaw / zwiń namiot |
| G / H | wbij śrubę i naciągnij linę / wykręć śrubę |
| O / P | tlen on/off / przepływ 2↔4 l/min |
| V | kuchenka: topienie śniegu |
| M | pełna mapa (zakładki, zoom +/-, Esc/M zamyka) |
| + / - | zoom minimapy |

## Ekwipunek
Plecak 18 slotów z limitem masy (duży 35 kg, mały 20 kg). Pełny zestaw startowy waży ok. 12,7 kg i spowalnia marsz (~×0,93). Przedmioty upuszczone poza obozem przepadają; w obozie trafiają do depozytu.

## Sprzęt
Pełny zestaw startowy daje dokładnie dotychczasową fizykę (mnożniki = 1). Brak/zużycie raków obniża próg poślizgu na lodzie i twardym śniegu, brak czekana osłabia hamowanie (×0,35), kurtka puchowa zmniejsza utratę ciepła. Raki, czekan, buty, rękawice i kurtka zużywają się.

## Linie i obozy
Śruba + lina (1,1 m na metr odległości, 4–32 j. między śrubami) tworzą linię asekuracyjną. Namiot daje schronienie, ostatni obóz i własny depozyt; nie zwiniesz go z pełnym depozytem. Wioski i obozy mają deterministyczne (zależne od ziarna) zapasy.

## Choroba wysokościowa
Aklimatyzacja rośnie z czasem (szybciej na odpoczynku/w schronieniu, z Diamoxem), a AMS rośnie, gdy wysokość przekracza aklimatyzację o ponad 650 m (poprawka na tlen z butli). Stopnie: łagodna < umiarkowana < HAPE (<5500 m) / HACE. Zejście i odpoczynek leczą; deksametazon maskuje objawy, ale nie leczy. Zbyt długa ciężka choroba kończy się omdleniem.

## Ograniczenia
Gra nie była uruchamiana w prawdziwym silniku (testy headless na stubach LWJGL); wygląd UI i kalibracja AMS wymagają sprawdzenia w grze.
