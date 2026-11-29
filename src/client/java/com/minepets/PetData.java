package com.minepets;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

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
	public long lastSeen = System.currentTimeMillis();

	// ustawienia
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
	public int bedStyle = 0;
	/** pozycja środka posłania jako ułamek szerokości ekranu */
	public float bedX = 0.12f;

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
		}
		if (d == null) {
			d = new PetData();
		}
		if (d.name == null || d.name.isBlank()) {
			d.name = d.petType().defaultName;
		}
		d.size = Math.max(24, Math.min(160, d.size));
		// co się działo, gdy gra była wyłączona (ograniczone, żeby zwierzak nigdy nie "umierał")
		float minutes = Math.min(240f, Math.max(0f, (System.currentTimeMillis() - d.lastSeen) / 60000f));
		d.hunger = Math.max(Math.min(d.hunger, 15f), d.hunger - Math.min(minutes * 0.8f, 45f));
		d.happiness = Math.max(Math.min(d.happiness, 15f), d.happiness - Math.min(minutes * 0.5f, 35f));
		d.energy = Math.min(100f, d.energy + Math.min(minutes, 50f));
		return d;
	}

	public void save() {
		try {
			lastSeen = System.currentTimeMillis();
			Files.writeString(path(), GSON.toJson(this));
		} catch (IOException e) {
			System.err.println("[MinePets] Nie udało się zapisać konfiguracji: " + e);
		}
	}
}
