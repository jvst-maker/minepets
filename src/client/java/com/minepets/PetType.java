package com.minepets;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;

/**
 * Dostępne zwierzaki. Są to prawdziwe moby z Minecrafta (oswojony wilk, oswojony kot, lis),
 * więc mają oryginalne modele, tekstury i animacje chodu.
 */
public enum PetType {
	WOLF("wolf", "Burek", () -> EntityType.WOLF,
		"entity.wolf.ambient", "entity.wolf.pant", "entity.wolf.whine",
		List.of(
			new PetFood(() -> Items.COOKED_BEEF, 35, 10, true),
			new PetFood(() -> Items.COOKED_PORKCHOP, 35, 5, true),
			new PetFood(() -> Items.COOKED_CHICKEN, 25, 5, false),
			new PetFood(() -> Items.COOKED_MUTTON, 25, 5, false),
			new PetFood(() -> Items.ROTTEN_FLESH, 15, 0, false),
			new PetFood(() -> Items.BONE, 5, 25, true)
		)),
	CAT("cat", "Mruczek", () -> EntityType.CAT,
		"entity.cat.purr", "entity.cat.purreow", "entity.cat.beg_for_food",
		List.of(
			new PetFood(() -> Items.COOKED_SALMON, 35, 10, true),
			new PetFood(() -> Items.COOKED_COD, 30, 5, true),
			new PetFood(() -> Items.SALMON, 25, 5, false),
			new PetFood(() -> Items.COD, 20, 5, false),
			new PetFood(() -> Items.COOKED_CHICKEN, 25, 0, false)
		)),
	FOX("fox", "Rudy", () -> EntityType.FOX,
		"entity.fox.ambient", "entity.fox.sniff", "entity.fox.screech",
		List.of(
			new PetFood(() -> Items.SWEET_BERRIES, 20, 15, true),
			new PetFood(() -> Items.GLOW_BERRIES, 20, 15, true),
			new PetFood(() -> Items.COOKED_CHICKEN, 30, 5, false),
			new PetFood(() -> Items.RABBIT, 20, 5, false),
			new PetFood(() -> Items.APPLE, 10, 5, false)
		));

	public final String id;
	public final String defaultName;
	private final Supplier<EntityType<? extends LivingEntity>> entityType;
	/** id dźwięku (namespace minecraft): głaskanie, radość, głód */
	public final String soundPet;
	public final String soundHappy;
	public final String soundHungry;
	public final List<PetFood> foods;

	PetType(String id, String defaultName, Supplier<EntityType<? extends LivingEntity>> entityType,
			String soundPet, String soundHappy, String soundHungry, List<PetFood> foods) {
		this.id = id;
		this.defaultName = defaultName;
		this.entityType = entityType;
		this.soundPet = soundPet;
		this.soundHappy = soundHappy;
		this.soundHungry = soundHungry;
		this.foods = foods;
	}

	public EntityType<? extends LivingEntity> entityType() {
		return entityType.get();
	}

	public Component displayName() {
		return Component.translatable("entity.minecraft." + id);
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
