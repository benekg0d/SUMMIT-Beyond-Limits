# Roadmap

## Niedokończone / do zrobienia po 0.3.2
- Miniatura zapisu (`thumbnail.png`) – przechwycenie klatki z GL.
- Czcionka (`Ui.loadFont`) i dźwięki przez `ResourceManager` (paczki mogłyby je podmieniać).
- UI ekwipunku: przeciąganie myszą, przyciski dzielenia stosu, filtr kategorii, sortowanie, zmiana przypisania paska szybkiego dostępu (logika jest w `Inventory`, brakuje kontrolek).
- Dalsze odchudzanie `Game.java` (podział na stany/kontrolery) – po uruchomieniu na prawdziwym GL.
- Pomiary wydajności na docelowym sprzęcie (w tej wersji nie wykonano ich na GPU).
- Pakiet `ru` (lokalizacja rosyjska) nie jest utrzymywany od 0.3.0.

## Pomysły
- Definicje receptur, ekwipunku i regionów w `data/` (katalogi istnieją, loader jeszcze nie).
- Modele przedmiotów 3D (`model` w JSON).
- Weryfikacja podpisów/hashy modów, repozytorium modów.
