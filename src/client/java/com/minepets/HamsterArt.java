package com.minepets;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Chomik: w grze nie ma takiego moba, więc jest rysowany w pixel-arcie (kostki jak na wzorze:
 * pomarańczowa sierść, kremowy brzuch, różowy nosek, uszy i łapki). Wszystkie pozy i animacje
 * są liczone tutaj; kontroler tylko podaje stan.
 */
final class HamsterArt {
	enum Pose { STAND, SIT, EAT, SLEEP, BELLY, HELD }

	/** 0 oczy otwarte, 1 zamknięte (kreska), 2 szczęśliwe (łuk ^^) */
	static final int EYES_OPEN = 0;
	static final int EYES_CLOSED = 1;
	static final int EYES_HAPPY = 2;

	private static final int FUR = 0xFFE0A048;
	private static final int FUR_L = 0xFFF0BC62;
	private static final int FUR_D = 0xFFC48530;
	private static final int FUR_DD = 0xFFA86A22;
	private static final int CREAM = 0xFFFFF1DA;
	private static final int CREAM_D = 0xFFE8D2B0;
	private static final int PINK = 0xFFF0A0B4;
	private static final int PINK_D = 0xFFD27A92;
	private static final int EYE = 0xFF111111;
	private static final int MOUTH = 0xFF7A1F2E;

	private final GuiGraphics g;
	private final float cx;
	private final float feet;
	private final float c;
	private final int dir;

	private HamsterArt(GuiGraphics g, float cx, float feet, float c, int dir) {
		this.g = g;
		this.cx = cx;
		this.feet = feet;
		this.c = c;
		this.dir = dir >= 0 ? 1 : -1;
	}

	/** Prostokąt w siatce chomika: x do przodu (po obróceniu zgodnie z dir), y w górę od ziemi. */
	private void r(float gx0, float gy0, float gx1, float gy1, int col) {
		int xa = Math.round(cx + dir * gx0 * c);
		int xb = Math.round(cx + dir * gx1 * c);
		int ya = Math.round(feet - gy1 * c);
		int yb = Math.round(feet - gy0 * c);
		int x0 = Math.min(xa, xb);
		int x1 = Math.max(xa, xb);
		if (x1 <= x0) {
			x1 = x0 + 1;
		}
		if (yb <= ya) {
			yb = ya + 1;
		}
		g.fill(x0, ya, x1, yb, col);
	}

	/**
	 * @param px     rozmiar zwierzaka (rozmiar * mnożnik gatunku)
	 * @param feet   wysokość podłoża (y stóp, już z podskokiem)
	 * @param moving czy idzie
	 * @param running czy biegnie
	 * @param eyes   tryb oczu
	 * @param yawn   ziewanie (otwarty pyszczek)
	 * @param sad    smutne uszy (opuszczone)
	 * @param dip    schylenie głowy do jedzenia (0..1)
	 */
	static void draw(GuiGraphics g, float cx, float feet, float px, int dir, Pose pose, boolean moving,
			boolean running, int eyes, boolean yawn, boolean sad, float dip, float stateTime) {
		HamsterArt a = new HamsterArt(g, cx, feet, px * 0.03f, dir);
		double t = System.nanoTime() / 1.0e9;
		// mruganie co ok. 4 s
		boolean blink = eyes == EYES_OPEN && ((t % 4.0) > 3.85);
		if (blink) {
			eyes = EYES_CLOSED;
		}
		switch (pose) {
			case SLEEP:
				a.sleep(t);
				break;
			case SIT:
				a.sit(t, eyes, yawn, sad);
				break;
			case BELLY:
				a.belly(t, eyes);
				break;
			default:
				a.stand(t, pose, moving, running, eyes, yawn, sad, dip, stateTime);
				break;
		}
	}

	private void eye(float x, float y, int eyes) {
		if (eyes == EYES_OPEN) {
			r(x, y, x + 1.4f, y + 3f, EYE);
			r(x + 0.2f, y + 2f, x + 0.8f, y + 2.8f, 0xFF3A3A44);
		} else if (eyes == EYES_CLOSED) {
			r(x - 0.4f, y + 1f, x + 1.8f, y + 1.8f, EYE);
		} else {
			r(x - 0.4f, y + 0.6f, x + 0.6f, y + 1.4f, EYE);
			r(x + 0.4f, y + 1.2f, x + 1.4f, y + 2f, EYE);
			r(x + 1.2f, y + 0.6f, x + 2.2f, y + 1.4f, EYE);
		}
	}

	private void ears(float x, float y, double t, boolean sad) {
		float wig = (float) Math.sin(t * 9.0) * 0.25f * (((t % 5.0) > 4.5) ? 1f : 0f);
		if (sad) {
			r(x - 0.5f, y - 1.2f, x + 2.2f, y + 0.6f, FUR_D);
			r(x + 3.6f, y - 1.2f, x + 6.3f, y + 0.6f, FUR_D);
			return;
		}
		r(x + wig, y, x + 2.2f + wig, y + 2.4f, FUR);
		r(x + 0.5f + wig, y, x + 1.9f + wig, y + 1.6f, PINK);
		r(x + 3.8f - wig, y, x + 6f - wig, y + 2.4f, FUR_D);
		r(x + 4.2f - wig, y, x + 5.6f - wig, y + 1.4f, PINK_D);
	}

	// ------------------------------------------------------------------ stanie / chód / jedzenie

	private void stand(double t, Pose pose, boolean moving, boolean running, int eyes, boolean yawn,
			boolean sad, float dip, float stateTime) {
		double ph = t * (running ? 18.0 : 10.0);
		float bob = moving ? (float) Math.abs(Math.sin(ph)) * 0.6f : (float) Math.sin(t * 2.2) * 0.12f;
		float chew = 0f;
		if (pose == Pose.EAT) {
			chew = (float) Math.abs(Math.sin(stateTime * 16f));
		}
		float hd = -dip * 1.4f - chew * 0.5f; // głowa schylona

		// łapki: dwie pary, naprzemiennie (przy HELD machają w powietrzu)
		float s1 = 0f;
		float s2 = 0f;
		float l1 = 0f;
		float l2 = 0f;
		if (pose == Pose.HELD) {
			s1 = (float) Math.sin(t * 14.0) * 1.2f;
			s2 = -s1;
			l1 = 0.6f;
			l2 = 0.6f;
		} else if (moving) {
			s1 = (float) Math.sin(ph) * 1.6f;
			s2 = -s1;
			l1 = Math.max(0f, (float) Math.cos(ph)) * 1.0f;
			l2 = Math.max(0f, (float) -Math.cos(ph)) * 1.0f;
		}
		// tylne łapki
		r(-7f + s1, l1, -4.6f + s1, 1f + l1, PINK);
		r(-4f + s2, l2, -1.6f + s2, 1f + l2, PINK_D);
		// przednie łapki
		r(3f + s2, l2, 5.4f + s2, 1f + l2, PINK);
		r(6f + s1, l1, 8.4f + s1, 1f + l1, PINK_D);

		// tułów
		r(-8f, 1f + bob, 3f, 8f + bob, FUR);
		r(-8f, 7f + bob, 3f, 8f + bob, FUR_L);
		r(-8f, 1f + bob, 3f, 3.2f + bob, CREAM);
		r(-8f, 1f + bob, -7f, 5f + bob, FUR_D);
		r(-3f, 4.5f + bob, 1f, 5.5f + bob, FUR_D);
		// ogonek
		r(-9.2f, 3f + bob, -8f, 5f + bob, PINK);

		// głowa (kostka z przodu, większa od tułowia)
		float hb = bob + hd;
		r(1f, 1f + hb, 10f, 10f + hb, FUR);
		r(1f, 9f + hb, 10f, 10f + hb, FUR_L);
		r(1f, 1f + hb, 10f, 4f + hb, CREAM);
		r(1f, 4f + hb, 2.2f, 9f + hb, FUR_D);
		r(9.2f, 4f + hb, 10f, 9f + hb, FUR_D);
		r(1f, 1f + hb, 10f, 1.8f + hb, CREAM_D);
		// policzki napchane przy jedzeniu
		if (pose == Pose.EAT) {
			float puff = 0.4f + chew * 0.8f;
			r(3f, 1.5f + hb, 5.5f + puff, 4.5f + hb, CREAM);
		}
		ears(2f, 10f + hb, t, sad);
		// oko i nos
		eye(6.4f, 5f + hb + (sad ? -0.6f : 0f), eyes);
		r(9.6f, 3f + hb, 11.4f, 5.2f + hb, PINK);
		r(9.6f, 3f + hb, 11.4f, 3.6f + hb, PINK_D);
		if (yawn) {
			r(8f, 1.2f + hb, 10.4f, 3.2f + hb, MOUTH);
		} else {
			r(8.2f, 2.4f + hb, 10f, 3f + hb, PINK_D);
		}
	}

	// ------------------------------------------------------------------ siedzenie (słupek)

	private void sit(double t, int eyes, boolean yawn, boolean sad) {
		float bob = (float) Math.sin(t * 2.0) * 0.15f;
		// tylne łapy przed sobą
		r(-3.5f, 0f, 0.5f, 1.2f, PINK);
		r(1f, 0f, 5f, 1.2f, PINK_D);
		// tułów
		r(-4.5f, 1f, 3.5f, 9.5f + bob, FUR);
		r(-4.5f, 1f, -3.2f, 8f + bob, FUR_D);
		r(0f, 1f, 3.5f, 8f + bob, CREAM);
		r(0f, 1f, 3.5f, 1.8f, CREAM_D);
		// przednie łapki złożone na piersi
		r(1.8f, 5f + bob, 5f, 7f + bob, PINK);
		r(1.8f, 5f + bob, 5f, 5.6f + bob, PINK_D);
		// ogonek
		r(-5.6f, 1.5f, -4.5f, 3.2f, PINK);
		// głowa na tułowiu
		float hb = 8.5f + bob;
		r(-2f, hb, 7.5f, hb + 8.5f, FUR);
		r(-2f, hb + 7.5f, 7.5f, hb + 8.5f, FUR_L);
		r(-2f, hb, 7.5f, hb + 3f, CREAM);
		r(-2f, hb + 3f, -0.8f, hb + 7.5f, FUR_D);
		r(6.7f, hb + 3f, 7.5f, hb + 7.5f, FUR_D);
		ears(-1f, hb + 8.5f, t, sad);
		eye(4f, hb + 4f + (sad ? -0.6f : 0f), eyes);
		r(7f, hb + 2f, 8.8f, hb + 4.2f, PINK);
		r(7f, hb + 2f, 8.8f, hb + 2.6f, PINK_D);
		if (yawn) {
			r(5.6f, hb + 0.4f, 7.8f, hb + 2.4f, MOUTH);
		}
	}

	// ------------------------------------------------------------------ spanie (kulka)

	private void sleep(double t) {
		float breath = (float) Math.sin(t * 1.8) * 0.3f;
		// zwinięty tułów
		r(-7f, 0f, 7f, 5f + breath, FUR);
		r(-5f, 5f + breath, 5f, 6.2f + breath, FUR);
		r(-5f, 5.2f + breath, 5f, 6.2f + breath, FUR_L);
		r(-7f, 0f, -5.5f, 4f, FUR_D);
		r(-3f, 0f, 3f, 1.5f, CREAM);
		// łapka wystaje
		r(0.5f, 0f, 2.8f, 1f, PINK);
		// ogonek
		r(-8.2f, 1.5f, -7f, 3f, PINK);
		// głowa schowana z przodu
		r(3f, 0f, 10.5f, 5.5f + breath * 0.5f, FUR);
		r(3f, 4.6f + breath * 0.5f, 10.5f, 5.5f + breath * 0.5f, FUR_L);
		r(3f, 0f, 10.5f, 1.8f, CREAM);
		r(3f, 1.8f, 4.2f, 5f, FUR_D);
		// uszy płasko
		r(3.4f, 5.5f + breath * 0.5f, 5.6f, 6.6f + breath * 0.5f, FUR_D);
		r(7f, 5.5f + breath * 0.5f, 9.2f, 6.6f + breath * 0.5f, FUR_DD);
		// zamknięte oko i nos
		r(6.6f, 3.2f, 8.8f, 3.9f, EYE);
		r(10.2f, 1.8f, 11.8f, 3.4f, PINK);
	}

	// ------------------------------------------------------------------ brzuszek do góry

	private void belly(double t, int eyes) {
		// plecy na ziemi
		r(-8f, 0f, 4f, 2f, FUR_D);
		r(-8f, 2f, 4f, 7f, FUR);
		r(-6f, 4f, 4f, 7f, CREAM);
		r(-6f, 6.2f, 4f, 7f, CREAM_D);
		r(-8f, 2f, -6.8f, 6f, FUR_D);
		r(-9.2f, 2f, -8f, 4f, PINK);
		// łapki w górze machają
		for (int i = 0; i < 4; i++) {
			float bx = -6f + i * 2.6f;
			float w = (float) Math.sin(t * 8.0 + i * 1.7) * 1.1f;
			r(bx + w, 7f, bx + 2.2f + w, 9.2f + Math.abs(w) * 0.6f, i % 2 == 0 ? PINK : PINK_D);
		}
		// głowa na boku (po prawej)
		r(4f, 0f, 12f, 7.5f, FUR);
		r(4f, 0f, 12f, 2.2f, CREAM);
		r(4f, 2.2f, 5.2f, 7f, FUR_D);
		r(4.4f, 7.5f, 6.6f, 9.2f, FUR);
		r(4.8f, 7.5f, 6.2f, 8.5f, PINK);
		eye(8.4f, 3.6f, eyes == EYES_OPEN ? EYES_HAPPY : eyes);
		r(11.6f, 2f, 13.4f, 4f, PINK);
	}
}
