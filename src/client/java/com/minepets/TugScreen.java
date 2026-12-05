package com.minepets;

import java.util.Random;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** EKSPERYMENT: przeciąganie liny ze zwierzakiem. Siła zwierzaka zależy od gatunku i nastroju. */
public class TugScreen extends Screen {
	private static final int W = 300;
	private static final int H = 170;
	/** Ile liny przesuwa jedno kliknięcie gracza (lina ma zakres -1..1). */
	private static final float CLICK_POWER = 0.045f;

	private final PetController pet;
	private final Screen parent;
	private final Random rng = new Random();
	private Button pullBtn;

	private int phase = 0; // 0 gotowy, 1 ciągniecie, 2 wynik
	private float phaseT = 0f;
	private float rope = 0f; // +1: gracz wygrywa, -1: zwierzak wygrywa
	private float surgeT = 0f;
	private float nextSurge = 2f;
	private boolean playerWon;
	private int scorePlayer = 0;
	private int scorePet = 0;
	private long lastNanos = 0L;

	public TugScreen(PetController pet, Screen parent) {
		super(Tr.t("minepets.tug.title"));
		this.pet = pet;
		this.parent = parent;
	}

	/** Bazowa siła zwierzaka w jednostkach liny na sekundę (gracz klikający 6 razy na sekundę daje ok. 0,27). */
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

	private int x0() {
		return (this.width - W) / 2;
	}

	private int y0() {
		return (this.height - H) / 2;
	}

	@Override
	protected void init() {
		pullBtn = Button.builder(Tr.t("minepets.tug.start"), b -> pull())
			.bounds(x0() + W / 2 - 55, y0() + H - 30, 110, 20).build();
		addRenderableWidget(pullBtn);
		addRenderableWidget(Button.builder(Tr.t("minepets.rps.back"), b -> onClose())
			.bounds(x0() + W - 62, y0() + 6, 56, 16).build());
	}

	private void pull() {
		if (phase == 0) {
			phase = 1;
			phaseT = 0f;
			rope = 0f;
			surgeT = 0f;
			nextSurge = 1.5f + rng.nextFloat() * 1.5f;
			return;
		}
		if (phase == 1) {
			rope = Math.min(1f, rope + CLICK_POWER);
		}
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

	private void finish(boolean playerWins) {
		playerWon = playerWins;
		if (playerWins) {
			scorePlayer++;
		} else {
			scorePet++;
		}
		pet.tugResult(!playerWins);
		phase = 2;
		phaseT = 0f;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		phaseT += dt;

		if (phase == 1) {
			// zwierzak ciągnie: zmęczenie z czasem, plus losowe zrywy
			surgeT = Math.max(0f, surgeT - dt);
			nextSurge -= dt;
			if (nextSurge <= 0f) {
				surgeT = 0.5f;
				nextSurge = 2f + rng.nextFloat() * 2f;
			}
			float tired = Math.max(0.55f, 1f - phaseT * 0.025f);
			float wobble = 1f + 0.25f * (float) Math.sin(phaseT * 2.7f) + (surgeT > 0f ? 0.35f : 0f);
			rope -= petStrength() * tired * wobble * dt;
			rope = Math.max(-1f, Math.min(1f, rope));
			if (rope >= 1f) {
				finish(true);
			} else if (rope <= -1f) {
				finish(false);
			}
		} else if (phase == 2 && phaseT >= 2.6f) {
			phase = 0;
			phaseT = 0f;
			rope = 0f;
		}
		pullBtn.setMessage(phase == 1 ? Tr.t("minepets.tug.pull") : Tr.t("minepets.tug.start"));
		pullBtn.active = phase != 2;

		int x0 = x0();
		int y0 = y0();
		Ui.frame(g, x0, y0, x0 + W, y0 + H);
		g.drawString(this.font, this.title, x0 + 8, y0 + 8, 0xFFFFE066);
		g.drawString(this.font, Tr.t("minepets.rps.score", scorePlayer, scorePet, pet.data.name).getString(),
			x0 + 8, y0 + 22, 0xFFCFCFD8);

		// siła zwierzaka i nastrój
		int strengthPct = Math.round(petStrength() / 0.375f * 100f);
		g.drawString(this.font, Tr.t("minepets.tug.strength", strengthPct), x0 + 8, y0 + 34, 0xFFB0B0C0);
		g.drawString(this.font, Tr.t("minepets.mood.label", Tr.t("minepets.mood." + pet.moodKey())), x0 + 8, y0 + 46, 0xFFB0B0C0);

		// tor liny
		int tx0 = x0 + 130;
		int tx1 = x0 + W - 24;
		int ty = y0 + 92;
		g.fill(tx0, ty - 1, tx0 + 10, ty + 5, 0xFFC04040);
		g.fill(tx1 - 10, ty - 1, tx1, ty + 5, 0xFF40B060);
		float pos = tx0 + 10 + (rope + 1f) / 2f * (tx1 - tx0 - 20);

		// zwierzak szarpany przez linę
		float shift = rope * 22f;
		float feet = y0 + 112;
		float cx = x0 + 62 + shift;
		float hop = phase == 1 ? Math.abs((float) Math.sin(phaseT * 14f)) * 2f : 0f;
		ShopPreview.drawPet(g, pet.data.petType(), pet.data.variant, cx, feet - hop, 62f, Math.round(cx + 200), Math.round(feet - 30));
		g.fill(Math.round(cx - 40), Math.round(feet), Math.round(cx + 40), Math.round(feet) + 2, 0xFF262633);

		// lina: od pyszczka zwierzaka do prawej strony, z węzłem
		int ropeStart = Math.round(cx + 26);
		g.fill(ropeStart, ty + 1, tx1 + 8, ty + 3, 0xFFB8854A);
		g.fill(Math.round(pos) - 4, ty - 5, Math.round(pos) + 4, ty + 9, 0xFFD04040);
		g.fill(Math.round(pos) - 4, ty + 1, Math.round(pos) + 4, ty + 3, 0xFFFFFFFF);
		g.renderItem(new ItemStack(Items.LEAD), tx1 + 2, ty - 6);

		if (phase == 0) {
			g.drawString(this.font, Tr.t("minepets.tug.hint"), x0 + 140, y0 + 40, 0xFFFFFFFF);
		} else if (phase == 2) {
			Component res = playerWon ? Tr.t("minepets.rps.win") : Tr.t("minepets.rps.lose");
			g.drawString(this.font, res, x0 + 140, y0 + 40, playerWon ? 0xFF7FE07F : 0xFFE06060);
			Component say = playerWon ? Tr.t("minepets.rps.petlose", pet.data.name) : Tr.t("minepets.rps.petwin", pet.data.name);
			g.drawString(this.font, say, x0 + 140, y0 + 54, 0xFFB0B0C0);
			if (!playerWon) {
				float bob = (float) Math.sin(phaseT * 8f) * 2f;
				g.renderItem(new ItemStack(Items.NETHER_STAR), Math.round(cx - 8), Math.round(feet - 62 - 22 + bob));
			} else {
				for (int i = 0; i < 3; i++) {
					float t = (phaseT * 1.2f + i * 0.33f) % 1f;
					g.fill(Math.round(cx + 14 + i * 6), Math.round(feet - 58 + t * 18), Math.round(cx + 16 + i * 6),
						Math.round(feet - 54 + t * 18), 0xFF6FB4FF);
				}
			}
		}

		super.render(g, mouseX, mouseY, partialTick);
	}
}
