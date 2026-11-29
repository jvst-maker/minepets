package com.minepets;

import java.util.function.Supplier;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Jedzenie dla zwierzaka. Karmienie jest "wirtualne" (mod jest kliencki), więc nie zabiera przedmiotów z ekwipunku.
 *
 * @param item      przedmiot (ikona z gry)
 * @param nutrition ile głodu przywraca (0-100)
 * @param joy       ile radości dodaje (0-100)
 * @param favorite  ulubione danie gatunku (dodatkowa radość + skakanie z radości)
 */
public record PetFood(Supplier<Item> item, int nutrition, int joy, boolean favorite) {
	public ItemStack stack() {
		return new ItemStack(item.get());
	}
}
