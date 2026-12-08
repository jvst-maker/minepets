package com.minepets;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Wspólne elementy graficzne interfejsu: ramka w stylu Minecrafta i paski. */
final class Ui {
	private Ui() {
	}

	/** Panel ze ściętymi rogami, fazą (jasna góra/lewo, ciemny dół/prawo) i półprzezroczystym gradientem. */
	static void frame(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
		g.fill(x0 + 1, y0, x1 - 1, y1, 0xFF000000);
		g.fill(x0, y0 + 1, x1, y1 - 1, 0xFF000000);
		g.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, 0xFF3C3C46);
		g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, 0xFF9A9AA8);
		g.fill(x0 + 1, y0 + 1, x0 + 2, y1 - 1, 0xFF9A9AA8);
		g.fill(x0 + 2, y1 - 2, x1 - 1, y1 - 1, 0xFF24242C);
		g.fill(x1 - 2, y0 + 2, x1 - 1, y1 - 1, 0xFF24242C);
		g.fillGradient(x0 + 2, y0 + 2, x1 - 2, y1 - 2, 0xE0343440, 0xE01C1C24);
	}

	/** Pasek postępu z ramką, gradientem i połyskiem. */
	static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, float frac, int top, int bottom) {
		frac = Math.max(0f, Math.min(1f, frac));
		g.fill(x, y, x + w, y + h, 0xFF000000);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF14141A);
		int fw = Math.round((w - 2) * frac);
		if (fw > 0) {
			g.fillGradient(x + 1, y + 1, x + 1 + fw, y + h - 1, top, bottom);
			g.fill(x + 1, y + 1, x + 1 + fw, y + 2, 0x55FFFFFF);
		}
	}
}
