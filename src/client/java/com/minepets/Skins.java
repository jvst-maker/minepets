package com.minepets;

/** Skórki posłania i misek kupowane w sklepie. Tryb: 1 = posłanie, 2 = miski. */
final class Skins {
	static final String[] BED = {"classic", "pink", "purple", "cyan", "netherite", "gold", "rainbow"};
	private static final int[] BED_COL = {0, 0xFFE8709A, 0xFF8A4CC8, 0xFF2AA6B0, 0xFF4A4650, 0xFFE0B020, 0};
	private static final int[] BED_PRICE = {0, 150, 150, 200, 300, 400, 500};

	static final String[] BOWL = {"classic", "meadow", "berry", "iron", "gold", "diamond"};
	private static final int[][] BOWL_COL = {
		{0xFFB04A3A, 0xFF3C6EB4}, {0xFF4E9A3A, 0xFF2E9A9A}, {0xFF9A4EB0, 0xFFD0648F},
		{0xFF8A8A90, 0xFF6A7A8A}, {0xFFD9A520, 0xFFE0C040}, {0xFF3AC8C0, 0xFF5AE0E8}};
	private static final int[] BOWL_PRICE = {0, 150, 200, 250, 350, 500};

	static final String[] FURN = {"post", "box", "pit"};
	static final int[] FURN_PRICE = {250, 150, 400};

	private Skins() {
	}

	static String[] ids(int mode) {
		return mode == 1 ? BED : BOWL;
	}

	static int price(int mode, int idx) {
		return mode == 1 ? BED_PRICE[idx] : BOWL_PRICE[idx];
	}

	/** Kolor bazowy skórki posłania (tęczowe zmienia barwę w czasie). */
	static int bedColor(int skin) {
		int s = Math.max(0, Math.min(BED.length - 1, skin));
		if (s == BED.length - 1) {
			return java.awt.Color.HSBtoRGB((System.currentTimeMillis() / 30 % 360) / 360f, 0.55f, 0.92f) | 0xFF000000;
		}
		return BED_COL[s];
	}

	static int bowlColor(int skin, int kind) {
		int s = Math.max(0, Math.min(BOWL.length - 1, skin));
		return BOWL_COL[s][kind];
	}
}
