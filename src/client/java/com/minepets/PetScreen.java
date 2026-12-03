package com.minepets;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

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

	private final PetManager mgr = PetManager.get();
	private PetController pet = mgr.selected();
	private PetController pettingPet;
	private int settingsPage;
	/** gatunek przeglądany w sklepie */
	private PetType shopType = PetType.CAT;
	/** 0 = warianty petów, 1 = skórki posłania, 2 = skórki misek */
	private int shopMode = 0;
	private static final String[] SHOP_MODES = {"pets", "bed", "bowl"};
	/** wybrana kategoria przycisków: 0 Zabawy, 1 Opieka (pamiętana między otwarciami) */
	private static int category;
	private boolean spongeHeld;
	/** ikony przycisków: etykieta (ta sama instancja co w przycisku) -> przedmiot z gry */
	private final Map<Component, Item> iconMap = new IdentityHashMap<>();
	private final Map<Item, ItemStack> iconStacks = new IdentityHashMap<>();
	private boolean lmbDown;
	private long lastMoveNanos;
	private long lastRenderNanos;
	private final ItemStack spongeStack = new ItemStack(Items.SPONGE);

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
	private static final int PANEL_H = 120;

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Etykieta z miejscem po lewej na ikonę (przedmiot z gry, jak w menu opcji). */
	private Component lbl(Item icon, Component label) {
		Component c = Component.literal("   ").append(label);
		iconMap.put(c, icon);
		return c;
	}

	private void drawIcons(GuiGraphics g) {
		for (var w : this.children()) {
			if (w instanceof Button b && b.visible) {
				Item it = iconMap.get(b.getMessage());
				if (it != null) {
					ItemStack st = iconStacks.computeIfAbsent(it, i -> i == Items.POTION
						? PotionContents.createItemStack(Items.POTION, Potions.WATER) : new ItemStack(i));
					g.renderItem(st, b.getX() + 3, b.getY() + 2);
				}
			}
		}
	}

	@Override
	protected void init() {
		iconMap.clear();
		pet = mgr.selected();
		int px = panelX();
		int bw = 80;
		int gap = 4;
		int x0 = px + 4;
		int row1 = PANEL_Y + 46;
		int row2 = PANEL_Y + 70;
		int row3 = PANEL_Y + 94;

		// rząd 1: kategorie (Zabawy / Opieka) oraz Ustawienia i Zamknij
		Component actBase = Component.translatable("minepets.cat.activities");
		Component careBase = Component.translatable("minepets.cat.care");
		if (category == 0) {
			actBase = Component.literal("> ").append(actBase);
		} else {
			careBase = Component.literal("> ").append(careBase);
		}
		addRenderableWidget(Button.builder(lbl(Items.FISHING_ROD, actBase), b -> {
			category = 0;
			rebuildWidgets();
		}).bounds(x0, row1, bw, 20).build());

		addRenderableWidget(Button.builder(lbl(Items.GOLDEN_CARROT, careBase), b -> {
			category = 1;
			rebuildWidgets();
		}).bounds(x0 + (bw + gap), row1, bw, 20).build());

		addRenderableWidget(Button.builder(lbl(Items.COMPARATOR, Component.translatable("minepets.button.settings")), b -> {
			settingsOpen = !settingsOpen;
			rebuildWidgets();
		}).bounds(x0 + 2 * (bw + gap), row1, bw, 20).build());

		addRenderableWidget(Button.builder(lbl(Items.BARRIER, Component.translatable("minepets.button.close")), b -> onClose())
			.bounds(x0 + 3 * (bw + gap), row1, bw, 20).build());

		if (category == 0) {
			// Zabawy: zabawa, zabawka, laser, chowany
			addRenderableWidget(Button.builder(lbl(Items.BOWL, modeLabel("cups", pet.isCupsMode())), b -> {
				pet.setCupsMode(!pet.isCupsMode());
				rebuildWidgets();
			}).bounds(x0, row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(toyIcon(), toyLabel()), b -> {
				pet.setFetchMode(!pet.isFetchMode());
				rebuildWidgets();
			}).bounds(x0 + (bw + gap), row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.REDSTONE_TORCH, modeLabel("laser", pet.isLaserMode())), b -> {
				pet.setLaserMode(!pet.isLaserMode());
				rebuildWidgets();
			}).bounds(x0 + 2 * (bw + gap), row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.SPYGLASS, modeLabel("hide", pet.isHideMode())), b -> {
				pet.setHideMode(!pet.isHideMode());
				rebuildWidgets();
			}).bounds(x0 + 3 * (bw + gap), row2, bw, 20).build());
		} else {
			// Opieka: karmienie, spanie, kąpiel, gąbka + miski
			addRenderableWidget(Button.builder(lbl(Items.COOKED_BEEF, Component.translatable("minepets.button.feed")), b -> {
				feedOpen = !feedOpen;
				held = null;
			}).bounds(x0, row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.RED_BED, Component.translatable("minepets.button.sleep")), b -> pet.toggleSleep())
				.bounds(x0 + (bw + gap), row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.WATER_BUCKET, modeLabel("bath", pet.isBathMode())), b -> {
				pet.setBathMode(!pet.isBathMode());
				rebuildWidgets();
			}).bounds(x0 + 2 * (bw + gap), row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.SPONGE, modeLabel("sponge", spongeHeld)), b -> {
				spongeHeld = !spongeHeld;
				held = null;
				if (spongeHeld && !pet.isBathMode()) {
					pet.setBathMode(true);
				}
				rebuildWidgets();
			}).bounds(x0 + 3 * (bw + gap), row2, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.BONE, Component.translatable("minepets.button.bowlfood", mgr.bowlPercent(0))), b -> {
				mgr.refill(0);
				rebuildWidgets();
			}).bounds(x0, row3, bw, 20).build());

			addRenderableWidget(Button.builder(lbl(Items.POTION, Component.translatable("minepets.button.bowlwater", mgr.bowlPercent(1))), b -> {
				mgr.refill(1);
				rebuildWidgets();
			}).bounds(x0 + (bw + gap), row3, bw, 20).build());
		}

		if (settingsOpen) {
			buildSettings(px);
		}
	}

	/** Ikona zabawki: kość (wilk), kłębek (kot, ocelot), nasiona (papuga), reszta: piłka (kulka śluzu). */
	private Item toyIcon() {
		switch (pet.data.petType()) {
			case WOLF:
				return Items.BONE;
			case CAT:
			case OCELOT:
				return Items.STRING;
			case PARROT:
				return Items.WHEAT_SEEDS;
			default:
				return Items.SLIME_BALL;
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
		int y = PANEL_Y + PANEL_H + 4;
		int colW = 134;
		int lx = px + 2;
		int rx = px + 2 + colW + 6;
		String[] tabs = {"general", "outfit", "pets", "bond", "shop"};
		Item[] tabIcons = {Items.CRAFTING_TABLE, Items.LEATHER_HELMET, Items.NAME_TAG, Items.GOLDEN_APPLE, Items.EMERALD};
		int tw = 64;
		for (int i = 0; i < 5; i++) {
			final int page = i;
			Component base = Component.translatable("minepets.tab." + tabs[i]);
			if (i == settingsPage) {
				base = Component.literal("> ").append(base);
			}
			Component label = lbl(tabIcons[i], base);
			addRenderableWidget(Button.builder(label, b -> {
				settingsPage = page;
				rebuildWidgets();
			}).bounds(lx + i * (tw + 4), y, tw, 20).build());
		}
		y += 24;
		if (settingsPage == 0) {
			buildGeneral(lx, rx, y, colW);
		} else if (settingsPage == 1) {
			buildOutfit(lx, rx, y, colW);
		} else if (settingsPage == 3) {
			buildBond(lx, rx, y, colW);
		} else if (settingsPage == 4) {
			buildShop(lx, rx, y, colW);
		} else {
			buildPets(lx, rx, y, colW);
		}
	}

	private void buildGeneral(int lx, int rx, int y, int colW) {
		PetData d = mgr.main();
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

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.reactions", d.reactions), b -> {
			d.reactions = !d.reactions;
			b.setMessage(toggleLabel("minepets.setting.reactions", d.reactions));
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.rainshelter", d.rainShelter), b -> {
			d.rainShelter = !d.rainShelter;
			b.setMessage(toggleLabel("minepets.setting.rainshelter", d.rainShelter));
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.autoeat", d.autoEat), b -> {
			d.autoEat = !d.autoEat;
			b.setMessage(toggleLabel("minepets.setting.autoeat", d.autoEat));
		}).bounds(rx, y, colW, 20).build());
	}

	private int shopCount() {
		return shopMode == 0 ? PetVariants.ids(shopType).length : Skins.ids(shopMode).length;
	}

	private void buildSkinShop(int lx, int rx, int y, int colW) {
		String[] ids = Skins.ids(shopMode);
		PetData m = mgr.main();
		final int mode = shopMode;
		for (int i = 0; i < ids.length; i++) {
			final int idx = i;
			int bx = (i % 2 == 0) ? lx : rx;
			int by = y + 24 + (i / 2) * 24;
			Component name = Component.translatable("minepets.skin." + SHOP_MODES[mode] + "." + ids[i]);
			boolean owned = mgr.ownsSkin(mode, i);
			boolean equipped = (mode == 1 ? m.bedSkin : m.bowlSkin) == i;
			Component label;
			if (equipped) {
				label = Component.literal("> ").append(name);
			} else if (owned) {
				label = name;
			} else {
				label = Component.translatable("minepets.shop.buy", name, Skins.price(mode, i));
			}
			addRenderableWidget(Button.builder(label, b -> {
				if (!mgr.ownsSkin(mode, idx)) {
					if (!mgr.buySkin(mode, idx)) {
						pet.shout(Component.translatable("minepets.say.nocoins"));
						return;
					}
					pet.shout(Component.translatable("minepets.say.bought", name));
				}
				if (mode == 1) {
					m.bedSkin = idx;
				} else {
					m.bowlSkin = idx;
				}
				mgr.save();
				rebuildWidgets();
			}).bounds(bx, by, colW, 20).build());
		}
	}

	private void buildShop(int lx, int rx, int y, int colW) {
		addRenderableWidget(Button.builder(Component.translatable("minepets.shop.mode",
			Component.translatable("minepets.shop.mode." + SHOP_MODES[shopMode])), b -> {
			shopMode = (shopMode + 1) % 3;
			rebuildWidgets();
		}).bounds(lx, y, colW, 20).build());
		if (shopMode != 0) {
			buildSkinShop(lx, rx, y, colW);
			return;
		}
		addRenderableWidget(Button.builder(Component.translatable("minepets.shop.species",
			Component.translatable("entity.minecraft." + shopType.id)), b -> {
			PetType[] all = PetType.values();
			PetType t = shopType;
			for (int i = 1; i <= all.length; i++) {
				PetType c = all[(shopType.ordinal() + i) % all.length];
				if (PetVariants.has(c)) {
					t = c;
					break;
				}
			}
			shopType = t;
			rebuildWidgets();
		}).bounds(rx, y, colW, 20).build());

		String[] ids = PetVariants.ids(shopType);
		for (int i = 0; i < ids.length; i++) {
			final int idx = i;
			int bx = (i % 2 == 0) ? lx : rx;
			int by = y + 24 + (i / 2) * 24;
			Component name = Component.translatable("minepets.variant." + shopType.id + "." + ids[i]);
			boolean owned = mgr.owns(shopType, i);
			boolean equipped = pet.data.petType() == shopType && pet.data.variant == i;
			Component label;
			if (equipped) {
				label = Component.literal("> ").append(name);
			} else if (owned) {
				label = name;
			} else {
				label = Component.translatable("minepets.shop.buy", name, PetManager.price(shopType, i));
			}
			addRenderableWidget(Button.builder(label, b -> {
				PetData d = pet.data;
				if (!mgr.owns(shopType, idx)) {
					if (!mgr.buy(shopType, idx)) {
						pet.shout(Component.translatable("minepets.say.nocoins"));
						return;
					}
					pet.shout(Component.translatable("minepets.say.bought", name));
				}
				if (d.petType() == shopType) {
					d.variant = idx;
					pet.refreshEntity();
				}
				rebuildWidgets();
			}).bounds(bx, by, colW, 20).build());
		}
	}

	private void buildBond(int lx, int rx, int y, int colW) {
		PetData g = mgr.main();
		PetData d = pet.data;
		addRenderableWidget(Button.builder(toggleLabel("minepets.setting.bond", g.bondEnabled), b -> {
			g.bondEnabled = !g.bondEnabled;
			rebuildWidgets();
		}).bounds(lx, y, colW, 20).build());

		Button nameBtn = Button.builder(Component.translatable("minepets.bond.rename", Bond.names(d).size() - 1), b -> {
			d.name = Bond.nextName(d);
			rebuildWidgets();
		}).bounds(rx, y, colW, 20).build();
		addRenderableWidget(nameBtn);
		y += 24;

		boolean jumpOk = Bond.ok(d, Bond.JUMP_REQ);
		Button jump = Button.builder(jumpOk ? Component.translatable("minepets.trick.jump")
			: Component.translatable("minepets.bond.locked", Bond.JUMP_REQ), b -> pet.doTrick(1))
			.bounds(lx, y, colW, 20).build();
		jump.active = jumpOk;
		addRenderableWidget(jump);

		boolean danceOk = Bond.ok(d, Bond.DANCE_REQ);
		Button dance = Button.builder(danceOk ? Component.translatable("minepets.trick.dance")
			: Component.translatable("minepets.bond.locked", Bond.DANCE_REQ), b -> pet.doTrick(2))
			.bounds(rx, y, colW, 20).build();
		dance.active = danceOk;
		addRenderableWidget(dance);
	}

	/** Pasek poziomu więzi pod przyciskami karty "Więź". */
	/** Postęp odblokowywania kolejnych gatunków (poziom 10 poprzedników). */
	private void drawUnlockInfo(GuiGraphics g) {
		int px = panelX();
		int y = PANEL_Y + PANEL_H + 4 + 24 + 72 + 4;
		PetType next = mgr.nextLocked();
		if (!Bond.enabled()) {
			g.drawString(this.font, Component.translatable("minepets.pets.bondoff").getString(), px + 6, y, 0xFFAAAAAA);
			return;
		}
		if (next == null) {
			g.drawString(this.font, Component.translatable("minepets.pets.all").getString(), px + 6, y, 0xFF8CF08C);
			return;
		}
		g.drawString(this.font, Component.translatable("minepets.pets.next", next.displayName()).getString(),
			px + 6, y, 0xFFFFE066);
		StringBuilder sb = new StringBuilder();
		for (PetType r : next.prerequisites()) {
			if (sb.length() > 0) {
				sb.append("   ");
			}
			sb.append(r.displayName().getString()).append(' ').append(mgr.speciesLevel(r)).append('/').append(Bond.MAX);
		}
		g.drawString(this.font, Component.translatable("minepets.pets.need", Bond.MAX).getString(), px + 6, y + 12, 0xFFE0E0A0);
		g.drawString(this.font, sb.toString(), px + 6, y + 23, 0xFFFFFFFF);
	}

	private void drawBondInfo(GuiGraphics g) {
		PetData d = pet.data;
		int px = panelX();
		int y = PANEL_Y + PANEL_H + 4 + 24 + 48 + 4;
		if (!Bond.enabled()) {
			g.drawString(this.font, Component.translatable("minepets.bond.off").getString(), px + 6, y, 0xFFAAAAAA);
			return;
		}
		int lvl = Bond.levelOf(d);
		g.drawString(this.font, Component.translatable("minepets.bond.level", lvl, Bond.MAX).getString(), px + 6, y, 0xFFFFFFFF);
		float lo = Bond.xpFor(lvl);
		float hi = Bond.xpFor(Math.min(Bond.MAX, lvl + 1));
		float frac = lvl >= Bond.MAX ? 1f : (d.bondXp - lo) / Math.max(1f, hi - lo);
		String pts = Component.translatable("minepets.bond.points", Math.round(d.bondXp),
			lvl >= Bond.MAX ? "MAX" : String.valueOf(Math.round(hi))).getString();
		g.drawString(this.font, pts, px + 150, y, 0xFFB8B8C8);
		int bw = 200;
		Ui.bar(g, px + 6, y + 12, bw, 6, frac, 0xFFFF8FC0, 0xFFC03070);
		for (int l = lvl + 1; l <= Bond.MAX; l++) {
			String key = "minepets.unlock." + l;
			String text = Component.translatable(key).getString();
			if (!text.equals(key)) {
				g.drawString(this.font, Component.translatable("minepets.bond.next", l, text).getString(), px + 6, y + 22, 0xFFE0E0A0);
				break;
			}
		}
	}

	private Component dyeName(int idx) {
		return idx < 0 ? Component.translatable("minepets.outfit.none")
			: Component.translatable("minepets.dye." + PetController.DYE_KEYS[Math.floorMod(idx, PetController.DYE.length)]);
	}

	private int nextDye(int idx) {
		return idx + 1 >= PetController.DYE.length ? -1 : idx + 1;
	}

	private Component hatName(int hat) {
		return Component.translatable(hat <= 0 ? "minepets.outfit.none" : "minepets.hat." + hat);
	}

	private void buildOutfit(int lx, int rx, int y, int colW) {
		addRenderableWidget(Button.builder(Component.translatable("minepets.outfit.open", pet.data.name), b -> {
			if (this.minecraft != null) {
				this.minecraft.setScreen(new OutfitScreen());
			}
		}).bounds(lx, y, 2 * colW + 6, 20).build());
	}

	private void buildPets(int lx, int rx, int y, int colW) {
		PetData d = pet.data;
		EditBox nameBox = new EditBox(this.font, lx, y, colW, 20, Component.translatable("minepets.setting.name"));
		nameBox.setMaxLength(16);
		nameBox.setValue(d.name);
		nameBox.setResponder(s -> d.name = s.isBlank() ? d.petType().defaultName : s);
		addRenderableWidget(nameBox);

		addRenderableWidget(Button.builder(typeLabel(), b -> {
			PetType prev = d.petType();
			d.type = prev.nextUnlocked().id;
			pet.typeChanged(prev);
			rebuildWidgets();
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		addRenderableWidget(Button.builder(Component.translatable("minepets.setting.count", mgr.count()), b -> {
			int n = mgr.count() % PetManager.MAX + 1;
			mgr.setCount(n);
			pet = mgr.selected();
			rebuildWidgets();
		}).bounds(lx, y, colW, 20).build());

		addRenderableWidget(Button.builder(Component.translatable("minepets.setting.selected",
			mgr.selectedIndex() + 1, mgr.count()), b -> {
			mgr.selectIndex(mgr.selectedIndex() + 1);
			pet = mgr.selected();
			rebuildWidgets();
		}).bounds(rx, y, colW, 20).build());
		y += 24;

		Button babyBtn = Button.builder(toggleLabel("minepets.setting.baby", d.baby && d.petType().hasBaby()), b -> {
			d.baby = !d.baby;
			b.setMessage(toggleLabel("minepets.setting.baby", d.baby));
		}).bounds(lx, y, colW, 20).build();
		babyBtn.active = d.petType().hasBaby();
		addRenderableWidget(babyBtn);

		Button varBtn = Button.builder(variantLabel(), b -> {
			d.variant = mgr.nextOwned(d.petType(), d.variant);
			pet.refreshEntity();
			b.setMessage(variantLabel());
		}).bounds(rx, y, colW, 20).build();
		varBtn.active = PetVariants.has(d.petType()) && mgr.nextOwned(d.petType(), d.variant) != d.variant;
		addRenderableWidget(varBtn);
	}

	private Component variantLabel() {
		PetType t = pet.data.petType();
		return Component.translatable("minepets.setting.variant",
			Component.translatable("minepets.variant." + t.id + "." + PetVariants.id(t, pet.data.variant)));
	}

	private Component typeLabel() {
		return Component.translatable("minepets.setting.type", pet.data.petType().displayName());
	}

	private Component sizeLabel() {
		return lbl(Items.PUFFERFISH, Component.translatable("minepets.setting.size", mgr.main().size));
	}

	private Component positionLabel() {
		int off = mgr.main().groundOffset;
		String key = off == 0 ? "minepets.pos.bottom" : off <= 22 ? "minepets.pos.hotbar" : "minepets.pos.status";
		return Component.translatable("minepets.setting.position", Component.translatable(key));
	}

	private static final String[] COLOR_KEYS = {"green", "yellow", "blue", "red", "orange"};

	private Component bedColorLabel() {
		int c = Math.floorMod(mgr.main().bedColor, COLOR_KEYS.length);
		return Component.translatable("minepets.setting.bedcolor", Component.translatable("minepets.color." + COLOR_KEYS[c]));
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
		for (PetController p : mgr.pets()) {
			p.setLook(mouseX, mouseY);
			if (p.isBallHeld()) {
				p.ballTarget(mouseX, mouseY);
			}
		}
		mgr.tick(g.guiWidth(), g.guiHeight());
		for (PetController p : mgr.pets()) {
			if (p.isHeld()) {
				p.moveHeld(mouseX, mouseY);
			}
		}

		// szorowanie gąbką: liczy się tylko czas, gdy mysz faktycznie się rusza po zwierzaku
		long now = System.nanoTime();
		float frameDt = lastRenderNanos == 0L ? 0f : Math.min(0.1f, (now - lastRenderNanos) / 1_000_000_000f);
		lastRenderNanos = now;
		if (spongeHeld && lmbDown && now - lastMoveNanos < 250_000_000L) {
			PetController target = mgr.petAt(mouseX, mouseY);
			if (target != null && target.isBathing()) {
				target.scrubTick(frameDt);
			}
		}

		if (settingsOpen) {
			drawSettingsBg(g);
		}
		drawPanel(g);
		drawAllStatus(g);
		super.render(g, mouseX, mouseY, partialTick);
		drawIcons(g);
		if (settingsOpen && settingsPage == 3) {
			drawBondInfo(g);
		}
		if (settingsOpen && settingsPage == 2) {
			drawUnlockInfo(g);
		}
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
		if (spongeHeld) {
			g.renderItem(spongeStack, mouseX - 8, mouseY - 8);
		}
	}

	private static Item eggFor(PetType t) {
		switch (t) {
			case WOLF:
				return Items.WOLF_SPAWN_EGG;
			case CAT:
				return Items.CAT_SPAWN_EGG;
			case FOX:
				return Items.FOX_SPAWN_EGG;
			case PARROT:
				return Items.PARROT_SPAWN_EGG;
			case OCELOT:
				return Items.OCELOT_SPAWN_EGG;
			case RABBIT:
				return Items.RABBIT_SPAWN_EGG;
			case CHICKEN:
				return Items.CHICKEN_SPAWN_EGG;
			case PIG:
				return Items.PIG_SPAWN_EGG;
			case HAMSTER:
				return Items.PUMPKIN_SEEDS;
			default:
				return Items.AXOLOTL_SPAWN_EGG;
		}
	}

	/** Kolor akcentu paska stanu zależny od tego, co robi zwierzak. */
	private int stateColor() {
		switch (pet.state()) {
			case SLEEP:
			case GO_BED:
			case YAWN:
				return 0xFF6C8CFF;
			case HAPPY:
			case PETTED:
			case BELLY:
			case TRICK:
			case SOCIAL_GO:
			case FLEE:
				return 0xFFFF7FB5;
			case WHIMPER:
			case HIDE_GO:
			case HIDING:
				return 0xFFFF6060;
			case BATH_GO:
			case BATH:
			case POOL_IN:
			case POOL_OUT:
			case SHAKE:
				return 0xFF55DDF0;
			case EAT:
			case BOWL_GO:
			case BOWL:
				return 0xFFFFB040;
			default:
				return 0xFF7FE060;
		}
	}

	private int settingsHeight() {
		int[] rows = {5, 1, 3, 2, 1 + (shopCount() + 1) / 2};
		return 32 + rows[Math.max(0, Math.min(4, settingsPage))] * 24 + (settingsPage == 3 ? 52 : 0) + (settingsPage == 2 ? 36 : 0);
	}

	private void drawSettingsBg(GuiGraphics g) {
		int px = panelX();
		int y0 = PANEL_Y + PANEL_H;
		Ui.frame(g, px, y0, px + PANEL_W, y0 + settingsHeight());
	}

	private void drawPanel(GuiGraphics g) {
		int px = panelX();
		Ui.frame(g, px, PANEL_Y, px + PANEL_W, PANEL_Y + PANEL_H);

		PetData d = pet.data;

		// nagłówek: jajko gatunku, imię, gatunek i poziom więzi
		g.renderItem(new ItemStack(eggFor(d.petType())), px + 6, PANEL_Y + 4);
		g.drawString(this.font, d.name, px + 26, PANEL_Y + 5, 0xFFFFE066);
		int nameW = this.font.width(d.name);
		g.drawString(this.font, d.petType().displayName().getString(), px + 26 + nameW + 6, PANEL_Y + 5, 0xFF9A9AA8);
		// monety: ikonka i stan portfela obok paska doświadczenia
		String coinTxt = mgr.coins() + " / " + PetManager.MAX_COINS;
		int coinRight = Bond.enabled() ? px + PANEL_W - 96 - this.font.width(String.valueOf(Bond.levelOf(d))) - 14 : px + PANEL_W - 8;
		int coinX = coinRight - this.font.width(coinTxt);
		g.drawString(this.font, coinTxt, coinX, PANEL_Y + 5, 0xFFFFD21F);
		g.renderItem(new ItemStack(Items.GOLD_NUGGET), coinX - 17, PANEL_Y + 2);
		if (Bond.enabled()) {
			int lvl = Bond.levelOf(d);
			float lo = Bond.xpFor(lvl);
			float hi = Bond.xpFor(Math.min(Bond.MAX, lvl + 1));
			float frac = lvl >= Bond.MAX ? 1f : (d.bondXp - lo) / Math.max(1f, hi - lo);
			// "poziom" jak pasek doświadczenia w grze: zielona cyfra i cienki pasek
			String lv = String.valueOf(lvl);
			int bx0 = px + PANEL_W - 96;
			g.drawString(this.font, lv, bx0 - this.font.width(lv) - 5, PANEL_Y + 5, 0xFF80FF20);
			Ui.bar(g, bx0, PANEL_Y + 7, 88, 5, frac, 0xFFB8FF60, 0xFF4CAF18);
		}

		int y = PANEL_Y + 18;
		int x = px + 26;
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
		// sen, czystość i zabawa: trzy równe paski w równych odstępach
		String[] names = {Component.translatable("minepets.stat.energy").getString(),
			Component.translatable("minepets.stat.clean").getString(),
			Component.translatable("minepets.stat.fun").getString()};
		float[] vals = {d.energy, d.clean, d.fun};
		int[] cols = {0xFFB0C8FF, 0xFF7FE0C0, 0xFFFFB0D8};
		int[][] grads = {{0xFF7FC4FF, 0xFF2E7FD8}, {0xFF7FF0CC, 0xFF1FB88A}, {0xFFFF9FD0, 0xFFD0457F}};
		for (int i = 0; i < 3; i++) {
			int bx = x + i * 64;
			g.drawString(this.font, names[i], bx, y + 1, cols[i]);
			Ui.bar(g, bx + 14, y + 1, 44, 8, vals[i] / 100f, grads[i][0], grads[i][1]);
		}

		// pasek ze stanem zwierzaka z kolorowym akcentem (np. "Śpi... zzz")
		g.fill(px + 5, PANEL_Y + 30, px + PANEL_W - 5, PANEL_Y + 43, 0xA0000000);
		g.fill(px + 5, PANEL_Y + 30, px + 8, PANEL_Y + 43, stateColor());
		g.drawString(this.font, stateText(), px + 13, PANEL_Y + 33, 0xFFFFFFFF);
		String moodTxt = Component.translatable("minepets.mood.label",
			Component.translatable("minepets.mood." + pet.moodKey())).getString();
		int moodCol = pet.moodKey().equals("lazy") ? 0xFF9FB4FF : pet.moodKey().equals("curious") ? 0xFFFFD21F : 0xFFFF8A50;
		g.drawString(this.font, moodTxt, px + PANEL_W - 13 - this.font.width(moodTxt), PANEL_Y + 33, moodCol);
	}

	/** Osobne statusy (sen, zabawa, czystość) każdego zwierzaka, obok panelu. */
	private void drawAllStatus(GuiGraphics g) {
		var list = mgr.pets();
		if (list.size() < 2) {
			return;
		}
		int w = 112;
		int px = panelX();
		int x;
		if (px >= w + 8) {
			x = px - w - 4;
		} else if (this.width - (px + PANEL_W) >= w + 8) {
			x = px + PANEL_W + 4;
		} else {
			return;
		}
		int h = 6 + list.size() * 40;
		Ui.frame(g, x, PANEL_Y, x + w, PANEL_Y + h);
		String[] names = {Component.translatable("minepets.status.sleep").getString(),
			Component.translatable("minepets.status.fun").getString(),
			Component.translatable("minepets.status.clean").getString()};
		int[] cols = {0xFFB0C8FF, 0xFFFFB0D8, 0xFF7FE0C0};
		int[][] grads = {{0xFF7FC4FF, 0xFF2E7FD8}, {0xFFFF9FD0, 0xFFD0457F}, {0xFF7FF0CC, 0xFF1FB88A}};
		for (int i = 0; i < list.size(); i++) {
			PetData d = list.get(i).data;
			int y = PANEL_Y + 4 + i * 40;
			g.drawString(this.font, d.name, x + 6, y, list.get(i) == pet ? 0xFFFFE066 : 0xFFCFCFD8);
			float[] vals = {d.energy, d.fun, d.clean};
			for (int k = 0; k < 3; k++) {
				int by = y + 11 + k * 9;
				g.drawString(this.font, names[k], x + 6, by, cols[k]);
				Ui.bar(g, x + 52, by + 1, w - 58, 6, vals[k] / 100f, grads[k][0], grads[k][1]);
			}
		}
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
		Ui.frame(g, tx - 5, TRAY_Y - 5, tx + foods.size() * 22 + 3, TRAY_Y + 25);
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

		if (spongeHeld) {
			if (btn == 0) {
				lmbDown = true;
				lastMoveNanos = System.nanoTime();
				PetController target = mgr.petAt(mx, my);
				if (target != null) {
					if (target != pet) {
						mgr.select(target);
						pet = target;
						rebuildWidgets();
					}
					if (!target.isBathMode()) {
						target.setBathMode(true);
					}
				}
			} else if (btn == 1) {
				spongeHeld = false;
				rebuildWidgets();
			}
			return true;
		}

		if (btn == 0 && pet.cupsClick(mx, my)) {
			return true;
		}

		if (btn == 0) {
			int bowl = mgr.bowlHit(mx, my);
			if (bowl >= 0) {
				mgr.refill(bowl);
				rebuildWidgets();
				return true;
			}
		}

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
			PetController target = mgr.petAt(mx, my);
			if (btn == 0 && target != null) {
				if (target != pet) {
					mgr.select(target);
					pet = target;
					rebuildWidgets();
				}
				if (target.feed(held)) {
					held = null;
				}
			} else if (btn == 1) {
				held = null;
			}
			return true;
		}

		if (btn == 0) {
			for (PetController p : mgr.pets()) {
				if (p.ballHit(mx, my)) {
					p.ballGrab(mx, my);
					return true;
				}
			}
		}

		PetController hitPet = mgr.petAt(mx, my);
		if (hitPet != null) {
			if (hitPet != pet) {
				mgr.select(hitPet);
				pet = hitPet;
				rebuildWidgets();
			}
			if (btn == 0) {
				hitPet.poke();
				petting = true;
				pettingPet = hitPet;
				strokeDist = 0f;
			} else if (btn == 1) {
				hitPet.pickUp(mx, my);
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
		if (spongeHeld && lmbDown) {
			lastMoveNanos = System.nanoTime();
			return true;
		}
		if (mgr.anyHeld() || mgr.anyBallHeld()) {
			return true;
		}
		if (draggingBed) {
			pet.setBedX(event.x());
			return true;
		}
		if (petting && pettingPet != null && event.button() == 0 && pettingPet.hit(event.x(), event.y())) {
			strokeDist += (float) (Math.abs(dx) + Math.abs(dy) * 0.5);
			if (strokeDist > 9f) {
				strokeDist = 0f;
				pettingPet.stroke();
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		for (PetController p : mgr.pets()) {
			if (event.button() == 1) {
				p.release();
			}
			if (event.button() == 0) {
				p.ballRelease();
			}
		}
		if (event.button() == 0) {
			draggingBed = false;
			lmbDown = false;
		}
		petting = false;
		pettingPet = null;
		return super.mouseReleased(event);
	}

	@Override
	public void removed() {
		for (PetController p : mgr.pets()) {
			p.release();
			p.screenClosed();
			p.setPlayMode(false);
			p.clearLook();
		}
		mgr.save();
		super.removed();
	}
}
