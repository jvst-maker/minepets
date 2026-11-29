package com.minepets;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Przezroczysty ekran interakcji ze zwierzakiem. Gra widoczna jest w tle, a zwierzak (rysowany przez HUD)
 * reaguje na myszkę:
 *  - LPM na zwierzaku: trącenie, przeciąganie po nim myszką: głaskanie
 *  - PPM + trzymanie: podniesienie i przeniesienie zwierzaka
 *  - Karm: wybierz jedzenie z tacki i kliknij nim w zwierzaka
 *  - Zabawa: zwierzak biega za kursorem
 */
public class PetScreen extends Screen {
	private static final int[] SIZES = {32, 40, 48, 56, 64, 80, 96, 120};
	private static final int[] OFFSETS = {0, 22, 56};

	private final PetController pet = PetController.get();

	private boolean feedOpen;
	private boolean settingsOpen;
	private PetFood held;
	private boolean petting;
	private boolean draggingBed;
	private float strokeDist;

	public PetScreen() {
		super(Component.translatable("minepets.screen.title"));
	}

	// ------------------------------------------------------------------
	//  Układ
	// ------------------------------------------------------------------

	private int panelX() {
		return this.width / 2 - 170;
	}

	private static final int PANEL_Y = 4;
	private static final int PANEL_W = 340;
	private static final int PANEL_H = 86;

	@Override
	protected void init() {
		int px = panelX();
		int bw = 80;
		int gap = 4;
		int x0 = px + 4;
		int row1 = PANEL_Y + 36;
		int row2 = PANEL_Y + 60;

		// rząd 1: karmienie i zabawy
		addRenderableWidget(Button.builder(Component.translatable("minepets.button.feed"), b -> {
			feedOpen = !feedOpen;
			held = null;
		}).bounds(x0, row1, bw, 20).build());

		addRenderableWidget(Button.builder(playLabel(), b -> {
			pet.setPlayMode(!pet.isPlayMode());
			rebuildWidgets();
		}).bounds(x0 + (bw + gap), row1, bw, 20).build());

		addRenderableWidget(Button.builder(toyLabel(), b -> {
			pet.setFetchMode(!pet.isFetchMode());
			rebuildWidgets();
		}).bounds(x0 + 2 * (bw + gap), row1, bw, 20).build());

		addRenderableWidget(Button.builder(modeLabel("laser", pet.isLaserMode()), b -> {
			pet.setLaserMode(!pet.isLaserMode());
			rebuildWidgets();
		}).bounds(x0 + 3 * (bw + gap), row1, bw, 20).build());

		// rząd 2: chowany, spanie, ustawienia, zamknij
		addRenderableWidget(Button.builder(modeLabel("hide", pet.isHideMode()), b -> {
			pet.setHideMode(!pet.isHideMode());
			rebuildWidgets();
		}).bounds(x0, row2, bw, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("minepets.button.sleep"), b -> pet.toggleSleep())
			.bounds(x0 + (bw + gap), row2, bw, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("minepets.button.settings"), b -> {
			settingsOpen = !settingsOpen;
			rebuildWidgets();
		}).bounds(x0 + 2 * (bw + gap), row2, bw, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("minepets.button.close"), b -> onClose())
			.bounds(x0 + 3 * (bw + gap), row2, bw, 20).build());

		if (settingsOpen) {
			buildSettings(px);
		}
	}

	/** Zabawka zależna od gatunku: kość (pies), kłębek (kot), piłka (lis). */
	private Component toyLabel() {
		Component name = Component.translatable("minepets.toy." + pet.data.petType().id);
		return Component.translatable(pet.isFetchMode() ? "minepets.button.toy.on" : "minepets.button.toy", name);
	}

	private Component modeLabel(String key, boolean on) {
		return Component.translatable(on ? "minepets.button." + key + ".on" : "minepets.button." + key);
	}

	private Component playLabel() {
		return Component.translatable(pet.isPlayMode() ? "minepets.button.play.on" : "minepets.button.play");
	}

	private Component fetchLabel() {
		return Component.translatable(pet.isFetchMode() ? "minepets.button.fetch.on" : "minepets.button.fetch");
	}

	private void buildSettings(int px) {
		PetData d = pet.data;
		int y = PANEL_Y + PANEL_H + 4;
		int colW = 134;
		int lx = px + 2;
		int rx = px + 2 + colW + 6;

		EditBox nameBox = new EditBox(this.font, lx, y, colW, 20, Component.translatable("minepets.setting.name"));
		nameBox.setMaxLength(16);
		nameBox.setValue(d.name);
		nameBox.setResponder(s -> d.name = s.isBlank() ? d.petType().defaultName : s);
		addRenderableWidget(nameBox);

		addRenderableWidget(Button.builder(typeLabel(), b -> {
			PetType prev = d.petType();
			d.type = prev.next().id;
			pet.typeChanged(prev);
			rebuildWidgets();
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(sizeLabel(), b -> {
			int idx = 0;
			for (int i = 0; i < SIZES.length; i++) {
				if (SIZES[i] <= d.size) {
					idx = i;
				}
			}
			d.size = SIZES[(idx + 1) % SIZES.length];
			b.setMessage(sizeLabel());
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(positionLabel(), b -> {
			int idx = 0;
			for (int i = 0; i < OFFSETS.length; i++) {
				if (OFFSETS[i] == d.groundOffset) {
					idx = i;
				}
			}
			d.groundOffset = OFFSETS[(idx + 1) % OFFSETS.length];
			b.setMessage(positionLabel());
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.wander", d.wander), b -> {
			d.wander = !d.wander;
			b.setMessage(toggleLabel("minepets.setting.wander", d.wander));
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.shownname", d.showName), b -> {
			d.showName = !d.showName;
			b.setMessage(toggleLabel("minepets.setting.shownname", d.showName));
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.visible", d.visible), b -> {
			d.visible = !d.visible;
			b.setMessage(toggleLabel("minepets.setting.visible", d.visible));
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.bed", d.bedEnabled), b -> {
			d.bedEnabled = !d.bedEnabled;
			b.setMessage(toggleLabel("minepets.setting.bed", d.bedEnabled));
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(bedColorLabel(), b -> {
			d.bedColor = (d.bedColor + 1) % PetController.BED_COLORS.length;
			b.setMessage(bedColorLabel());
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(bedStyleLabel(), b -> {
			d.bedStyle = d.bedStyle == 0 ? 1 : 0;
			b.setMessage(bedStyleLabel());
		}).bounds(rx, y, colW, 20).build());
	}

	private Component typeLabel() {
		return Component.translatable("minepets.setting.type", pet.data.petType().displayName());
	}

	private Component sizeLabel() {
		return Component.translatable("minepets.setting.size", pet.data.size);
	}

	private Component positionLabel() {
		int off = pet.data.groundOffset;
		String key = off == 0 ? "minepets.pos.bottom" : off <= 22 ? "minepets.pos.hotbar" : "minepets.pos.status";
		return Component.translatable("minepets.setting.position", Component.translatable(key));
	}

	private static final String[] COLOR_KEYS = {"green", "yellow", "blue", "red", "orange"};

	private Component bedColorLabel() {
		int c = Math.floorMod(pet.data.bedColor, COLOR_KEYS.length);
		return Component.translatable("minepets.setting.bedcolor", Component.translatable("minepets.color." + COLOR_KEYS[c]));
	}

	private Component bedStyleLabel() {
		return Component.translatable("minepets.setting.bedstyle",
			Component.translatable(pet.data.bedStyle == 1 ? "minepets.style.pen" : "minepets.style.bed"));
	}

	private Component toggleLabel(String key, boolean on) {
		return Component.translatable(key, Component.translatable(on ? "minepets.on" : "minepets.off"));
	}

	// ------------------------------------------------------------------
	//  Rysowanie
	// ------------------------------------------------------------------

	/** Ekran jest przezroczysty: bez rozmycia i przyciemnienia tła. */
	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		pet.setLook(mouseX, mouseY);
		if (pet.isBallHeld()) {
			pet.ballTarget(mouseX, mouseY);
		}
		pet.frame(g.guiWidth(), g.guiHeight());
		if (pet.isHeld()) {
			pet.moveHeld(mouseX, mouseY);
		}

		drawPanel(g);
		super.render(g, mouseX, mouseY, partialTick);
		if (feedOpen) {
			drawFeedTray(g, mouseX, mouseY);
		}

		// podpowiedź
		g.drawCenteredString(this.font, Component.translatable("minepets.hint").getString(),
			this.width / 2, this.height - 74, 0xFFE0E0E0);

		// trzymane jedzenie przy kursorze
		if (held != null) {
			g.renderItem(held.stack(), mouseX - 8, mouseY - 8);
		}
	}

	private void drawPanel(GuiGraphics g) {
		int px = panelX();
		g.fill(px, PANEL_Y, px + PANEL_W, PANEL_Y + PANEL_H, 0xB0000000);
		g.fill(px, PANEL_Y, px + PANEL_W, PANEL_Y + 1, 0xFF8B8B8B);
		g.fill(px, PANEL_Y + PANEL_H - 1, px + PANEL_W, PANEL_Y + PANEL_H, 0xFF3A3A3A);

		PetData d = pet.data;
		g.drawString(this.font, d.name + "  (" + d.petType().displayName().getString() + ")", px + 6, PANEL_Y + 5, 0xFFFFFFFF);

		int y = PANEL_Y + 18;
		int x = px + 6;
		// głód: udka
		for (int i = 0; i < 5; i++) {
			float v = d.hunger / 20f - i;
			String s = v >= 1f ? "hud/food_full" : v >= 0.5f ? "hud/food_half" : "hud/food_empty";
			g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace(s), x + i * 9, y, 9, 9);
		}
		x += 5 * 9 + 10;
		// radość: serca
		for (int i = 0; i < 5; i++) {
			float v = d.happiness / 20f - i;
			g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/heart/container"), x + i * 9, y, 9, 9);
			if (v >= 1f) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/heart/full"), x + i * 9, y, 9, 9);
			} else if (v >= 0.5f) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("hud/heart/half"), x + i * 9, y, 9, 9);
			}
		}
		x += 5 * 9 + 10;
		// energia: pasek
		g.drawString(this.font, "Z", x, y + 1, 0xFFB0C8FF);
		int bx = x + 10;
		int bw = 70;
		g.fill(bx, y + 2, bx + bw, y + 8, 0xFF202020);
		g.fill(bx + 1, y + 3, bx + 1 + Math.round((bw - 2) * d.energy / 100f), y + 7, 0xFF55AAFF);

		g.drawString(this.font, stateText(), px + 6, PANEL_Y + 29, 0xFFAAAAAA);
	}

	private String stateText() {
		return Component.translatable("minepets.state." + pet.state().name().toLowerCase()).getString();
	}

	// --- tacka z jedzeniem ---

	private int trayX() {
		int n = pet.data.petType().foods.size();
		return this.width / 2 - (n * 22) / 2;
	}

	private static final int TRAY_Y = PANEL_Y + PANEL_H + 4;

	private void drawFeedTray(GuiGraphics g, int mouseX, int mouseY) {
		var foods = pet.data.petType().foods;
		int tx = trayX();
		g.fill(tx - 3, TRAY_Y - 3, tx + foods.size() * 22 + 1, TRAY_Y + 23, 0xB0000000);
		for (int i = 0; i < foods.size(); i++) {
			PetFood f = foods.get(i);
			int sx = tx + i * 22;
			boolean hover = mouseX >= sx && mouseX < sx + 20 && mouseY >= TRAY_Y && mouseY < TRAY_Y + 20;
			g.fill(sx, TRAY_Y, sx + 20, TRAY_Y + 20, hover ? 0xFF6F6F6F : 0xFF3C3C3C);
			if (f.favorite()) {
				g.fill(sx, TRAY_Y + 18, sx + 20, TRAY_Y + 20, 0xFFE0A030);
			}
			g.renderItem(f.stack(), sx + 2, TRAY_Y + 2);
			if (hover) {
				ItemStack st = f.stack();
				Component tip = Component.translatable("minepets.food.tooltip", st.getHoverName().getString(),
					f.nutrition(), f.favorite() ? Component.translatable("minepets.food.favorite").getString() : "");
				g.setTooltipForNextFrame(this.font, tip, mouseX, mouseY);
			}
		}
	}

	// ------------------------------------------------------------------
	//  Mysz
	// ------------------------------------------------------------------

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		double mx = event.x();
		double my = event.y();
		int btn = event.button();

		if (feedOpen && held == null && btn == 0) {
			var foods = pet.data.petType().foods;
			int tx = trayX();
			for (int i = 0; i < foods.size(); i++) {
				int sx = tx + i * 22;
				if (mx >= sx && mx < sx + 20 && my >= TRAY_Y && my < TRAY_Y + 20) {
					held = foods.get(i);
					return true;
				}
			}
		}

		if (held != null) {
			if (btn == 0 && pet.hit(mx, my)) {
				if (pet.feed(held)) {
					held = null;
				}
			} else if (btn == 1) {
				held = null;
			}
			return true;
		}

		if (btn == 0 && pet.ballHit(mx, my)) {
			pet.ballGrab(mx, my);
			return true;
		}

		if (pet.hit(mx, my)) {
			if (btn == 0) {
				pet.poke();
				petting = true;
				strokeDist = 0f;
			} else if (btn == 1) {
				pet.pickUp(mx, my);
			}
			return true;
		}

		if (btn == 0 && pet.bedHit(mx, my)) {
			draggingBed = true;
			pet.setBedX(mx);
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (super.mouseDragged(event, dx, dy)) {
			return true;
		}
		if (pet.isHeld() || pet.isBallHeld()) {
			return true;
		}
		if (draggingBed) {
			pet.setBedX(event.x());
			return true;
		}
		if (petting && event.button() == 0 && pet.hit(event.x(), event.y())) {
			strokeDist += (float) (Math.abs(dx) + Math.abs(dy) * 0.5);
			if (strokeDist > 16f) {
				strokeDist = 0f;
				pet.stroke();
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == 1) {
			pet.release();
		}
		if (event.button() == 0) {
			pet.ballRelease();
			draggingBed = false;
		}
		petting = false;
		return super.mouseReleased(event);
	}

	@Override
	public void removed() {
		pet.release();
		pet.screenClosed();
		pet.setPlayMode(false);
		pet.clearLook();
		pet.save();
		super.removed();
	}
}
