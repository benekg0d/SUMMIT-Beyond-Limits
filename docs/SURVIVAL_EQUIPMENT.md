# SUMMIT – Survival & Equipment (0.3.1, aktualizacja 0.3.4)

## Sterowanie
| Klawisz | Akcja |
|---|---|
| I / Tab | ekwipunek (Esc zamyka) |
| E | depozyt (w obozie/wiosce) |
| Q / F | łyk wody / posiłek |
| 1–5 | szybki dostęp (w ekwipunku: przypisanie zaznaczonego przedmiotu do slotu) |
| T | rozstaw / zwiń namiot |
| G / H | wbij śrubę i naciągnij linę / wykręć śrubę |
| O / P | tlen on/off / przepływ 2↔4 l/min |
| V | kuchenka: topienie śniegu |
| M | pełna mapa (zakładki, zoom +/-, Esc/M zamyka) |
| + / - | zoom minimapy |

## Ekwipunek
Plecak 18 slotów z limitem masy (duży 35 kg, mały 20 kg, bez plecaka 8 kg „w kieszeniach”). Pełny zestaw startowy waży ok. 12,7 kg i spowalnia marsz (~×0,93). Przedmioty upuszczone w terenie zostają na ziemi (trwałe, zapisywane, `E` podnosi); w obozie trafiają do depozytu.

### Obsługa myszą (0.3.4)
| Akcja | Skutek |
|---|---|
| przeciągnij przedmiot na slot plecaka/depozytu | przeniesienie; ten sam przedmiot – łączenie stosów (do limitu); inny – zamiana miejscami |
| przeciągnij plecak ↔ depozyt | transfer z kontrolą udźwigu; gdy mieści się tylko część stosu – przenosi tyle, ile wejdzie |
| przeciągnij na slot wyposażenia | założenie (tylko pasujący przedmiot – czerwona ramka, gdy nie pasuje); poprzedni trafia w miejsce nowego |
| przeciągnij noszony przedmiot na slot | zdjęcie na wybrane miejsce (także plecaka – udźwig spada do 8 kg) |
| przeciągnij na pasek 1–5 | przypisanie typu przedmiotu (jeden typ = jeden slot) |
| przeciągnij slot paska na inny / poza panele | zamiana przypisań / usunięcie przypisania |
| `Shift` + LPM | cały stos plecak ↔ depozyt |
| *Podziel ½* / *Oddziel 1* | dzielenie stosu do pierwszego wolnego slotu (nie dotyczy przedmiotów z zawartością: butle, paliwo, woda) |
| *Sortuj* | porządek: kategoria, nazwa; łączy niepełne stosy (plecak i depozyt osobno) |
| zakładki kategorii | filtr z liczbą stosów; w depozycie niepasujące są przyciemnione |
| LPM / dwuklik / PPM | zaznaczenie / akcja domyślna (załóż, użyj, odłóż, zabierz) |

## Sprzęt
Pełny zestaw startowy daje dokładnie dotychczasową fizykę (mnożniki = 1). Brak/zużycie raków obniża próg poślizgu na lodzie i twardym śniegu, brak czekana osłabia hamowanie (×0,35), kurtka puchowa zmniejsza utratę ciepła. Raki, czekan, buty, rękawice i kurtka zużywają się.

## Linie i obozy
Śruba + lina (1,1 m na metr odległości, 4–32 j. między śrubami) tworzą linię asekuracyjną. Namiot daje schronienie, ostatni obóz i własny depozyt; nie zwiniesz go z pełnym depozytem. Wioski i obozy mają deterministyczne (zależne od ziarna) zapasy.

## Choroba wysokościowa
Aklimatyzacja rośnie z czasem (szybciej na odpoczynku/w schronieniu, z Diamoxem), a AMS rośnie, gdy wysokość przekracza aklimatyzację o ponad 650 m (poprawka na tlen z butli). Stopnie: łagodna < umiarkowana < HAPE (<5500 m) / HACE. Zejście i odpoczynek leczą; deksametazon maskuje objawy, ale nie leczy. Zbyt długa ciężka choroba kończy się omdleniem.

## Ograniczenia
Gra nie była uruchamiana w prawdziwym silniku (testy headless na stubach LWJGL); wygląd UI, obsługa myszy w oknie i kalibracja AMS wymagają sprawdzenia w grze. Logika operacji ekwipunku 0.3.4 jest pokryta testami JUnit (`InventoryActionsTest`).
