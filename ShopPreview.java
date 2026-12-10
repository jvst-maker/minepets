package com.minepets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Eksperymentalny podgląd w sklepie: zwierzak (i wybrany przedmiot) rysowany w ramce. */
final class ShopPreview {
	private static LivingEntity ent;
	private static String entKey = "";
	private static Level entLevel;

	private ShopPreview() {
	}

	private static LivingEntity entity(PetType t, int variant) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return null;
		}
		String key = t.id + ":" + variant;
		if (ent == null || entLevel != mc.level || !key.equals(entKey)) {
			LivingEntity e = t.entityType().create(mc.level, EntitySpawnReason.LOAD);
			if (e == null) {
				return null;
			}
			PetPoses.tame(e);
			PetVariants.apply(e, t, variant, mc.level);
			e.setSilent(true);
			e.setId(PetPoses.fakeId());
			ent = e;
			entLevel = mc.level;
			entKey = key;
		}
		PetPoses.setBaby(ent, false);
		PetPoses.apply(ent, false, false);
		return ent;
	}

	/** Rysuje zwierzaka stojącego na linii feet, o wysokości targetH pikseli. */
	static void drawPet(GuiGraphicsExtractor g, PetType t, int variant, float cx, float feet, float targetH, int mouseX, int mouseY) {
		if (t == PetType.HAMSTER) {
			HamsterArt.draw(g, cx, feet, targetH / 0.55f, 1, HamsterArt.Pose.STAND, false, false, HamsterArt.EYES_OPEN,
				false, false, 0f, 0f, variant);
			return;
		}
		LivingEntity e = entity(t, variant);
		if (e == null) {
			return;
		}
		float bbH = Math.max(0.3f, e.getBbHeight());
		float px = Math.min(80f, targetH / bbH);
		float cy = feet - bbH * px / 2f;
		float halfH = (bbH / 2f + 0.7f) * px;
		InventoryScreen.extractEntityInInventoryFollowsMouse(g, Math.round(cx - 1.4f * px), Math.round(cy - halfH),
			Math.round(cx + 1.4f * px), Math.round(cy + halfH), Math.round(px), 0.0f, mouseX, mouseY, e);
	}

	private static int shade(int c, float f) {
		int r = (int) (((c >> 16) & 255) * f);
		int gg = (int) (((c >> 8) & 255) * f);
		int b = (int) ((c & 255) * f);
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	private static int light(int c, float t) {
		int r = (int) (((c >> 16) & 255) + (255 - ((c >> 16) & 255)) * t);
		int gg = (int) (((c >> 8) & 255) + (255 - ((c >> 8) & 255)) * t);
		int b = (int) ((c & 255) + (255 - (c & 255)) * t);
		return 0xFF000000 | (r << 16) | (gg << 8) | b;
	}

	private static void bowls(GuiGraphicsExtractor g, int cx, int gy, int c, int skin) {
		for (int k = 0; k < 2; k++) {
			int bw = 12 * c;
			int x0 = cx + k * (bw + 8) - bw / 2;
			int y0 = gy - 5 * c;
			int col = Skins.bowlColor(skin, k);
			int dark = shade(col, 0.55f);
			g.fill(x0 - 1, y0 + c, x0 + bw + 1, gy, dark);
			g.fill(x0, y0 + c + 1, x0 + bw, gy - 1, col);
			g.fill(x0, y0 + c + 1, x0 + bw, y0 + c + 2, light(col, 0.35f));
			if (k == 0) {
				g.fill(x0 + c, y0 - 2 * c, x0 + bw - c, y0, 0xFF8B5A2B);
			}
			g.fill(x0 - 1, y0 - 1, x0 + bw + 1, y0 + c, dark);
			g.fill(x0 + 1, y0, x0 + bw - 1, y0 + c, k == 0 ? 0xFF8B5A2B : 0xFF3F76E4);
		}
	}

	/** Rysuje całą ramkę podglądu. mode: 0 warianty petów, 1 posłanie, 2 miski, 3 meble. */
	static void draw(GuiGraphicsExtractor g, PetController pc, int bx, int by, int bw, int bh, int mode, PetType shopType,
			int idx, int mouseX, int mouseY) {
		g.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xFF3A3A4A);
		g.fill(bx, by, bx + bw, by + bh, 0xFF14141C);
		int gy = by + bh - 14;
		g.fill(bx, gy, bx + bw, by + bh, 0xFF262633);
		g.fill(bx, gy, bx + bw, gy + 1, 0xFF3C3C4E);
		g.enableScissor(bx, by, bx + bw, by + bh);
		int cx = bx + bw / 2;
		int c = 2;
		PetType cur = pc.data.petType();
		int curVar = pc.data.variant;
		float tall = bh * 0.52f;
		switch (mode) {
			case 0:
				drawPet(g, shopType, idx, cx, gy, tall, mouseX, mouseY);
				break;
			case 1: {
				pc.previewBed(g, cx, gy, c, idx, false);
				drawPet(g, cur, curVar, cx, gy - PetController.previewBedLift(c), tall * 0.85f, mouseX, mouseY);
				pc.previewBed(g, cx, gy, c, idx, true);
				break;
			}
			case 2:
				drawPet(g, cur, curVar, cx - 0.28f * bw, gy, tall * 0.85f, mouseX, mouseY);
				bowls(g, cx + 0.12f > 0 ? cx + Math.round(0.14f * bw) : cx, gy, c, idx);
				break;
			default: {
				if (idx == 0) {
					drawPet(g, cur, curVar, cx - 0.26f * bw, gy, tall * 0.85f, mouseX, mouseY);
					pc.previewFurn(g, 0, cx + 0.2f * bw, gy, c, false);
				} else {
					pc.previewFurn(g, idx, cx, gy, c, false);
					drawPet(g, cur, curVar, cx, gy - (idx == 1 ? 2 : 3) * c, tall * 0.8f, mouseX, mouseY);
					pc.previewFurn(g, idx, cx, gy, c, true);
				}
			}
		}
		g.disableScissor();
	}
}
