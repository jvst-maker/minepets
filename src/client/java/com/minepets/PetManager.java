package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/**
 * Zarządza całą gromadką (1-3 zwierzaków): wspólne rysowanie posłania i daszka, reakcje na świat gry
 * (creeper, obrażenia gracza, noc, deszcz) oraz zapis do pliku.
 */
public final class PetManager {
	public static final int MAX = 3;

	private static final PetManager INSTANCE = new PetManager();

	public static PetManager get() {
		return INSTANCE;
	}

	private final PetData main = PetData.load();
	private final List<PetController> pets = new ArrayList<>();
	private final Random rng = new Random();
	private int selected;

	// manager
	private long lastNanos;
	private int lastW = 400;

	// świat
	private float worldAcc;
	private float lastHealth = -1f;
	private boolean night;
	private boolean raining;
	private float rainAmt;
	private float alertCd;
	private long lastYawnDay = -1;
	private double lastPx;
	private double lastPz;
	private List<LivingEntity> prevCreepers = new ArrayList<>();

	// deszcz
	private static final int DROPS = 70;
	private final float[] dropX = new float[DROPS];
	private final float[] dropY = new float[DROPS];
	private boolean dropsInit;

	private PetManager() {
		pets.add(new PetController(main, 0));
		for (PetData extra : main.extras) {
			if (pets.size() < MAX) {
				pets.add(new PetController(extra, pets.size()));
			}
		}
	}

	// ------------------------------------------------------------------
	//  Dostęp
	// ------------------------------------------------------------------

	public PetData main() {
		return main;
	}

	public List<PetController> pets() {
		return pets;
	}

	public int count() {
		return pets.size();
	}

	public PetController selected() {
		selected = Math.max(0, Math.min(pets.size() - 1, selected));
		return pets.get(selected);
	}

	public int selectedIndex() {
		return Math.max(0, Math.min(pets.size() - 1, selected));
	}

	public void select(PetController p) {
		int i = pets.indexOf(p);
		if (i >= 0) {
			selected = i;
		}
	}

	public void selectIndex(int i) {
		selected = Math.floorMod(i, pets.size());
	}

	public boolean isNight() {
		return night;
	}

	public boolean isRaining() {
		return raining;
	}

	/** Losowy inny zwierzak (do wspólnej zabawy). */
	PetController randomOther(PetController self) {
		if (pets.size() < 2) {
			return null;
		}
		for (int i = 0; i < 6; i++) {
			PetController p = pets.get(rng.nextInt(pets.size()));
			if (p != self) {
				return p;
			}
		}
		return null;
	}

	/** Najwyższy (ostatnio narysowany) zwierzak pod kursorem. */
	public PetController petAt(double mx, double my) {
		for (int i = pets.size() - 1; i >= 0; i--) {
			if (pets.get(i).hit(mx, my)) {
				return pets.get(i);
			}
		}
		return null;
	}

	public boolean anyHeld() {
		for (PetController p : pets) {
			if (p.isHeld()) {
				return true;
			}
		}
		return false;
	}

	public boolean anyBallHeld() {
		for (PetController p : pets) {
			if (p.isBallHeld()) {
				return true;
			}
		}
		return false;
	}

	/** Zmiana liczby zwierzaków (1-3). Nowe dostają gatunek, którego jeszcze nie ma w gromadce. */
	public void setCount(int n) {
		n = Math.max(1, Math.min(MAX, n));
		while (pets.size() < n) {
			PetData d = new PetData();
			PetType[] all = PetType.values();
			PetType pick = all[pets.size() % all.length];
			for (PetType t : all) {
				boolean used = false;
				for (PetController p : pets) {
					if (p.data.petType() == t) {
						used = true;
					}
				}
				if (!used) {
					pick = t;
					break;
				}
			}
			d.type = pick.id;
			d.name = pick.defaultName;
			d.extras = null;
			d.copySharedFrom(main);
			pets.add(new PetController(d, pets.size()));
		}
		while (pets.size() > n) {
			pets.remove(pets.size() - 1);
		}
		selected = Math.min(selected, pets.size() - 1);
	}

	public void toggleVisible() {
		main.visible = !main.visible;
		save();
	}

	public void save() {
		main.extras.clear();
		for (int i = 1; i < pets.size(); i++) {
			PetData d = pets.get(i).data;
			d.extras = null;
			main.extras.add(d);
		}
		main.save();
	}

	// ------------------------------------------------------------------
	//  Klatka i świat
	// ------------------------------------------------------------------

	/** Raz na klatkę: ustawienia wspólne, reakcje na świat i logika każdego zwierzaka. */
	public void tick(int w, int h) {
		lastW = w;
		long now = System.nanoTime();
		if (lastNanos == 0L) {
			lastNanos = now;
		}
		float dt = (now - lastNanos) / 1_000_000_000f;
		if (dt >= 0.002f) {
			lastNanos = now;
			dt = Math.min(dt, 0.1f);
			for (int i = 1; i < pets.size(); i++) {
				pets.get(i).data.copySharedFrom(main);
			}
			main.bowlWater = Math.max(0f, main.bowlWater - dt / 1200f);
			watchWorld(dt);
			updateRain(dt, w, h);
		}
		for (PetController p : pets) {
			p.frame(w, h);
		}
	}

	private void watchWorld(float dt) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			lastHealth = -1f;
			return;
		}
		alertCd -= dt;
		worldAcc += dt;
		if (worldAcc < 0.1f) {
			return;
		}
		worldAcc = 0f;

		var player = mc.player;
		var level = mc.level;
		if (!main.reactions) {
			night = false;
			raining = false;
			lastHealth = player.getHealth();
			prevCreepers.clear();
			return;
		}

		night = level.isDarkOutside();
		raining = level.isRaining();

		// południe (około 6000 ticków dnia): ziewanie raz na dobę
		long dayTime = level.getDayTime();
		long tod = Math.floorMod(dayTime, 24000L);
		long day = Math.floorDiv(dayTime, 24000L);
		if (tod >= 6000L && tod < 6600L && day != lastYawnDay) {
			lastYawnDay = day;
			for (PetController p : pets) {
				p.yawn();
			}
		}

		// obrażenia gracza: zwierzak skamle
		float hp = player.getHealth();
		if (lastHealth >= 0f && hp < lastHealth - 0.01f && hp > 0f) {
			for (PetController p : pets) {
				p.whimper();
			}
		}
		lastHealth = hp;

		// creepery w pobliżu
		List<LivingEntity> cur = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(12.0),
			e -> e.getType() == EntityType.CREEPER);
		boolean near = false;
		for (LivingEntity c : cur) {
			if (!c.isDeadOrDying() && c.distanceToSqr(player) < 64.0) {
				near = true;
			}
		}
		if (near && alertCd <= 0f) {
			alertCd = 20f;
			for (PetController p : pets) {
				p.alert();
			}
		}
		// wybuch: creeper zniknął, choć nie zginął (a gracz się nie teleportował)
		double moved = Math.abs(player.getX() - lastPx) + Math.abs(player.getZ() - lastPz);
		lastPx = player.getX();
		lastPz = player.getZ();
		if (moved < 8.0) {
			boolean boom = false;
			for (LivingEntity old : prevCreepers) {
				if (!cur.contains(old) && old.isRemoved() && !old.isDeadOrDying()) {
					boom = true;
				}
			}
			if (boom) {
				for (PetController p : pets) {
					p.scare(6f);
				}
			}
		}
		prevCreepers = cur;
	}

	// ------------------------------------------------------------------
	//  Miski
	// ------------------------------------------------------------------

	/** Który element: 0 miska z jedzeniem, 1 miska z wodą, -1 nic. */
	public int bowlHit(double mx, double my) {
		PetController p = pets.get(0);
		int c = Math.max(1, Math.round(main.size / 28f));
		float gy = p.groundY();
		for (int k = 0; k < 2; k++) {
			float cx = p.bowlCenter(k);
			if (Math.abs(mx - cx) <= 6 * c + 3 && my >= gy - 9 * c && my <= gy + 4) {
				return k;
			}
		}
		return -1;
	}

	public void refill(int kind) {
		if (kind == 0) {
			main.bowlFood = 1f;
			pets.get(0).playSound("item.bone_meal.use", 1.0f, 0.5f);
		} else if (kind == 1) {
			main.bowlWater = 1f;
			pets.get(0).playSound("item.bucket.empty", 1.2f, 0.5f);
		}
	}

	public int bowlPercent(int kind) {
		return Math.round(100f * (kind == 0 ? main.bowlFood : main.bowlWater));
	}

	// ------------------------------------------------------------------
	//  Basen do kąpieli
	// ------------------------------------------------------------------

	/** Zwierzak, który jest w trybie kąpieli (basen jest widoczny). */
	PetController bathingPet() {
		for (PetController p : pets) {
			if (p.isBathMode()) {
				return p;
			}
		}
		return null;
	}

	private float tubCenter() {
		return Math.max(60f, lastW * 0.5f);
	}

	float tubX(PetController p) {
		return tubCenter();
	}

	// paleta basenu (składany basen dla psów ze zdjęcia, w pixel-arcie)
	private static final int POOL_OUT = 0xFF8EC4F0;
	private static final int POOL_OUT_DARK = 0xFF5E9AD0;
	private static final int POOL_OUTLINE = 0xFF2E5E94;
	private static final int POOL_IN = 0xFF2F5FB0;
	private static final int POOL_IN_SEAM = 0xFF264E96;
	private static final int POOL_RIM = 0xFF3C6EC4;

	private int poolFrontH(PetController b) {
		return Math.max(8, Math.round(b.tubHeight() * 0.55f));
	}

	/** Tył basenu: ciemnoniebieskie wewnętrzne ścianki z przetłoczeniami i obrzeże. */
	private void drawTubBack(GuiGraphics g, int h) {
		PetController b = bathingPet();
		if (b == null) {
			return;
		}
		int cx = Math.round(tubCenter());
		int half = Math.round(b.tubHalfWidth());
		int gy = Math.round(h - main.groundOffset);
		int top = gy - Math.round(b.tubHeight()) - 4;
		// wnętrze
		g.fill(cx - half - 1, top, cx + half + 1, gy, POOL_OUTLINE);
		g.fill(cx - half, top + 1, cx + half, gy, POOL_IN);
		int seg = Math.max(8, (2 * half) / 9);
		for (int x = cx - half + seg; x < cx + half; x += seg) {
			g.fill(x, top + 3, x + 1, gy - poolFrontH(b), POOL_IN_SEAM);
		}
		// górne obrzeże (z zaokrąglonymi rogami)
		g.fill(cx - half + 1, top - 2, cx + half - 1, top + 3, POOL_RIM);
		g.fill(cx - half + 3, top - 3, cx + half - 3, top - 2, POOL_OUTLINE);
		g.fill(cx - half + 1, top - 1, cx + half - 1, top, 0xFF5A8FE0);
	}

	/** Przód basenu: jasnoniebieska ścianka z pionowymi panelami i czarnym korkiem, woda za nią. */
	private void drawTubFront(GuiGraphics g, int h) {
		PetController b = bathingPet();
		if (b == null) {
			return;
		}
		int cx = Math.round(tubCenter());
		int half = Math.round(b.tubHalfWidth());
		int gy = Math.round(h - main.groundOffset);
		int hf = poolFrontH(b);
		int frontTop = gy - hf;
		int waterTop = frontTop - Math.max(5, hf / 2);
		long t = System.nanoTime();

		// woda (półprzezroczysta, zwierzak widać w środku)
		g.fill(cx - half, waterTop, cx + half, frontTop, 0x783F76E4);
		for (int x = cx - half; x < cx + half; x += 4) {
			int wy = waterTop + Math.round((float) Math.sin(t / 3.0e8 + x * 0.35) * 1.2f);
			g.fill(x, wy, Math.min(x + 4, cx + half), wy + 1, 0xCCBFE0FF);
		}
		// piana na wodzie
		float foam = b.foamLevel();
		if (foam > 0.02f) {
			int n = Math.round(foam * 16);
			for (int i = 0; i < n; i++) {
				int fx = cx - half + 3 + (i * 29) % Math.max(1, 2 * half - 8);
				int fy = waterTop - 2 + Math.round((float) Math.sin(t / 2.5e8 + i) * 1.2f);
				g.fill(fx, fy, fx + 4, fy + 4, 0xF0FFFFFF);
				g.fill(fx, fy + 3, fx + 4, fy + 4, 0xFFCFE6FF);
			}
		}

		// ścianka przednia
		g.fill(cx - half - 4, frontTop - 1, cx + half + 4, gy, POOL_OUTLINE);
		g.fill(cx - half - 3, frontTop, cx + half + 3, gy - 1, POOL_OUT);
		g.fill(cx - half - 3, gy - 3, cx + half + 3, gy - 1, POOL_OUT_DARK);
		int seg = Math.max(8, (2 * half + 6) / 8);
		for (int x = cx - half - 3 + seg; x < cx + half + 3; x += seg) {
			g.fill(x, frontTop + 2, x + 1, gy - 1, POOL_OUT_DARK);
			g.fill(x + 1, frontTop + 2, x + 2, gy - 1, 0xFFB4DAF8);
		}
		// ciemnoniebieskie obrzeże na górze ścianki
		g.fill(cx - half - 3, frontTop, cx + half + 3, frontTop + 2, POOL_RIM);
		// czarny korek spustowy
		int px = cx - seg / 2 - 2;
		int py = frontTop + Math.max(3, hf / 2 - 1);
		g.fill(px - 1, py - 1, px + 5, py + 5, 0xFF0B0B0D);
		g.fill(px, py, px + 4, py + 4, 0xFF1D1D21);
		g.fill(px, py, px + 2, py + 1, 0xFF5A5A62);
	}

	// ------------------------------------------------------------------
	//  Daszek i deszcz
	// ------------------------------------------------------------------

	/** Środek daszka: po przeciwnej stronie ekranu niż posłanie. */
	private float canopyCenter(int w) {
		float bed = Math.max(0.05f, Math.min(0.95f, main.bedX));
		return bed < 0.5f ? w * 0.80f : w * 0.20f;
	}

	/** Miejsce zwierzaka pod daszkiem. */
	float shelterX(PetController p) {
		return canopyCenter(Math.max(1, lastW)) + (p.index - (pets.size() - 1) / 2f) * 0.75f * main.size;
	}

	private float canopyHalf() {
		return pets.size() * 0.42f * main.size + 18f;
	}

	private void updateRain(float dt, int w, int h) {
		boolean want = raining && main.reactions;
		rainAmt += (want ? 1f : -1f) * dt;
		rainAmt = Math.max(0f, Math.min(1f, rainAmt));
		if (!dropsInit) {
			dropsInit = true;
			for (int i = 0; i < DROPS; i++) {
				dropX[i] = rng.nextFloat() * w;
				dropY[i] = h - 170f + rng.nextFloat() * 170f;
			}
		}
		if (rainAmt > 0f) {
			float ground = h - main.groundOffset;
			for (int i = 0; i < DROPS; i++) {
				dropY[i] += 360f * dt;
				if (dropY[i] > ground) {
					dropY[i] = h - 170f;
					dropX[i] = rng.nextFloat() * w;
				}
			}
		}
	}

	private float roofTop(int h) {
		return h - main.groundOffset - 0.9f * main.size - 16f;
	}

	private void drawCanopy(GuiGraphics g, int w, int h) {
		if (rainAmt < 0.05f || !main.rainShelter) {
			return;
		}
		int cx = Math.round(canopyCenter(w));
		int half = Math.round(canopyHalf());
		int ground = Math.round(h - main.groundOffset);
		int top = Math.round(roofTop(h));
		int wood = 0xFF8B5A2B;
		int woodDark = 0xFF5B3A1A;
		int woodLight = 0xFFA8733A;
		// słupki
		g.fill(cx - half + 2, top, cx - half + 7, ground, woodLight);
		g.fill(cx - half + 6, top, cx - half + 7, ground, woodDark);
		g.fill(cx + half - 7, top, cx + half - 2, ground, woodLight);
		g.fill(cx + half - 7, top, cx + half - 6, ground, woodDark);
		// dach z desek
		g.fill(cx - half - 6, top - 3, cx + half + 6, top + 9, 0xFF3A2410);
		g.fill(cx - half - 5, top - 2, cx + half + 5, top + 8, wood);
		g.fill(cx - half - 5, top - 2, cx + half + 5, top, woodLight);
		g.fill(cx - half - 5, top + 6, cx + half + 5, top + 8, woodDark);
		for (int x = cx - half - 5 + 8; x < cx + half + 5; x += 10) {
			g.fill(x, top, x + 1, top + 6, woodDark);
		}
	}

	private void drawRain(GuiGraphics g, int w, int h) {
		if (rainAmt < 0.05f) {
			return;
		}
		int n = Math.round(DROPS * rainAmt);
		boolean roof = main.rainShelter;
		float cx = canopyCenter(w);
		float half = canopyHalf() + 6f;
		float top = roofTop(h) - 3f;
		for (int i = 0; i < n; i++) {
			if (roof && Math.abs(dropX[i] - cx) < half && dropY[i] > top) {
				continue;
			}
			int ix = Math.round(dropX[i]);
			int iy = Math.round(dropY[i]);
			g.fill(ix, iy, ix + 1, iy + 5, 0x99A8C8FF);
		}
	}

	// ------------------------------------------------------------------
	//  Rysowanie
	// ------------------------------------------------------------------

	public void renderHud(GuiGraphics g, boolean screenOpen, boolean backLayer) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		if (!main.visible && !screenOpen) {
			return;
		}
		int w = g.guiWidth();
		int h = g.guiHeight();
		tick(w, h);

		if (backLayer) {
			// tylko zwierzaki schowane za paskiem szybkiego dostępu
			for (PetController p : pets) {
				p.renderBody(g, screenOpen, true);
			}
			return;
		}

		drawCanopy(g, w, h);
		if (main.bedEnabled) {
			pets.get(0).drawBed(g, h);
		}
		drawTubBack(g, h);
		for (PetController p : pets) {
			p.renderBody(g, screenOpen, false);
		}
		if (main.bedEnabled) {
			pets.get(0).drawBedFront(g, h);
		}
		drawTubFront(g, h);
		pets.get(0).drawBowls(g, h);
		for (PetController p : pets) {
			p.renderOverlay(g, screenOpen);
		}
		drawRain(g, w, h);

		// znacznik wybranego zwierzaka
		if (screenOpen && pets.size() > 1) {
			PetController sel = selected();
			int mx = Math.round(sel.centerX());
			int my = Math.round(sel.topY()) - 22;
			int col = 0xFFFFE055;
			g.fill(mx - 4, my, mx + 5, my + 1, col);
			g.fill(mx - 3, my + 1, mx + 4, my + 2, col);
			g.fill(mx - 2, my + 2, mx + 3, my + 3, col);
			g.fill(mx - 1, my + 3, mx + 2, my + 4, col);
			g.fill(mx, my + 4, mx + 1, my + 5, col);
		}
	}
}
