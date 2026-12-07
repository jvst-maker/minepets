package com.minepets;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Chomik w "3D": zbudowany z prostopadłościanów (jak model z gry) i narysowany w rzucie
 * ortogonalnym pod kątem (widać górę, przód i bok), z teksturą w "teksełach" i cieniowaniem ścian.
 * Chomika nie ma w grze jako moba, więc cała geometria i animacje są tutaj.
 */
final class HamsterArt {
	enum Pose { STAND, SIT, EAT, SLEEP, BELLY, HELD }

	static final int EYES_OPEN = 0;
	static final int EYES_CLOSED = 1;
	static final int EYES_HAPPY = 2;

	/** palety sierści: {sierść, jasna, ciemna, kremowy brzuch} */
	private static final int[][] PALETTES = {
		{0xFFE5A64E, 0xFFF2C068, 0xFFC98A34, 0xFFFFF0D6},
		{0xFFF0E8DA, 0xFFFFFAF0, 0xFFD2C8B4, 0xFFFFFFFF},
		{0xFFA9A9B0, 0xFFC4C4CA, 0xFF86868E, 0xFFEDEDF0},
		{0xFF8A5A33, 0xFFA2703F, 0xFF6B4223, 0xFFE8D2B0},
		{0xFF3A3A40, 0xFF52525A, 0xFF26262B, 0xFFD8D8DC},
	};
	private int fur = PALETTES[0][0];
	private int furL = PALETTES[0][1];
	private int furD = PALETTES[0][2];
	private int cream = PALETTES[0][3];
	private static final int PINK = 0xFFF2A4B6;
	private static final int PINK_D = 0xFFD9809A;
	private static final int EYE = 0xFF0C0C10;
	private static final int MOUTH = 0xFF7A1F2E;

	/** obrót modelu (przód w prawo i ku widzowi) oraz pochylenie kamery */
	private static final double YAW = Math.toRadians(40.0);
	private static final double PITCH = Math.toRadians(24.0);
	private static final float C = (float) Math.cos(YAW);
	private static final float S = (float) Math.sin(YAW);
	private static final float CP = (float) Math.cos(PITCH);
	private static final float SP = (float) Math.sin(PITCH);
	/** podniesienie modelu, żeby jego najbliższy narożnik dotykał podłoża */
	private static final float LIFT = 4.0f;

	private static final class Box {
		float x0;
		float y0;
		float z0;
		float x1;
		float y1;
		float z1;
		int col;
		int top;
		int front;
		int belly;
		float bias;
		boolean flat;
		int seed;
	}

	private final GuiGraphicsExtractor g;
	private final float cx;
	private final float feet;
	private final float k;
	private final int dir;
	private final List<Box> boxes = new ArrayList<>();
	private int seedCounter = 1;

	private HamsterArt(GuiGraphicsExtractor g, float cx, float feet, float k, int dir) {
		this.g = g;
		this.cx = cx;
		this.feet = feet;
		this.k = k;
		this.dir = dir >= 0 ? 1 : -1;
	}

	// ------------------------------------------------------------------ budowanie modelu

	/** Prostopadłościan: kolor boków, kolor góry, kolor przodu (0 = jak boki), ile rzędów od dołu kremowych. */
	private Box box(float x0, float y0, float z0, float x1, float y1, float z1, int col, int top, int front, int belly) {
		Box b = new Box();
		b.x0 = Math.min(x0, x1);
		b.x1 = Math.max(x0, x1);
		b.y0 = Math.min(y0, y1);
		b.y1 = Math.max(y0, y1);
		b.z0 = Math.min(z0, z1);
		b.z1 = Math.max(z0, z1);
		b.col = col;
		b.top = top == 0 ? col : top;
		b.front = front == 0 ? col : front;
		b.belly = belly;
		b.seed = seedCounter++;
		boxes.add(b);
		return b;
	}

	private Box part(float x0, float y0, float z0, float x1, float y1, float z1, int col) {
		return box(x0, y0, z0, x1, y1, z1, col, 0, 0, 0);
	}

	/** Element bez cieniowania i szumu (oczy). */
	private void decal(float x0, float y0, float z0, float x1, float y1, float z1, int col) {
		Box b = part(x0, y0, z0, x1, y1, z1, col);
		b.flat = true;
		b.bias = 2f;
	}

	private float[] proj(float x, float y, float z) {
		float xr = x * C - z * S;
		float zr = x * S + z * C;
		float sx = cx + dir * xr * k;
		float sy = feet - (y * CP - zr * SP + LIFT) * k;
		return new float[] {sx, sy};
	}

	private static int mul(int col, float f) {
		int a = (col >>> 24) & 255;
		int r = Math.min(255, Math.round(((col >>> 16) & 255) * f));
		int gg = Math.min(255, Math.round(((col >>> 8) & 255) * f));
		int b = Math.min(255, Math.round((col & 255) * f));
		return (a << 24) | (r << 16) | (gg << 8) | b;
	}

	// ------------------------------------------------------------------ rysowanie ścian

	private void face(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz,
			int base, float shade, Box b, int faceId, boolean vUp) {
		float[] s0 = proj(ox, oy, oz);
		float[] su = proj(ox + ux, oy + uy, oz + uz);
		float[] sv = proj(ox + vx, oy + vy, oz + vz);
		float sux = su[0] - s0[0];
		float suy = su[1] - s0[1];
		float svx = sv[0] - s0[0];
		float svy = sv[1] - s0[1];
		float det = sux * svy - suy * svx;
		if (Math.abs(det) < 1e-4f) {
			return;
		}
		int nu = Math.max(1, Math.round((float) Math.sqrt(ux * ux + uy * uy + uz * uz)));
		int nv = Math.max(1, Math.round((float) Math.sqrt(vx * vx + vy * vy + vz * vz)));
		float minY = Math.min(Math.min(s0[1], s0[1] + suy), Math.min(s0[1] + svy, s0[1] + suy + svy));
		float maxY = Math.max(Math.max(s0[1], s0[1] + suy), Math.max(s0[1] + svy, s0[1] + suy + svy));
		for (int y = (int) Math.floor(minY); y < (int) Math.ceil(maxY); y++) {
			float yc = y + 0.5f - s0[1];
			// a(x) = a0 + a1 * x, b(x) = b0 + b1 * x  (x liczone względem s0)
			float a0 = (-svx * yc) / det;
			float a1 = svy / det;
			float b0 = (sux * yc) / det;
			float b1 = -suy / det;
			float lo = -1e9f;
			float hi = 1e9f;
			float[] r1 = interval(a0, a1);
			float[] r2 = interval(b0, b1);
			if (r1 == null || r2 == null) {
				continue;
			}
			lo = Math.max(r1[0], r2[0]);
			hi = Math.min(r1[1], r2[1]);
			if (hi <= lo) {
				continue;
			}
			int xs = (int) Math.ceil(lo + s0[0] - 0.5f);
			int xe = (int) Math.ceil(hi + s0[0] - 0.5f);
			int runStart = xs;
			int runKey = Integer.MIN_VALUE;
			int runCol = 0;
			for (int x = xs; x <= xe; x++) {
				int key;
				int col = 0;
				if (x < xe) {
					float dx = x + 0.5f - s0[0];
					float a = a0 + a1 * dx;
					float bb = b0 + b1 * dx;
					int ia = Math.max(0, Math.min(nu - 1, (int) Math.floor(a * nu)));
					int ib = Math.max(0, Math.min(nv - 1, (int) Math.floor(bb * nv)));
					key = ia * 1024 + ib;
					if (key != runKey) {
						int c0 = base;
						if (vUp && b.belly > 0 && ib < b.belly) {
							c0 = cream;
						}
						if (b.flat) {
							col = c0;
						} else {
							int h = (ia * 73856093) ^ (ib * 19349663) ^ (b.seed * 83492791) ^ (faceId * 2654435);
							float var = ((h >>> 9) & 7) - 3.5f;
							col = mul(c0, shade * (1f + var * 0.014f));
						}
					}
				} else {
					key = Integer.MAX_VALUE;
				}
				if (key != runKey) {
					if (runKey != Integer.MIN_VALUE && x > runStart) {
						g.fill(runStart, y, x, y + 1, runCol);
					}
					runStart = x;
					runKey = key;
					runCol = col;
				}
			}
		}
	}

	/** Zakres x, dla którego 0 <= p0 + p1 * x < 1 (null gdy pusty). */
	private static float[] interval(float p0, float p1) {
		if (Math.abs(p1) < 1e-6f) {
			return (p0 >= 0f && p0 < 1f) ? new float[] {-1e9f, 1e9f} : null;
		}
		float xa = (0f - p0) / p1;
		float xb = (1f - p0) / p1;
		return new float[] {Math.min(xa, xb), Math.max(xa, xb)};
	}

	private void drawBox(Box b) {
		float dx = b.x1 - b.x0;
		float dy = b.y1 - b.y0;
		float dz = b.z1 - b.z0;
		// bok (+Z), najciemniejszy
		face(b.x0, b.y0, b.z1, dx, 0, 0, 0, dy, 0, b.col, 0.84f, b, 1, true);
		// przód (+X)
		face(b.x1, b.y0, b.z0, 0, 0, dz, 0, dy, 0, b.front, 0.96f, b, 2, true);
		// góra (+Y), najjaśniejsza
		face(b.x0, b.y1, b.z0, dx, 0, 0, 0, 0, dz, b.top, 1.08f, b, 3, false);
	}

	private void flush() {
		boxes.sort((p, q) -> Float.compare(depth(p), depth(q)));
		for (Box b : boxes) {
			drawBox(b);
		}
	}

	private static float depth(Box b) {
		float x = (b.x0 + b.x1) / 2f;
		float z = (b.z0 + b.z1) / 2f;
		return x * S + z * C + b.bias;
	}

	// ------------------------------------------------------------------ API

	static void draw(GuiGraphicsExtractor g, float cx, float feet, float px, int dir, Pose pose, boolean moving,
			boolean running, int eyes, boolean yawn, boolean sad, float dip, float stateTime, int variant) {
		HamsterArt a = new HamsterArt(g, cx, feet, px * 0.040f, dir);
		int[] pal = PALETTES[Math.floorMod(variant, PALETTES.length)];
		a.fur = pal[0];
		a.furL = pal[1];
		a.furD = pal[2];
		a.cream = pal[3];
		double t = System.nanoTime() / 1.0e9;
		if (eyes == EYES_OPEN && ((t % 4.0) > 3.85)) {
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
		a.flush();
	}

	private void eyePair(float xf, float y0, float zc, int mode) {
		for (int sgn = -1; sgn <= 1; sgn += 2) {
			float z = sgn * zc;
			if (mode == EYES_OPEN) {
				decal(xf, y0, z - 0.7f, xf + 0.3f, y0 + 2.6f, z + 0.7f, EYE);
				decal(xf + 0.3f, y0 + 1.6f, z - 0.3f, xf + 0.4f, y0 + 2.3f, z + 0.1f, 0xFF50505C);
			} else if (mode == EYES_CLOSED) {
				decal(xf, y0 + 1.0f, z - 1.0f, xf + 0.3f, y0 + 1.7f, z + 1.0f, EYE);
			} else {
				decal(xf, y0 + 0.8f, z - 1.3f, xf + 0.3f, y0 + 1.5f, z - 0.4f, EYE);
				decal(xf, y0 + 1.5f, z - 0.5f, xf + 0.3f, y0 + 2.2f, z + 0.5f, EYE);
				decal(xf, y0 + 0.8f, z + 0.4f, xf + 0.3f, y0 + 1.5f, z + 1.3f, EYE);
			}
		}
	}

	private void earPair(float x, float y, float hbY, boolean sad) {
		for (int sgn = -1; sgn <= 1; sgn += 2) {
			float z0 = sgn < 0 ? -3.9f : 1.7f;
			float z1 = z0 + 2.2f;
			if (sad) {
				part(x, y + hbY - 1.0f, z0, x + 2.2f, y + hbY + 0.9f, z1, furD);
			} else {
				Box e = part(x, y + hbY, z0, x + 2.2f, y + hbY + 2.6f, z1, sgn < 0 ? furD : fur);
				e.bias = 0.4f;
				Box in = part(x + 2.2f, y + hbY, z0 + 0.4f, x + 2.4f, y + hbY + 1.8f, z1 - 0.4f, PINK);
				in.bias = 0.5f;
			}
		}
	}

	// ------------------------------------------------------------------ stanie / chód / jedzenie

	private void stand(double t, Pose pose, boolean moving, boolean running, int eyes, boolean yawn,
			boolean sad, float dip, float stateTime) {
		double ph = t * (running ? 18.0 : 10.0);
		float bob = moving ? (float) Math.abs(Math.sin(ph)) * 0.7f : (float) Math.sin(t * 2.2) * 0.15f;
		float chew = pose == Pose.EAT ? (float) Math.abs(Math.sin(stateTime * 16f)) : 0f;
		float hd = -dip * 1.3f - chew * 0.45f;

		float s1 = 0f;
		float s2 = 0f;
		float l1 = 0f;
		float l2 = 0f;
		if (pose == Pose.HELD) {
			s1 = (float) Math.sin(t * 14.0) * 1.1f;
			s2 = -s1;
			l1 = 0.8f;
			l2 = 0.8f;
		} else if (moving) {
			s1 = (float) Math.sin(ph) * 1.5f;
			s2 = -s1;
			l1 = Math.max(0f, (float) Math.cos(ph)) * 1.1f;
			l2 = Math.max(0f, (float) -Math.cos(ph)) * 1.1f;
		}
		// łapki: tylne (x -6.5) i przednie (x 4.2), lewa i prawa
		part(-6.5f + s1, l1, -3.8f, -4.1f + s1, 1.5f + l1, -1.6f, PINK_D);
		part(-6.5f + s2, l2, 1.6f, -4.1f + s2, 1.5f + l2, 3.8f, PINK);
		part(4.2f + s2, l2, -3.8f, 6.8f + s2, 1.5f + l2, -1.6f, PINK_D);
		part(4.2f + s1, l1, 1.6f, 6.8f + s1, 1.5f + l1, 3.8f, PINK);

		// tułów: sierść, jasny grzbiet, kremowy brzuch
		box(-7f, 1.5f + bob, -4f, 3f, 8f + bob, 4f, fur, furL, 0, 3);
		// ogonek
		part(-8.2f, 3f + bob, -0.8f, -7f, 4.6f + bob, 0.8f, PINK);

		// głowa: większa kostka z przodu
		float hb = bob + hd;
		Box head = box(2f, 1.5f + hb, -4.5f, 10f, 9.5f + hb, 4.5f, fur, furL, 0, 2);
		head.bias = 0.3f;
		if (pose == Pose.EAT) {
			float puff = chew * 0.7f;
			Box cl = part(4f, 2f + hb, -5.3f - puff, 8f, 5f + hb, -4.5f, furL);
			cl.bias = 0.6f;
			Box cr = part(4f, 2f + hb, 4.5f, 8f, 5f + hb, 5.3f + puff, furL);
			cr.bias = 0.6f;
		}
		earPair(4f, 9.5f, hb, sad);
		eyePair(10f, 5.0f + hb - (sad ? 0.6f : 0f), 2.8f, eyes);
		// nos i pyszczek
		decal(10f, 3.2f + hb, -0.9f, 10.7f, 5f + hb, 0.9f, PINK);
		decal(10f, 3.2f + hb, -0.9f, 10.7f, 3.8f + hb, 0.9f, PINK_D);
		if (yawn) {
			decal(10f, 1.8f + hb, -1.8f, 10.5f, 3.2f + hb, 1.8f, MOUTH);
		} else {
			decal(10f, 2.5f + hb, -1.4f, 10.4f, 3.0f + hb, 1.4f, PINK_D);
		}
	}

	// ------------------------------------------------------------------ siedzenie (słupek)

	private void sit(double t, int eyes, boolean yawn, boolean sad) {
		float bob = (float) Math.sin(t * 2.0) * 0.15f;
		// tylne łapy wysunięte do przodu
		part(0f, 0f, -3.4f, 4.2f, 1.2f, -0.6f, PINK_D);
		part(0f, 0f, 0.6f, 4.2f, 1.2f, 3.4f, PINK);
		// tułów (brzuch kremowy z przodu)
		box(-2.5f, 1.2f, -3f, 2.5f, 7f + bob, 3f, fur, furL, cream, 0);
		// przednie łapki złożone na piersi
		Box pl = part(2.5f, 3.2f, -2.6f, 3.2f, 5f + bob, -0.4f, PINK_D);
		pl.bias = 0.3f;
		Box pr = part(2.5f, 3.2f, 0.4f, 3.2f, 5f + bob, 2.6f, PINK);
		pr.bias = 0.3f;
		part(-3.6f, 1.5f, -0.7f, -2.5f, 3f, 0.7f, PINK);
		// głowa na tułowiu
		float hb = 6.2f + bob;
		Box head = box(-2.2f, hb, -3.8f, 5.2f, hb + 6.6f, 3.8f, fur, furL, 0, 2);
		head.bias = 0.3f;
		earPair(0f, hb + 6.6f, 0f, sad);
		eyePair(5.2f, hb + 2.7f - (sad ? 0.6f : 0f), 2.4f, eyes);
		decal(5.2f, hb + 1.4f, -0.8f, 5.9f, hb + 3f, 0.8f, PINK);
		decal(5.2f, hb + 1.4f, -0.8f, 5.9f, hb + 1.9f, 0.8f, PINK_D);
		if (yawn) {
			decal(5.2f, hb + 0.2f, -1.6f, 5.7f, hb + 1.4f, 1.6f, MOUTH);
		}
	}

	// ------------------------------------------------------------------ spanie (kulka)

	private void sleep(double t) {
		float br = (float) Math.sin(t * 1.8) * 0.3f;
		box(-6f, 0f, -4f, 4f, 5f + br, 4f, fur, furL, 0, 2);
		part(-7f, 1.4f, -0.7f, -6f, 2.8f, 0.7f, PINK);
		part(0f, 0f, 3.9f, 2.4f, 1f, 4.7f, PINK);
		Box head = box(2.5f, 0f, -3.5f, 9.5f, 4.8f + br * 0.5f, 3.5f, fur, furL, 0, 2);
		head.bias = 0.3f;
		// uszy płasko
		Box el = part(3.2f, 4.8f + br * 0.5f, -3.2f, 5.2f, 5.7f + br * 0.5f, -1.2f, furD);
		el.bias = 0.4f;
		Box er = part(3.2f, 4.8f + br * 0.5f, 1.2f, 5.2f, 5.7f + br * 0.5f, 3.2f, fur);
		er.bias = 0.4f;
		eyePair(9.5f, 2.2f, 2.3f, EYES_CLOSED);
		decal(9.5f, 1.2f, -0.8f, 10.1f, 2.6f, 0.8f, PINK);
	}

	// ------------------------------------------------------------------ brzuszek do góry

	private void belly(double t, int eyes) {
		// grzbiet na ziemi, kremowy brzuch do góry
		box(-7f, 0f, -4f, 3f, 6f, 4f, fur, cream, 0, 0);
		part(-8.2f, 1.6f, -0.8f, -7f, 3.2f, 0.8f, PINK);
		// cztery łapki w górze machają
		for (int i = 0; i < 4; i++) {
			float x = i < 2 ? -5.2f : -0.8f;
			float z = (i % 2 == 0) ? -3.4f : 1.4f;
			float w = (float) Math.sin(t * 8.0 + i * 1.7) * 1.0f;
			Box leg = part(x + w, 6f, z, x + 2.2f + w, 8.4f + Math.abs(w) * 0.6f, z + 2f, i % 2 == 0 ? PINK_D : PINK);
			leg.bias = 0.2f;
		}
		// głowa
		Box head = box(3f, 0f, -3.8f, 10.5f, 7f, 3.8f, fur, furL, 0, 2);
		head.bias = 0.3f;
		part(3.6f, 7f, -3.5f, 5.6f, 8f, -1.5f, furD).bias = 0.4f;
		part(3.6f, 7f, 1.5f, 5.6f, 8f, 3.5f, fur).bias = 0.4f;
		eyePair(10.5f, 3.2f, 2.4f, eyes == EYES_OPEN ? EYES_HAPPY : eyes);
		decal(10.5f, 1.6f, -0.9f, 11.2f, 3.2f, 0.9f, PINK);
	}
}
