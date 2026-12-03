package com.minepets;

import net.minecraft.client.gui.GuiGraphics;

/** Małe flagi (24x16) rysowane prostokątami, bez tekstur. */
final class Flags {
	static final int W = 24;
	static final int H = 16;

	private Flags() {
	}

	private static void stripesH(GuiGraphics g, int x, int y, int[] cols, int[] cuts) {
		int prev = 0;
		for (int i = 0; i < cols.length; i++) {
			g.fill(x, y + prev, x + W, y + cuts[i], cols[i]);
			prev = cuts[i];
		}
	}

	static void draw(GuiGraphics g, String code, int x, int y) {
		switch (code) {
			case "pl_pl":
				stripesH(g, x, y, new int[] {0xFFFFFFFF, 0xFFDC143C}, new int[] {H / 2, H});
				break;
			case "de_de":
				stripesH(g, x, y, new int[] {0xFF000000, 0xFFDD0000, 0xFFFFCE00}, new int[] {5, 11, H});
				break;
			case "ru_ru":
				stripesH(g, x, y, new int[] {0xFFFFFFFF, 0xFF0039A6, 0xFFD52B1E}, new int[] {5, 11, H});
				break;
			case "es_es":
				stripesH(g, x, y, new int[] {0xFFAA151B, 0xFFF1BF00, 0xFFAA151B}, new int[] {4, 12, H});
				break;
			case "fr_fr":
				g.fill(x, y, x + 8, y + H, 0xFF0055A4);
				g.fill(x + 8, y, x + 16, y + H, 0xFFFFFFFF);
				g.fill(x + 16, y, x + W, y + H, 0xFFEF4135);
				break;
			default:
				union(g, x, y);
		}
		// cienka ciemna ramka
		int edge = 0xFF202020;
		g.fill(x - 1, y - 1, x + W + 1, y, edge);
		g.fill(x - 1, y + H, x + W + 1, y + H + 1, edge);
		g.fill(x - 1, y, x, y + H, edge);
		g.fill(x + W, y, x + W + 1, y + H, edge);
	}

	private static void union(GuiGraphics g, int x, int y) {
		g.fill(x, y, x + W, y + H, 0xFF012169);
		for (int row = 0; row < H; row++) {
			int d1 = row * W / H;
			int d2 = W - 1 - d1;
			for (int d : new int[] {d1, d2}) {
				g.fill(x + Math.max(0, d - 2), y + row, x + Math.min(W, d + 3), y + row + 1, 0xFFFFFFFF);
				g.fill(x + Math.max(0, d - 1), y + row, x + Math.min(W, d + 1), y + row + 1, 0xFFC8102E);
			}
		}
		g.fill(x, y + 6, x + W, y + 10, 0xFFFFFFFF);
		g.fill(x + 10, y, x + 14, y + H, 0xFFFFFFFF);
		g.fill(x, y + 7, x + W, y + 9, 0xFFC8102E);
		g.fill(x + 11, y, x + 13, y + H, 0xFFC8102E);
	}
}
