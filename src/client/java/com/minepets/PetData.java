package com.minepets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

/** Zapisywany na dysku stan zwierzaka + ustawienia (config/minepets.json). */
public final class PetData {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public String type = PetType.WOLF.id;
	public String name = PetType.WOLF.defaultName;

	/** potrzeby 0-100 */
	public float hunger = 80f;
	public float happiness = 80f;
	public float energy = 100f;
	/** czystość 0-100 (spada z czasem, mycie przywraca do 100) */
	public float clean = 100f;
	/** zabawa 0-100 (spada z czasem, rośnie podczas wspólnej zabawy) */
	public float fun = 80f;
	public long lastSeen = System.currentTimeMillis();

	// ubranka i akcesoria (indeks koloru z PetController.DYE, -1 = brak)
	public int collar = -1;
	/** 0 brak, 1 czapka imprezowa, 2 cylinder, 3 czapka Mikołaja, 4 korona */
	public int hat = 0;
	public int scarf = -1;
	public int bow = -1;
	/** 0 brak, 1 okrągłe, 2 przeciwsłoneczne, 3 serduszka */
	public int glasses = 0;
	/** kolor słuchawek, -1 = brak */
	public int phones = -1;
	/** ręczna korekta położenia akcesoriów (krok = 2 piksele GUI) */
	public int accDx = 0;
	public int accDy = 0;

	/** doświadczenie więzi (zapisuje się zawsze, także gdy więź jest wyłączona) */
	public float bondXp = 0f;
	/** mała (baby) wersja zwierzaka, ustawiana osobno dla każdego zwierzaka */
	public boolean baby = false;
	/** numer wariantu (skina) w liście PetVariants.ids dla gatunku */
	public int variant = 0;

	/** doświadczenie więzi osobno dla każdego gatunku (id gatunku -> xp), wspólne, w pierwszym wpisie */
	public java.util.Map<String, Float> speciesXp = new java.util.HashMap<>();
	/** odblokowane gatunki poza startowymi (wilk, kot, lis) */
	public java.util.List<String> unlocked = new java.util.ArrayList<>();

	// --- ustawienia wspólne dla wszystkich zwierzaków (obowiązują wg pierwszego wpisu) ---
	/** reakcje na świat: creeper, obrażenia, noc, deszcz */
	/** system więzi i poziomów włączony */
	public boolean bondEnabled = true;
	/** wybrany język moda (kod, np. de_de); pusty = język gry */
	public String lang = "";
	/** poziom napełnienia misek 0..1 (wspólne, zapisywane w pierwszym wpisie) */
	public float bowlFood = 1f;
	public float bowlWater = 1f;
	public boolean reactions = true;
	/** automatyczne jedzenie i picie z misek (wyłączone = karmienie ręczne) */
	public boolean autoEat = true;
	/** monety ze sklepu, zdobywane za opiekę (czytane zawsze z pierwszego wpisu) */
	public int coins = 0;
	public float coinFrac = 0f;
	/** kupione warianty w formacie "gatunek:wariant" */
	public java.util.List<String> ownedVariants = new java.util.ArrayList<>();
	/** codzienna nagroda: dzień (epoch day) ostatniego odebrania i długość serii dni z rzędu */
	public long lastDailyDay = 0;
	public int dailyStreak = 0;
	/** kupione skórki posłania i misek w formacie "bed:gold" / "bowl:iron" */
	public java.util.List<String> ownedSkins = new java.util.ArrayList<>();
	/** wybrana skórka posłania i misek (0 = klasyczna) */
	/** które meble stoją na ekranie (bity: 1 drapak, 2 pudło, 4 basen z piłkami) */
	public int furnOn = 0;
	public int bedSkin = 0;
	public int bowlSkin = 0;
	/** w deszczu pojawia się daszek, pod który chowają się zwierzaki */
	public boolean rainShelter = true;
	public boolean visible = true;
	public boolean wander = true;
	public boolean showName = true;
	/** wysokość "piksela na blok" modelu; im większe, tym większy zwierzak */
	public int size = 56;
	/** ile pikseli (GUI) nad dolną krawędzią ekranu stoi zwierzak */
	public int groundOffset = 0;

	// posłanie / kojec
	public boolean bedEnabled = true;
	/** 0 zielony, 1 żółty, 2 niebieski, 3 czerwony, 4 pomarańczowy */
	public int bedColor = 0;
	/** 0 posłanie, 1 kojec (z płotkiem) */
	/** pozycja środka posłania jako ułamek szerokości ekranu */
	public float bedX = 0.12f;

	/** Dodatkowe zwierzaki (drugi i trzeci). Używane tylko w pierwszym wpisie pliku. */
	public List<PetData> extras = new ArrayList<>();

	/** Kopiuje ustawienia wspólne z pierwszego zwierzaka. */
	public void copySharedFrom(PetData m) {
		visible = m.visible;
		wander = m.wander;
		showName = m.showName;
		size = m.size;
		groundOffset = m.groundOffset;
		bedEnabled = m.bedEnabled;
		bedColor = m.bedColor;
		bedX = m.bedX;
		reactions = m.reactions;
		autoEat = m.autoEat;
		ownedVariants = m.ownedVariants;
		ownedSkins = m.ownedSkins;
		bedSkin = m.bedSkin;
		bowlSkin = m.bowlSkin;
		furnOn = m.furnOn;
		coins = m.coins;
		coinFrac = m.coinFrac;
		lang = m.lang;
		lastDailyDay = m.lastDailyDay;
		dailyStreak = m.dailyStreak;
		bondEnabled = m.bondEnabled;
		speciesXp = m.speciesXp;
		unlocked = m.unlocked;
		rainShelter = m.rainShelter;
	}

	public PetType petType() {
		return PetType.byId(type);
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepets.json");
	}

	public static PetData load() {
		PetData d = null;
		try {
			Path p = path();
			if (Files.exists(p)) {
				d = GSON.fromJson(Files.readString(p), PetData.class);
			}
		} catch (Exception e) {
			System.err.println("[MinePets] Nie udało się wczytać konfiguracji: " + e);
			// uszkodzonego pliku nie nadpisujemy po cichu: zostaje kopia
			try {
				Files.copy(path(), path().resolveSibling("minepets.json.broken-" + System.currentTimeMillis()));
			} catch (Exception ignored) {
			}
		}
		if (d == null) {
			d = new PetData();
		}
		if (d.name == null || d.name.isBlank()) {
			d.name = d.petType().defaultName;
		}
		d.size = Math.max(24, Math.min(160, d.size));
		if (d.extras == null) {
			d.extras = new ArrayList<>();
		}
		while (d.extras.size() > 2) {
			d.extras.remove(d.extras.size() - 1);
		}
		d.decay();
		for (PetData e : d.extras) {
			if (e.name == null || e.name.isBlank()) {
				e.name = e.petType().defaultName;
			}
			e.extras = null;
			e.decay();
		}
		return d;
	}

	/** co się działo, gdy gra była wyłączona (ograniczone, żeby zwierzak nigdy nie "umierał") */
	private void decay() {
		float minutes = Math.min(240f, Math.max(0f, (System.currentTimeMillis() - lastSeen) / 60000f));
		hunger = Math.max(Math.min(hunger, 15f), hunger - Math.min(minutes * 0.8f, 45f));
		happiness = Math.max(Math.min(happiness, 15f), happiness - Math.min(minutes * 0.5f, 35f));
		energy = Math.min(100f, energy + Math.min(minutes, 50f));
		clean = Math.max(Math.min(clean, 20f), clean - Math.min(minutes * 0.3f, 40f));
		fun = Math.max(Math.min(fun, 20f), fun - Math.min(minutes * 0.4f, 35f));
	}

	public void save() {
		if (extras == null) {
			// to dane dodatkowego zwierzaka: zapisuje wyłącznie PetManager (przez pierwszego), inaczej plik zostałby nadpisany
			return;
		}
		try {
			lastSeen = System.currentTimeMillis();
			if (extras != null) {
				for (PetData e : extras) {
					e.lastSeen = lastSeen;
				}
			}
			Path tmp = path().resolveSibling("minepets.json.tmp");
			Files.writeString(tmp, GSON.toJson(this));
			try {
				Files.move(tmp, path(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			} catch (java.nio.file.AtomicMoveNotSupportedException e) {
				Files.move(tmp, path(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			}
		} catch (IOException e) {
			System.err.println("[MinePets] Nie udało się zapisać konfiguracji: " + e);
		}
	}
}
