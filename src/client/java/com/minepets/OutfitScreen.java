package com.minepets;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Szafa zwierzaka: osobny, przezroczysty ekran zmiany obroży, szalika, kokardki, słuchawek, czapki i okularów.
 * Zwierzak jest widoczny pod panelem, więc zmiany widać od razu.
 */
public class OutfitScreen extends Screen {
	private static final int PANEL_W = 340;
	private static final int PANEL_Y = 4;
	private static final int SW = 16;
	private static final int ROW_H = 22;

	private final PetManager mgr = PetManager.get();
	private PetController pet = mgr.selected();

	public OutfitScreen() {
		super(Component.translatable("minepets.outfit.title"));
	}

	private int panelX() {
		return this.width / 2 - PANEL_W / 2;
	}

	/** Y wiersza: 0 nagłówek, 1 obroża, 2 szalik, 3 kokardka, 4 słuchawki, 5 czapka, 6 okulary, 7 dół. */
	private int rowY(int r) {
		return PANEL_Y + 6 + r * ROW_H;
	}

	private int panelH() {
		return rowY(7) + 26 - PANEL_Y;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		pet = mgr.selected();
		int px = panelX();
		int x0 = px + 78;

		// nagłówek: przełączanie zwierzaków
		if (mgr.count() > 1) {
			addRenderableWidget(Button.builder(Component.literal("<"), b -> {
				mgr.selectIndex(mgr.selectedIndex() - 1);
				rebuildWidgets();
			}).bounds(px + PANEL_W - 52, rowY(0) - 2, 24, 18).build());
			addRenderableWidget(Button.builder(Component.literal(">"), b -> {
				mgr.selectIndex(mgr.selectedIndex() + 1);
				rebuildWidgets();
			}).bounds(px + PANEL_W - 26, rowY(0) - 2, 24, 18).build());
		}

		PetData d = pet.data;
		// czapki
		for (int i = 0; i <= 4; i++) {
			final int hat = i;
			Component label = i == 0 ? Component.translatable("minepets.outfit.none") : Component.translatable("minepets.hat." + i);
			if (d.hat == i) {
				label = Component.literal("> ").append(label);
			}
			boolean ok = Bond.ok(d, Bond.HAT_REQ[i]);
			if (!ok) {
				label = Component.translatable("minepets.bond.locked", Bond.HAT_REQ[i]);
			}
			Button hb = Button.builder(label, b -> {
				d.hat = hat;
				rebuildWidgets();
			}).bounds(x0 + i * 52, rowY(5) - 2, 50, 18).build();
			hb.active = ok;
			addRenderableWidget(hb);
		}
		// okulary
		for (int i = 0; i <= 3; i++) {
			final int gl = i;
			Component label = i == 0 ? Component.translatable("minepets.outfit.none") : Component.translatable("minepets.glasses." + i);
			if (d.glasses == i) {
				label = Component.literal("> ").append(label);
			}
			boolean ok = Bond.ok(d, Bond.GLASSES_REQ[i]);
			if (!ok) {
				label = Component.translatable("minepets.bond.locked", Bond.GLASSES_REQ[i]);
			}
			Button gb = Button.builder(label, b -> {
				d.glasses = gl;
				rebuildWidgets();
			}).bounds(x0 + i * 52, rowY(6) - 2, 50, 18).build();
			gb.active = ok;
			addRenderableWidget(gb);
		}

		// dół: korekta położenia, reset, gotowe
		int by = rowY(7);
		addRenderableWidget(Button.builder(Component.literal("<"), b -> d.accDx--).bounds(px + 6, by, 24, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> d.accDx++).bounds(px + 32, by, 24, 20).build());
		addRenderableWidget(Button.builder(Component.literal("^"), b -> d.accDy--).bounds(px + 58, by, 24, 20).build());
		addRenderableWidget(Button.builder(Component.literal("v"), b -> d.accDy++).bounds(px + 84, by, 24, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("minepets.outfit.reset"), b -> {
			d.accDx = 0;
			d.accDy = 0;
		}).bounds(px + 114, by, 110, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("minepets.outfit.done"), b -> {
			if (this.minecraft != null) {
				this.minecraft.setScreen(new PetScreen());
			}
		}).bounds(px + PANEL_W - 110, by, 104, 20).build());
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	}

	private int[] rowValues() {
		PetData d = pet.data;
		return new int[] {d.collar, d.scarf, d.bow, d.phones};
	}

	private static final String[] ROW_KEYS = {"collar", "scarf", "bow", "phones"};

	/** wymagany poziom wiersza kolorów (obroża, szalik, kokardka, słuchawki) */
	private static int rowReq(int r) {
		return r == 1 ? Bond.SCARF_REQ : r == 3 ? Bond.PHONES_REQ : 0;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		mgr.tick(g.guiWidth(), g.guiHeight());
		int px = panelX();
		g.fill(px, PANEL_Y, px + PANEL_W, PANEL_Y + panelH(), 0xC0000000);
		g.fill(px, PANEL_Y, px + PANEL_W, PANEL_Y + 1, 0xFF8B8B8B);
		g.fill(px, PANEL_Y + panelH() - 1, px + PANEL_W, PANEL_Y + panelH(), 0xFF3A3A3A);

		g.drawString(this.font, Component.translatable("minepets.outfit.title").getString() + ": " + pet.data.name,
			px + 6, rowY(0), 0xFFFFFFFF);

		int[] vals = rowValues();
		for (int r = 0; r < 4; r++) {
			int y = rowY(r + 1);
			g.drawString(this.font, Component.translatable("minepets.outfit." + ROW_KEYS[r], "").getString().replace(": ", ""),
				px + 6, y + 4, 0xFFE0E0E0);
			// pole "brak" + 11 kolorów
			for (int i = -1; i < PetController.DYE.length; i++) {
				int sx = px + 78 + (i + 1) * (SW + 2);
				int col = i < 0 ? 0xFF2A2A2A : PetController.DYE[i];
				boolean sel = vals[r] == i;
				g.fill(sx - 1, y - 1, sx + SW + 1, y + SW + 1, sel ? 0xFFFFFFFF : 0xFF000000);
				g.fill(sx, y, sx + SW, y + SW, col);
				if (i < 0) {
					g.drawString(this.font, "x", sx + 5, y + 4, 0xFFB0B0B0);
				}
			}
			if (!Bond.ok(pet.data, rowReq(r))) {
				g.fill(px + 77, y - 1, px + 78 + 12 * (SW + 2), y + SW + 1, 0xE0000000);
				g.drawString(this.font, Component.translatable("minepets.bond.locked", rowReq(r)).getString(), px + 84, y + 4, 0xFFFFAA55);
			}
		}
		g.drawString(this.font, Component.translatable("minepets.outfit.hatrow").getString(), px + 6, rowY(5) + 3, 0xFFE0E0E0);
		g.drawString(this.font, Component.translatable("minepets.outfit.glassesrow").getString(), px + 6, rowY(6) + 3, 0xFFE0E0E0);

		super.render(g, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.button() != 0) {
			return false;
		}
		double mx = event.x();
		double my = event.y();
		int px = panelX();
		for (int r = 0; r < 4; r++) {
			int y = rowY(r + 1);
			if (my < y || my >= y + SW || !Bond.ok(pet.data, rowReq(r))) {
				continue;
			}
			for (int i = -1; i < PetController.DYE.length; i++) {
				int sx = px + 78 + (i + 1) * (SW + 2);
				if (mx >= sx && mx < sx + SW) {
					PetData d = pet.data;
					if (r == 0) {
						d.collar = i;
					} else if (r == 1) {
						d.scarf = i;
					} else if (r == 2) {
						d.bow = i;
					} else {
						d.phones = i;
					}
					return true;
				}
			}
		}
		// kliknięcie w zwierzaka wybiera go
		PetController hit = mgr.petAt(mx, my);
		if (hit != null && hit != pet) {
			mgr.select(hit);
			rebuildWidgets();
			return true;
		}
		return false;
	}

	@Override
	public void removed() {
		mgr.save();
		super.removed();
	}
}
