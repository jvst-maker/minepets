package com.minepets;

import java.util.ArrayList;
import java.util.List;

/** Poziomy więzi ze zwierzakiem i to, co odblokowują. Gdy więź jest wyłączona, wszystko jest odblokowane. */
final class Bond {
	static final int MAX = 10;
	/** punkty potrzebne na poziom L: L^2 * XP_UNIT (poziom 10 = 1200 punktów) */
	static final float XP_UNIT = 12f;

	/** wymagany poziom: czapki 0..4 (brak, imprezowa, cylinder, Mikołaj, korona) */
	static final int[] HAT_REQ = {0, 1, 2, 3, 6};
	/** wymagany poziom: okulary 0..3 */
	static final int[] GLASSES_REQ = {0, 2, 4, 5};
	static final int SCARF_REQ = 1;
	static final int PHONES_REQ = 3;
	static final int JUMP_REQ = 4;
	static final int DANCE_REQ = 7;

	static final String[] NAMES = {"Maks", "Luna", "Czaja", "Szef", "Bohater", "Legenda"};
	static final int[] NAME_REQ = {1, 2, 3, 4, 6, 8};

	private Bond() {
	}

	static boolean enabled() {
		return !Build.BOND_TOGGLE || PetManager.get().main().bondEnabled;
	}

	static int level(float xp) {
		return Math.min(MAX, (int) Math.sqrt(Math.max(0f, xp) / XP_UNIT));
	}

	static float xpFor(int level) {
		return level * level * XP_UNIT;
	}

	static int levelOf(PetData d) {
		return level(d.bondXp);
	}

	static boolean ok(PetData d, int req) {
		return !enabled() || levelOf(d) >= req;
	}

	/** Imiona do wyboru: domyślne + odblokowane. */
	static List<String> names(PetData d) {
		List<String> out = new ArrayList<>();
		out.add(d.petType().defaultName);
		for (int i = 0; i < NAMES.length; i++) {
			if (ok(d, NAME_REQ[i])) {
				out.add(NAMES[i]);
			}
		}
		return out;
	}

	static String nextName(PetData d) {
		List<String> n = names(d);
		int i = n.indexOf(d.name);
		return n.get((i + 1) % n.size());
	}
}
