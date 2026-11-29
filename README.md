# MinePets (Fabric, Minecraft 1.21.11)

Mod kliencki: na HUD-zie chodzi prawdziwy **oswojony wilk, kot albo lis** (oryginalne modele,
tekstury i animacje z gry). Możesz go głaskać, karmić, bawić się z nim, nosić go i usypiać.

## Budowanie
Potrzebujesz JDK 25 i internetu (pobierze Minecrafta, Fabric Loom i Fabric API).

    ./gradlew build          (Windows: gradlew.bat build)

Gotowy plik: `build/libs/minepets-1.0.0.jar` (NIE bierz `-sources.jar`).
Wrzuć go do `mods/` razem z **Fabric Loader >= 0.20.1** i **Fabric API** dla 1.21.11.
Test w IDE: `./gradlew runClient`.

## Obsługa
* **G** – menu zwierzaka (przezroczyste, gra widoczna w tle), **H** – pokaż/ukryj (zmienisz w Sterowaniu).
* LPM na zwierzaku – trącenie; **przeciągaj myszką po nim** – głaskanie (serduszka).
* PPM + trzymanie – podnosisz i nosisz zwierzaka, po puszczeniu spada.
* **Karm** – wybierz jedzenie z tacki i kliknij nim w zwierzaka (ulubione ma złoty pasek). Karmienie jest
  wirtualne – nic nie znika z ekwipunku.
* **Zabawa** – zwierzak biega za kursorem. **Spanie** – usypia/budzi.
* **Ustawienia** – imię, gatunek, rozmiar, pozycja na ekranie, spacerowanie, widoczność.
* Głód, radość i energia spadają w czasie (także gdy gra jest wyłączona, ale z ograniczeniem –
  zwierzak nigdy nie umiera). Stan zapisuje się w `config/minepets.json`.

## Struktura
* `PetController` – zachowanie (AI), potrzeby, interakcje i rysowanie modelu
* `PetScreen` – ekran interakcji
* `PetType` / `PetFood` – gatunki i jedzenie (łatwo dodać kolejne)
* `PetPoses` – pozy zależne od konkretnych mobów (siedzenie, leżenie kota)

## Bez instalowania czegokolwiek (GitHub Actions)
Wrzuć cały folder do nowego repozytorium na GitHubie. Zakładka **Actions** zbuduje mod sama,
a gotowy `minepets-jar` pobierzesz z wyniku zadania (sekcja Artifacts).
