# Changelog

Format oparty na [Keep a Changelog](https://keepachangelog.com/pl/1.1.0/), wersjonowanie [SemVer](https://semver.org/lang/pl/).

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
