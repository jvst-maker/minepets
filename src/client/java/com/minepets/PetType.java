package com.minepets;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;

/**
 * Dostępne zwierzaki. Są to prawdziwe moby z Minecrafta (oswojony wilk, oswojony kot, lis),
 * więc mają oryginalne modele, tekstury i animacje chodu.
 */
public enum PetType {
	WOLF("wolf", "Burek", () -> EntityTypes.WOLF,
		"entity.wolf.ambient", "entity.wolf.pant", "entity.wolf.whine",
		List.of(
			new PetFood(() -> Items.COOKED_BEEF, 35, 10, true),
			new PetFood(() -> Items.COOKED_PORKCHOP, 35, 5, true),
			new PetFood(() -> Items.COOKED_CHICKEN, 25, 5, false),
			new PetFood(() -> Items.COOKED_MUTTON, 25, 5, false),
			new PetFood(() -> Items.ROTTEN_FLESH, 15, 0, false),
			new PetFood(() -> Items.BONE, 5, 25, true)
		)),
	CAT("cat", "Mruczek", () -> EntityTypes.CAT,
		"entity.cat.purr", "entity.cat.purreow", "entity.cat.beg_for_food",
		List.of(
			new PetFood(() -> Items.COOKED_SALMON, 35, 10, true),
			new PetFood(() -> Items.COOKED_COD, 30, 5, true),
			new PetFood(() -> Items.SALMON, 25, 5, false),
			new PetFood(() -> Items.COD, 20, 5, false),
			new PetFood(() -> Items.COOKED_CHICKEN, 25, 0, false)
		)),
	FOX("fox", "Rudy", () -> EntityTypes.FOX,
		"entity.fox.ambient", "entity.fox.sniff", "entity.fox.screech",
		List.of(
			new PetFood(() -> Items.SWEET_BERRIES, 20, 15, true),
			new PetFood(() -> Items.GLOW_BERRIES, 20, 15, true),
			new PetFood(() -> Items.COOKED_CHICKEN, 30, 5, false),
			new PetFood(() -> Items.RABBIT, 20, 5, false),
			new PetFood(() -> Items.APPLE, 10, 5, false)
		)),
	PARROT("parrot", "Papuga", () -> EntityTypes.PARROT,
		"entity.parrot.ambient", "entity.parrot.ambient", "entity.parrot.hurt", 1.3f,
		List.of(
			new PetFood(() -> Items.WHEAT_SEEDS, 20, 10, true),
			new PetFood(() -> Items.BEETROOT_SEEDS, 20, 10, true),
			new PetFood(() -> Items.MELON_SEEDS, 20, 10, true),
			new PetFood(() -> Items.PUMPKIN_SEEDS, 20, 10, true)
		)),
	OCELOT("ocelot", "Ocelot", () -> EntityTypes.OCELOT,
		"entity.ocelot.ambient", "entity.ocelot.ambient", "entity.ocelot.hurt", 1.0f,
		List.of(
			new PetFood(() -> Items.SALMON, 30, 10, true),
			new PetFood(() -> Items.COD, 25, 10, true),
			new PetFood(() -> Items.COOKED_CHICKEN, 25, 0, false)
		)),
	RABBIT("rabbit", "Puszek", () -> EntityTypes.RABBIT,
		"entity.rabbit.ambient", "entity.rabbit.jump", "entity.rabbit.hurt", 1.6f,
		List.of(
			new PetFood(() -> Items.CARROT, 25, 10, true),
			new PetFood(() -> Items.GOLDEN_CARROT, 35, 15, true),
			new PetFood(() -> Items.DANDELION, 15, 10, true),
			new PetFood(() -> Items.APPLE, 10, 5, false)
		)),
	CHICKEN("chicken", "Kurka", () -> EntityTypes.CHICKEN,
		"entity.chicken.ambient", "entity.chicken.egg", "entity.chicken.hurt", 0.65f,
		List.of(
			new PetFood(() -> Items.WHEAT_SEEDS, 20, 10, true),
			new PetFood(() -> Items.BEETROOT_SEEDS, 20, 10, true),
			new PetFood(() -> Items.MELON_SEEDS, 20, 10, true),
			new PetFood(() -> Items.PUMPKIN_SEEDS, 20, 10, true)
		)),
	PIG("pig", "Świnka", () -> EntityTypes.PIG,
		"entity.pig.ambient", "entity.pig.ambient", "entity.pig.hurt", 0.85f,
		List.of(
			new PetFood(() -> Items.CARROT, 25, 10, true),
			new PetFood(() -> Items.POTATO, 20, 5, true),
			new PetFood(() -> Items.BEETROOT, 20, 5, true),
			new PetFood(() -> Items.APPLE, 15, 10, true)
		)),
	HAMSTER("hamster", "Chomik", () -> EntityTypes.RABBIT,
		"entity.rabbit.ambient", "entity.rabbit.jump", "entity.rabbit.hurt", 1.5f,
		List.of(
			new PetFood(() -> Items.PUMPKIN_SEEDS, 20, 10, true),
			new PetFood(() -> Items.WHEAT_SEEDS, 15, 10, true),
			new PetFood(() -> Items.MELON_SEEDS, 20, 10, true),
			new PetFood(() -> Items.CARROT, 25, 5, true),
			new PetFood(() -> Items.MELON_SLICE, 20, 10, true),
			new PetFood(() -> Items.SWEET_BERRIES, 20, 15, false)
		)),
	AXOLOTL("axolotl", "Aksolotl", () -> EntityTypes.AXOLOTL,
		"entity.axolotl.idle_air", "entity.axolotl.splash", "entity.axolotl.hurt", 0.9f,
		List.of(
			new PetFood(() -> Items.TROPICAL_FISH, 30, 15, true),
			new PetFood(() -> Items.COD, 20, 5, false),
			new PetFood(() -> Items.SALMON, 20, 5, false)
		));

	public final String id;
	public final String defaultName;
	private final Supplier<EntityType<? extends LivingEntity>> entityType;
	/** id dźwięku (namespace minecraft): głaskanie, radość, głód */
	public final String soundPet;
	public final String soundHappy;
	public final String soundHungry;
	public final List<PetFood> foods;
	/** mnożnik rozmiaru: małe zwierzaki są rysowane większe, żeby były widoczne */
	public final float sizeMul;

	PetType(String id, String defaultName, Supplier<EntityType<? extends LivingEntity>> entityType,
			String soundPet, String soundHappy, String soundHungry, List<PetFood> foods) {
		this(id, defaultName, entityType, soundPet, soundHappy, soundHungry, 1.0f, foods);
	}

	PetType(String id, String defaultName, Supplier<EntityType<? extends LivingEntity>> entityType,
			String soundPet, String soundHappy, String soundHungry, float sizeMul, List<PetFood> foods) {
		this.id = id;
		this.defaultName = defaultName;
		this.entityType = entityType;
		this.soundPet = soundPet;
		this.soundHappy = soundHappy;
		this.soundHungry = soundHungry;
		this.sizeMul = sizeMul;
		this.foods = foods;
	}

	/** kotowate (kot, ocelot) trącają kłębek zamiast aportować */
	public boolean isFeline() {
		return this == CAT || this == OCELOT;
	}

	public EntityType<? extends LivingEntity> entityType() {
		return entityType.get();
	}

	public Component displayName() {
		return Tr.t("minepets.species." + id);
	}

	/** Czy gatunek ma w grze małą wersję (papuga i chomik nie mają). */
	public boolean hasBaby() {
		return this != PARROT && this != HAMSTER;
	}

	/** Gatunki startowe: dostępne od początku. */
	public boolean starter() {
		return this == WOLF || this == CAT || this == FOX;
	}

	/** Kolejność odblokowywania pozostałych gatunków. */
	public static final PetType[] CHAIN = {PARROT, OCELOT, RABBIT, CHICKEN, PIG, HAMSTER, AXOLOTL};

	/** Gatunki, które trzeba mieć na poziomie 10, żeby odblokować ten (dla pierwszego: wilk, kot i lis). */
	public PetType[] prerequisites() {
		if (starter()) {
			return new PetType[0];
		}
		if (this == PARROT) {
			return new PetType[] {WOLF, CAT, FOX};
		}
		for (int i = 1; i < CHAIN.length; i++) {
			if (CHAIN[i] == this) {
				return new PetType[] {CHAIN[i - 1]};
			}
		}
		return new PetType[0];
	}

	/** Następny gatunek, który jest odblokowany (pomija zablokowane). */
	public PetType nextUnlocked() {
		PetType[] all = values();
		for (int i = 1; i <= all.length; i++) {
			PetType t = all[(ordinal() + i) % all.length];
			if (PetManager.get().unlocked(t)) {
				return t;
			}
		}
		return this;
	}

	public PetType next() {
		PetType[] all = values();
		return all[(ordinal() + 1) % all.length];
	}

	public static PetType byId(String id) {
		for (PetType t : values()) {
			if (t.id.equals(id)) {
				return t;
			}
		}
		return WOLF;
	}
}
