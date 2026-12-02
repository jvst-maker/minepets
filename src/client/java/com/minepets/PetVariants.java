package com.minepets;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.Level;

/**
 * Warianty (skiny) zwierzaków. Wszystko, co zależy od klas wariantów z gry, jest w tym pliku,
 * żeby w razie zmian w grze łatwo to poprawić. Chomik ma własne kolory sierści (HamsterArt).
 */
final class PetVariants {
	private PetVariants() {
	}

	/** Identyfikatory wariantów gatunku (pierwszy = domyślny). */
	static String[] ids(PetType t) {
		switch (t) {
			case CAT:
				return new String[] {"tabby", "black", "red", "siamese", "british_shorthair", "calico", "persian",
					"ragdoll", "white", "jellie", "all_black"};
			case WOLF:
				return new String[] {"pale", "spotted", "snowy", "black", "ashen", "rusty", "woods", "chestnut", "striped"};
			case FOX:
				return new String[] {"red", "snow"};
			case RABBIT:
				return new String[] {"brown", "white", "black", "white_splotched", "gold", "salt"};
			case PARROT:
				return new String[] {"red_blue", "blue", "green", "yellow_blue", "gray"};
			case AXOLOTL:
				return new String[] {"lucy", "wild", "gold", "cyan", "blue"};
			case PIG:
			case CHICKEN:
				return new String[] {"temperate", "cold", "warm"};
			case HAMSTER:
				return new String[] {"orange", "white", "gray", "brown", "black"};
			default:
				return new String[] {"default"};
		}
	}

	static boolean has(PetType t) {
		return ids(t).length > 1;
	}

	static String id(PetType t, int idx) {
		String[] a = ids(t);
		return a[Math.floorMod(idx, a.length)];
	}

	/** Ustawia wariant na prawdziwym mobie (chomik jest rysowany osobno i tego nie potrzebuje). */
	static void apply(LivingEntity e, PetType t, int idx, Level level) {
		if (level == null || !has(t) || t == PetType.HAMSTER) {
			return;
		}
		String id = id(t, idx);
		try {
			if (e instanceof Cat cat) {
				level.registryAccess().lookupOrThrow(Registries.CAT_VARIANT)
					.get(ResourceKey.create(Registries.CAT_VARIANT, Identifier.withDefaultNamespace(id)))
					.ifPresent(h -> cat.setVariant(h));
			} else if (e instanceof Wolf wolf) {
				level.registryAccess().lookupOrThrow(Registries.WOLF_VARIANT)
					.get(ResourceKey.create(Registries.WOLF_VARIANT, Identifier.withDefaultNamespace(id)))
					.ifPresent(h -> wolf.setVariant(h));
			} else if (e instanceof Pig pig) {
				level.registryAccess().lookupOrThrow(Registries.PIG_VARIANT)
					.get(ResourceKey.create(Registries.PIG_VARIANT, Identifier.withDefaultNamespace(id)))
					.ifPresent(h -> pig.setVariant(h));
			} else if (e instanceof Chicken chicken) {
				level.registryAccess().lookupOrThrow(Registries.CHICKEN_VARIANT)
					.get(ResourceKey.create(Registries.CHICKEN_VARIANT, Identifier.withDefaultNamespace(id)))
					.ifPresent(h -> chicken.setVariant(h));
			} else if (e instanceof Fox fox) {
				fox.setVariant(Fox.Variant.valueOf(id.toUpperCase()));
			} else if (e instanceof Rabbit rabbit) {
				rabbit.setVariant(Rabbit.Variant.valueOf(id.toUpperCase()));
			} else if (e instanceof Parrot parrot) {
				parrot.setVariant(Parrot.Variant.valueOf(id.toUpperCase()));
			} else if (e instanceof Axolotl axolotl) {
				axolotl.setVariant(Axolotl.Variant.valueOf(id.toUpperCase()));
			}
		} catch (RuntimeException ex) {
			// zły identyfikator wariantu w tej wersji gry: zostaje domyślny wygląd
		}
	}
}
