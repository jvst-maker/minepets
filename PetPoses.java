package com.minepets;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;

/**
 * Ustawianie póz prawdziwych mobów (siedzenie, leżenie).
 * Wszystko, co zależy od konkretnych klas mobów, jest w tym jednym pliku,
 * żeby w razie zmian w grze łatwo to poprawić.
 */
final class PetPoses {
	private static int nextFakeId = -1_000_000;

	/** 26.2: getId() rzuca wyjątek bez przypisanego ID; dajemy ujemne, by nie kolidowało z prawdziwymi bytami */
	static int fakeId() {
		return nextFakeId--;
	}

	private PetPoses() {
	}

	/** Mała wersja moba (młode wilka, kota, lisa itd.). */
	static void setBaby(LivingEntity e, boolean baby) {
		if (e instanceof AgeableMob a && a.isBaby() != baby) {
			a.setBaby(baby);
		}
	}

	static void apply(LivingEntity e, boolean sit, boolean sleep) {
		if (e instanceof Cat cat) {
			// kot we śnie leży wyciągnięty (jak na posłaniu), a nie siedzi
			cat.setInSittingPose(sit && !sleep);
			cat.setLying(sleep);
		} else if (e instanceof TamableAnimal tamable) {
			// wilk: pozycja siedząca z oryginalnej animacji (wanilia nie ma u wilka pozy leżącej)
			tamable.setInSittingPose(sit || sleep);
		}
		if (e instanceof Fox fox) {
			// lis siedzi, a we śnie kładzie się płasko (przykucnięty z opuszczoną głową)
			fox.setSitting(sit && !sleep);
			fox.setIsCrouching(sleep);
		}
	}

	/** Oswaja zwierzaka (wilk/kot) - dzięki temu ma teksturę oswojoną i obrożę. */
	static void tame(LivingEntity e) {
		if (e instanceof TamableAnimal tamable) {
			tamable.setTame(true, false);
		}
	}

	/**
	 * Przewrócenie na grzbiet (łapy w górze): gra odwraca moby o nazwie "Dinnerbone".
	 * Nazwa nie jest pokazywana (zwierzak jest rysowany w HUD-zie).
	 */
	static void setUpsideDown(LivingEntity e, boolean on) {
		boolean has = e.hasCustomName();
		if (on && !has) {
			e.setCustomName(Component.literal("Dinnerbone"));
		} else if (!on && has) {
			e.setCustomName(null);
		}
	}
}
