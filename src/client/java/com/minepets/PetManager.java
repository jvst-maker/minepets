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

	// paleta basenu (składany basen dla psów w pixel-arcie)
	private static final int POOL_OUTLINE = 0xFF1F4A7E;
	private static final int POOL_OUT_TOP = 0xFFA9D8F8;
	private static final int POOL_OUT_BOT = 0xFF7DB4E6;
	private static final int POOL_SEAM = 0xFF5A94CC;
	private static final int POOL_SEAM_HI = 0xFFC4E4FB;
	private static final int POOL_IN_TOP = 0xFF2A58AE;
	private static final int POOL_IN_BOT = 0xFF1E428A;
	private static final int POOL_IN_SEAM = 0xFF183A7A;
	private static final int POOL_RIM = 0xFF3A6CC8;
	private static final int POOL_RIM_HI = 0xFF6A9CF0;

	private static int hash(int n) {
		n = (n ^ 61) ^ (n >>> 16);
		n *= 9;
		n ^= n >>> 4;
		n *= 0x27d4eb2d;
		n ^= n >>> 15;
		return n;
	}

	private int poolFrontH(PetController b) {
		return Math.max(10, Math.round(b.tubHeight() * 0.55f));
	}

	/** Cień pod basenem (kilka półprzezroczystych rzędów, jak owal). */
	private void drawPoolShadow(GuiGraphics g, int cx, int half, int gy) {
		g.fill(cx - half - 2, gy, cx + half + 2, gy + 2, 0x44000000);
		g.fill(cx - half + 2, gy + 2, cx + half - 2, gy + 3, 0x30000000);
	}

	/** Tył basenu: ciemne wewnętrzne ścianki z pionowymi panelami, gradientem i obrzeżem. */
	private void drawTubBack(GuiGraphics g, int h) {
		PetController b = bathingPet();
		if (b == null) {
			return;
		}
		int cx = Math.round(tubCenter());
		int half = Math.round(b.tubHalfWidth());
		int gy = Math.round(h - main.groundOffset);
		int top = gy - Math.round(b.tubHeight()) - 4;
		drawPoolShadow(g, cx, half, gy);

		// obrys z zaokrąglonymi rogami
		g.fill(cx - half, top, cx + half, gy, POOL_OUTLINE);
		g.fill(cx - half - 1, top + 2, cx + half + 1, gy, POOL_OUTLINE);
		// wnętrze: gradient
		g.fillGradient(cx - half + 1, top + 1, cx + half - 1, gy, POOL_IN_TOP, POOL_IN_BOT);
		// panele (przetłoczenia) i delikatne "plamki" materiału
		int seg = Math.max(8, (2 * half) / 9);
		for (int x = cx - half + seg; x < cx + half - 2; x += seg) {
			g.fill(x, top + 3, x + 1, gy - poolFrontH(b), POOL_IN_SEAM);
			g.fill(x + 1, top + 3, x + 2, gy - poolFrontH(b), 0x22FFFFFF);
		}
		for (int i = 0; i < 26; i++) {
			int hx = hash(i * 7 + 1);
			int sx = cx - half + 2 + Math.floorMod(hx, Math.max(1, 2 * half - 4));
			int sy = top + 4 + Math.floorMod(hx >>> 9, Math.max(1, Math.round(b.tubHeight()) - 6));
			g.fill(sx, sy, sx + 1, sy + 1, (i & 1) == 0 ? 0x18FFFFFF : 0x22000000);
		}
		// górne obrzeże: ciemniejszy pas z jasną krawędzią i zaokrąglonymi końcami
		g.fill(cx - half + 1, top - 2, cx + half - 1, top + 3, POOL_RIM);
		g.fill(cx - half + 3, top - 3, cx + half - 3, top - 2, POOL_OUTLINE);
		g.fill(cx - half + 2, top - 2, cx + half - 2, top - 1, POOL_RIM_HI);
		g.fill(cx - half + 1, top + 2, cx + half - 1, top + 3, POOL_IN_SEAM);
	}

	/** Przód basenu: jasna ścianka z panelami, połyskiem, korkiem; za nią animowana woda z pianą. */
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
		int waterTop = frontTop - Math.max(6, hf / 2);
		long t = System.nanoTime();
		double ts = t / 1.0e9;

		// woda: półprzezroczysta tafla z gradientem
		g.fillGradient(cx - half + 1, waterTop, cx + half - 1, frontTop, 0x6A5C9CF0, 0x8A2F6AD8);
		// fale: dwie linie przesuwające się w przeciwne strony
		for (int x = cx - half + 1; x < cx + half - 1; x += 3) {
			int w1 = waterTop + Math.round((float) Math.sin(ts * 2.4 + x * 0.30) * 1.4f);
			g.fill(x, w1, Math.min(x + 3, cx + half - 1), w1 + 1, 0xDDD6EEFF);
			int w2 = waterTop + 3 + Math.round((float) Math.sin(-ts * 1.7 + x * 0.22) * 1.0f);
			if (w2 < frontTop - 1) {
				g.fill(x, w2, Math.min(x + 3, cx + half - 1), w2 + 1, 0x66FFFFFF);
			}
		}
		// migoczące błyski
		for (int i = 0; i < 6; i++) {
			int hx = hash(i * 13 + 5);
			int sx = cx - half + 3 + Math.floorMod(hx, Math.max(1, 2 * half - 6));
			int sy = waterTop + 2 + Math.floorMod(hx >>> 8, Math.max(1, frontTop - waterTop - 3));
			if (((int) (ts * 3) + i) % 4 == 0) {
				g.fill(sx, sy, sx + 2, sy + 1, 0xCCFFFFFF);
			}
		}
		// piana na wodzie
		float foam = b.foamLevel();
		if (foam > 0.02f) {
			int n = Math.round(foam * 18);
			for (int i = 0; i < n; i++) {
				int fx = cx - half + 3 + Math.floorMod(hash(i * 29 + 3), Math.max(1, 2 * half - 9));
				int fy = waterTop - 3 + Math.round((float) Math.sin(ts * 3 + i) * 1.2f);
				int sz = 3 + (i % 3);
				g.fill(fx, fy, fx + sz, fy + sz, 0xF2FFFFFF);
				g.fill(fx, fy + sz - 1, fx + sz, fy + sz, 0xFFBFDDF5);
				g.fill(fx + 1, fy + 1, fx + 2, fy + 2, 0xFF9CC4EA);
			}
		}

		// ścianka przednia: obrys, gradient, panele z przetłoczeniem i szczotkowana faktura
		g.fill(cx - half - 3, frontTop, cx + half + 3, gy, POOL_OUTLINE);
		g.fill(cx - half - 4, frontTop + 2, cx + half + 4, gy - 1, POOL_OUTLINE);
		g.fillGradient(cx - half - 3, frontTop + 1, cx + half + 3, gy - 1, POOL_OUT_TOP, POOL_OUT_BOT);
		int segs = 8;
		int totalW = 2 * half + 6;
		int seg = Math.max(8, totalW / segs);
		for (int x = cx - half - 3 + seg; x < cx + half + 3 - 2; x += seg) {
			g.fill(x, frontTop + 3, x + 1, gy - 2, POOL_SEAM);
			g.fill(x + 1, frontTop + 3, x + 2, gy - 2, POOL_SEAM_HI);
		}
		for (int i = 0; i < 40; i++) {
			int hx = hash(i * 11 + 9);
			int sx = cx - half - 2 + Math.floorMod(hx, Math.max(1, totalW - 2));
			int sy = frontTop + 3 + Math.floorMod(hx >>> 10, Math.max(1, hf - 5));
			g.fill(sx, sy, sx + 1, sy + 1, (i & 1) == 0 ? 0x30FFFFFF : 0x20356AA6);
		}
		// boczne zaokrąglenie: ciemniejsze końce
		g.fill(cx - half - 3, frontTop + 2, cx - half - 1, gy - 1, 0x33000000);
		g.fill(cx + half + 1, frontTop + 2, cx + half + 3, gy - 1, 0x33000000);
		// dolny cień ścianki
		g.fill(cx - half - 3, gy - 3, cx + half + 3, gy - 1, 0x40204A80);
		// obrzeże na górze ścianki: ciemnoniebieski pas z jasną krawędzią
		g.fill(cx - half - 3, frontTop, cx + half + 3, frontTop + 3, POOL_RIM);
		g.fill(cx - half - 2, frontTop, cx + half + 2, frontTop + 1, POOL_RIM_HI);
		g.fill(cx - half - 3, frontTop + 2, cx + half + 3, frontTop + 3, POOL_IN_SEAM);
		// korek spustowy: czarny z metalowym pierścieniem i połyskiem
		int px = cx - seg / 2 - 3;
		int py = frontTop + Math.max(4, hf / 2 - 1);
		g.fill(px - 2, py - 2, px + 6, py + 6, 0xFF2A2A30);
		g.fill(px - 1, py - 1, px + 5, py + 5, 0xFF707078);
		g.fill(px, py, px + 4, py + 4, 0xFF111114);
		g.fill(px, py, px + 2, py + 1, 0xFF6E6E78);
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
