package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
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
		grandfather();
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
			PetType pick = PetType.WOLF;
			for (PetType t : all) {
				if (!unlocked(t)) {
					continue;
				}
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
			d.bondXp = main.speciesXp.getOrDefault(pick.id, 0f);
			d.extras = null;
			d.copySharedFrom(main);
			pets.add(new PetController(d, pets.size()));
		}
		while (pets.size() > n) {
			pets.remove(pets.size() - 1);
		}
		selected = Math.min(selected, pets.size() - 1);
	}

	// ------------------------------------------------------------------
	//  Odblokowywanie gatunków poziomami więzi
	// ------------------------------------------------------------------

	/** Najwyższy xp więzi tego gatunku (zapamiętany + aktualnie trzymany przez zwierzaki). */
	public float speciesXp(PetType t) {
		Float saved = main.speciesXp.get(t.id);
		float best = saved == null ? 0f : saved;
		for (PetController p : pets) {
			if (p.data.petType() == t) {
				best = Math.max(best, p.data.bondXp);
			}
		}
		return best;
	}

	public int speciesLevel(PetType t) {
		return Bond.level(speciesXp(t));
	}

	/** Gdy więź jest wyłączona, wszystko jest odblokowane. */
	public boolean unlocked(PetType t) {
		return t.starter() || (Build.BOND_TOGGLE && !main.bondEnabled) || main.unlocked.contains(t.id);
	}

	/** Czy spełniono wymagania (poziom 10 wszystkich poprzedników). */
	private boolean requirementsMet(PetType t) {
		for (PetType p : t.prerequisites()) {
			if (speciesLevel(p) < Bond.MAX) {
				return false;
			}
		}
		return true;
	}

	/** Następny zablokowany gatunek w kolejności (null, gdy wszystko odblokowane). */
	public PetType nextLocked() {
		for (PetType t : PetType.CHAIN) {
			if (!unlocked(t)) {
				return t;
			}
		}
		return null;
	}

	/** Sprawdza, czy coś się odblokowało. Zwraca nowo odblokowany gatunek albo null. */
	public PetType checkUnlocks() {
		PetType got = null;
		for (PetType t : PetType.CHAIN) {
			if (!main.unlocked.contains(t.id)) {
				if (requirementsMet(t)) {
					main.unlocked.add(t.id);
					got = t;
				} else {
					break;
				}
			}
		}
		if (got != null) {
			save();
		}
		return got;
	}

	/** Zapisuje xp gatunku (przy zmianie gatunku zwierzaka i po zdobyciu xp). */
	public void rememberXp(PetData d) {
		float old = main.speciesXp.getOrDefault(d.petType().id, 0f);
		if (d.bondXp > old) {
			main.speciesXp.put(d.petType().id, d.bondXp);
		}
	}

	/** Zapisane z poprzednich wersji: gatunki w użyciu zostają odblokowane (razem z poprzednikami). */
	private void grandfather() {
		for (PetController p : pets) {
			PetType t = p.data.petType();
			rememberXp(p.data);
			for (int i = 0; i < PetType.CHAIN.length; i++) {
				if (PetType.CHAIN[i] == t) {
					for (int j = 0; j <= i; j++) {
						if (!main.unlocked.contains(PetType.CHAIN[j].id)) {
							main.unlocked.add(PetType.CHAIN[j].id);
						}
					}
				}
			}
		}
		checkUnlocks();
	}

	// ------------------------------------------------------------------
	//  Sklep: warianty (skiny) za monety zdobywane za opiekę
	// ------------------------------------------------------------------

	public int coins() {
		return main.coins;
	}

	/** Największa liczba monet, jaką można mieć (nadwyżka przepada). */
	public static final int MAX_COINS = 2000;

	public static int price(PetType t, int idx) {
		return PetVariants.price(t, idx);
	}

	public boolean owns(PetType t, int idx) {
		return idx <= 0 || main.ownedVariants.contains(t.id + ":" + PetVariants.id(t, idx));
	}

	/** Czy dzisiejsza nagroda dzienna czeka na odebranie. */
	public boolean dailyAvailable() {
		return main.lastDailyDay != java.time.LocalDate.now().toEpochDay();
	}

	/** Seria, jaką będzie miał gracz po odebraniu nagrody (dziś, albo jutro, jeśli dziś już odebrana). */
	public int dailyNextStreak() {
		long today = java.time.LocalDate.now().toEpochDay();
		if (main.lastDailyDay == today) {
			return main.dailyStreak + 1;
		}
		return main.lastDailyDay == today - 1 ? main.dailyStreak + 1 : 1;
	}

	/** Nagroda za dany dzień serii: 30 monet, +15 za każdy dzień (max 120 od 7. dnia). */
	public static int dailyReward(int streak) {
		return 30 + 15 * (Math.min(Math.max(streak, 1), 7) - 1);
	}

	/** Odbiera nagrodę dzienną (przycisk przy monetach). */
	public void claimDaily() {
		if (!dailyAvailable()) {
			return;
		}
		main.dailyStreak = dailyNextStreak();
		main.lastDailyDay = java.time.LocalDate.now().toEpochDay();
		int got = addCoins(dailyReward(main.dailyStreak));
		// nagrody za serię dni: wyjątkowe skórki, których nie da się kupić
		int[][] milestones = {{7, 2, 6}, {30, 1, 7}, {100, 1, 8}};
		net.minecraft.network.chat.Component unlockedMsg = null;
		for (int[] m : milestones) {
			String key = (m[1] == 1 ? "bed:" : "bowl:") + Skins.ids(m[1])[m[2]];
			if (main.dailyStreak >= m[0] && !main.ownedSkins.contains(key)) {
				main.ownedSkins.add(key);
				unlockedMsg = Tr.t("minepets.say.streakunlock",
					Tr.t("minepets.skin." + (m[1] == 1 ? "bed." : "bowl.") + Skins.ids(m[1])[m[2]]));
			}
		}
		save();
		if (unlockedMsg != null) {
			selected().shout(unlockedMsg);
		} else {
			selected().shout(Tr.t("minepets.say.daily", got, main.dailyStreak));
		}
	}

	public boolean ownsFurn(int i) {
		return main.ownedSkins.contains("furn:" + Skins.FURN[i]);
	}

	public boolean buyFurn(int i) {
		int p = Skins.FURN_PRICE[i];
		if (ownsFurn(i) || main.coins < p) {
			return false;
		}
		main.coins -= p;
		main.ownedSkins.add("furn:" + Skins.FURN[i]);
		main.furnOn |= 1 << i;
		save();
		return true;
	}

	public boolean ownsSkin(int mode, int idx) {
		return idx <= 0 || main.ownedSkins.contains((mode == 1 ? "bed:" : "bowl:") + Skins.ids(mode)[idx]);
	}

	public boolean buySkin(int mode, int idx) {
		int p = Skins.price(mode, idx);
		if (ownsSkin(mode, idx) || main.coins < p) {
			return false;
		}
		main.coins -= p;
		main.ownedSkins.add((mode == 1 ? "bed:" : "bowl:") + Skins.ids(mode)[idx]);
		save();
		return true;
	}

	/** Kupuje wariant. Zwraca true, gdy się udało. */
	public boolean buy(PetType t, int idx) {
		int p = price(t, idx);
		if (owns(t, idx) || main.coins < p) {
			return false;
		}
		main.coins -= p;
		main.ownedVariants.add(t.id + ":" + PetVariants.id(t, idx));
		save();
		return true;
	}

	/** Następny kupiony wariant (do przełączania w Pets). */
	public int nextOwned(PetType t, int cur) {
		int n = PetVariants.ids(t).length;
		for (int i = 1; i <= n; i++) {
			int idx = (cur + i) % n;
			if (owns(t, idx)) {
				return idx;
			}
		}
		return cur;
	}

	/** Dodaje monety (ułamki się sumują). Zwraca liczbę dodanych pełnych monet. */
	public int addCoins(float amount) {
		if (main.coins >= MAX_COINS) {
			main.coinFrac = 0f;
			return 0;
		}
		main.coinFrac += amount;
		int whole = (int) Math.floor(main.coinFrac);
		if (whole > 0) {
			main.coinFrac -= whole;
			whole = Math.min(whole, MAX_COINS - main.coins);
			main.coins += whole;
		}
		return whole;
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
			watchWorld(dt);
			scanJukebox(dt);
			if (music) {
				for (PetController p : pets) {
					p.danceToMusic();
				}
			}
			updateRain(dt, w, h);
		}
		for (PetController p : pets) {
			p.frame(w, h);
		}
	}

	private boolean music = false;
	private float musicScan = 0f;

	/** Czy w pobliżu (do 24 bloków) gra płyta w szafie grającej. */
	public boolean musicPlaying() {
		return music;
	}

	private void scanJukebox(float dt) {
		musicScan -= dt;
		if (musicScan > 0f) {
			return;
		}
		musicScan = 1f;
		Minecraft mc = Minecraft.getInstance();
		boolean found = false;
		if (mc.level != null && mc.player != null) {
			int pcx = mc.player.chunkPosition().x();
			int pcz = mc.player.chunkPosition().z();
			double max2 = 24.0 * 24.0;
			outer:
			for (int cx = pcx - 2; cx <= pcx + 2; cx++) {
				for (int cz = pcz - 2; cz <= pcz + 2; cz++) {
					var chunk = mc.level.getChunkSource().getChunkNow(cx, cz);
					if (chunk == null) {
						continue;
					}
					for (var be : chunk.getBlockEntities().values()) {
						if (be instanceof net.minecraft.world.level.block.entity.JukeboxBlockEntity jb && jb.getSongPlayer().isPlaying()
							&& be.getBlockPos().distSqr(mc.player.blockPosition()) <= max2) {
							found = true;
							break outer;
						}
					}
				}
			}
		}
		music = found;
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
		long dayTime = level.getGameTime();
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
			e -> e.getType() == EntityTypes.CREEPER);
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
			if (p.poolActive()) {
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

	// paleta basenu: okrągły składany basen widziany z lekkiej góry (pixel-art)
	private static final int P_RIM = 0xFF4C94D0;
	private static final int P_RIM_HI = 0xFF6AB0E4;
	private static final int P_IN_DARK = 0xFF123A78;
	private static final int P_IN = 0xFF1F5AA6;
	private static final int P_IN_SEAM = 0xFF14407F;
	private static final int P_WALL = 0xFF6FB3D8;
	private static final int P_WALL_LIGHT = 0xFF80C0E2;
	private static final int P_WALL_SIDE = 0xFF5B9DC2;
	private static final int P_WALL_DARK = 0xFF4A86AC;
	private static final int P_SEAM = 0xFF3C84B8;
	private static final int P_EDGE = 0xFF2F6FA0;

	private static int hash(int n) {
		n = (n ^ 61) ^ (n >>> 16);
		n *= 9;
		n ^= n >>> 4;
		n *= 0x27d4eb2d;
		n ^= n >>> 15;
		return n;
	}

	private static int lerpColor(int a, int b, float t) {
		int aa = (a >>> 24) & 255;
		int ar = (a >>> 16) & 255;
		int ag = (a >>> 8) & 255;
		int ab = a & 255;
		int ba = (b >>> 24) & 255;
		int br = (b >>> 16) & 255;
		int bg = (b >>> 8) & 255;
		int bb = b & 255;
		return ((int) (aa + (ba - aa) * t) << 24) | ((int) (ar + (br - ar) * t) << 16)
			| ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	private static float ell(int xi, int half) {
		float f = (xi + 0.5f) / half;
		return (float) Math.sqrt(Math.max(0f, 1f - f * f));
	}

	/** Tył basenu: elipsa wnętrza z panelami, tylne obrzeże i woda z falami, falami kołowymi i pianą. */
	private void drawTubBack(GuiGraphicsExtractor g, int h) {
		PetController b = bathingPet();
		if (b == null) {
			return;
		}
		int cx = Math.round(tubCenter());
		int half = Math.round(b.tubHalfWidth());
		int gy = Math.round(h - main.groundOffset);
		int wh = Math.round(b.tubHeight());
		int ry = b.poolRy();
		int ct = gy - ry - wh;
		int wc = Math.round(b.poolWaterY());
		double ts = System.nanoTime() / 1.0e9;

		// cień przy ziemi: basen styka się z podłożem na całym obwodzie
		g.fill(cx - half - 2, gy, cx + half + 2, gy + 1, 0x38000000);
		g.fill(cx - half, gy + 1, cx + half, gy + 3, 0x22000000);

		for (int xi = -half; xi < half; xi++) {
			float s = ell(xi, half);
			int yBack = ct - Math.round(ry * s);
			int yFront = ct + Math.round(ry * s);
			int x = cx + xi;
			float f = Math.abs((xi + 0.5f) / half);
			// wnętrze: ciemnoniebieskie, ciemniejsze przy brzegach, z pionowymi szwami paneli
			int col = lerpColor(P_IN, P_IN_DARK, Math.min(1f, f * f * 1.1f));
			g.fill(x, yBack, x + 1, yFront + 1, col);
			// tylne obrzeże (jasne, 2 px) z ciemnym obrysem od środka
			g.fill(x, yBack - 2, x + 1, yBack, P_RIM_HI);
			g.fill(x, yBack, x + 1, yBack + 1, P_RIM);
			g.fill(x, yBack + 1, x + 1, yBack + 2, P_IN_DARK);
		}
		// szwy paneli wnętrza (kąty co 22.5 stopnia)
		for (int k = -3; k <= 3; k++) {
			double th = k * Math.PI / 8.0;
			int sx = cx + (int) Math.round(Math.sin(th) * (half - 2));
			float s = ell(sx - cx, half);
			g.fill(sx, ct - Math.round(ry * s) + 2, sx + 1, ct + Math.round(ry * s), P_IN_SEAM);
			g.fill(sx + 1, ct - Math.round(ry * s) + 2, sx + 2, ct + Math.round(ry * s), 0x18FFFFFF);
		}

		// woda: półprzezroczysta elipsa niżej niż obrzeże
		int whalf = half - 3;
		int wry = Math.max(3, ry - 2);
		for (int xi = -whalf; xi < whalf; xi++) {
			float s = ell(xi, whalf);
			int top = wc - Math.round(wry * s);
			int bot = wc + Math.round(wry * s);
			int x = cx + xi;
			int wave = Math.round((float) Math.sin(ts * 2.6 + xi * 0.35) * 1.0f);
			g.fillGradient(x, top + wave, x + 1, bot, 0xB06FBBFF, 0xC02F72E0);
			if (((xi + (int) (ts * 4)) & 7) == 0) {
				g.fill(x, top + wave, x + 2, top + wave + 1, 0xCCFFFFFF);
			}
			if (Math.floorMod(hash(xi * 31 + (int) (ts * 2.5)), 23) == 0) {
				int sy = top + 1 + Math.floorMod(hash(xi + 77), Math.max(1, bot - top - 1));
				g.fill(x, sy, x + 1, sy + 1, 0xDDFFFFFF);
			}
		}
		// fale kołowe od taplającego się zwierzaka
		if (b.isBathing()) {
			float px = b.centerX() - cx;
			for (int k = 0; k < 2; k++) {
				float f = (float) ((ts * 0.55 + k * 0.5) % 1.0);
				int rx = Math.round(6 + f * (half - 12));
				int rry = Math.max(1, Math.round(rx * (float) wry / whalf));
				int a = Math.round((1f - f) * 170f);
				for (int i = 0; i < 40; i++) {
					double th = i * Math.PI * 2.0 / 40.0;
					int rxp = cx + Math.round(px * (1f - f * 0.5f)) + (int) Math.round(Math.cos(th) * rx);
					int ryp = wc + (int) Math.round(Math.sin(th) * rry);
					if (rxp > cx - whalf && rxp < cx + whalf) {
						g.fill(rxp, ryp, rxp + 1, ryp + 1, (a << 24) | 0xFFFFFF);
					}
				}
			}
		}
		// piana na wodzie
		float foam = b.foamLevel();
		if (foam > 0.02f) {
			int n = Math.round(foam * 34);
			for (int i = 0; i < n; i++) {
				int hx = hash(i * 29 + 3);
				int fx = cx - whalf + 3 + Math.floorMod(hx, Math.max(1, 2 * whalf - 8));
				float s = ell(fx - cx, whalf);
				int range = Math.max(1, Math.round(wry * s));
				int fy = wc - range + Math.floorMod(hx >>> 9, 2 * range) + Math.round((float) Math.sin(ts * 3 + i) * 0.8f);
				int sz = 2 + (i % 3);
				g.fill(fx, fy, fx + sz, fy + sz, 0xF2FFFFFF);
				g.fill(fx, fy + sz - 1, fx + sz, fy + sz, 0xFFBFDDF5);
			}
		}
	}

	/** Przód basenu: jasna ścianka z panelami (jak na wzorze), eliptyczny dół i przednie obrzeże. */
	private void drawTubFront(GuiGraphicsExtractor g, int h) {
		PetController b = bathingPet();
		if (b == null) {
			return;
		}
		int cx = Math.round(tubCenter());
		int half = Math.round(b.tubHalfWidth());
		int gy = Math.round(h - main.groundOffset);
		int wh = Math.round(b.tubHeight());
		int ry = b.poolRy();
		int ct = gy - ry - wh;

		for (int xi = -half; xi < half; xi++) {
			float s = ell(xi, half);
			int yTop = ct + Math.round(ry * s);
			int yBot = gy;
			int x = cx + xi;
			float f = Math.abs((xi + 0.5f) / half);
			int col = f > 0.9f ? P_WALL_DARK : f > 0.7f ? P_WALL_SIDE : (xi + 0.5f) < 0 && f > 0.35f ? P_WALL_LIGHT : P_WALL;
			g.fill(x, yTop, x + 1, yBot, col);
			// przednie obrzeże (zagięcie) i dolna krawędź
			g.fill(x, yTop - 1, x + 1, yTop + 2, P_RIM_HI);
			g.fill(x, yTop + 2, x + 1, yTop + 3, P_RIM);
			g.fill(x, yBot - 1, x + 1, yBot, P_EDGE);
			if (xi == -half || xi == half - 1) {
				g.fill(x, yTop - 1, x + 1, yBot, P_EDGE);
			}
		}
		// pionowe szwy paneli (rozstawione jak kąty na walcu)
		for (int k = -3; k <= 3; k++) {
			double th = k * Math.PI / 8.0;
			int sx = cx + (int) Math.round(Math.sin(th) * (half - 1));
			float s = ell(sx - cx, half);
			int yTop = ct + Math.round(ry * s) + 3;
			int yBot = gy - 1;
			g.fill(sx, yTop, sx + 1, yBot, P_SEAM);
			g.fill(sx + 1, yTop, sx + 2, yBot, 0x30FFFFFF);
		}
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

	private void drawCanopy(GuiGraphicsExtractor g, int w, int h) {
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

	private void drawRain(GuiGraphicsExtractor g, int w, int h) {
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

	public void renderHud(GuiGraphicsExtractor g, boolean screenOpen, boolean backLayer) {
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
		pets.get(0).drawFurnBack(g, h);
		drawTubBack(g, h);
		for (PetController p : pets) {
			p.renderBody(g, screenOpen, false);
		}
		if (main.bedEnabled) {
			pets.get(0).drawBedFront(g, h);
		}
		pets.get(0).drawFurnFront(g, h);
		drawTubFront(g, h);
		pets.get(0).drawBowls(g, h);
		for (PetController p : pets) {
			p.renderOverlay(g, screenOpen);
		}
		drawRain(g, w, h);
		HudGame.render(g);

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
