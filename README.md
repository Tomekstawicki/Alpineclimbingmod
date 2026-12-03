# Alpine Climbing

Mod do Minecraft Java 26.3 (Fabric). **Wersja rozwojowa 0.1.0 – Etap 1.**

## Co już jest
- czekan i raki (przedmioty, receptury, tekstury, nazwy PL/EN), własna zakładka w trybie kreatywnym,
- plik ustawień `config/alpineclimbing.json` (trwałość czekana i raków; po zmianie uruchom grę ponownie,
  na serwerze ustaw te same wartości u serwera i graczy).

Czekan i raki **nie pozwalają jeszcze się wspinać** – to Etap 2 i 3.

## Pobranie moda
1. Na GitHubie otwórz zakładkę **Actions** i kliknij najnowsze zielone uruchomienie **build**.
2. Na dole, w sekcji **Artifacts**, pobierz `alpineclimbing-jar` i rozpakuj ZIP.

## Instalacja
1. Zainstaluj Fabric Loader (0.20.1 lub nowszy) dla Minecraft 26.3 z https://fabricmc.net/use/
2. Do folderu `mods` włóż Fabric API dla 26.3 oraz `alpineclimbing-0.1.0.jar`.

## Test w grze (użyj nowego, testowego świata)
1. Utwórz świat w trybie kreatywnym i otwórz ekwipunek.
2. Znajdź zakładkę **Alpine Climbing** (może być na drugiej stronie zakładek).
3. Sprawdź, czy czekan i raki mają ikony i nazwy.
4. W trybie przetrwania sprawdź receptury:
   - czekan: górny rząd 3 sztabki żelaza, pod środkową patyk, pod patykiem skóra,
   - raki: góra skóra, pusto, skóra; środek 3 sztabki żelaza; dół bryłka żelaza, pusto, bryłka.

Jeśli gra się wysypie, wyślij plik `logs/latest.log` albo raport z folderu `crash-reports`.
