## to upload in version 0.2.2 ##

# P0 – stabilność i narzędzia dla testerów (przed wydaniem testerom) #
- Zweryfikować na prawdziwym GPU shadery `block` i `particle` (kompilacja, wygląd lodu, animacja flag/lin/drzew)
- Zapis błędów do pliku `logs/latest.log` (wyjątki, błędy shaderów, brakujące zasoby) – bez tego raporty od testerów będą bezużyteczne
- Przycisk screenshotu (np. F12) i rozszerzone F3: FPS, liczba cząstek, aktywne lawiny, ziarno świata, współrzędne, ekspozycja na wiatr
- Wyświetlanie ziarna w menu pauzy, żeby tester mógł je podać w zgłoszeniu
- Wersjonowanie zapisów: stare zapisy z 0.2.0 dają inny teren, więc trzeba je wykrywać i pokazać komunikat zamiast wczytywać na ślepo
- Test wydajności na słabszym sprzęcie (nowy format wierzchołka jest prawie dwa razy większy, a do tego dochodzą rekwizyty i cząstki)
- Opcje jakości: gęstość cząstek, włączanie/wyłączanie animacji wiatru, zasięg detalu lodu

# P1 – pętla rozgrywki (dziś brakuje celu) #
- Cel gry: zdobycie szczytu, flaga na wierzchołku, ekran podsumowania (czas, wysokość, liczba zemdleń)
- Obozy pośrednie (zapasy, odpoczynek, zapis) – dziś jest tylko jeden obóz bazowy
- Wyposażenie wspinaczkowe: raki, czekan, liny; przy okazji lepsze wykorzystanie lin stałych (dziś są tylko dekoracją)
- Balans lawin: częstotliwość, szerokość, ostrzeżenie, siła uderzenia (według testerów „za często/za rzadko, nie da się uciec")
- Balans wiatru: kiedy zmniejsza chwyt, kiedy zrzuca z mostu, czy jest czytelnie sygnalizowany
- Lawiny w zapisie gry, plus ślad lawiny na stoku po jej zejściu (dziś znika bez śladu)

# P2 – czytelność i odczucie gry #
- Samouczek/podpowiedzi na start (sterowanie, parametry, jak wspinać się po stromiznach)
- Czytelność białego terenu: kontrast, cienie, ewentualne subtelne zróżnicowanie kolorów w dolinach
- Mapa GPS: zaznaczanie mostów, szczytów, lodospadów i ostrzeżenie przed lawiną
- Dźwięk: osobne nagranie lawiny, dźwięk trzepoczących flag, kroki na moście/lodzie
- Wskaźnik kierunku zagrożenia przy lawinie (np. na kompasie)

# P3 – treść i świat #
- Przejścia o różnym charakterze: szczeliny przykryte śniegiem (zapadanie), kruchy lód, nawisy
- Pogoda: dłuższe cykle, wpływ na lawiny (po świeżych opadach większe ryzyko)
- Cykl dnia i nocy (latarka, niższa temperatura)
- Więcej slotów zapisu

# engine #
- Wątek do generowania chunków (dziś generacja i mesh w wątku głównym – możliwe zacięcia)
- Instancing lub grupowanie rekwizytów, jeśli testy wydajności wskażą problem