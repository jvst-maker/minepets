package com.minepets;

import java.util.Random;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Minigra: papier, kamień, nożyce ze zwierzakiem, który wybiera ruch losowo i reaguje na wynik. */
public class RpsScreen extends Screen {
	private static final String[] MOVES = {"rock", "paper", "scissors"};
	private static final Item[] ICONS = {Items.COBBLESTONE, Items.PAPER, Items.SHEARS};

	private static final int W = 280;
	private static final int H = 160;

	private final PetController pet;
	private final Screen parent;
	private final Random rng = new Random();
	private final Button[] moveBtns = new Button[3];

	private int phase = 0; // 0 wybór, 1 odliczanie, 2 wynik
	private float phaseT = 0f;
	private int playerMove;
	private int petMove;
	private int outcome; // 1 gracz wygrywa, -1 zwierzak wygrywa, 0 remis
	private int scorePlayer = 0;
	private int scorePet = 0;
	private long lastNanos = 0L;

	public RpsScreen(PetController pet, Screen parent) {
		super(Tr.t("minepets.rps.title"));
		this.pet = pet;
		this.parent = parent;
	}

	private int x0() {
		return (this.width - W) / 2;
	}

	private int y0() {
		return (this.height - H) / 2;
	}

	@Override
	protected void init() {
		int bx = x0();
		int by = y0() + H - 30;
		for (int i = 0; i < 3; i++) {
			final int m = i;
			moveBtns[i] = Button.builder(Component.literal("    ").append(Tr.t("minepets.rps." + MOVES[i])), b -> choose(m))
				.bounds(bx + 10 + i * 90, by, 80, 20).build();
			addRenderableWidget(moveBtns[i]);
		}
		addRenderableWidget(Button.builder(Tr.t("minepets.rps.back"), b -> onClose())
			.bounds(bx + W - 62, y0() + 6, 56, 16).build());
	}

	private void choose(int m) {
		if (phase != 0) {
			return;
		}
		playerMove = m;
		petMove = rng.nextInt(3);
		phase = 1;
		phaseT = 0f;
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

	private void reveal() {
		int d = Math.floorMod(playerMove - petMove, 3);
		outcome = d == 0 ? 0 : d == 1 ? 1 : -1;
		if (outcome == 1) {
			scorePlayer++;
		} else if (outcome == -1) {
			scorePet++;
		}
		pet.rpsResult(-outcome);
		phase = 2;
		phaseT = 0f;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		long now = System.nanoTime();
		float dt = lastNanos == 0L ? 0f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
		lastNanos = now;
		phaseT += dt;
		if (phase == 1 && phaseT >= 1.6f) {
			reveal();
		} else if (phase == 2 && phaseT >= 2.4f) {
			phase = 0;
			phaseT = 0f;
		}
		for (Button b : moveBtns) {
			b.active = phase == 0;
		}

		int x0 = x0();
		int y0 = y0();
		Ui.frame(g, x0, y0, x0 + W, y0 + H);
		g.drawString(this.font, this.title, x0 + 8, y0 + 8, 0xFFFFE066);
		String score = Tr.t("minepets.rps.score", scorePlayer, scorePet, pet.data.name).getString();
		g.drawString(this.font, score, x0 + 8, y0 + 22, 0xFFCFCFD8);

		// zwierzak po lewej stronie, reaguje na wynik
		float cx = x0 + 70;
		float feet = y0 + 112;
		float hop = 0f;
		float shake = 0f;
		if (phase == 1) {
			hop = Math.abs((float) Math.sin(phaseT * Math.PI / 0.4f)) * 7f;
		} else if (phase == 2 && outcome == -1) {
			hop = Math.abs((float) Math.sin(phaseT * 10f)) * 10f;
		} else if (phase == 2 && outcome == 1) {
			hop = -3f;
			shake = (float) Math.sin(phaseT * 35f) * 1.2f;
		}
		ShopPreview.drawPet(g, pet.data.petType(), pet.data.variant, cx + shake, feet - hop, 62f, mouseX, mouseY);
		g.fill(Math.round(cx - 40), Math.round(feet), Math.round(cx + 40), Math.round(feet) + 2, 0xFF262633);
		if (phase == 2 && outcome == -1) {
			// zwycięzca: gwiazdka nad głową
			float bob = (float) Math.sin(phaseT * 8f) * 2f;
			g.renderItem(new ItemStack(Items.NETHER_STAR), Math.round(cx - 8), Math.round(feet - 62 - 22 + bob));
		} else if (phase == 2 && outcome == 1) {
			// przegrany: krople potu spadają z głowy
			for (int i = 0; i < 3; i++) {
				float t = (phaseT * 1.2f + i * 0.33f) % 1f;
				g.fill(Math.round(cx + 14 + i * 6), Math.round(feet - 58 + t * 18), Math.round(cx + 16 + i * 6),
					Math.round(feet - 54 + t * 18), 0xFF6FB4FF);
			}
		}

		// prawa strona: odliczanie, ruchy i wynik
		int rx = x0 + 150;
		int ry = y0 + 48;
		if (phase == 0) {
			g.drawString(this.font, Tr.t("minepets.rps.pick"), rx, ry + 20, 0xFFFFFFFF);
		} else if (phase == 1) {
			String[] beats = {Tr.t("minepets.rps.rock").getString(), Tr.t("minepets.rps.paper").getString(),
				Tr.t("minepets.rps.scissors").getString(), Tr.t("minepets.rps.shoot").getString()};
			int idx = Math.min(3, (int) (phaseT / 0.4f));
			g.drawString(this.font, beats[idx], rx + 20, ry + 20, 0xFFFFD21F);
		} else {
			g.renderItem(new ItemStack(ICONS[playerMove]), rx, ry);
			g.drawString(this.font, "VS", rx + 34, ry + 4, 0xFFB0B0C0);
			g.renderItem(new ItemStack(ICONS[petMove]), rx + 64, ry);
			g.drawString(this.font, Tr.t("minepets.rps." + MOVES[playerMove]), rx - 4, ry + 20, 0xFFCFCFD8);
			g.drawString(this.font, Tr.t("minepets.rps." + MOVES[petMove]), rx + 60, ry + 20, 0xFFCFCFD8);
			Component res = outcome == 1 ? Tr.t("minepets.rps.win") : outcome == -1 ? Tr.t("minepets.rps.lose") : Tr.t("minepets.rps.draw");
			int col = outcome == 1 ? 0xFF7FE07F : outcome == -1 ? 0xFFE06060 : 0xFFFFD21F;
			g.drawString(this.font, res, rx, ry + 38, col);
			Component say = outcome == -1 ? Tr.t("minepets.rps.petwin", pet.data.name)
				: outcome == 1 ? Tr.t("minepets.rps.petlose", pet.data.name) : Tr.t("minepets.rps.petdraw", pet.data.name);
			g.drawString(this.font, say, rx, ry + 52, 0xFFB0B0C0);
		}

		super.render(g, mouseX, mouseY, partialTick);
		for (int i = 0; i < 3; i++) {
			g.renderItem(new ItemStack(ICONS[i]), moveBtns[i].getX() + 3, moveBtns[i].getY() + 2);
		}
	}
}
