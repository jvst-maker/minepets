package com.minepets;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.feline.Cat;

/**
 * Ustawianie póz prawdziwych mobów (siedzenie, leżenie).
 * Wszystko, co zależy od konkretnych klas mobów, jest w tym jednym pliku,
 * żeby w razie zmian w grze łatwo to poprawić.
 */
final class PetPoses {
	private PetPoses() {
	}

	static void apply(LivingEntity e, boolean sit, boolean sleep) {
		// wilk i kot to TamableAnimal: pozycja siedząca z oryginalnej animacji
		if (e instanceof TamableAnimal tamable) {
			tamable.setInSittingPose(sit || sleep);
		}
		// kot potrafi leżeć zwinięty w kłębek
		if (e instanceof Cat cat) {
			cat.setLying(sleep);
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
