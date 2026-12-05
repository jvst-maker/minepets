package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import org.lwjgl.glfw.GLFW;

/**
 * EKSPERYMENT: minigry na HUD-zie, obok zwierzaka (bez otwierania ekranu).
 * Sterowanie klawiszami: papier-kamień-nożyce Z/X/C, lina Z/X na zmianę, rytm strzałki. Esc / dowolny ekran kończy grę.
 * Wyłączenie: PetScreen.HUD_GAMES = false (wracają stare okna).
 */
final class HudGame {
	static final int RPS = 0;
	static final int TUG = 1;
	static final int RHYTHM = 2;

	private static final String[] MOVES = {"rock", "paper", "scissors"};
	private static final Item[] ICONS = {Items.COBBLESTONE, Items.PAPER, Items.SHEARS};
	private static final int[] COLS = {0xFFE05050, 0xFFE0C040, 0xFF50C060, 0xFF5090E0};
	private static final float[] PITCH = {0.84f, 1.0f, 1.12f, 1.33f};
	private static final int[] RHYTHM_KEYS = {GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_RIGHT};
	private static final int LANES = 4;
	private static final int LANE_W = 20;
	private static final float TUG_CLICK = 0.045f;

	private static final class Note {
		float time;
		int lane;
		boolean done;
	}

	private static HudGame cur;

	private final int kind;
	private final PetController pet;
	private final Random rng = new Random();
	private int phase;
	private float phaseT;
	private float idleT;
	private long lastNanos;
	private final boolean[] keyDown = new boolean[8];

	// rps
	private int playerMove, petMove, outcome, scoreP, scoreA;
	// tug
	private float rope, surgeT, nextSurge, holdT, awayT;
	private static final float TUG_TIME = 16f;
	private boolean playerWon;
	// rhythm
	private final List<Note> notes = new ArrayList<>();
	private final float[] flash = new float[LANES];
	private float songT, beat, speed, window, feedbackT;
	private int hits, total, combo, maxCombo, feedbackKind;

	private HudGame(int kind, PetController pet) {
		this.kind = kind;
		this.pet = pet;
	}

	static void start(int kind, PetController pet) {
		cur = new HudGame(kind, pet);
		if (kind == RHYTHM) {
			cur.startRhythm();
		} else if (kind == TUG) {
			cur.phase = 0;
		}
	}

	static boolean holds(PetController p) {
		return cur != null && cur.pet == p;
	}

	static boolean active() {
		return cur != null;
	}

	static void render(GuiGraphics g) {
		if (cur == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.screen != null) {
			// dowolny otwarty ekran (Esc, ekwipunek, czat, menu zwierzaka) kończy grę
			cur = null;
			return;
		}
		cur.frame(g, mc);
		if (cur != null && cur.idleT > 25f) {
			cur = null;
		}
	}

	private boolean pressed(Minecraft mc, int slot, int key) {
		boolean down = GLFW.glfwGetKey(mc.getWindow().handle(), key) == GLFW.GLFW_PRESS;
		boolean edge = down && !keyDown[slot];
		keyDown[slot] = down;
		return edge;
	}

	private float petStrength() {
		float base;
		switch (pet.data.petType()) {
			case WOLF:
				base = 0.30f;
				break;
			case PIG:
				base = 0.28f;
				break;
			case CAT:
			case FOX:
				base = 0.24f;
				break;
			case OCELOT:
				base = 0.22f;
				break;
			case CHICKEN:
				base = 0.20f;
				break;
			case RABBIT:
				base = 0.18f;
				break;
			case PARROT:
			case HAMSTER:
				base = 0.16f;
				break;
			default:
				base = 0.15f;
				break;
		}
		String mood = pet.moodKey();
		return base * (mood.equals("lazy") ? 0.8f : mood.equals("energetic") ? 1.25f : 1f);
	}

	private void startRhythm() {
		int level = Math.max(0, Math.min(10, Bond.levelOf(pet.data)));
		float bpm = 80f + level * 8f;
		beat = 60f / bpm;
		speed = 60f + level * 4f;
		window = 0.16f - level * 0.005f;
		int count = 20 + level * 2;
		float t = 2f;
		int lastLane = -1;
		int repeat = 0;
		while (notes.size() < count) {
			int lane = rng.nextInt(LANES);
			if (lane == lastLane && ++repeat >= 2) {
				lane = (lane + 1 + rng.nextInt(LANES - 1)) % LANES;
				repeat = 0;
			}
			if (lane != lastLane) {
				repeat = 0;
			}
			lastLane = lane;
			Note n = new Note();
			n.time = t;
			n.lane = lane;
			notes.add(n);
			t += level >= 3 && rng.nextFloat() < 0.5f ? beat * 0.5f : beat;
		}
		total = notes.size();
		phase = 1;
	}

	private void rhythmPress(int lane) {
		flash[lane] = 0.15f;
		pet.playTone(PITCH[lane]);
		if (phase != 1) {
			return;
		}
		Note best = null;
		for (Note n : notes) {
			if (!n.done && n.lane == lane && Math.abs(n.time - songT) <= window
				&& (best == null || Math.abs(n.time - songT) < Math.abs(best.time - songT))) {
				best = n;
			}
		}
		if (best == null) {
			combo = 0;
			feedbackKind = 0;
			feedbackT = 0.5f;
			return;
		}
		best.done = true;
		hits++;
		combo++;
		maxCombo = Math.max(maxCombo, combo);
		feedbackKind = Math.abs(best.time - songT) <= window * 0.45f ? 2 : 1;
		feedbackT = 0.5f;
	}

	private static final String[] ARROW = {"0010000", "0110000", "1111111", "0110000", "0010000"};

	/** Strzałka pikselowa: 0 lewo, 1 dół, 2 góra, 3 prawo; (cx, cy) to środek. */
	private static void drawArrow(GuiGraphics g, int cx, int cy, int dir, int col) {
		boolean vertical = dir == 1 || dir == 2;
		int w = vertical ? 5 : 7;
		int h = vertical ? 7 : 5;
		for (int r = 0; r < h; r++) {
			for (int c = 0; c < w; c++) {
				boolean on;
				if (dir == 0) {
					on = ARROW[r].charAt(c) == '1';
				} else if (dir == 3) {
					on = ARROW[r].charAt(6 - c) == '1';
				} else if (dir == 2) {
					on = ARROW[c].charAt(r) == '1';
				} else {
					on = ARROW[c].charAt(6 - r) == '1';
				}
				if (on) {
					g.fill(cx - w / 2 + c, cy - h / 2 + r, cx - w / 2 + c + 1, cy - h / 2 + r + 1, col);
				}
			}
		}
	}

	private void frame(GuiGraphics g, Minecraft mc) {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		phaseT += dt;
		idleT += dt;
		Font font = mc.font;

		boolean k0 = false;
		if (kind == RPS) {
			int pick = -1;
			if (pressed(mc, 0, GLFW.GLFW_KEY_Z)) {
				pick = 0;
			}
			if (pressed(mc, 1, GLFW.GLFW_KEY_X)) {
				pick = 1;
			}
			if (pressed(mc, 2, GLFW.GLFW_KEY_C)) {
				pick = 2;
			}
			if (pick >= 0) {
				idleT = 0f;
				if (phase == 0) {
					playerMove = pick;
					petMove = rng.nextInt(3);
					phase = 1;
					phaseT = 0f;
				}
			}
			if (phase == 1 && phaseT >= 1.4f) {
				int d = Math.floorMod(playerMove - petMove, 3);
				outcome = d == 0 ? 0 : d == 1 ? 1 : -1;
				if (outcome == 1) {
					scoreP++;
				} else if (outcome == -1) {
					scoreA++;
				}
				pet.rpsResult(-outcome);
				phase = 2;
				phaseT = 0f;
			} else if (phase == 2 && phaseT >= 2.4f) {
				phase = 0;
				phaseT = 0f;
			}
		} else if (kind == TUG) {
			boolean a = pressed(mc, 0, GLFW.GLFW_KEY_Z);
			boolean b = pressed(mc, 1, GLFW.GLFW_KEY_X);
			if (a || b) {
				idleT = 0f;
				if (phase == 0) {
					phase = 1;
					phaseT = 0f;
					rope = 0f;
					surgeT = 0f;
					nextSurge = 1.5f + rng.nextFloat() * 1.5f;
					holdT = 0f;
					awayT = 0f;
				} else if (phase == 1) {
					rope = Math.min(1f, rope + TUG_CLICK);
				}
			}
			if (phase == 1) {
				surgeT = Math.max(0f, surgeT - dt);
				nextSurge -= dt;
				if (nextSurge <= 0f) {
					surgeT = 0.5f;
					nextSurge = 2f + rng.nextFloat() * 2f;
				}
				float tired = Math.max(0.55f, 1f - phaseT * 0.025f);
				float wobble = 1f + 0.25f * (float) Math.sin(phaseT * 2.7f) + (surgeT > 0f ? 0.35f : 0f);
				rope = Math.max(-1f, Math.min(1f, rope - petStrength() * tired * wobble * dt));
				// runda trwa TUG_TIME s: wygrywa ten, kto dłużej trzymał znacznik na połowie przeciwnika
				// (gracz: czerwona połowa zwierzaka, rope > 0); dojście do samego końca kończy rundę wcześniej
				if (rope > 0f) {
					holdT += dt;
				} else if (rope < 0f) {
					awayT += dt;
				}
				boolean timeUp = phaseT >= TUG_TIME;
				if (rope >= 1f || rope <= -1f || timeUp) {
					playerWon = timeUp ? holdT > awayT : rope >= 1f;
					if (playerWon) {
						scoreP++;
					} else {
						scoreA++;
					}
					pet.tugResult(!playerWon);
					phase = 2;
					phaseT = 0f;
				}
			} else if (phase == 2 && phaseT >= 2.6f) {
				phase = 0;
				rope = 0f;
			}
		} else {
			for (int i = 0; i < LANES; i++) {
				flash[i] = Math.max(0f, flash[i] - dt);
				if (pressed(mc, i, RHYTHM_KEYS[i])) {
					rhythmPress(i);
					idleT = 0f;
				}
			}
			feedbackT = Math.max(0f, feedbackT - dt);
			if (phase == 1) {
				idleT = 0f;
				songT += dt;
				float last = 0f;
				for (Note n : notes) {
					last = Math.max(last, n.time);
					if (!n.done && songT - n.time > window) {
						n.done = true;
						combo = 0;
						feedbackKind = 0;
						feedbackT = 0.5f;
					}
				}
				if (songT > last + 1f) {
					phase = 2;
					phaseT = 0f;
					pet.rhythmResult(hits, total);
				}
			} else if (phase == 2 && phaseT > 5f) {
				cur = null;
				return;
			}
		}

		// --- położenie panelu: obok zwierzaka, po stronie, gdzie jest miejsce ---
		int sw = g.guiWidth();
		int sh = g.guiHeight();
		int pw = kind == RHYTHM ? 200 : 140;
		int ph = kind == RHYTHM ? 106 : 66;
		float px = pet.centerX();
		float half = pet.data.size * 0.7f + 8f;
		boolean petLeft = px + half + pw + 4 < sw;
		int x0 = Math.round(petLeft ? px + half : px - half - pw);
		x0 = Math.max(2, Math.min(sw - pw - 2, x0));
		int y0 = Math.max(2, Math.round(pet.feetY()) - ph);
		int x1 = x0 + pw;
		int y1 = y0 + ph;
		Ui.frame(g, x0, y0, x1, y1);
		String title = Tr.t(kind == RPS ? "minepets.rps.title" : kind == TUG ? "minepets.tug.title" : "minepets.rhythm.title").getString();
		g.drawString(font, title, x0 + 6, y0 + 5, 0xFFFFE066);
		String hint = Tr.t(kind == RPS ? "minepets.hud.rps" : kind == TUG ? "minepets.hud.tug" : "minepets.hud.rhythm").getString();

		if (kind == RPS) {
			g.drawString(font, scoreP + " : " + scoreA, x1 - 6 - font.width(scoreP + " : " + scoreA), y0 + 5, 0xFFCFCFD8);
			if (phase == 0) {
				String[] keys = {"Z", "X", "C"};
				for (int i = 0; i < 3; i++) {
					int ix = x0 + 14 + i * 40;
					g.drawString(font, keys[i], ix + 8 - font.width(keys[i]) / 2, y0 + 22, 0xFFFFD21F);
					g.renderItem(new ItemStack(ICONS[i]), ix, y0 + 34);
				}
			} else if (phase == 1) {
				String[] beats = {Tr.t("minepets.rps.rock").getString(), Tr.t("minepets.rps.paper").getString(),
					Tr.t("minepets.rps.scissors").getString(), Tr.t("minepets.rps.shoot").getString()};
				g.drawString(font, beats[Math.min(3, (int) (phaseT / 0.35f))], x0 + 30, y0 + 30, 0xFFFFD21F);
			} else {
				g.renderItem(new ItemStack(ICONS[playerMove]), x0 + 14, y0 + 20);
				g.drawString(font, "VS", x0 + 60, y0 + 24, 0xFFB0B0C0);
				g.renderItem(new ItemStack(ICONS[petMove]), x0 + 100, y0 + 20);
				String res = Tr.t(outcome == 1 ? "minepets.rps.win" : outcome == -1 ? "minepets.rps.lose" : "minepets.rps.draw").getString();
				g.drawString(font, res, x0 + 6, y0 + 42, outcome == 1 ? 0xFF7FE07F : outcome == -1 ? 0xFFE06060 : 0xFFFFD21F);
			}
		} else if (kind == TUG) {
			g.drawString(font, scoreP + " : " + scoreA, x1 - 6 - font.width(scoreP + " : " + scoreA), y0 + 5, 0xFFCFCFD8);
			int tx0 = x0 + 10;
			int tx1 = x1 - 10;
			int ty = y0 + 36;
			// strona zwierzaka: bliżej zwierzaka
			int petX0 = petLeft ? tx0 : tx1 - 8;
			int plX0 = petLeft ? tx1 - 8 : tx0;
			g.fill(petX0, ty - 2, petX0 + 8, ty + 6, 0xFFD04040);
			g.fill(plX0, ty - 2, plX0 + 8, ty + 6, 0xFF40C060);
			float t = (rope + 1f) / 2f; // 1 = gracz
			float posT = petLeft ? 1f - t : t;
			int mx = Math.round(tx0 + 10 + posT * (tx1 - tx0 - 20));
			// zielony = gracz, czerwony = zwierzak: lina barwi się po obu stronach znacznika
			int petCol = 0xFFD04040;
			int plCol = 0xFF40C060;
			int leftCol = petLeft ? petCol : plCol;
			int rightCol = petLeft ? plCol : petCol;
			g.fill(tx0, ty + 1, mx, ty + 3, leftCol);
			g.fill(mx, ty + 1, tx1, ty + 3, rightCol);
			g.fill(mx - 4, ty - 5, mx + 4, ty + 9, 0xFF101018);
			g.fill(mx - 3, ty - 4, mx + 3, ty + 8, rope >= 0f ? plCol : petCol);
			g.fill(mx - 3, ty + 1, mx + 3, ty + 3, 0xFFFFFFFF);
			if (phase == 0) {
				g.drawString(font, hint, x0 + 6, y0 + 20, 0xFFFFFFFF);
			} else if (phase == 2) {
				g.drawString(font, Tr.t(playerWon ? "minepets.rps.win" : "minepets.rps.lose"), x0 + 6, y0 + 52,
					playerWon ? 0xFF7FE07F : 0xFFE06060);
			} else {
				g.drawString(font, Tr.t("minepets.tug.pull"), x0 + 6, y0 + 52, 0xFFFFD21F);
				// czas rundy: zielony = ile trzymasz na połowie zwierzaka, reszta do końca
				String left = Math.max(0, (int) Math.ceil(TUG_TIME - phaseT)) + "s";
				g.drawString(font, left, x1 - 6 - font.width(left), y0 + 51, 0xFFCFCFD8);
				int bw = 50;
				int bx = x1 - 62 - font.width(left) + 6;
				float tot = Math.max(0.01f, holdT + awayT);
				g.fill(bx, y0 + 40 + 14, bx + bw, y0 + 54 + 3, 0xFF000000);
				g.fill(bx + 1, y0 + 55, bx + 1 + Math.round((bw - 2) * holdT / tot), y0 + 56, 0xFF40C060);
				g.fill(bx + 1 + Math.round((bw - 2) * holdT / tot), y0 + 55, bx + bw - 1, y0 + 56, 0xFFD04040);
			}
		} else {
			g.drawString(font, Tr.t("minepets.rhythm.score", hits, total), x0 + 6, y0 + 18, 0xFFCFCFD8);
			g.drawString(font, Tr.t("minepets.rhythm.combo", combo), x0 + 6, y0 + 30, combo >= 5 ? 0xFFFFD21F : 0xFFCFCFD8);
			int lx0 = x1 - 4 - LANES * LANE_W;
			int top = y0 + 4;
			int laneBot = y1 - 16;
			int hy = laneBot - 20;
			g.fill(lx0 - 1, top, lx0 + LANES * LANE_W, laneBot, 0xFF14141C);
			g.enableScissor(lx0, top, lx0 + LANES * LANE_W, laneBot);
			for (int i = 0; i < LANES; i++) {
				int lx = lx0 + i * LANE_W;
				g.fill(lx, top, lx + 1, laneBot, 0xFF2A2A38);
				if (flash[i] > 0f) {
					g.fill(lx + 1, top, lx + LANE_W, laneBot, 0x66000000 | (COLS[i] & 0xFFFFFF));
				}
				g.fill(lx + 2, hy, lx + LANE_W - 2, hy + 2, COLS[i]);
			}
			if (phase == 1) {
				for (Note n : notes) {
					if (n.done) {
						continue;
					}
					int ny = Math.round(hy - (n.time - songT) * speed);
					if (ny < top - 8 || ny > laneBot) {
						continue;
					}
					int lx = lx0 + n.lane * LANE_W;
					g.fill(lx + 2, ny, lx + LANE_W - 2, ny + 8, 0xFF101018);
					g.fill(lx + 3, ny + 1, lx + LANE_W - 3, ny + 7, COLS[n.lane]);
				}
			}
			g.disableScissor();
			// strzałki sterowania pod torami, w kolorach torów
			for (int i = 0; i < LANES; i++) {
				drawArrow(g, lx0 + i * LANE_W + LANE_W / 2, laneBot + 8, i, flash[i] > 0f ? 0xFFFFFFFF : COLS[i]);
			}
			if (phase == 1 && feedbackT > 0f) {
				String key = feedbackKind == 2 ? "perfect" : feedbackKind == 1 ? "good" : "miss";
				g.drawString(font, Tr.t("minepets.rhythm." + key), x0 + 6, y0 + 44,
					feedbackKind == 2 ? 0xFFFFD21F : feedbackKind == 1 ? 0xFF7FE07F : 0xFFE06060);
			}
			if (phase == 2) {
				float acc = total == 0 ? 0f : hits / (float) total;
				String grade = acc >= 0.95f ? "S" : acc >= 0.8f ? "A" : acc >= 0.6f ? "B" : "C";
				g.drawString(font, Math.round(acc * 100f) + "%", x0 + 6, y0 + 44, 0xFFFFFFFF);
				g.drawString(font, grade, x0 + 6, y0 + 56, grade.equals("S") ? 0xFFFFD21F : 0xFF7FE07F);
			}
		}
		if (!(kind == RHYTHM && phase != 0)) {
			String ex = Tr.t("minepets.hud.exit").getString();
			g.drawString(font, ex, kind == TUG ? x1 - 6 - font.width(ex) : x0 + 6, y1 - 12, 0xFF8A8A9A);
		} else {
			g.drawString(font, hint, x0 + 6, y1 - 12, 0xFF8A8A9A);
		}

		// efekty przy zwierzaku
		int cx = Math.round(px);
		int topY = Math.round(pet.topY());
		boolean petWin = kind == RPS ? phase == 2 && outcome == -1 : kind == TUG ? phase == 2 && !playerWon : false;
		boolean petLose = kind == RPS ? phase == 2 && outcome == 1 : kind == TUG ? phase == 2 && playerWon : false;
		if (petWin) {
			float bob = (float) Math.sin(phaseT * 8f) * 2f;
			g.renderItem(new ItemStack(Items.NETHER_STAR), cx - 8, Math.round(topY - 26 + bob));
		} else if (petLose) {
			for (int i = 0; i < 3; i++) {
				float t = (phaseT * 1.2f + i * 0.33f) % 1f;
				g.fill(cx + 10 + i * 6, Math.round(topY + 4 + t * 18), cx + 12 + i * 6, Math.round(topY + 8 + t * 18), 0xFF6FB4FF);
			}
		}
		if (kind == RHYTHM && phase == 1 && combo >= 5) {
			g.renderItem(new ItemStack(Items.NOTE_BLOCK), cx - 8, Math.round(topY - 26));
		}
	}
}
