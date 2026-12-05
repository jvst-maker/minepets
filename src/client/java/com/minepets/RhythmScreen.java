package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** EKSPERYMENT: rytm z blokami nutowymi. Nuty spadają, klikasz w rytm, a zwierzak tańczy. */
public class RhythmScreen extends Screen {
	private static final int W = 300;
	private static final int H = 190;
	private static final int LANES = 4;
	private static final int LANE_W = 38;
	private static final int[] COLS = {0xFFE05050, 0xFFE0C040, 0xFF50C060, 0xFF5090E0};
	private static final float[] PITCH = {0.84f, 1.0f, 1.12f, 1.33f};

	private static final class Note {
		float time;
		int lane;
		boolean done;
	}

	private final PetController pet;
	private final Screen parent;
	private final Random rng = new Random();
	private final List<Note> notes = new ArrayList<>();
	private final Button[] laneBtns = new Button[LANES];
	private final float[] flash = new float[LANES];
	private Button startBtn;

	private int phase = 0; // 0 gotowy, 1 gra, 2 wynik
	private float songT = 0f;
	private float speed = 110f;
	private float window = 0.14f;
	private int level = 0;
	private int hits = 0;
	private int total = 0;
	private int combo = 0;
	private int maxCombo = 0;
	private float feedbackT = 0f;
	private int feedbackKind = 0; // 0 pudło, 1 dobrze, 2 idealnie
	private float endT = 0f;
	private long lastNanos = 0L;
	private float beat = 0.75f;

	public RhythmScreen(PetController pet, Screen parent) {
		super(Tr.t("minepets.rhythm.title"));
		this.pet = pet;
		this.parent = parent;
	}

	private int x0() {
		return (this.width - W) / 2;
	}

	private int y0() {
		return (this.height - H) / 2;
	}

	private int laneX(int i) {
		return x0() + 134 + i * LANE_W;
	}

	private int hitY() {
		return y0() + 118;
	}

	@Override
	protected void init() {
		startBtn = Button.builder(Tr.t("minepets.tug.start"), b -> start())
			.bounds(x0() + 10, y0() + H - 30, 100, 20).build();
		addRenderableWidget(startBtn);
		for (int i = 0; i < LANES; i++) {
			final int lane = i;
			laneBtns[i] = Button.builder(Component.literal("♪"), b -> press(lane))
				.bounds(laneX(i) + 1, y0() + H - 30, LANE_W - 2, 20).build();
			addRenderableWidget(laneBtns[i]);
		}
		addRenderableWidget(Button.builder(Tr.t("minepets.rps.back"), b -> onClose())
			.bounds(x0() + W - 62, y0() + 6, 56, 16).build());
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.setScreen(parent);
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Trudność rośnie z poziomem więzi: szybsze tempo, więcej nut, węższe okno trafienia. */
	private void start() {
		if (phase == 1) {
			return;
		}
		level = Math.max(0, Math.min(10, Build.BOND_SYSTEM ? Bond.levelOf(pet.data) : 3));
		float bpm = 80f + level * 8f;
		beat = 60f / bpm;
		speed = 110f + level * 8f;
		window = 0.14f - level * 0.005f;
		int count = 24 + level * 2;
		notes.clear();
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
			if (level >= 6 && rng.nextFloat() < 0.25f && notes.size() < count) {
				Note n2 = new Note();
				n2.time = t;
				n2.lane = (lane + 1 + rng.nextInt(LANES - 1)) % LANES;
				notes.add(n2);
			}
			t += level >= 3 && rng.nextFloat() < 0.5f ? beat * 0.5f : beat;
		}
		total = notes.size();
		hits = 0;
		combo = 0;
		maxCombo = 0;
		songT = 0f;
		feedbackT = 0f;
		phase = 1;
	}

	private void press(int lane) {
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
			feedback(0);
			return;
		}
		best.done = true;
		hits++;
		combo++;
		maxCombo = Math.max(maxCombo, combo);
		feedback(Math.abs(best.time - songT) <= window * 0.45f ? 2 : 1);
	}

	private void feedback(int kind) {
		feedbackKind = kind;
		feedbackT = 0.5f;
	}

	private void finish() {
		phase = 2;
		endT = 0f;
		pet.rhythmResult(hits, total);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		feedbackT = Math.max(0f, feedbackT - dt);
		for (int i = 0; i < LANES; i++) {
			flash[i] = Math.max(0f, flash[i] - dt);
		}
		if (phase == 1) {
			songT += dt;
			float last = 0f;
			for (Note n : notes) {
				last = Math.max(last, n.time);
				if (!n.done && songT - n.time > window) {
					n.done = true;
					combo = 0;
					feedback(0);
				}
			}
			if (songT > last + 1f) {
				finish();
			}
		} else if (phase == 2) {
			endT += dt;
		}
		startBtn.active = phase != 1;

		int x0 = x0();
		int y0 = y0();
		Ui.frame(g, x0, y0, x0 + W, y0 + H);
		g.drawString(this.font, this.title, x0 + 8, y0 + 8, 0xFFFFE066);
		g.drawString(this.font, Tr.t("minepets.rhythm.level", Math.max(0, Math.min(10, Build.BOND_SYSTEM ? Bond.levelOf(pet.data) : 3))),
			x0 + 8, y0 + 22, 0xFFB0B0C0);
		g.drawString(this.font, Tr.t("minepets.rhythm.score", hits, total), x0 + 8, y0 + 34, 0xFFCFCFD8);
		g.drawString(this.font, Tr.t("minepets.rhythm.combo", combo), x0 + 8, y0 + 46, combo >= 5 ? 0xFFFFD21F : 0xFFCFCFD8);

		// zwierzak tańczy w rytm: podskoki i kołysanie rosną z combo
		float cx = x0 + 62;
		float feet = y0 + 118;
		float amp = phase == 1 ? Math.min(10f, 2f + combo * 0.6f) : phase == 2 ? 4f : 0f;
		float bt = phase == 0 ? 0f : (float) (songT / beat * Math.PI);
		float hop = Math.abs((float) Math.sin(bt)) * amp;
		float sway = (float) Math.sin(bt * 0.5f) * Math.min(8f, amp);
		ShopPreview.drawPet(g, pet.data.petType(), pet.data.variant, cx + sway, feet - hop, 62f, Math.round(cx + 150), Math.round(feet - 20));
		g.fill(Math.round(cx - 40), Math.round(feet), Math.round(cx + 40), Math.round(feet) + 2, 0xFF262633);
		if (phase == 1 && combo >= 5) {
			g.renderItem(new ItemStack(Items.NOTE_BLOCK), Math.round(cx - 8), Math.round(feet - 62 - 22 - hop));
		}

		// tory z nutami
		int top = y0 + 30;
		int hy = hitY();
		g.fill(laneX(0) - 1, top, laneX(LANES - 1) + LANE_W, hy + 20, 0xFF14141C);
		g.enableScissor(laneX(0), top, laneX(LANES - 1) + LANE_W, hy + 20);
		for (int i = 0; i < LANES; i++) {
			int lx = laneX(i);
			g.fill(lx, top, lx + 1, hy + 20, 0xFF2A2A38);
			int tint = flash[i] > 0f ? 0x66000000 | (COLS[i] & 0xFFFFFF) : 0x00000000;
			if (flash[i] > 0f) {
				g.fill(lx + 1, top, lx + LANE_W, hy + 20, tint);
			}
			// cel
			g.fill(lx + 4, hy, lx + LANE_W - 4, hy + 2, COLS[i]);
			g.fill(lx + 4, hy + 10, lx + LANE_W - 4, hy + 11, 0x66FFFFFF);
		}
		if (phase == 1) {
			for (Note n : notes) {
				if (n.done) {
					continue;
				}
				float ny = hy - (n.time - songT) * speed;
				if (ny < top - 12 || ny > hy + 20) {
					continue;
				}
				int lx = laneX(n.lane);
				int col = COLS[n.lane];
				g.fill(lx + 4, Math.round(ny), lx + LANE_W - 4, Math.round(ny) + 9, 0xFF101018);
				g.fill(lx + 5, Math.round(ny) + 1, lx + LANE_W - 5, Math.round(ny) + 8, col);
				g.fill(lx + 5, Math.round(ny) + 1, lx + LANE_W - 5, Math.round(ny) + 3, 0x55FFFFFF);
			}
		}
		g.disableScissor();

		if (feedbackT > 0f && phase == 1) {
			String key = feedbackKind == 2 ? "perfect" : feedbackKind == 1 ? "good" : "miss";
			int col = feedbackKind == 2 ? 0xFFFFD21F : feedbackKind == 1 ? 0xFF7FE07F : 0xFFE06060;
			g.drawString(this.font, Tr.t("minepets.rhythm." + key), x0 + 8, y0 + 70, col);
		}
		if (phase == 0) {
			g.drawString(this.font, Tr.t("minepets.rhythm.hint"), x0 + 8, y0 + 70, 0xFFFFFFFF);
		} else if (phase == 2) {
			float acc = total == 0 ? 0f : hits / (float) total;
			String grade = acc >= 0.95f ? "S" : acc >= 0.8f ? "A" : acc >= 0.6f ? "B" : "C";
			g.drawString(this.font, Tr.t("minepets.rhythm.result", Math.round(acc * 100f), maxCombo), x0 + 8, y0 + 70, 0xFFFFFFFF);
			g.drawString(this.font, grade, x0 + 8, y0 + 84, grade.equals("S") ? 0xFFFFD21F : 0xFF7FE07F);
		}

		super.render(g, mouseX, mouseY, partialTick);
	}
}
