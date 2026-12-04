# Alpine Climbing

Mod do Minecraft Java 26.3 (Fabric). **Wersja rozwojowa 0.5.1 – wspinaczka, wytrzymałość, sprzęt i liny.**

## Co już jest
- czekan i raki (receptury, tekstury, nazwy PL/EN), zakładka w trybie kreatywnym,
- wspinaczka po skale: chwyty łatwe, trudne i brak chwytu, ruch w górę, w dół i na boki,
  wejście na szczyt ściany, zejście na ziemię, zapis przy wylogowaniu.

**Jeszcze nie ma:** wysokości i tlenu, animacji i dźwięków, przechodzenia za narożnik.

## Sterowanie
| Czynność | Klawisz |
|---|---|
| Chwycić ścianę | czekan w obu rękach, prawy przycisk na bloku na wysokości głowy |
| Zejść ze szczytu | stań przy krawędzi, spójrz w dół i prawym przyciskiem kliknij wierzch skały |
| Śnieg na szczycie | można się przez niego podciągnąć: warstwy śniegu i do 2 bloków śniegu |
| Ruch | W / S / A / D (jeden blok na ruch) |
| Trudny chwyt (żółty `!`) | puść klawisz i naciśnij jeszcze raz |
| Puścić ścianę (spadasz!) | R (można zmienić w ustawieniach sterowania) |

Pod celownikiem: zielona strzałka – łatwy chwyt, żółta z `!` – trudny, biała – wejście na szczyt
lub zejście na ziemię, czerwony `×` – nie da się.

## Wytrzymałość i odpadanie (tylko w trybie przetrwania i przygody)
- Pasek **Siły** po prawej od paska przedmiotów, widoczny na ścianie i do pełnej regeneracji.
- Siły ubywa za każdy ruch (trudny chwyt dużo więcej) i powoli za samo wiszenie.
- Poniżej 30%: wolniejsze ruchy i ryzyko ześlizgnięcia na trudnym chwycie (pomarańczowa `!!`).
- Poniżej 15%: pasek miga. Przy zerze odpadasz.
- Siły wracają tylko, gdy stoisz na ziemi lub półce. Żeby chwycić ścianę, trzeba mieć co najmniej 10%.
- W trybie kreatywnym siły się nie zużywają.

## Sprzęt
- **Raki:** trzymaj w ręce i kliknij prawym przyciskiem w powietrze, żeby je założyć. Zdejmowanie: **V**
  (nie na ścianie). Ikona założonych raków z paskiem trwałości jest nad paskiem sił.
- **Lód** (lód, zbity lód, oszroniony lód; trudny: niebieski lód) wymaga dwóch czekanów i raków.
  Ruchy na lodzie kosztują o 20% więcej sił.
- **Zużycie:** każdy ruch zużywa jeden czekan (na zmianę), na twardej skale i niebieskim lodzie podwójnie.
  Raki zużywają się na lodzie. Naprawa w kowadle (żelazo lub drugi taki sam przedmiot).
- Poniżej 15% trwałości sprzęt zwiększa ryzyko ześlizgnięcia na trudnych chwytach. Pęknięcie = upadek.
- Po śmierci założone raki wypadają tak jak reszta ekwipunku.

## Haki, lina i asekuracja
- Lina wygląda jak smycz dla zwierząt z gry: zwisa, gdy jest luźna, i napina się, gdy na niej wisisz.
- **Hak** (3 szt. z 1 sztabki i 1 bryłki żelaza, układane pionowo) wbija się w skałę lub lód: na ziemi jak
  zwykły blok, na ścianie klawiszem **H** (kosztuje 4 siły). Gładkie bloki i ziemia go nie przyjmą.
- **Lina** (8 nici w pierścień jak skrzynia): ma 20 bloków i musi być w ekwipunku.
- **Hak na ścianie:** nie musisz odkładać czekanów. Wspinając się, kliknij **prawym przyciskiem** w ścianę
  albo naciśnij **H**. Hak wbija się na wysokości rąk (musisz go mieć w ekwipunku).
- **B** przy haku przywiązuje linę. Wspinając się, wpinasz się automatycznie w mijane haki.
  B na ziemi odwiązuje.
- **Upadek z liną:** spadasz o dwa razy tyle, ile byłeś nad ostatnim hakiem, plus 1 blok, i zawisasz.
  Jeśli wcześniej trafisz w ziemię lub półkę, lina nie pomoże. Szarpnięcie zadaje małe obrażenia,
  zużywa linę i hak. Zużyty hak może się wyrwać.
- **Na linie:** S – zjazd, W – powolne wychodzenie do haka (kosztuje siły), B – chwyć ścianę.
  Siły wracają powoli, tylko do 30%. B na ścianie pozwala usiąść na linie bez upadku (np. żeby zjechać).
- **R** na ścianie z liną: puszczasz się i lina Cię łapie.
- **Lina działa też pieszo:** jeśli będąc przywiązanym spadniesz z urwiska lub szczytu, lina Cię złapie.
  Pod nią możesz zjechać (S), a przy ścianie chwycić ją (B) i wspiąć się z powrotem.
- Idąc po ziemi nie odejdziesz dalej niż na długość liny: lina Cię przytrzyma.
- **Utknąłeś na linie?** Naciśnij **R** dwa razy, aby się odpiąć (spadniesz).
- Gdy pod ostatnim hakiem jest za mało miejsca, na ekranie pojawia się ostrzeżenie, że lina nie złapie.

## Które bloki
Tagi w `data/alpineclimbing/tags/block/` (można je rozszerzać datapackiem, także o bloki z innych modów):
- `climbable_rock` – m.in. kamień, granit, dioryt, andezyt, tuf, bruk, rudy węgla, żelaza, miedzi i szmaragdu,
- `climbable_hard_rock` – m.in. łupek głębinowy, kalcyt, bazalt, czarnit, piaskowiec, terakota,
- `smooth` – wygładzone i polerowane bloki: nie da się po nich wspinać,
- `climbable_ice` – lód (wymaga raków),
- `climbable_hard_ice` – niebieski lód.

## Ustawienia (`config/alpineclimbing.json`)
`iceAxeDurability`, `cramponsDurability`, `easyMoveTicks` (28), `hardMoveTicks` (36), `movePauseTicks` (4),
`staminaEasyMoveCost` (2.5), `staminaHardMoveCost` (6), `staminaHangDrainPerSecond` (0.4),
`staminaRegenPerSecond` (6), `slipChanceMaxPercent` (35, 0 wyłącza ześlizgiwanie), `staminaIceCostFactor` (1.2),
`wornGearSlipPercent` (10), `ropeLength` (20), `ropeDurability` (32), `pitonStaminaCost` (4),
`ropeFallDamagePercent` (25), `ropeRestLimit` (30).
20 ticków to 1 sekunda. Na serwerze trwałość ustaw tak samo u serwera i graczy.

## Pobranie i instalacja
Na GitHubie: **Actions** → najnowsze zielone **build** → **Artifacts** → `alpineclimbing-jar`.
Rozpakuj i włóż `.jar` do folderu `mods` razem z Fabric API dla 26.3 (usuń starszą wersję moda).
Wymaga Fabric Loader 0.20.1 lub nowszego.

Jeśli gra się wysypie, wyślij `logs/latest.log` albo raport z `crash-reports`.
