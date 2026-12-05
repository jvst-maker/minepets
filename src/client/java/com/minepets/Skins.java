package com.minepets;

/** Skórki posłania i misek kupowane w sklepie. Tryb: 1 = posłanie, 2 = miski. */
final class Skins {
	/** Ceny wyjątkowych skórek (nagrody za serię dni) są "nieosiągalne": nie da się ich kupić. */
	static final int LOCKED = 999999;

	static final String[] BED = {"classic", "pink", "purple", "cyan", "netherite", "gold", "rainbow", "ender", "legend"};
	private static final int[] BED_COL = {0, 0xFFE8709A, 0xFF8A4CC8, 0xFF2AA6B0, 0xFF4A4650, 0xFFE0B020, 0, 0, 0};
	private static final int[] BED_PRICE = {0, 150, 150, 200, 300, 400, 500, LOCKED, LOCKED};

	static final String[] BOWL = {"classic", "meadow", "berry", "iron", "gold", "diamond", "clover"};
	private static final int[][] BOWL_COL = {
		{0xFFB04A3A, 0xFF3C6EB4}, {0xFF4E9A3A, 0xFF2E9A9A}, {0xFF9A4EB0, 0xFFD0648F},
		{0xFF8A8A90, 0xFF6A7A8A}, {0xFFD9A520, 0xFFE0C040}, {0xFF3AC8C0, 0xFF5AE0E8}, {0xFF3FA34D, 0xFFE0C040}};
	private static final int[] BOWL_PRICE = {0, 150, 200, 250, 350, 500, LOCKED};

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
		if (s == 6) {
			return java.awt.Color.HSBtoRGB((System.currentTimeMillis() / 30 % 360) / 360f, 0.55f, 0.92f) | 0xFF000000;
		}
		if (s == 7) {
			// Ender: ciemny fiolet pulsujący magentą
			return blend(0xFF2B1B4D, 0xFF9A3FE0, 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 500.0));
		}
		if (s == 8) {
			// Legendarne: złoto z połyskiem
			return blend(0xFFE0A818, 0xFFFFF2A0, 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 350.0));
		}
		return BED_COL[s];
	}

	private static int blend(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}

	/** Ile dni serii trzeba, żeby odblokować skórkę (0 = zwykła, do kupienia). */
	static int lockDays(int mode, int idx) {
		if (mode == 1) {
			return idx == 7 ? 30 : idx == 8 ? 100 : 0;
		}
		if (mode == 2) {
			return idx == 6 ? 7 : 0;
		}
		return 0;
	}

	static int bowlColor(int skin, int kind) {
		int s = Math.max(0, Math.min(BOWL.length - 1, skin));
		return BOWL_COL[s][kind];
	}
}
