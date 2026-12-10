package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.fox.Fox;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Cała logika zwierzaka: autonomiczne zachowanie, potrzeby, interakcje i rysowanie na HUD.
 *
 * Zwierzak to prawdziwy mob z gry (wilk/kot/lis) rysowany tą samą metodą, którą gra rysuje
 * modele w ekwipunku. Animacja chodu pochodzi z oryginalnych modeli.
 */
public final class PetController {
	public enum State { IDLE, WALK, CHASE, SIT, SLEEP, EAT, HAPPY, PETTED, HELD, FALL, FETCH_GO, FETCH_BACK, GO_BED, BELLY, HIDE_GO, HIDING,
		WHIMPER, SHELTER_GO, SHELTER, SOCIAL_GO, FLEE, YAWN, TRICK,
		BOWL_GO, BOWL, BATH_GO, BATH, SHAKE, CUPS_GO, CUPS, POOL_IN, POOL_OUT }

	/** zielony, żółty, niebieski, czerwony, pomarańczowy (kolory barwników z gry) */
	/** kolory barwników: czerwony, pomarańczowy, żółty, limonkowy, zielony, błękitny, niebieski, fioletowy, różowy, biały, czarny */
	public static final int[] DYE = {0xFFB02E26, 0xFFF9801D, 0xFFFED83D, 0xFF80C71F, 0xFF5E7C16, 0xFF169C9C, 0xFF3C44AA,
		0xFF8932B8, 0xFFF38BAA, 0xFFF9FFFE, 0xFF1D1D21};
	public static final String[] DYE_KEYS = {"red", "orange", "yellow", "lime", "green", "cyan", "blue", "purple", "pink",
		"white", "black"};

	public static final int[] BED_COLORS = {0xFF5E7C16, 0xFFFED83D, 0xFF3C44AA, 0xFFB02E26, 0xFFF9801D};

	public final PetData data;
	/** numer zwierzaka (0 = pierwszy) */
	final int index;

	private State state = State.IDLE;
	private float stateTime;
	private float idleDur = 2f;
	private float sitDur = 5f;

	// --- nastrój: 0 leniwy, 1 ciekawski, 2 energiczny (zmienia się co kilka minut, nie jest zapisywany) ---
	private int mood = -1;
	private float moodT = 0f;

	private int moodId() {
		return mood < 0 ? 1 : mood;
	}

	/** Klucz nastroju do tłumaczeń: lazy / curious / energetic. */
	public String moodKey() {
		return new String[] {"lazy", "curious", "energetic"}[moodId()];
	}

	/** Mnożnik nagród (więź i monety): leniwy mniej, energiczny więcej. */
	private float moodMul() {
		return new float[] {0.8f, 1.15f, 1.3f}[moodId()];
	}

	private void moodTick(float dt) {
		moodT -= dt;
		if (moodT > 0f) {
			return;
		}
		int old = mood;
		int next = rng.nextInt(3);
		if (next == old) {
			next = (next + 1 + rng.nextInt(2)) % 3;
		}
		mood = next;
		moodT = 360f + rng.nextFloat() * 300f;
		if (old >= 0) {
			say(Tr.t("minepets.say.mood", data.name,
				Tr.t("minepets.mood." + moodKey())), 4f);
		}
	}


	/** pozycja środka zwierzaka i jego stóp w pikselach GUI */
	private float x = -1f;
	private float y;
	private float vy;
	private float vx;
	private float hvx;
	private float hvy;
	private long lastHoldNanos;
	private float fallMinY;
	private int bounces;
	private float targetX;
	private int dir = 1;
	private boolean moving;
	private boolean running;

	private final Random rng = new Random();

	// encja
	private LivingEntity entity;
	private Object entityLevel;
	private String entityTypeId;
	private float pseudoX;
	private float tickAcc;

	private long lastNanos;
	private float saveTimer;
	private float soundCd;
	private float hungryCd = 20f;
	private float zzzTimer;

	private Component bubble;
	private float bubbleTime;

	private ItemStack eatingItem = ItemStack.EMPTY;
	private boolean eatFavorite;
	private int eatSounds;

	private float petTimer;
	private boolean playMode;

	// aport
	private boolean fetchMode;
	private boolean ballActive;
	private boolean ballHeld;
	private boolean ballCarried;
	/** true, gdy gracz rzucił piłkę i zwierzak może po nią biec */
	private boolean ballReady;
	private float bx;
	private float by;
	private float bvx;
	private float bvy;
	private float ballTx;
	private float ballTy;
	private final ItemStack ballStack = new ItemStack(Items.SLIME_BALL);

	// zabawki: laser, chowany, drapanie brzuszka
	private boolean laserMode;
	private boolean hideMode;

	// zabawa w kubki: gracz chowa smakołyk pod jednym z trzech kubków, zwierzak zgaduje
	private boolean cupsMode;
	private int cupsPhase; // 0 wybór gracza, 1 pokaz smakołyku, 2 zwierzak szuka, 3 wynik
	private int cupTreat;
	private int cupGuess;
	private int cupTried;
	private boolean cupLifted;
	private boolean berryLanded;
	private float cupsTimer;
	private final float[] cupLift = new float[3];
	private final boolean[] cupUp = new boolean[3];
	private float lx;
	private float ly;
	private float laserTx;
	private float laserTy;
	private float laserTimer;
	private float pounceT;
	private float batCd;
	private float hideSpotX;
	private int strokeCount;
	private float strokeWindow;
	private final ItemStack boneStack = new ItemStack(Items.BONE);

	// reakcje na świat
	private boolean scared;
	private float scaredT;
	private float whimperCd;
	private boolean sleepByNight;
	private float idleSince;
	private float tearTimer;
	private float bondTick;
	/** gdy tick() zwierzaka rzuci wyjątkiem, wyłączamy go (poza leżenia nie będzie płynna) */
	private static boolean tickBroken;

	// miski i kąpiel
	private int bowlKind;
	private boolean bathMode;
	private float scrubT;
	private float foam;
	private boolean washed;
	private float rinseT;
	private float splashT;
	private float fallDmg;
	private float jumpLift;
	private float jumpFromX;
	private float jumpToX;
	private boolean outShake;
	private float dirtyCd;
	private float boredCd;
	private long lastOutfitNanos;
	private float sitBlend;
	private int trickKind;
	/** taniec do muzyki z szafy grającej (bez nagród, trwa, dopóki gra płyta) */
	private boolean musicDance = false;
	/** kopanie skarbu (stan TRICK z flagą): po 3,5 s zwierzak coś wykopuje i dostajesz monety */
	private boolean digging = false;
	private float digCd = 120f;

	// --- meble w scenie: 0 drapak, 1 kartonowe pudło, 2 basen z piłkami ---
	private int furnUse = -1;
	private int furnGo = -1;
	private float furnCd = 60f;
	private float furnFx = 0f;

	public int furnState() {
		return state == State.TRICK ? furnUse : -1;
	}

	/** Jak bardzo gatunek lubi (drapak, pudło, basen): 0 = nigdy, 3 = ulubione. */
	private static int[] furnPref(PetType t) {
		switch (t) {
			case CAT:
			case OCELOT:
				return new int[] {3, 3, 1};
			case WOLF:
				return new int[] {0, 1, 3};
			case FOX:
				return new int[] {0, 2, 2};
			case RABBIT:
			case HAMSTER:
				return new int[] {0, 3, 2};
			case PARROT:
				return new int[] {3, 1, 1};
			case CHICKEN:
				return new int[] {1, 2, 2};
			case PIG:
				return new int[] {0, 1, 3};
			default:
				return new int[] {0, 1, 2};
		}
	}

	private float furnWidth(int i) {
		return new int[] {14, 24, 32}[i] * bedCell();
	}

	private float furnX(int i) {
		float f = new float[] {0.60f, 0.72f, 0.88f}[i];
		if (PetManager.get().main().bedX >= 0.5f) {
			f = 1f - f;
		}
		float half = furnWidth(i) / 2f;
		return Math.max(half, Math.min(Math.max(half, lastW - half), f * lastW));
	}

	private float furnTargetX(int i) {
		float fx = furnX(i);
		if (i != 0) {
			return fx;
		}
		int side = x < fx ? -1 : 1;
		float half = data.size * 0.6f;
		return Math.max(half, Math.min(lastW - half, fx + side * (3f * bedCell() + 0.45f * data.size)));
	}

	private int pickFurniture() {
		int on = PetManager.get().main().furnOn;
		int[] w = furnPref(data.petType());
		int total = 0;
		for (int i = 0; i < 3; i++) {
			if ((on & (1 << i)) != 0) {
				total += w[i];
			}
		}
		if (total <= 0) {
			return -1;
		}
		int r = rng.nextInt(total);
		for (int i = 0; i < 3; i++) {
			if ((on & (1 << i)) != 0) {
				r -= w[i];
				if (r < 0) {
					return i;
				}
			}
		}
		return -1;
	}

	private void beginFurn() {
		int f = furnGo;
		furnGo = -1;
		float fx = furnX(f);
		setState(State.TRICK);
		furnUse = f;
		furnFx = fx;
		if (f == 0) {
			dir = x < fx ? 1 : -1;
		}
	}

	private void finishFurn() {
		boolean love = furnPref(data.petType())[furnUse] >= 3;
		data.happiness = Math.min(100f, data.happiness + (love ? 8f : 4f));
		if (love) {
			say(Tr.t("minepets.say.furnlove", data.name), 3.5f);
			spawnHeart();
			spawnHeart();
		}
		play(data.petType().soundHappy, 1.2f, 0.5f);
		setState(State.HAPPY);
	}

	private static final int[] BALL_COLS = {0xFFE04040, 0xFFF0C030, 0xFF3C80E0, 0xFF40B060, 0xFFE070B0};

	private void furnFill(GuiGraphicsExtractor g, int x0, int gy, int c, float cx, float cy, float cw, float ch, int col) {
		g.fill(x0 + Math.round(cx * c), gy - Math.round(cy * c), x0 + Math.round((cx + cw) * c), gy - Math.round((cy - ch) * c), col);
	}

	/** Tył mebli (rysowany PRZED zwierzakami). */
	void drawFurnBack(GuiGraphicsExtractor g, int h) {
		int on = PetManager.get().main().furnOn;
		if (on == 0 || lastW <= 0) {
			return;
		}
		int c = bedCell();
		int gy = Math.round(h - data.groundOffset);
		for (int i = 0; i < 3; i++) {
			if ((on & (1 << i)) != 0) {
				furnBackItem(g, i, furnX(i), gy, c);
			}
		}
	}

	/** Przód mebli (po zwierzakach: zwierzak wygląda, jakby siedział w środku). */
	void drawFurnFront(GuiGraphicsExtractor g, int h) {
		int on = PetManager.get().main().furnOn;
		if (on == 0 || lastW <= 0) {
			return;
		}
		int c = bedCell();
		int gy = Math.round(h - data.groundOffset);
		for (int i = 0; i < 3; i++) {
			if ((on & (1 << i)) != 0) {
				furnFrontItem(g, i, furnX(i), gy, c);
			}
		}
	}

	/** Podgląd w sklepie: rysuje jeden mebel w zadanym miejscu. */
	void previewFurn(GuiGraphicsExtractor g, int i, float cx, int gy, int c, boolean front) {
		if (front) {
			furnFrontItem(g, i, cx, gy, c);
		} else {
			furnBackItem(g, i, cx, gy, c);
		}
	}

	/** Podgląd w sklepie: posłanie (przód lub tył) o danej skórce. */
	void previewBed(GuiGraphicsExtractor g, int cx, int gy, int cell, int skin, boolean front) {
		int col = skin > 0 ? Skins.bedColor(skin) : BED_COLORS[Math.floorMod(data.bedColor, BED_COLORS.length)];
		drawBedSprite(g, front ? BED_FRONT : BED_BACK, cx - BED_W * cell / 2, gy - BED_H * cell, cell, col);
	}

	static int previewBedLift(int cell) {
		return (BED_H - BED_FEET_ROW) * cell;
	}

	private void furnBackItem(GuiGraphicsExtractor g, int i, float cx, int gy, int c) {
		if (i == 0) {
			int x0 = Math.round(cx - 7f * c);
			furnFill(g, x0, gy, c, 0, 2, 14, 2, 0xFF8A6A44);
			furnFill(g, x0, gy, c, 0, 2, 14, 0.7f, 0xFFA98258);
			furnFill(g, x0, gy, c, 5, 20, 4, 18, 0xFFD8C08A);
			for (int k = 0; k < 9; k++) {
				furnFill(g, x0, gy, c, 5, 3 + 2 * k, 4, 1, 0xFFB89A62);
			}
			furnFill(g, x0, gy, c, 1, 23, 12, 3, 0xFF8A6A44);
			furnFill(g, x0, gy, c, 1, 23, 12, 1, 0xFFA98258);
			furnFill(g, x0, gy, c, 11, 20, 0.5f, 6, 0xFF6A6A6A);
			furnFill(g, x0, gy, c, 10, 14, 3, 3, 0xFFD04040);
		} else if (i == 1) {
			int x0 = Math.round(cx - 12f * c);
			furnFill(g, x0, gy, c, 0, 14, 24, 14, 0xFF4A3220);
			furnFill(g, x0, gy, c, -2, 17, 5, 2, 0xFFB8854A);
			furnFill(g, x0, gy, c, 21, 17, 5, 2, 0xFFB8854A);
		} else {
			int x0 = Math.round(cx - 16f * c);
			furnFill(g, x0, gy, c, 0, 10, 32, 8, 0xFF2D5C8F);
			for (int r = 0; r < 2; r++) {
				for (int k = 0; k < 10; k++) {
					furnFill(g, x0, gy, c, 1 + 3 * k + (r % 2), 10 - 2 * r, 3, 3, BALL_COLS[(k * 7 + r * 3) % 5]);
				}
			}
		}
	}

	private void furnFrontItem(GuiGraphicsExtractor g, int i, float cx, int gy, int c) {
		if (i == 1) {
			int x0 = Math.round(cx - 12f * c);
			furnFill(g, x0, gy, c, 0, 9, 24, 9, 0xFFC8955A);
			furnFill(g, x0, gy, c, 0, 9, 24, 1, 0xFFE0B070);
			furnFill(g, x0, gy, c, 0, 9, 1, 9, 0xFFA9783F);
			furnFill(g, x0, gy, c, 23, 9, 1, 9, 0xFFA9783F);
			furnFill(g, x0, gy, c, 10, 9, 4, 5, 0xFFE6D2A0);
		} else if (i == 2) {
			int x0 = Math.round(cx - 16f * c);
			for (int k = 0; k < 10; k++) {
				furnFill(g, x0, gy, c, 1 + 3 * k, 7, 3, 3, BALL_COLS[(k * 3 + 1) % 5]);
			}
			furnFill(g, x0, gy, c, 0, 5, 32, 5, 0xFF3A6EA5);
			furnFill(g, x0, gy, c, 0, 5, 32, 1, 0xFF5A8EC5);
		}
	}

	private void furnTick(float dt) {
		int f = furnUse;
		data.fun = Math.min(100f, data.fun + dt * 3f);
		data.happiness = Math.min(100f, data.happiness + dt * 0.5f);
		boolean tick4 = ((int) (stateTime * 4f)) != ((int) ((stateTime - dt) * 4f));
		if (f == 0 && tick4) {
			play("block.wool.hit", 1.2f + rng.nextFloat() * 0.3f, 0.3f);
			Particle p = new Particle();
			p.x = furnFx + (rng.nextFloat() - 0.5f) * 6f;
			p.y = y - liftCur - 0.3f * data.size;
			p.vx = (rng.nextFloat() - 0.5f) * 30f;
			p.vy = -20f - rng.nextFloat() * 20f;
			p.life = 0.5f;
			p.color = 0xFFD8C08A;
			particles.add(p);
		} else if (f == 1 && ((int) (stateTime * 0.5f)) != ((int) ((stateTime - dt) * 0.5f))) {
			spawnHeart();
		} else if (f == 2 && tick4) {
			Particle p = new Particle();
			p.x = furnFx + (rng.nextFloat() - 0.5f) * 0.5f * data.size;
			p.y = y - liftCur - 0.1f * data.size;
			p.vx = (rng.nextFloat() - 0.5f) * 50f;
			p.vy = -50f - rng.nextFloat() * 40f;
			p.life = 0.6f;
			p.color = BALL_COLS[rng.nextInt(BALL_COLS.length)];
			particles.add(p);
		}
		if (stateTime > new float[] {5f, 10f, 7f}[f]) {
			finishFurn();
		}
	}

	// zabawa z innymi zwierzakami
	private PetController partner;
	private float socialT;
	private int tagRounds;
	private float tagCd;
	private float fleeTx;

	// ostatnie wymiary (do rysowania nakładek)
	private float lastFeet;
	private float lastBbH;

	// posłanie
	private float liftCur;
	private int lastW;
	private int lastH;
	private float lastLookX = -1f;

	private boolean hasLook;
	private float lookX;
	private float lookY;

	private float heldDx;
	private float heldDy;

	// ostatni obrys do wykrywania kliknięć
	private float hx0;
	private float hy0;
	private float hx1;
	private float hy1;

	private final List<Particle> particles = new ArrayList<>();

	private static final class Particle {
		float x;
		float y;
		float vx;
		float vy;
		float life;
		boolean heart;
		/** tekst unoszący się nad zwierzakiem (np. zdobyte punkty) */
		String text;
		int textColor = 0xFFFFE066;
		/** niezerowy = okruszek jedzenia w tym kolorze (ARGB) */
		int color;
		/** przyspieszenie w dół dla cząsteczek kolorowych (ujemne = unoszą się, np. bąbelki) */
		float grav = 240f;
	}

	PetController(PetData data, int index) {
		this.data = data;
		this.index = index;
		this.x = -1f;
	}

	// ------------------------------------------------------------------
	//  API dla ekranu
	// ------------------------------------------------------------------

	public State state() {
		return state;
	}

	public boolean isHeld() {
		return state == State.HELD;
	}

	/** Wyłącza pozostałe tryby zabawy (może działać tylko jeden naraz). */
	private void disableOthers(char keep) {
		if (keep != 'p' && playMode) {
			playMode = false;
			if (state == State.CHASE) {
				setState(State.IDLE);
			}
		}
		if (keep != 'f' && fetchMode) {
			setFetchMode(false);
		}
		if (keep != 'l' && laserMode) {
			laserMode = false;
			if (state == State.CHASE) {
				setState(State.IDLE);
			}
		}
		if (keep != 'h' && hideMode) {
			stopHide();
		}
		if (keep != 'c' && cupsMode) {
			setCupsMode(false);
		}
		if (keep != 'b' && bathMode) {
			setBathMode(false);
		}
	}

	public boolean isLaserMode() {
		return laserMode;
	}

	public void setLaserMode(boolean on) {
		if (on) {
			disableOthers('l');
			laserMode = true;
			lx = lastW > 0 ? lastW / 2f : 200f;
			ly = (lastH > 0 ? lastH - data.groundOffset : 200f) - 30f;
			laserTx = lx;
			laserTy = ly;
			laserTimer = 0f;
			wake();
		} else {
			laserMode = false;
			if (state == State.CHASE) {
				setState(State.IDLE);
			}
		}
	}

	public boolean isCupsMode() {
		return cupsMode;
	}

	public void setCupsMode(boolean on) {
		if (on) {
			disableOthers('c');
			if (state == State.HELD || state == State.FALL) {
				return;
			}
			cupsMode = true;
			cupsPhase = 0;
			cupTried = 0;
			for (int i = 0; i < 3; i++) {
				cupUp[i] = false;
				cupLift[i] = 0f;
			}
			wake();
			say(Tr.t("minepets.say.cups.pick"), 4f);
		} else {
			cupsMode = false;
			if (state == State.CUPS_GO || state == State.CUPS) {
				setState(State.IDLE);
			}
		}
	}

	private float cupCenter(int i) {
		float gap = Math.max(26f, data.size * 0.45f);
		return (lastW > 0 ? lastW : 400f) / 2f + (i - 1) * gap;
	}

	/** Kliknięcie w kubek: gracz wybiera, pod którym kubkiem chowa smakołyk. */
	public boolean cupsClick(double mx, double my) {
		if (!cupsMode || cupsPhase != 0) {
			return false;
		}
		float gy = groundY();
		for (int i = 0; i < 3; i++) {
			float cc = cupCenter(i);
			if (mx >= cc - 8 && mx <= cc + 8 && my >= gy - 18 && my <= gy + 2) {
				cupTreat = i;
				cupUp[i] = true;
				cupsPhase = 1;
				cupsTimer = 1.9f;
				cupTried = 0;
				berryLanded = false;
				play("entity.item.pickup", 1.2f, 0.5f);
				return true;
			}
		}
		return false;
	}

	private void cupsTick(float dt) {
		if (!cupsMode) {
			return;
		}
		for (int i = 0; i < 3; i++) {
			cupLift[i] += ((cupUp[i] ? 1f : 0f) - cupLift[i]) * Math.min(1f, dt * 8f);
		}
		cupsTimer -= dt;
		if (cupsPhase == 1) {
			// kładzenie smaczka: kubek się unosi, jagoda spada na ziemię, kubek ją przykrywa
			float e = 1.9f - cupsTimer;
			if (e >= 1.2f) {
				cupUp[cupTreat] = false;
			}
			if (!berryLanded && e >= 0.75f) {
				berryLanded = true;
				play("entity.item.pickup", 1.5f, 0.4f);
			}
		}
		if (cupsPhase == 1 && cupsTimer <= 0f) {
			cupUp[cupTreat] = false;
			cupsPhase = 2;
			cupsTimer = 0.7f;
		} else if (cupsPhase == 3 && cupsTimer <= 0f) {
			for (int i = 0; i < 3; i++) {
				cupUp[i] = false;
			}
			cupsPhase = 0;
			say(Tr.t("minepets.say.cups.pick"), 4f);
		}
	}

	/** Zwierzak wybiera kubek: czasem trafia od razu, czasem się myli. */
	private void startCupGuess() {
		int[] rem = new int[3];
		int n = 0;
		for (int i = 0; i < 3; i++) {
			if ((cupTried & (1 << i)) == 0) {
				rem[n++] = i;
			}
		}
		if (n == 0) {
			cupGuess = cupTreat;
		} else {
			boolean treatLeft = (cupTried & (1 << cupTreat)) == 0;
			float pTreat = n == 3 ? 0.4f : n == 2 ? 0.5f : 1f;
			if (treatLeft && rng.nextFloat() < pTreat) {
				cupGuess = cupTreat;
			} else {
				int pick;
				do {
					pick = rem[rng.nextInt(n)];
				} while (n > 1 && pick == cupTreat);
				cupGuess = pick;
			}
		}
		setState(State.CUPS_GO);
	}

	public boolean isHideMode() {
		return hideMode;
	}

	/** Chowany: zwierzak chowa się za paskiem szybkiego dostępu, a Ty go szukasz (kliknij go). */
	public void setHideMode(boolean on) {
		if (on) {
			disableOthers('h');
			if (state == State.HELD || state == State.FALL || state == State.EAT) {
				return;
			}
			hideMode = true;
			float w = lastW > 0 ? lastW : 400f;
			hideSpotX = w / 2f + (rng.nextInt(3) - 1) * 60f;
			setState(State.HIDE_GO);
			say(Tr.t("minepets.say.hide", data.name), 3f);
		} else {
			stopHide();
		}
	}

	private void stopHide() {
		hideMode = false;
		if (!scared && (state == State.HIDE_GO || state == State.HIDING)) {
			setState(State.IDLE);
		}
	}

	private void found() {
		boolean wasScared = scared;
		addBond("found", 6f);
		addCoins("found", 0.2f);
		scared = false;
		scaredT = 0f;
		hideMode = false;
		data.happiness = Math.min(100f, data.happiness + 10f);
		say(Tr.t(wasScared ? "minepets.say.comfort" : "minepets.say.found", data.name), 3.5f);
		play(data.petType().soundHappy, 1.2f, 0.7f);
		spawnHeart();
		spawnHeart();
		spawnHeart();
		setState(State.HAPPY);
	}

	private boolean wantsChase() {
		return !grabbing && ((playMode && hasLook) || laserMode);
	}

	// --- zwierzak chwyta kursor: trzyma go, dopóki gracz nie potrząśnie myszką przez 3 s ---
	private boolean grabbing = false;
	private float shakeT = 0f;
	private float revT = 0f;
	private float shSpeed = 0f;
	private int shSignX = 0;
	private int shSignY = 0;
	private float grabCd = 30f;
	private float grabRoll = 0f;

	public boolean isGrabbing() {
		return grabbing;
	}

	/** Postęp strząsania 0..1. */
	public float grabProgress() {
		return Math.min(1f, shakeT / 3f);
	}

	/** Miejsce w pyszczku zwierzaka, w którym wisi kursor (współrzędne GUI). */
	public float grabX() {
		return dir > 0 ? hx1 - 6f : hx0 + 6f;
	}

	public float grabY() {
		return hy0 + (hy1 - hy0) * 0.5f;
	}

	private void startGrab() {
		grabbing = true;
		shakeT = 0f;
		revT = 0f;
		shSpeed = 0f;
		shSignX = 0;
		shSignY = 0;
		say(Tr.t("minepets.say.grab", data.name), 4f);
		play(data.petType().soundHappy, 1.2f, 0.6f);
		setState(State.IDLE);
	}

	/** Puszcza kursor (strząśnięty, albo ekran się zamknął). */
	public void releaseGrab(boolean shaken) {
		if (!grabbing) {
			return;
		}
		grabbing = false;
		shakeT = 0f;
		grabCd = 30f;
		if (shaken) {
			say(Tr.t("minepets.say.grabfree", data.name), 3.5f);
			play(data.petType().soundHappy, 0.9f, 0.6f);
			flee(x - dir * 40f);
		}
	}

	/** Przesunięcie kursora (px GUI) od miejsca, w którym go trzymamy, w ostatniej klatce. */
	public void grabMove(float dx, float dy, float dt) {
		if (!grabbing) {
			return;
		}
		float speed = (float) Math.hypot(dx, dy) / Math.max(dt, 0.001f);
		shSpeed = shSpeed * 0.7f + speed * 0.3f;
		if (Math.abs(dx) >= 2f) {
			int s = dx > 0f ? 1 : -1;
			if (shSignX != 0 && s != shSignX) {
				revT = 0.3f;
			}
			shSignX = s;
		}
		if (Math.abs(dy) >= 2f) {
			int s = dy > 0f ? 1 : -1;
			if (shSignY != 0 && s != shSignY) {
				revT = 0.3f;
			}
			shSignY = s;
		}
		revT -= dt;
		if (revT > 0f && shSpeed > 250f) {
			shakeT += dt;
		} else {
			shakeT = Math.max(0f, shakeT - dt * 0.5f);
		}
		if (shakeT >= 3f) {
			releaseGrab(true);
		}
	}

	public boolean isPlayMode() {
		return playMode;
	}

	public boolean hit(double mx, double my) {
		return mx >= hx0 && mx <= hx1 && my >= hy0 && my <= hy1;
	}

	public void setLook(float mx, float my) {
		hasLook = true;
		lookX = mx;
		lookY = my;
		lastLookX = mx;
	}

	// --- aport ---

	public boolean isFetchMode() {
		return fetchMode;
	}

	public void setFetchMode(boolean on) {
		fetchMode = on;
		if (on) {
			disableOthers('f');
			if (!ballActive) {
				spawnBall();
			}
		} else {
			ballActive = false;
			ballHeld = false;
			ballCarried = false;
			if (state == State.FETCH_GO || state == State.FETCH_BACK) {
				setState(State.IDLE);
			}
		}
	}

	/** Piłka spada z góry ekranu w losowym miejscu. */
	private void spawnBall() {
		int w = lastW > 0 ? lastW : 400;
		ballActive = true;
		ballHeld = false;
		ballCarried = false;
		ballReady = false;
		bx = 20f + rng.nextFloat() * Math.max(1f, w - 40f);
		by = -16f;
		bvx = (rng.nextFloat() - 0.5f) * 60f;
		bvy = 0f;
	}

	public boolean ballHit(double mx, double my) {
		if (!ballActive || ballCarried) {
			return false;
		}
		double dx = mx - bx;
		double dy = my - by;
		return dx * dx + dy * dy <= 16.0 * 16.0;
	}

	public boolean isBallHeld() {
		return ballHeld;
	}

	public void ballGrab(double mx, double my) {
		ballHeld = true;
		ballTx = (float) mx;
		ballTy = (float) my;
		bvx = 0f;
		bvy = 0f;
	}

	public void ballTarget(double mx, double my) {
		ballTx = (float) mx;
		ballTy = (float) my;
	}

	/** Puszczenie piłki = rzut z prędkością ruchu myszki. */
	public void ballRelease() {
		if (ballHeld) {
			ballHeld = false;
			ballReady = true;
			bvx = Math.max(-1100f, Math.min(1100f, bvx));
			bvy = Math.max(-1100f, Math.min(1100f, bvy));
		}
	}

	// --- posłanie ---

	private int bedCell() {
		return Math.max(1, Math.round(data.size / 28f));
	}

	private float bedWidth() {
		return BED_W * bedCell();
	}

	private float bedCenter() {
		float half = bedWidth() / 2f;
		return Math.max(half, Math.min(Math.max(half, lastW - half), data.bedX * lastW));
	}

	/** Przesunięcie na posłaniu, żeby kilka zwierzaków nie leżało dokładnie w tym samym miejscu. */
	private float bedOffset() {
		int n = PetManager.get().count();
		return (index - (n - 1) / 2f) * 0.45f * data.size;
	}

	private float bedLift() {
		return (BED_H - BED_FEET_ROW) * bedCell();
	}

	public boolean bedHit(double mx, double my) {
		if (!data.bedEnabled || lastW <= 0) {
			return false;
		}
		float ground = lastH - data.groundOffset;
		float top = ground - (float) (BED_H * bedCell());
		return Math.abs(mx - bedCenter()) <= bedWidth() / 2f && my >= top && my <= ground + 6f;
	}

	public void setBedX(double mx) {
		if (lastW > 0) {
			float v = (float) Math.max(0.05, Math.min(0.95, mx / lastW));
			data.bedX = v;
			PetManager.get().main().bedX = v;
		}
	}

	private void startSleep() {
		if (data.bedEnabled && lastW > 0 && Math.abs(bedCenter() + bedOffset() - x) > 24f) {
			targetX = bedCenter() + bedOffset();
			setState(State.GO_BED);
		} else {
			setState(State.SLEEP);
		}
	}

	private boolean shouldFetch() {
		return fetchMode && ballActive && ballReady && !ballHeld && !ballCarried;
	}

	public void clearLook() {
		hasLook = false;
	}

	public void setPlayMode(boolean on) {
		playMode = on;
		if (on) {
			disableOthers('p');
		}
		if (on) {
			if (state == State.SLEEP) {
				setState(State.IDLE);
			}
		} else if (state == State.CHASE) {
			setState(State.IDLE);
		}
	}

	/** Pojedyncze kliknięcie: trącenie noskiem. */
	public void poke() {
		if (state == State.HIDING) {
			found();
			return;
		}
		wake();
		data.happiness = Math.min(100f, data.happiness + 1f);
		addBond("poke", 0.1f);
		addCoins("poke", 0.2f);
		countRub();
		petReaction();
	}

	/** Głaskanie (przeciąganie myszy po zwierzaku). */
	public void stroke() {
		if (state == State.HIDING) {
			found();
			return;
		}
		wake();
		data.happiness = Math.min(100f, data.happiness + 2.5f);
		addBond("stroke", 0.15f);
		addCoins("stroke", 0.5f);
		countRub();
		petReaction();
		spawnHeart();
	}

	/** Dłuższe głaskanie albo szybkie klikanie: zwierzak przewraca się na grzbiet i prosi o brzuszek. */
	private void countRub() {
		strokeWindow = 3f;
		strokeCount++;
		if (state != State.BELLY && strokeCount >= 4 && state != State.HELD && state != State.FALL
			&& state != State.EAT) {
			setState(State.BELLY);
			petTimer = 1.5f;
			say(Tr.t("minepets.say.belly", data.name), 3f);
			play(data.petType().soundHappy, 1.0f, 0.6f);
		}
	}

	private void petReaction() {
		if (state == State.BELLY) {
			petTimer = 1.5f;
		} else if (state != State.HELD && state != State.FALL && state != State.EAT) {
			if (state != State.PETTED) {
				setState(State.PETTED);
			}
			petTimer = 0.7f;
		}
		if (soundCd <= 0f) {
			play(data.petType().soundPet, 1.0f, 0.6f);
			soundCd = 1.6f;
		}
	}

	/** Karmienie. Zwraca false, gdy zwierzak jest najedzony. */
	public boolean feed(PetFood food) {
		if (state == State.HELD || state == State.FALL) {
			return false;
		}
		if (state == State.HIDING) {
			found();
			return false;
		}
		if (data.hunger >= 97f) {
			say(Tr.t("minepets.say.full", data.name), 3f);
			play(data.petType().soundHungry, 1.2f, 0.4f);
			return false;
		}
		wake();
		eatFavorite = food.favorite();
		data.hunger = Math.min(100f, data.hunger + food.nutrition());
		data.happiness = Math.min(100f, data.happiness + food.joy() + (food.favorite() ? 8 : 0));
		eatingItem = food.stack();
		addBond("feed", food.favorite() ? 7f : 4f);
		addCoins("feed", food.favorite() ? 8f : 5f);
		eatSounds = 0;
		setState(State.EAT);
		return true;
	}

	public void pickUp(double mx, double my) {
		if (state == State.HIDING) {
			found();
			return;
		}
		wake();
		heldDx = (float) (x - mx);
		heldDy = (float) (y - my);
		hvx = 0f;
		hvy = 0f;
		lastHoldNanos = 0L;
		setState(State.HELD);
		play(data.petType().soundHungry, 1.3f, 0.4f);
	}

	public void moveHeld(double mx, double my) {
		if (state != State.HELD) {
			return;
		}
		float ox = x;
		float oy = y;
		x = (float) (mx + heldDx);
		y = (float) (my + heldDy);
		// prędkość ręki (wygładzona): z niej bierze się rzut po puszczeniu
		long now = System.nanoTime();
		if (lastHoldNanos != 0L) {
			float dts = Math.max(0.004f, (now - lastHoldNanos) / 1.0e9f);
			hvx += ((x - ox) / dts - hvx) * 0.45f;
			hvy += ((y - oy) / dts - hvy) * 0.45f;
		}
		lastHoldNanos = now;
		float dx = (float) mx - x;
		if (Math.abs(dx) > 2f) {
			dir = dx > 0 ? 1 : -1;
		}
	}

	public void release() {
		if (state == State.HELD) {
			// rzut: zwierzak leci dalej z prędkością ręki (jeśli ręka stała dłużej niż chwilę, tylko spada)
			boolean fresh = lastHoldNanos != 0L && (System.nanoTime() - lastHoldNanos) < 120_000_000L;
			vx = fresh ? Math.max(-1100f, Math.min(1100f, hvx)) : 0f;
			vy = fresh ? Math.max(-1100f, Math.min(1100f, hvy)) : 0f;
			bounces = 0;
			fallMinY = y;
			if (Math.abs(vx) > 60f) {
				dir = vx > 0f ? 1 : -1;
			}
			// upuszczony powyżej połowy ekranu: po upadku dostanie obrażeń (0,5 serca, z samej góry 1 serce)
			fallDmg = 0f;
			setState(State.FALL);
		}
	}

	public void toggleSleep() {
		if (state == State.SLEEP || state == State.GO_BED) {
			setState(State.IDLE);
		} else {
			playMode = false;
			ballCarried = false;
			startSleep();
		}
	}

	/** Zamknięcie ekranu: puść piłkę i przestań ją trzymać. */
	public void screenClosed() {
		ballRelease();
	}

	/** Przebudowuje model po zmianie wariantu. */
	public void refreshEntity() {
		entity = null;
	}

	public void typeChanged(PetType previous) {
		if (data.name == null || data.name.isBlank() || data.name.equals(previous.defaultName)) {
			data.name = data.petType().defaultName;
		}
		if (!data.petType().hasBaby()) {
			data.baby = false;
		}
		data.variant = 0;
		// każdy gatunek ma własny poziom więzi: zapisz stary, wczytaj nowy
		PetData m = PetManager.get().main();
		m.speciesXp.put(previous.id, Math.max(m.speciesXp.getOrDefault(previous.id, 0f), data.bondXp));
		data.bondXp = m.speciesXp.getOrDefault(data.petType().id, 0f);
		entity = null;
	}

	public void save() {
		PetManager.get().save();
	}

	// ------------------------------------------------------------------
	//  Reakcje na świat i zabawa z innymi zwierzakami
	// ------------------------------------------------------------------

	private boolean modeActive() {
		return playMode || fetchMode || laserMode || hideMode || bathMode || cupsMode;
	}

	private boolean busyState() {
		return state == State.HELD || state == State.FALL || state == State.EAT || state == State.HIDING
			|| state == State.HIDE_GO || state == State.BELLY || state == State.BATH_GO || state == State.BATH
			|| state == State.SHAKE || state == State.POOL_IN || state == State.POOL_OUT;
	}

	/** Czy zwierzak może się teraz bawić z kolegą. */
	boolean canPlay() {
		return (state == State.IDLE || state == State.WALK || state == State.SIT || state == State.FLEE) && !modeActive()
			&& !scared;
	}

	void flee(float fromX) {
		float w = lastW > 0 ? lastW : 400f;
		float half = data.size * 0.6f;
		float side = x >= fromX ? 1f : -1f;
		float t = x + side * (110f + rng.nextFloat() * 100f);
		if (t < half + 30f || t > w - half - 30f) {
			t = x - side * (110f + rng.nextFloat() * 100f);
		}
		fleeTx = Math.max(half, Math.min(w - half, t));
		setState(State.FLEE);
	}

	void joyWith() {
		if (canPlay()) {
			spawnHeart();
			data.happiness = Math.min(100f, data.happiness + 6f);
			setState(State.HAPPY);
		}
	}

	/** Creeper blisko: zwierzak ostrzega. */
	void alert() {
		if (busyState() || state == State.SLEEP) {
			return;
		}
		say(Tr.t("minepets.say.creeper", data.name), 3.5f);
		play(data.petType().soundHungry, 1.3f, 0.5f);
	}

	/** Wybuch creepera: zwierzak chowa się za paskiem szybkiego dostępu. */
	void scare(float seconds) {
		if (state == State.HELD || state == State.FALL) {
			return;
		}
		scared = true;
		scaredT = seconds;
		partner = null;
		float w = lastW > 0 ? lastW : 400f;
		hideSpotX = w / 2f + (index - (PetManager.get().count() - 1) / 2f) * 70f;
		say(Tr.t("minepets.say.boom", data.name), 3f);
		play(data.petType().soundHungry, 1.5f, 0.6f);
		eatingItem = ItemStack.EMPTY;
		setState(State.HIDE_GO);
	}

	/** Gracz stracił życie: zwierzak skamle. */
	void whimper() {
		if (scared || whimperCd > 0f || busyState()) {
			return;
		}
		whimperCd = 5f;
		wake();
		data.happiness = Math.max(0f, data.happiness - 2f);
		say(Tr.t("minepets.say.whimper", data.name), 3.5f);
		play(data.petType().soundHungry, 0.9f, 0.55f);
		tearTimer = 0f;
		setState(State.WHIMPER);
	}

	// ---- miski ----

	private int bowlSide() {
		return bedCenter() < lastW / 2f ? 1 : -1;
	}

	/** Środek miski: 0 jedzenie, 1 woda; stoją obok posłania. */
	float bowlCenter(int kind) {
		int c = bedCell();
		float edge = bedCenter() + bowlSide() * bedWidth() / 2f;
		float cx = edge + bowlSide() * (6 * c + 8 + kind * (12 * c + 8));
		return Math.max(6f * c, Math.min(lastW - 6f * c, cx));
	}

	float groundY() {
		return lastH - data.groundOffset;
	}

	private float bowlLevel(int kind) {
		PetData m = PetManager.get().main();
		return kind == 0 ? m.bowlFood : m.bowlWater;
	}

	private void goBowl(int kind) {
		bowlKind = kind;
		setState(State.BOWL_GO);
	}

	void playSound(String id, float pitch, float vol) {
		play(id, pitch, vol);
	}

	void drawBowls(GuiGraphicsExtractor g, int h) {
		PetData m = PetManager.get().main();
		int c = bedCell();
		int gy = Math.round(h - data.groundOffset);
		for (int k = 0; k < 2; k++) {
			int cx = Math.round(bowlCenter(k));
			int bw = 12 * c;
			int x0 = cx - bw / 2;
			int y0 = gy - 5 * c;
			int col = Skins.bowlColor(m.bowlSkin, k);
			float lvl = k == 0 ? m.bowlFood : m.bowlWater;
			int dark = shade(col, 0.3f);
			// korpus
			g.fill(x0 - 1, y0 + c, x0 + bw + 1, gy, dark);
			g.fill(x0, y0 + c + 1, x0 + bw, gy - 1, col);
			g.fill(x0, y0 + c + 1, x0 + bw, y0 + c + 2, mix(col, 0.35f));
			// kopiec jedzenia nad krawędzią
			if (k == 0 && lvl > 0.02f) {
				int mound = Math.round(lvl * 3 * c);
				g.fill(x0 + c, y0 - mound, x0 + bw - c, y0, 0xFF8B5A2B);
				for (int i = x0 + c; i < x0 + bw - c; i += 2 * c) {
					g.fill(i, y0 - mound, i + c, y0 - mound + c, 0xFFA8733A);
				}
			}
			// krawędź i otwór
			g.fill(x0 - 1, y0 - 1, x0 + bw + 1, y0 + c, dark);
			int inside = 0xFF2A1A12;
			if (k == 1 && lvl > 0.02f) {
				inside = 0xFF3F76E4;
			} else if (k == 0 && lvl > 0.02f) {
				inside = 0xFF8B5A2B;
			}
			g.fill(x0 + 1, y0, x0 + bw - 1, y0 + c, inside);
			if (k == 1 && lvl > 0.02f) {
				g.fill(x0 + 1, y0, x0 + bw - 1, y0 + 1, 0xFF8FB8FF);
			}
		}
	}

	// ---- kąpiel ----

	public boolean isBathMode() {
		return bathMode;
	}

	float scaled() {
		return data.size * data.petType().sizeMul;
	}

	/** Wysokość wody w basenie (px). */
	float tubHeight() {
		return Math.max(20f, 0.5f * lastBbH * scaled() + 4f);
	}

	float tubHalfWidth() {
		return 0.6f * scaled() + 16f;
	}

	float foamLevel() {
		return foam;
	}

	/** Basen jest widoczny: tryb kąpieli albo skok do/z basenu albo otrząsanie. */
	boolean poolActive() {
		return bathMode || state == State.POOL_IN || state == State.POOL_OUT || state == State.SHAKE
			|| state == State.BATH_GO || state == State.BATH;
	}

	/** Pionowy promień elipsy basenu (px). */
	int poolRy() {
		return Math.max(5, Math.round(tubHalfWidth() * 0.22f));
	}

	/** Poziom wody (środek elipsy wody) w px na ekranie. */
	float poolWaterY() {
		float wh = tubHeight();
		return groundY() - poolRy() - wh + Math.max(3f, wh * 0.2f);
	}

	/** Podwyższenie, na którym zwierzak stoi w basenie, żeby było go dobrze widać. */
	private float poolStandLift() {
		return 0.6f * tubHeight();
	}

	private float poolSideX(int side) {
		return PetManager.get().tubX(this) + side * (tubHalfWidth() + 0.55f * scaled() + 4f);
	}

	private void startPoolOut(boolean shake) {
		bathMode = false;
		outShake = shake;
		jumpFromX = x;
		float cx = PetManager.get().tubX(this);
		int side = jumpToX < cx ? -1 : 1; // wyskakuje tam, skąd wskoczył
		jumpToX = poolSideX(side);
		dir = side;
		setState(State.POOL_OUT);
		spawnSplash(10, 1f);
		play("entity.generic.splash", 1.1f, 0.5f);
	}

	private void spawnSplash(int n, float power) {
		for (int i = 0; i < n; i++) {
			Particle p = new Particle();
			float hw = tubHalfWidth() - 6f;
			p.x = PetManager.get().tubX(this) + (rng.nextFloat() * 2f - 1f) * hw * 0.8f;
			p.y = poolWaterY();
			p.vx = (rng.nextFloat() - 0.5f) * 140f * power;
			p.vy = -(70f + rng.nextFloat() * 110f) * power;
			p.life = 0.9f;
			p.color = rng.nextInt(3) == 0 ? 0xFFFFFFFF : 0xFF8CC8FF;
			particles.add(p);
		}
	}

	public boolean isBathing() {
		return state == State.BATH;
	}

	public void setBathMode(boolean on) {
		if (on) {
			PetController other = PetManager.get().bathingPet();
			if (other != null && other != this) {
				say(Tr.t("minepets.say.bathbusy", data.name), 3f);
				return;
			}
			if (state == State.HELD || state == State.FALL || state == State.EAT) {
				return;
			}
			disableOthers('b');
			wake();
			scared = false;
			bathMode = true;
			setState(State.BATH_GO);
		} else {
			if (state == State.BATH || state == State.POOL_IN) {
				startPoolOut(false);
			} else {
				bathMode = false;
				if (state == State.BATH_GO || state == State.SHAKE) {
					setState(State.IDLE);
				}
			}
		}
	}

	/** Szorowanie gąbką (co klatkę, gdy gracz szoruje zwierzaka). Po 5 sekundach zwierzak jest czysty. */
	public void scrubTick(float dt) {
		if (state != State.BATH || washed) {
			return;
		}
		scrubT += dt;
		foam = Math.min(1f, scrubT / 3f);
		if (((int) (scrubT * 4f)) != ((int) ((scrubT - dt) * 4f))) {
			spawnBubble();
			spawnBubble();
			play("entity.generic.swim", 1.6f, 0.2f);
		}
		if (scrubT >= 5f) {
			washed = true;
			rinseT = 1.6f;
			data.clean = 100f;
			data.happiness = Math.min(100f, data.happiness + 12f);
			addBond("wash", 12f);
			addCoins("wash", 15f);
			say(Tr.t("minepets.say.washed", data.name), 3.5f);
			for (int i = 0; i < 3; i++) {
				spawnHeart();
			}
		}
	}

	private void spawnDroplet(boolean fromWater) {
		Particle p = new Particle();
		p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.8f;
		p.y = fromWater ? poolWaterY() : hy0 + 0.4f * data.size;
		p.vx = (rng.nextFloat() - 0.5f) * 110f;
		p.vy = -50f - rng.nextFloat() * 60f;
		p.life = 0.7f;
		p.color = 0xFF9CC8FF;
		particles.add(p);
	}

	private void spawnBubble() {
		Particle p = new Particle();
		p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.9f;
		p.y = poolWaterY() - 2f - rng.nextFloat() * 0.5f * tubHeight();
		p.vx = (rng.nextFloat() - 0.5f) * 10f;
		p.vy = -14f;
		p.life = 0.9f + rng.nextFloat() * 0.5f;
		p.color = 0xCCFFFFFF;
		p.grav = -25f;
		particles.add(p);
	}

	/** Piana na sierści i brud (rysowane po zwierzaku). */
	private void drawFoamAndDirt(GuiGraphicsExtractor g) {
		float w = hx1 - hx0;
		float hgt = hy1 - hy0;
		if (foam > 0.02f) {
			int n = Math.round(foam * 22);
			for (int i = 0; i < n; i++) {
				float fx = hx0 + ((i * 37) % 100) / 100f * w;
				float fy = hy0 + ((i * 53) % 100) / 100f * hgt * 0.85f;
				int s = 3 + (i % 3);
				int ix = Math.round(fx);
				int iy = Math.round(fy + (float) Math.sin(System.nanoTime() / 2.0e8 + i) * 1.2f);
				g.fill(ix, iy, ix + s, iy + s, 0xF0FFFFFF);
				g.fill(ix, iy + s - 1, ix + s, iy + s, 0xFFCFE6FF);
			}
		} else if (data.clean < 40f && state != State.BATH && state != State.SHAKE) {
			int n = Math.round((40f - data.clean) / 5f);
			for (int i = 0; i < n; i++) {
				int ix = Math.round(hx0 + ((i * 41 + 13) % 100) / 100f * w);
				int iy = Math.round(hy0 + 0.3f * hgt + ((i * 29) % 100) / 100f * hgt * 0.6f);
				g.fill(ix, iy, ix + 3, iy + 2, 0xB06B4A2B);
			}
		}
	}

	/** Dodaje doświadczenie więzi (tylko gdy system jest włączony) i ogłasza nowy poziom. */
	/** zmęczenie aktywności: im częściej ta sama czynność, tym mniej punktów (odnawia się z czasem) */
	/** czas do kolejnej nagrody w monetach za zabawę (pościg, zabawa z innym petem) */
	private float playCoinCd = 0f;

	private void playCoins() {
		if (playCoinCd <= 0f) {
			playCoinCd = 60f;
			addCoins("play", 0.5f);
		}
	}

	private final java.util.HashMap<String, float[]> fatigue = new java.util.HashMap<>();

	/**
	 * Punkty więzi za aktywność. Powtarzanie tej samej czynności daje coraz mniej
	 * (mnożnik 1 / (1 + 0,35 * zmęczenie), zmęczenie spada o 1 na 60 s), więc nie da się
	 * wbić poziomów samym klikaniem.
	 */
	void addBond(String kind, float base) {
		if (!Bond.enabled()) {
			return;
		}
		float now = System.nanoTime() / 1.0e9f;
		float[] f = fatigue.computeIfAbsent(kind, k -> new float[] {0f, now});
		f[0] = Math.max(0f, f[0] - (now - f[1]) / 60f);
		f[1] = now;
		float xp = base * moodMul() / (1f + 0.35f * f[0]);
		f[0] += 1f;
		if (xp >= 1f) {
			Particle tp = new Particle();
			tp.x = x;
			tp.y = Math.max(0f, hy0 - 4f);
			tp.vx = 0f;
			tp.vy = -18f;
			tp.life = 1.2f;
			tp.grav = 0f;
			tp.text = "+" + Math.round(xp);
			tp.textColor = 0xFFFFE066;
			particles.add(tp);
		}
		addBondRaw(xp);
	}

	/** Monety za opiekę (głaskanie, karmienie, mycie): też z malejącą nagrodą za powtarzanie. */
	void addCoins(String kind, float base) {
		float now = System.nanoTime() / 1.0e9f;
		float[] f = fatigue.computeIfAbsent("c_" + kind, k -> new float[] {0f, now});
		f[0] = Math.max(0f, f[0] - (now - f[1]) / 60f);
		f[1] = now;
		float amount = base * moodMul() / (1f + 0.35f * f[0]);
		f[0] += 1f;
		int whole = PetManager.get().addCoins(amount);
		if (whole > 0) {
			Particle tp = new Particle();
			tp.x = x + 16f;
			tp.y = Math.max(0f, hy0 - 4f);
			tp.vy = -18f;
			tp.life = 1.2f;
			tp.grav = 0f;
			tp.text = "+" + whole + "\u00a2";
			tp.textColor = 0xFFFFD21F;
			particles.add(tp);
		}
	}

	/** Komunikat zwierzaka z zewnątrz (sklep). */
	public void shout(Component text) {
		say(text, 3.5f);
	}

	private void addBondRaw(float xp) {
		int before = Bond.levelOf(data);
		data.bondXp += xp;
		int after = Bond.levelOf(data);
		PetManager mgr = PetManager.get();
		mgr.rememberXp(data);
		PetType unlockedNow = mgr.checkUnlocks();
		if (unlockedNow != null) {
			say(Tr.t("minepets.say.unlocked", unlockedNow.displayName()), 6f);
			play(data.petType().soundHappy, 1.4f, 0.8f);
			spawnHeart();
			spawnHeart();
			spawnHeart();
		} else if (after > before) {
			say(Tr.t("minepets.say.levelup", data.name, after), 4.5f);
			play(data.petType().soundHappy, 1.3f, 0.6f);
			spawnHeart();
			spawnHeart();
			spawnHeart();
		}
	}

	/** Sztuczka: 1 skok, 2 taniec. Wymaga odpowiedniego poziomu więzi. */
	public boolean doTrick(int kind) {
		if (!Bond.ok(data, kind == 1 ? Bond.JUMP_REQ : Bond.DANCE_REQ)) {
			return false;
		}
		if (!(state == State.IDLE || state == State.WALK || state == State.SIT || state == State.HAPPY)) {
			return false;
		}
		trickKind = kind;
		musicDance = false;
		digging = false;
		furnUse = -1;
		play(data.petType().soundHappy, 1.2f, 0.6f);
		setState(State.TRICK);
		return true;
	}

	/** Wynik partii papier-kamień-nożyce: 1 zwierzak wygrał, -1 przegrał, 0 remis. */
	void rpsResult(int petOutcome) {
		addBond("rps", 1f);
		addCoins("rps", petOutcome == -1 ? 0.5f : 0.2f);
		if (petOutcome == 1) {
			data.happiness = Math.min(100f, data.happiness + 4f);
		}
		data.fun = Math.min(100f, data.fun + 4f);
	}

	/** Wynik przeciągania liny: true, gdy zwierzak wygrał. */
	void tugResult(boolean petWon) {
		addBond("tug", petWon ? 1f : 2f);
		addCoins("tug", petWon ? 0.3f : 1f);
		if (petWon) {
			data.happiness = Math.min(100f, data.happiness + 4f);
		}
		data.fun = Math.min(100f, data.fun + 5f);
	}

	/** Dźwięk bloku nutowego dla gry rytmicznej. */
	void playTone(float pitch) {
		play("block.note_block.harp", pitch, 0.8f);
	}

	/** Wynik gry rytmicznej: monety i więź zależne od liczby trafień. */
	void rhythmResult(int hits, int total) {
		float acc = total <= 0 ? 0f : hits / (float) total;
		addBond("rhythm", 1f + (acc >= 0.8f ? 2f : acc >= 0.5f ? 1f : 0f));
		addCoins("rhythm", Math.min(3f, hits * 0.08f));
		data.fun = Math.min(100f, data.fun + 6f);
		if (acc >= 0.8f) {
			data.happiness = Math.min(100f, data.happiness + 5f);
		}
	}

	public boolean isDigging() {
		return digging && state == State.TRICK;
	}

	private void startDig() {
		digging = false;
		furnGo = -1;
		setState(State.TRICK);
		digging = true;
		digCd = 360f + rng.nextFloat() * 240f;
		play(data.petType().soundHappy, 1.0f, 0.4f);
	}

	private void spawnDirt() {
		float mx = x + dir * 0.5f * data.size;
		float my = y - liftCur - 0.03f * data.size;
		int[] cols = {0xFF6B4A2B, 0xFF8B6B3F, 0xFF4E3620};
		for (int i = 0; i < 5; i++) {
			Particle p = new Particle();
			p.x = mx + (rng.nextFloat() - 0.5f) * 8f;
			p.y = my;
			p.vx = (rng.nextFloat() - 0.5f) * 50f + dir * 18f;
			p.vy = -40f - rng.nextFloat() * 40f;
			p.life = 0.5f + rng.nextFloat() * 0.3f;
			p.color = cols[rng.nextInt(cols.length)];
			particles.add(p);
		}
	}

	/** Losuje znalezisko: kość (częste), samorodek, szmaragd, diament (bardzo rzadki). */
	private void finishDig() {
		float r = rng.nextFloat();
		String tier;
		float amount;
		if (r < 0.60f) {
			tier = "common";
			amount = 2f + rng.nextInt(2);
		} else if (r < 0.90f) {
			tier = "uncommon";
			amount = 5f + rng.nextInt(4);
		} else if (r < 0.99f) {
			tier = "rare";
			amount = 15f + rng.nextInt(11);
		} else {
			tier = "jackpot";
			amount = 50f;
		}
		addCoins("dig", amount);
		say(Tr.t("minepets.say.dig", data.name, Tr.t("minepets.dig." + tier)), 4f);
		play(data.petType().soundHappy, 1.3f, 0.6f);
		spawnHeart();
		setState(State.HAPPY);
	}

	public boolean isMusicDancing() {
		return musicDance && state == State.TRICK;
	}

	/** Wywoływane co klatkę, gdy gra płyta: wolny zwierzak zaczyna tańczyć. */
	void danceToMusic() {
		if (musicDance || digging || furnUse >= 0 || modeActive() || grabbing) {
			return;
		}
		if (!(state == State.IDLE || state == State.WALK || state == State.SIT || state == State.HAPPY)) {
			return;
		}
		trickKind = 2;
		setState(State.TRICK);
		musicDance = true;
	}

	/** Południe: zwierzak ziewa i przeciąga się. */
	void yawn() {
		if ((state == State.IDLE || state == State.WALK || state == State.SIT) && !modeActive()) {
			say(Tr.t("minepets.say.yawn", data.name), 3f);
			play(data.petType().soundPet, 0.7f, 0.5f);
			setState(State.YAWN);
		}
	}

	private boolean shelterWanted() {
		return PetManager.get().isRaining() && data.rainShelter && !modeActive();
	}

	/** Noc, deszcz: zachowania zależne od świata. */
	private void reactToWorld() {
		PetManager m = PetManager.get();
		boolean calm = state == State.IDLE || state == State.WALK || state == State.SIT;
		if (m.isRaining() && data.rainShelter && !modeActive() && calm) {
			setState(State.SHELTER_GO);
			return;
		}
		if (m.isNight() && idleSince > 8f && !modeActive()
			&& (calm || state == State.SHELTER || state == State.SHELTER_GO)) {
			sleepByNight = true;
			startSleep();
			return;
		}
		if (!m.isNight() && sleepByNight && (state == State.SLEEP || state == State.GO_BED)) {
			sleepByNight = false;
			say(Tr.t("minepets.say.morning", data.name), 3.5f);
			play(data.petType().soundHappy, 1.0f, 0.5f);
			setState(State.YAWN);
		}
	}

	/** Twarde lądowanie: obrażenia (serduszka humoru), dźwięk i cząsteczki (kurz, gwiazdki, czerwone iskry). */
	private void spawnLandDust(int n) {
		float gy = groundY();
		for (int i = 0; i < n; i++) {
			Particle p = new Particle();
			p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.5f;
			p.y = gy - 1f;
			p.vx = (i % 2 == 0 ? 1f : -1f) * (20f + rng.nextFloat() * 40f);
			p.vy = -(6f + rng.nextFloat() * 14f);
			p.life = 0.4f;
			p.color = 0xFFC9B99A;
			p.grav = 60f;
			particles.add(p);
		}
	}

	private void landHard() {
		float dmg = fallDmg;
		fallDmg = 0f;
		data.happiness = Math.max(0f, data.happiness - dmg);
		boolean big = dmg >= 20f;
		play(big ? "entity.generic.big_fall" : "entity.generic.small_fall", 1f, 0.7f);
		play(data.petType().soundHungry, 1.2f, 0.7f);
		say(Tr.t(big ? "minepets.say.hurt.big" : "minepets.say.hurt", data.name), 3f);
		float gy = groundY();
		// kurz rozchodzi się na boki
		for (int i = 0; i < 14; i++) {
			Particle p = new Particle();
			p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.6f;
			p.y = gy - 1f;
			p.vx = (i % 2 == 0 ? 1f : -1f) * (30f + rng.nextFloat() * 60f);
			p.vy = -(8f + rng.nextFloat() * 22f);
			p.life = 0.5f + rng.nextFloat() * 0.3f;
			p.color = rng.nextBoolean() ? 0xFFC9B99A : 0xFFA89878;
			p.grav = 60f;
			particles.add(p);
		}
		// gwiazdki nad głową
		for (int i = 0; i < 6; i++) {
			Particle p = new Particle();
			p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.8f;
			p.y = Math.max(0f, gy - 0.5f * data.size * data.petType().sizeMul);
			p.vx = (rng.nextFloat() - 0.5f) * 50f;
			p.vy = -(30f + rng.nextFloat() * 40f);
			p.life = 0.8f;
			p.color = 0xFFFFE055;
			p.grav = 120f;
			particles.add(p);
		}
		// czerwone iskry obrażeń
		for (int i = 0; i < (big ? 8 : 4); i++) {
			Particle p = new Particle();
			p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.5f;
			p.y = gy - 0.3f * data.size;
			p.vx = (rng.nextFloat() - 0.5f) * 60f;
			p.vy = -(40f + rng.nextFloat() * 50f);
			p.life = 0.7f;
			p.color = 0xFFE03030;
			p.grav = 200f;
			particles.add(p);
		}
		tearTimer = 0f;
		setState(State.WHIMPER);
	}

	private void spawnTear() {
		Particle p = new Particle();
		p.x = x + dir * 0.18f * data.size + (rng.nextFloat() - 0.5f) * 4f;
		p.y = Math.max(0f, hy0 + 0.25f * data.size);
		p.vx = dir * 6f;
		p.vy = 6f;
		p.life = 0.8f;
		p.color = 0xFF7FB2FF;
		particles.add(p);
	}

	// ------------------------------------------------------------------
	//  Logika
	// ------------------------------------------------------------------

	private void wake() {
		idleSince = 0f;
		sleepByNight = false;
		if (state == State.SLEEP || state == State.GO_BED) {
			setState(State.IDLE);
		}
	}

	private void setState(State s) {
		state = s;
		if (s != State.TRICK) {
			musicDance = false;
			digging = false;
			furnUse = -1;
		}
		if (s != State.WALK && s != State.TRICK) {
			furnGo = -1;
		}
		stateTime = 0f;
		if (s != State.POOL_IN && s != State.POOL_OUT && s != State.BATH) {
			jumpLift = 0f;
		}
		if (s == State.IDLE) {
			idleDur = 1.5f + rng.nextFloat() * 4f;
		}
	}

	private void say(Component text, float seconds) {
		bubble = text;
		bubbleTime = seconds;
	}

	private void play(String soundId, float pitch, float volume) {
		try {
			SoundEvent ev = SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(soundId));
			Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ev, pitch, volume));
		} catch (Exception ignored) {
			// brak dźwięku nie może zepsuć gry
		}
	}

	private void spawnHeart() {
		Particle p = new Particle();
		p.x = x + (rng.nextFloat() - 0.5f) * data.size * 0.6f;
		p.y = Math.max(0f, hy0 + 4f);
		p.vx = (rng.nextFloat() - 0.5f) * 14f;
		p.vy = -22f - rng.nextFloat() * 10f;
		p.life = 1.1f;
		p.heart = true;
		particles.add(p);
	}

	private void spawnZ() {
		Particle p = new Particle();
		p.x = x + dir * data.size * 0.35f;
		p.y = Math.max(0f, hy0 + 6f);
		p.vx = 6f;
		p.vy = -14f;
		p.life = 1.8f;
		p.heart = false;
		particles.add(p);
	}

	private int crumbColor() {
		var item = eatingItem.getItem();
		if (item == Items.SWEET_BERRIES || item == Items.GLOW_BERRIES || item == Items.APPLE) {
			return 0xFFC0392B;
		}
		if (item == Items.COD || item == Items.SALMON || item == Items.COOKED_COD || item == Items.COOKED_SALMON) {
			return 0xFFE3B98C;
		}
		if (item == Items.BONE) {
			return 0xFFEDEBDD;
		}
		if (item == Items.BREAD) {
			return 0xFFD9A55B;
		}
		return 0xFF9B5A32;
	}

	/** Okruszki lecą z pyska przy każdym kęsie. */
	private void spawnCrumbs() {
		int col = crumbColor();
		float mx = x + dir * 0.55f * data.size;
		float my = y - liftCur - 0.28f * data.size;
		for (int i = 0; i < 6; i++) {
			Particle p = new Particle();
			p.x = mx + (rng.nextFloat() - 0.5f) * 8f;
			p.y = my + (rng.nextFloat() - 0.5f) * 4f;
			p.vx = (rng.nextFloat() - 0.2f * dir) * 40f * (rng.nextBoolean() ? 1f : -1f);
			p.vy = -30f - rng.nextFloat() * 40f;
			p.life = 0.55f + rng.nextFloat() * 0.3f;
			p.color = col;
			particles.add(p);
		}
	}

	private void decide(int w) {
		if (data.energy < 25f) {
			startSleep();
			return;
		}
		PetData bowls = PetManager.get().main();
		if (!modeActive()) {
			if (!bowls.autoEat) {
				// karmienie ręczne: zwierzak nie chodzi do misek
			} else if (data.hunger < 60f && bowls.bowlFood > 0.05f && rng.nextFloat() < 0.5f) {
				goBowl(0);
				return;
			}
			if (bowls.autoEat && bowls.bowlWater > 0.05f && rng.nextFloat() < 0.1f) {
				goBowl(1);
				return;
			}
			if (data.clean < 25f && dirtyCd <= 0f) {
				dirtyCd = 60f;
				say(Tr.t("minepets.say.dirty", data.name), 4f);
			}
		}
		if (data.wander && !modeActive() && !grabbing && digCd <= 0f && data.hunger > 25f && rng.nextFloat() < 0.5f) {
			startDig();
			return;
		}
		if (data.wander && !modeActive() && !grabbing && furnCd <= 0f && PetManager.get().main().furnOn != 0 && rng.nextFloat() < 0.4f) {
			int f = pickFurniture();
			furnCd = 90f + rng.nextFloat() * 90f;
			if (f >= 0) {
				targetX = furnTargetX(f);
				setState(State.WALK);
				furnGo = f;
				return;
			}
		}
		if (data.wander && PetManager.get().count() > 1 && !modeActive() && rng.nextFloat() < (moodId() == 1 ? 0.45f : 0.3f)) {
			PetController other = PetManager.get().randomOther(this);
			if (other != null && other.canPlay()) {
				partner = other;
				socialT = 0f;
				tagRounds = 0;
				tagCd = 0.6f;
				setState(State.SOCIAL_GO);
				return;
			}
		}
		float r = rng.nextFloat();
		float walkP = new float[] {0.25f, 0.55f, 0.8f}[moodId()];
		if (data.wander && r < walkP) {
			float half = data.size * 0.6f;
			for (int i = 0; i < 6; i++) {
				targetX = half + rng.nextFloat() * Math.max(1f, w - 2f * half);
				if (Math.abs(targetX - x) > 70f) {
					break;
				}
			}
			setState(State.WALK);
		} else if (r < walkP + (moodId() == 0 ? 0.45f : 0.25f)) {
			sitDur = 4f + rng.nextFloat() * 6f;
			setState(State.SIT);
		} else {
			setState(State.IDLE);
		}
	}

	/** Wywoływane co klatkę z HUD lub z ekranu; pilnuje, żeby logika szła raz na klatkę. */
	public void frame(int w, int h) {
		long now = System.nanoTime();
		if (lastNanos == 0L) {
			lastNanos = now;
		}
		float dt = (now - lastNanos) / 1_000_000_000f;
		if (dt < 0.002f) {
			return;
		}
		lastNanos = now;
		dt = Math.min(dt, 0.1f);
		lastW = w;
		lastH = h;
		if (x < 0f) {
			x = w * (0.3f + 0.2f * index);
			y = h - data.groundOffset;
		}
		update(dt, w, h);
	}

	private void update(float dt, int w, int h) {
		float half = data.size * 0.6f;
		float ground = h - data.groundOffset;
		moving = false;
		running = false;

		// --- potrzeby ---
		moodTick(dt);
		grabCd -= dt;
		digCd -= dt;
		furnCd -= dt;
		playCoinCd -= dt;
		data.hunger = Math.max(0f, data.hunger - dt / 75f);
		data.happiness = Math.max(0f, data.happiness - dt / (data.hunger < 20f ? 45f : 120f));
		if (state == State.SLEEP) {
			data.energy = Math.min(100f, data.energy + dt * 2f);
		} else {
			data.energy = Math.max(0f, data.energy - dt * new float[] {0.7f, 1f, 1.4f}[moodId()] / 90f);
		}

		if (HudGame.holds(this)) {
			// trwa minigra na HUD: zwierzak stoi w miejscu
			if (state != State.IDLE) {
				setState(State.IDLE);
			}
			stateTime += dt;
			return;
		}
		stateTime += dt;
		cupsTick(dt);
		batCd -= dt;
		tagCd -= dt;
		dirtyCd -= dt;
		data.clean = Math.max(0f, data.clean - dt / 90f);
		// zabawa: spada z czasem, rośnie, gdy zwierzak się bawi (pościg, aport, berek, sztuczki)
		boolean playing = state == State.CHASE || state == State.FETCH_GO || state == State.FETCH_BACK
			|| state == State.SOCIAL_GO || state == State.FLEE || state == State.TRICK;
		data.fun = playing ? Math.min(100f, data.fun + dt * 4f) : Math.max(0f, data.fun - dt * (moodId() == 2 ? 1.5f : 1f) / 100f);
		if (data.fun < 20f) {
			data.happiness = Math.max(0f, data.happiness - dt / 200f);
		}
		boredCd -= dt;
		if (data.fun < 25f && boredCd <= 0f && (state == State.IDLE || state == State.SIT)) {
			boredCd = 60f;
			say(Tr.t("minepets.say.bored", data.name), 4f);
		}
		whimperCd -= dt;
		scaredT -= dt;
		boolean calmState = state == State.IDLE || state == State.WALK || state == State.SIT || state == State.SHELTER
			|| state == State.SHELTER_GO;
		idleSince = calmState ? idleSince + dt : 0f;
		strokeWindow -= dt;
		if (strokeWindow <= 0f) {
			strokeCount = 0;
		}
		if (laserMode) {
			if (ly == 0f && lx == 0f) {
				lx = w / 2f;
				ly = ground - 30f;
			}
			if (hasLook) {
				lx = lookX;
				ly = lookY;
			} else {
				laserTimer -= dt;
				if (laserTimer <= 0f) {
					laserTx = 20f + rng.nextFloat() * Math.max(1f, w - 40f);
					laserTy = ground - 6f - rng.nextFloat() * 0.9f * data.size;
					laserTimer = 1.5f + rng.nextFloat() * 2.5f;
				}
				float ddx = laserTx - lx;
				float ddy = laserTy - ly;
				float dist = (float) Math.sqrt(ddx * ddx + ddy * ddy);
				if (dist > 1f) {
					float st = Math.min(dist, 110f * dt);
					lx += ddx / dist * st;
					ly += ddy / dist * st;
				}
			}
		}
		if (pounceT > 0f) {
			pounceT -= dt;
			if (pounceT <= 0f) {
				data.happiness = Math.min(100f, data.happiness + 2f);
				spawnHeart();
				if (!hasLook) {
					// kropka ucieka w nowe miejsce
					lx = Math.max(20f, Math.min(w - 20f, lx + (rng.nextBoolean() ? 1f : -1f) * (120f + rng.nextFloat() * 120f)));
					laserTx = lx;
					laserTimer = 1f;
				}
			}
		}
		soundCd -= dt;
		hungryCd -= dt;
		bubbleTime -= dt;
		saveTimer += dt;
		bondTick += dt;
		if (bondTick >= 60f) {
			bondTick = 0f;
			addBond("time", 0.5f);
		}
		if (saveTimer > 30f) {
			saveTimer = 0f;
			if (index == 0) {
				PetManager.get().save();
			}
		}

		switch (state) {
			case IDLE:
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (wantsChase()) {
					setState(State.CHASE);
				} else if (cupsMode && cupsPhase == 2 && cupsTimer <= 0f) {
					startCupGuess();
				} else if (stateTime > idleDur) {
					decide(w);
				}
				break;
			case WALK: {
				float dx = targetX - x;
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (Math.abs(dx) < 4f) {
					if (furnGo >= 0) {
						beginFurn();
					} else {
						setState(State.IDLE);
					}
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(45f * new float[] {0.7f, 1f, 1.35f}[moodId()] * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case CHASE: {
				if (!wantsChase()) {
					setState(State.IDLE);
					break;
				}
				float tx = laserMode ? lx : lookX;
				float dx = tx - x;
				if (Math.abs(dx) > 14f) {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(120f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				} else if (laserMode) {
					// kropka tuż obok: skok na nią
					if (pounceT <= 0f && ly > ground - data.size * 1.1f && rng.nextFloat() < 1.5f * dt) {
						pounceT = 0.45f;
						playCoins();
						play("entity.cat.ambient", 1.3f, 0.4f);
					}
				} else if (stateTime > 2.5f) {
					data.happiness = Math.min(100f, data.happiness + 2f);
					playCoins();
					play(data.petType().soundHappy, 1.1f, 0.5f);
					spawnHeart();
					stateTime = 0f;
					// co 5 s spędzonych przy kursorze: 30% szans, że zwierzak go chwyta
					grabRoll += 2.5f;
					if (!laserMode && grabRoll >= 5f) {
						grabRoll = 0f;
						if (grabCd <= 0f && rng.nextFloat() < 0.3f) {
							startGrab();
						}
					}
				}
				break;
			}
			case SIT:
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (wantsChase()) {
					setState(State.CHASE);
				} else if (stateTime > sitDur) {
					if (data.energy < (moodId() == 0 ? 75f : 50f) && rng.nextFloat() < 0.5f) {
						startSleep();
					} else {
						setState(State.IDLE);
					}
				}
				break;
			case SLEEP:
				zzzTimer -= dt;
				if (zzzTimer <= 0f) {
					zzzTimer = 1.3f;
					spawnZ();
				}
				if ((data.energy >= 98f || stateTime > 180f) && !(sleepByNight && PetManager.get().isNight())) {
					setState(State.IDLE);
				}
				break;
			case EAT:
				if (eatSounds < 3 && stateTime > 0.35f + eatSounds * 0.6f) {
					eatSounds++;
					play("entity.generic.eat", 0.9f + rng.nextFloat() * 0.3f, 0.55f);
					spawnCrumbs();
					if (eatSounds == 3) {
						spawnHeart();
					}
				}
				if (stateTime > 2.3f) {
					eatingItem = ItemStack.EMPTY;
					if (eatFavorite) {
						play(data.petType().soundHappy, 1.1f, 0.6f);
						setState(State.HAPPY);
					} else {
						setState(State.IDLE);
					}
				}
				break;
			case HAPPY:
				if (((int) (stateTime * 6f)) != ((int) ((stateTime - dt) * 6f))) {
					spawnHeart();
				}
				if (stateTime > 1.6f) {
					setState(State.IDLE);
				}
				break;
			case PETTED:
				petTimer -= dt;
				if (petTimer <= 0f) {
					setState(State.IDLE);
				}
				break;
			case FETCH_GO: {
				if (!shouldFetch()) {
					setState(State.IDLE);
					break;
				}
				// złapanie: piłka w obrysie zwierzaka (także w locie)
				boolean caught = batCd <= 0f && bx >= hx0 && bx <= hx1 && by >= hy0 && by <= hy1 + 10f;
				if (caught && data.petType().isFeline()) {
					// kot nie aportuje: trąca kłębek łapką i biegnie za nim dalej
					bvx = dir * (260f + rng.nextFloat() * 160f);
					bvy = -180f - rng.nextFloat() * 80f;
					batCd = 0.55f;
					data.happiness = Math.min(100f, data.happiness + 0.8f);
					play("entity.cat.ambient", 1.5f, 0.35f);
					if (rng.nextInt(3) == 0) {
						spawnHeart();
					}
					break;
				}
				if (caught) {
					ballCarried = true;
					ballReady = false;
					play(data.petType().soundHappy, 1.2f, 0.5f);
					setState(State.FETCH_BACK);
					break;
				}
				float dx = bx - x;
				if (Math.abs(dx) > 5f) {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(140f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				}
				break;
			}
			case FETCH_BACK: {
				if (!ballCarried) {
					setState(State.IDLE);
					break;
				}
				float tx = hasLook ? lookX : (lastLookX >= 0f ? lastLookX : w / 2f);
				float dx = tx - x;
				if (Math.abs(dx) > 26f) {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(130f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				} else {
					// odkłada piłkę przed graczem
					ballCarried = false;
					bx = x + dir * 0.5f * data.size;
					by = ground - 18f;
					bvx = dir * 40f;
					bvy = -150f;
					data.happiness = Math.min(100f, data.happiness + 4f);
					addBond("ball", 3f);
					addCoins("ball", 0.2f);
					spawnHeart();
					play(data.petType().soundHappy, 1.1f, 0.6f);
					setState(State.HAPPY);
				}
				break;
			}
			case GO_BED: {
				targetX = bedCenter() + bedOffset();
				float dx = targetX - x;
				if (Math.abs(dx) < 4f) {
					setState(State.SLEEP);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(55f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case BELLY:
				petTimer -= dt;
				data.happiness = Math.min(100f, data.happiness + 3f * dt);
				if (((int) (stateTime * 3f)) != ((int) ((stateTime - dt) * 3f))) {
					spawnHeart();
				}
				if (petTimer <= 0f) {
					strokeCount = 0;
					setState(State.IDLE);
				}
				break;
			case HIDE_GO: {
				if (!hideMode && !scared) {
					setState(State.IDLE);
					break;
				}
				float dx = hideSpotX - x;
				if (Math.abs(dx) < 4f) {
					setState(State.HIDING);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(110f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				}
				break;
			}
			case HIDING:
				if (scared) {
					if (scaredT <= 0f) {
						scared = false;
						say(Tr.t("minepets.say.calm", data.name), 3.5f);
						play(data.petType().soundHappy, 1.0f, 0.5f);
						if (!hideMode) {
							setState(State.HAPPY);
						}
					}
				} else if (!hideMode) {
					setState(State.IDLE);
				} else if (stateTime > 90f) {
					// nikt nie znalazł: sam wychodzi
					hideMode = false;
					say(Tr.t("minepets.say.here", data.name), 3.5f);
					play(data.petType().soundHappy, 1.0f, 0.5f);
					setState(State.HAPPY);
				}
				break;
			case WHIMPER:
				tearTimer -= dt;
				if (tearTimer <= 0f) {
					tearTimer = 0.28f;
					spawnTear();
				}
				if (stateTime > 2.8f) {
					setState(State.IDLE);
				}
				break;
			case CUPS_GO: {
				if (!cupsMode || cupsPhase != 2) {
					setState(State.IDLE);
					break;
				}
				float cc = cupCenter(cupGuess);
				float stand = cc + (x < cc ? -1f : 1f) * (10f + data.size * 0.45f);
				float dx = stand - x;
				if (Math.abs(dx) < 4f) {
					dir = cc > x ? 1 : -1;
					cupLifted = false;
					setState(State.CUPS);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(60f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case CUPS: {
				if (!cupsMode || cupsPhase != 2) {
					setState(State.IDLE);
					break;
				}
				if (!cupLifted && stateTime > 0.8f) {
					cupLifted = true;
					cupUp[cupGuess] = true;
					cupTried |= 1 << cupGuess;
					if (cupGuess == cupTreat) {
						cupsPhase = 3;
						cupsTimer = 2.5f;
						addBond("cups", 6f);
						addCoins("cups", 0.2f);
						data.hunger = Math.min(100f, data.hunger + 10f);
						data.happiness = Math.min(100f, data.happiness + 8f);
						data.fun = Math.min(100f, data.fun + 25f);
						say(Tr.t("minepets.say.cups.win", data.name), 3.5f);
						play(data.petType().soundHappy, 1.2f, 0.7f);
						play("entity.generic.eat", 1f, 0.5f);
						spawnHeart();
						spawnHeart();
						setState(State.HAPPY);
					} else {
						say(Tr.t("minepets.say.cups.miss", data.name), 2.5f);
						play("entity.villager.no", 1.3f, 0.4f);
					}
				} else if (cupLifted && stateTime > 2.0f) {
					cupUp[cupGuess] = false;
					cupsTimer = 0.3f;
					setState(State.IDLE);
				}
				break;
			}
			case BOWL_GO: {
				float dx = bowlCenter(bowlKind) - x;
				if (Math.abs(dx) < 4f) {
					if (bowlLevel(bowlKind) <= 0.05f) {
						say(Tr.t("minepets.say.bowlempty", data.name), 3f);
						setState(State.IDLE);
					} else {
						eatSounds = 0;
						setState(State.BOWL);
					}
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(60f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case BOWL: {
				if (eatSounds < 3 && stateTime > 0.4f + eatSounds * 0.6f) {
					eatSounds++;
					play(bowlKind == 0 ? "entity.generic.eat" : "entity.generic.drink", 0.9f + rng.nextFloat() * 0.3f, 0.5f);
					if (bowlKind == 0) {
						spawnCrumbs();
					} else {
						for (int i = 0; i < 3; i++) {
							spawnDroplet(false);
						}
					}
				}
				if (stateTime > 2.4f) {
					PetData m = PetManager.get().main();
					if (bowlKind == 0) {
						float take = Math.min(m.bowlFood, 0.25f);
						m.bowlFood -= take;
						data.hunger = Math.min(100f, data.hunger + take * 100f);
						data.happiness = Math.min(100f, data.happiness + 2f);
					} else {
						float take = Math.min(m.bowlWater, 0.12f);
						m.bowlWater -= take;
						data.happiness = Math.min(100f, data.happiness + 1f);
					}
					setState(State.IDLE);
				}
				break;
			}
			case BATH_GO: {
				if (!bathMode) {
					setState(State.IDLE);
					break;
				}
				float cxp = PetManager.get().tubX(this);
				if (jumpToX == 0f || stateTime < 0.02f) {
					jumpToX = poolSideX(x < cxp ? -1 : 1);
				}
				float dx = jumpToX - x;
				if (Math.abs(dx) < 4f) {
					jumpFromX = x;
					jumpToX = x < cxp ? poolSideX(-1) : poolSideX(1);
					dir = x < cxp ? 1 : -1;
					play("entity.player.attack.sweep", 1.4f, 0.2f);
					setState(State.POOL_IN);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(70f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case POOL_IN: {
				float t = Math.min(1f, stateTime / 0.8f);
				float cxp = PetManager.get().tubX(this);
				x = jumpFromX + (cxp - jumpFromX) * t;
				jumpLift = (float) Math.sin(Math.PI * t) * (tubHeight() + 0.45f * scaled()) + poolStandLift() * t;
				if (t >= 1f) {
					jumpLift = poolStandLift();
					x = cxp;
					scrubT = 0f;
					foam = 0f;
					washed = false;
					rinseT = 0f;
					spawnSplash(26, 1.3f);
					play("entity.generic.splash", 1f, 0.7f);
					setState(State.BATH);
				}
				break;
			}
			case POOL_OUT: {
				float t = Math.min(1f, stateTime / 0.8f);
				x = jumpFromX + (jumpToX - jumpFromX) * t;
				jumpLift = (float) Math.sin(Math.PI * t) * (tubHeight() + 0.45f * scaled()) + poolStandLift() * (1f - t);
				if (t >= 1f) {
					jumpLift = 0f;
					x = jumpToX;
					foam = 0f;
					if (outShake) {
						setState(State.SHAKE);
						play(data.petType().soundHappy, 1.1f, 0.6f);
					} else {
						setState(State.IDLE);
					}
				}
				break;
			}
			case BATH: {
				if (!bathMode) {
					startPoolOut(false);
					break;
				}
				// taplanie się w wodzie, na podwyższeniu (widać całego zwierzaka)
				jumpLift = poolStandLift();
				dir = ((int) (stateTime * 1.4f)) % 2 == 0 ? 1 : -1;
				splashT -= dt;
				if (splashT <= 0f) {
					splashT = 0.3f;
					spawnDroplet(true);
					spawnDroplet(true);
					spawnBubble();
					if (rng.nextInt(3) == 0) {
						spawnSplash(5, 0.6f);
					}
					if (rng.nextInt(3) == 0) {
						play("entity.generic.splash", 1.3f, 0.22f);
					}
				}
				if (washed) {
					rinseT -= dt;
					foam = Math.max(0f, rinseT / 1.6f);
					if (rinseT <= 0f) {
						startPoolOut(true);
					}
				} else if (stateTime > 180f) {
					startPoolOut(false);
				}
				break;
			}
			case SHAKE:
				if (((int) (stateTime * 12f)) != ((int) ((stateTime - dt) * 12f))) {
					spawnDroplet(false);
					spawnDroplet(false);
				}
				if (stateTime > 1.5f) {
					bathMode = false;
					data.happiness = Math.min(100f, data.happiness + 3f);
					spawnHeart();
					setState(State.HAPPY);
				}
				break;
			case TRICK:
				if (furnUse >= 0) {
					furnTick(dt);
					break;
				}
				if (digging) {
					if (((int) (stateTime * 6f)) != ((int) ((stateTime - dt) * 6f))) {
						spawnDirt();
						play("block.gravel.hit", 0.9f + rng.nextFloat() * 0.3f, 0.35f);
					}
					if (stateTime > 3.5f) {
						finishDig();
					}
					break;
				}
				if (trickKind == 2 && ((int) (stateTime * 2.5f)) != ((int) ((stateTime - dt) * 2.5f))) {
					dir = -dir;
				}
				if (((int) (stateTime * 2f)) != ((int) ((stateTime - dt) * 2f))) {
					spawnHeart();
				}
				if (musicDance) {
					data.fun = Math.min(100f, data.fun + dt * 1.5f);
					if (!PetManager.get().musicPlaying()) {
						setState(State.IDLE);
					}
				} else if (stateTime > 2.4f) {
					data.happiness = Math.min(100f, data.happiness + 5f);
					addBond("trick", 3f);
					addCoins("trick", 0.2f);
					setState(State.HAPPY);
				}
				break;
			case YAWN:
				if (stateTime > 2.2f) {
					setState(State.IDLE);
				}
				break;
			case SHELTER_GO: {
				if (!shelterWanted()) {
					setState(State.IDLE);
					break;
				}
				float dx = PetManager.get().shelterX(this) - x;
				if (Math.abs(dx) < 4f) {
					setState(State.SHELTER);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(90f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				}
				break;
			}
			case SHELTER:
				if (!shelterWanted()) {
					setState(State.IDLE);
				}
				break;
			case SOCIAL_GO: {
				socialT += dt;
				if (partner == null || !partner.canPlay() || socialT > 14f || modeActive()) {
					partner = null;
					setState(State.IDLE);
					break;
				}
				float dx = partner.x - x;
				float gap = 0.7f * data.size;
				if (Math.abs(dx) > gap) {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(130f * (data.size / 56f) * dt, Math.abs(dx) - gap + 1f);
					moving = true;
					running = true;
				} else if (tagCd <= 0f) {
					// dogonił: kolega ucieka dalej, a po trzecim razie bawią się razem
					tagRounds++;
					tagCd = 0.9f;
					spawnHeart();
					play(data.petType().soundHappy, 1.3f, 0.35f);
					if (tagRounds >= 3) {
						partner.joyWith();
						playCoins();
						partner = null;
						data.happiness = Math.min(100f, data.happiness + 6f);
						setState(State.HAPPY);
					} else {
						partner.flee(x);
					}
				}
				break;
			}
			case FLEE: {
				float dx = fleeTx - x;
				if (Math.abs(dx) < 4f) {
					setState(State.IDLE);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(105f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				}
				break;
			}
			case HELD:
				break;
			case FALL:
				vy += 900f * dt;
				y += vy * dt;
				x += vx * dt;
				fallMinY = Math.min(fallMinY, y);
				if (Math.abs(vx) > 40f) {
					dir = vx > 0f ? 1 : -1;
				}
				// odbicie od ścian i sufitu
				if (x < half) {
					x = half;
					vx = Math.abs(vx) * 0.6f;
				} else if (x > w - half) {
					x = w - half;
					vx = -Math.abs(vx) * 0.6f;
				}
				if (y < 0f) {
					y = 0f;
					vy = Math.abs(vy) * 0.4f;
				}
				if (y >= ground) {
					y = ground;
					if (vy > 260f && bounces < 2) {
						// odbicie od ziemi: coraz niższy podskok
						vy = -vy * 0.38f;
						vx *= 0.75f;
						bounces++;
						play("entity.generic.small_fall", 1.3f, 0.35f);
						spawnLandDust(5);
					} else {
						vy = 0f;
						vx = 0f;
						fallDmg = 0f;
						if (lastH > 0) {
							if (fallMinY < lastH * 0.25f) {
								fallDmg = 20f;
							} else if (fallMinY < lastH * 0.5f) {
								fallDmg = 10f;
							}
						}
						if (fallDmg > 0f) {
							landHard();
						} else {
							setState(State.IDLE);
						}
					}
				}
				break;
			default:
				break;
		}

		// głodny zwierzak się upomina
		if (data.hunger < 20f && hungryCd <= 0f && (state == State.IDLE || state == State.SIT || state == State.WALK)) {
			hungryCd = 45f;
			say(Tr.t("minepets.say.hungry", data.name), 4f);
			play(data.petType().soundHungry, 1.0f, 0.5f);
		}

		reactToWorld();

		x = Math.max(half, Math.min(w - half, x));
		if (state != State.HELD && state != State.FALL) {
			y = ground;
		}

		// stanie na posłaniu: zwierzak wchodzi na poduszkę
		float liftTarget = 0f;
		if (data.bedEnabled && state != State.HELD && state != State.FALL
			&& Math.abs(x - bedCenter()) < 14f * bedCell()) {
			liftTarget = bedLift();
			if (state == State.SLEEP) {
				// śpiący zwierzak zapada się głębiej w poduszkę
				liftTarget -= bedCell();
			}
		}
		if (state == State.HIDING) {
			// zapada się za pasek szybkiego dostępu, wystaje tylko część (zmienna: "podglądanie")
			float bbHc = entity != null ? entity.getBbHeight() : 0.8f;
			float frac = 0.30f + 0.15f * (float) Math.sin(stateTime * 1.3f);
			float feetY = (h - 22f) + (1f - frac) * bbHc * data.size;
			liftTarget = ground - feetY;
		}
		if (furnUse >= 0 && state == State.TRICK) {
			liftTarget = furnUse == 1 ? 2f * bedCell() : furnUse == 2 ? 3f * bedCell() : 0f;
		}
		float liftStep = 70f * dt;
		liftCur += Math.max(-liftStep, Math.min(liftStep, liftTarget - liftCur));

		// piłka
		if (ballActive) {
			if (ballCarried) {
				bx = x + dir * 0.55f * data.size;
				by = y - liftCur - 0.28f * data.size;
			} else if (ballHeld) {
				float nvx = (ballTx - bx) / dt;
				float nvy = (ballTy - by) / dt;
				bvx = bvx * 0.5f + nvx * 0.5f;
				bvy = bvy * 0.5f + nvy * 0.5f;
				bx = ballTx;
				by = ballTy;
			} else {
				bvy += 750f * dt;
				bx += bvx * dt;
				by += bvy * dt;
				float floor = ground - 8f;
				if (by > floor) {
					by = floor;
					bvy = Math.abs(bvy) > 60f ? -bvy * 0.55f : 0f;
					bvx *= Math.max(0f, 1f - 2.5f * dt);
				}
				if (bx < 8f) {
					bx = 8f;
					bvx = -bvx * 0.6f;
				}
				if (bx > w - 8f) {
					bx = w - 8f;
					bvx = -bvx * 0.6f;
				}
				if (by < -200f) {
					by = -200f;
					bvy = 0f;
				}
			}
		}

		// animacja encji idzie w tempie ticków (20/s)
		tickAcc += dt;
		int guard = 0;
		while (tickAcc >= 0.05f && guard++ < 6) {
			tickAcc -= 0.05f;
			stepEntity();
		}
		tickAcc = Math.min(tickAcc, 0.05f);

		// cząsteczki
		for (int i = particles.size() - 1; i >= 0; i--) {
			Particle p = particles.get(i);
			p.life -= dt;
			if (p.color != 0) {
				p.vy += p.grav * dt;
			}
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			if (p.life <= 0f) {
				particles.remove(i);
			}
		}
	}

	private void stepEntity() {
		LivingEntity e = ensureEntity();
		if (e == null) {
			return;
		}
		boolean sleeping = state == State.SLEEP;
		boolean sitting = state == State.SIT || state == State.PETTED || sleeping || state == State.SHELTER
			|| state == State.WHIMPER || state == State.BATH;
		PetPoses.setBaby(e, data.baby && data.petType().hasBaby());
		PetPoses.apply(e, sitting, sleeping);
		PetPoses.setUpsideDown(e, state == State.BELLY);

		// kot i lis płynnie wchodzą w pozę leżącą dopiero po tyknięciu (animacja ma własny licznik)
		boolean ticked = false;
		if (!tickBroken) {
			try {
				e.tick();
				ticked = true;
			} catch (Throwable ex) {
				tickBroken = true;
			}
		}

		// ruch "w świecie" steruje animacją chodu oryginalnego modelu
		float step = moving ? (running ? 0.22f : 0.11f) : 0f;
		e.xo = pseudoX;
		pseudoX += step;
		e.setPos(pseudoX, 0.0, 0.0);
		e.setOnGround(true);
		e.calculateEntityAnimation(false);
		if (!ticked) {
			e.tickCount++;
		}
	}

	private LivingEntity ensureEntity() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return null;
		}
		PetType type = data.petType();
		if (entity == null || entityLevel != mc.level || !type.id.equals(entityTypeId)) {
			LivingEntity e = type.entityType().create(mc.level, EntitySpawnReason.LOAD);
			if (e == null) {
				return null;
			}
			PetPoses.tame(e);
			PetVariants.apply(e, type, data.variant, mc.level);
			e.setSilent(true);
			e.setId(PetPoses.fakeId());
			entity = e;
			entityLevel = mc.level;
			entityTypeId = type.id;
			pseudoX = 0f;
		}
		return entity;
	}

	// ------------------------------------------------------------------
	//  Rysowanie
	// ------------------------------------------------------------------

	/** 0..1: siła "kęsa" w danej chwili jedzenia (1 tuż po ugryzieniu). */
	private float biteKick() {
		float kick = 0f;
		for (int i = 0; i < 3; i++) {
			float d = stateTime - (0.35f + 0.6f * i);
			if (d >= 0f && d < 0.18f) {
				kick = Math.max(kick, 1f - d / 0.18f);
			}
		}
		return kick;
	}

	private static int shade(int c, float f) {
		int r = Math.min(255, Math.round(((c >> 16) & 255) * f));
		int gr = Math.min(255, Math.round(((c >> 8) & 255) * f));
		int b = Math.min(255, Math.round((c & 255) * f));
		return 0xFF000000 | (r << 16) | (gr << 8) | b;
	}

	// ---- posłanie w stylu pixel-art (wzór: pluszowe posłanie z trzema płatkami i kokardką) ----
	// znaki: O obrys, L jasna tkanina, l jej światło, D aksamit, d cień, C poduszka, c jej światło, B/b kokardka
	private static final String[] BED_BACK = {
		"........................................",
		".......OOOOOO.....OOOOO.....OOOOOO......",
		".....OODDDDDDOO.OODDDDDOO.OODDDDDDOO....",
		"....ODDDDDDDDDDODDDDDDDDDODDDDDDDDDO....",
		"....ODDDDDDDDDDdDDDDDDDDDdDDDDDDDDDO....",
		"....ODDDDDDDDDDdDDDDDDDDDdDDDDDDDDDO....",
		"....OLDDDDDDDDddDDDDDDDDddDDDDDDDDLO....",
		"...OLLLLDDDDDDddDDDDDDDDddDDDDDDLLLLO...",
		".OOllllLDDDDDDddDDDDDDDDddDDDDDDLllllOO.",
		".OlllllLDDDDDDddDccccccDddDDDDDDLlllllO.",
		"OllllllLDDDccccccccccccccccccDDDLllllllO",
		"OLLLLLLLDCCCCCCCCCCCCCCCCCCCCCCDLLLLLLLO",
		"OLLLLLLLCCCCCCCCCCCCCCCCCCCCCCCCLLLLLLLO",
		"OLLLLLLLDCCCCCCCCCCCCCCCCCCCCCCDLLLLLLLO",
		"OLLLLLLLDDDCCCCCCCCCCCCCCCCCCDDDLLLLLLLO",
		"OLLLLLLLLLL..................LLLLLLLLLLO",
		"OLLLLLLLLLL..................LLLLLLLLLLO",
		"OLLLLLLLLLL..................LLLLLLLLLLO",
		".OLLLLLLLL....................LLLLLLLLO.",
		".OOLLLLLOL....................LOLLLLLOO.",
		"...OOLOO........................OOLOO...",
		".....O............................O....."
	};

	private static final String[] BED_FRONT = {
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"........................................",
		"..........OOO.OOO.......................",
		".........OBBBOBBBO......................",
		"........OBBBBbBBBBO.....................",
		".......OBBBbBbBbBBBO....................",
		"........OBBBBbBBBBOlOOOOOOOOOOO.........",
		".........OOObBbOOOllllllllllllO.........",
		".........OObBOBbOlLLlLLlLLlLLlO.........",
		".........OlOOlOOlLLlLLlLLlLLlLO.........",
		".........OLLlLLlLLlLLlLLlLLlLLO.........",
		".........OLlLLlLLlLLlLLlLLlLLlO.........",
		".........OOOOOOOOOOOOOOOOOOOOOO.........",
		"........................................"
	};

	private static final int BED_W = 40;
	private static final int BED_H = 22;
	/** rząd siatki, na którym stoją łapy zwierzaka (na poduszce) */
	private static final int BED_FEET_ROW = 15;

	private static int mix(int c, float t) {
		int r = Math.round(((c >> 16) & 255) + (255 - ((c >> 16) & 255)) * t);
		int gr = Math.round(((c >> 8) & 255) + (255 - ((c >> 8) & 255)) * t);
		int b = Math.round((c & 255) + (255 - (c & 255)) * t);
		return 0xFF000000 | (r << 16) | (gr << 8) | b;
	}

	private static int bedPaint(char ch, int col) {
		switch (ch) {
			case 'O': return shade(col, 0.28f);
			case 'L': return mix(col, 0.55f);
			case 'l': return mix(col, 0.70f);
			case 'D': return shade(col, 0.80f);
			case 'd': return shade(col, 0.60f);
			case 'C': return col;
			case 'c': return mix(col, 0.20f);
			case 'B': return mix(col, 0.12f);
			case 'b': return shade(col, 0.70f);
			default: return 0;
		}
	}

	private void drawBedSprite(GuiGraphicsExtractor g, String[] rows, int x0, int y0, int cell, int col) {
		for (int y = 0; y < rows.length; y++) {
			String row = rows[y];
			int x = 0;
			while (x < row.length()) {
				char ch = row.charAt(x);
				int run = 1;
				while (x + run < row.length() && row.charAt(x + run) == ch) {
					run++;
				}
				int paint = bedPaint(ch, col);
				if (paint != 0) {
					g.fill(x0 + x * cell, y0 + y * cell, x0 + (x + run) * cell, y0 + (y + 1) * cell, paint);
				}
				x += run;
			}
		}
	}

	private int bedColor() {
		int skin = PetManager.get().main().bedSkin;
		if (skin > 0) {
			return Skins.bedColor(skin);
		}
		return BED_COLORS[Math.floorMod(data.bedColor, BED_COLORS.length)];
	}

	/** Tył posłania (i płotek kojca): rysowany PRZED zwierzakiem. */
	void drawBed(GuiGraphicsExtractor g, int h) {
		int cell = bedCell();
		int gy = Math.round(h - data.groundOffset);
		int x0 = Math.round(bedCenter()) - BED_W * cell / 2;
		int y0 = gy - BED_H * cell;

		drawBedSprite(g, BED_BACK, x0, y0, cell, bedColor());
	}

	/** Przedni panel z kokardką: rysowany PO zwierzaku, więc zwierzak siedzi "w środku". */
	void drawBedFront(GuiGraphicsExtractor g, int h) {
		int cell = bedCell();
		int gy = Math.round(h - data.groundOffset);
		int x0 = Math.round(bedCenter()) - BED_W * cell / 2;
		int y0 = gy - BED_H * cell;
		drawBedSprite(g, BED_FRONT, x0, y0, cell, bedColor());
	}

	/** Kłębek wełny dla kota (pixel-art, obraca się w miarę toczenia). */
	private void drawYarn(GuiGraphicsExtractor g, int cx, int cy) {
		int phase = Math.floorMod(Math.round(bx / 2f), 4);
		for (int j = 0; j < 12; j++) {
			float dy = j - 5.5f;
			int half = (int) Math.round(Math.sqrt(Math.max(0f, 36f - dy * dy)));
			for (int i = -half; i < half; i++) {
				int color;
				if (i == -half || i == half - 1 || j == 0 || j == 11) {
					color = 0xFF7B241C;
				} else if (((i + j + phase) & 3) == 0) {
					color = 0xFFE8766B;
				} else {
					color = 0xFFC0392B;
				}
				g.fill(cx + i, cy - 6 + j, cx + i + 1, cy - 5 + j, color);
			}
		}
	}

	/** Zabawka zależna od gatunku: kość (pies), kłębek (kot), piłka (lis). */
	private void drawToy(GuiGraphicsExtractor g) {
		PetType t = data.petType();
		if (t.isFeline()) {
			drawYarn(g, Math.round(bx), Math.round(by));
		} else {
			g.item(t == PetType.WOLF ? boneStack : ballStack, Math.round(bx - 8f), Math.round(by - 8f));
		}
	}

	private void drawCups(GuiGraphicsExtractor g) {
		int gy = Math.round(groundY());
		int[] cols = {0xFFD8433A, 0xFF3A78D8, 0xFFE0B83A};
		Font f = Minecraft.getInstance().font;
		for (int i = 0; i < 3; i++) {
			int cc = Math.round(cupCenter(i));
			int lift = Math.round(cupLift[i] * 15f);
			if (i == cupTreat && cupsPhase != 0) {
				int by = gy - 7;
				boolean show = cupUp[i];
				if (cupsPhase == 1) {
					// jagoda spada z góry (od 0,15 s do 0,75 s), potem leży pod kubkiem
					float e = 1.9f - cupsTimer;
					float fall = Math.max(0f, Math.min(1f, (e - 0.15f) / 0.6f));
					by = gy - 7 - Math.round((1f - fall * fall) * 34f);
					show = e >= 0.1f && e < 1.2f;
				}
				if (show) {
					drawBerry(g, cc - 3, by);
				}
			}
			int top = gy - lift - 14;
			for (int r = 0; r < 14; r++) {
				int half = 4 + Math.round(2f * r / 13f);
				int col = r < 2 ? shade(cols[i], 0.25f) : r >= 12 ? mix(cols[i], 0.35f) : cols[i];
				g.fill(cc - half - 1, top + r, cc + half + 1, top + r + 1, shade(cols[i], 0.4f));
				g.fill(cc - half, top + r, cc + half, top + r + 1, col);
				if (r >= 2 && r < 12) {
					g.fill(cc - half + 1, top + r, cc - half + 2, top + r + 1, mix(cols[i], 0.25f));
				}
			}
			if (cupsPhase == 0 && lift < 2) {
				String q = "?";
				g.text(f, q, cc - f.width(q) / 2, top - 10, 0xFFFFFF55);
			}
		}
	}

	/** Jagoda (smaczek): czerwona kulka z odblaskiem i zielonym listkiem, 6x6 px. */
	private static void drawBerry(GuiGraphicsExtractor g, int x0, int y0) {
		g.fill(x0 + 1, y0, x0 + 5, y0 + 6, 0xFF5A0E18);
		g.fill(x0, y0 + 1, x0 + 6, y0 + 5, 0xFF5A0E18);
		g.fill(x0 + 1, y0 + 1, x0 + 5, y0 + 5, 0xFFD8283C);
		g.fill(x0 + 1, y0 + 1, x0 + 2, y0 + 2, 0xFFFF8A96);
		g.fill(x0 + 2, y0 - 2, x0 + 4, y0, 0xFF3FA040);
	}

	private void drawLaser(GuiGraphicsExtractor g) {
		int ix = Math.round(lx);
		int iy = Math.round(ly);
		g.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0x33FF2020);
		g.fill(ix - 2, iy - 2, ix + 3, iy + 3, 0x88FF3030);
		g.fill(ix - 1, iy - 1, ix + 2, iy + 2, 0xFFFF2020);
		g.fill(ix, iy, ix + 1, iy + 1, 0xFFFFC0C0);
	}

	public float centerX() {
		return x;
	}

	public float feetY() {
		return lastFeet;
	}

	public float topY() {
		return hy0;
	}

	// ---- ubranka: obroża, szalik, kokardka, czapka (pixel-art na głowie) ----

	private static int dye(int i) {
		return DYE[Math.floorMod(i, DYE.length)];
	}

	/** Prostokąt z ciemnym obrysem (styl pixel-art). */
	private static void box(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int col) {
		g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, shade(col, 0.35f));
		g.fill(x0, y0, x1, y1, col);
	}

	private void drawOutfit(GuiGraphicsExtractor g, float feet, float bbH, float shake) {
		PetData d = data;
		if (d.collar < 0 && d.hat <= 0 && d.scarf < 0 && d.bow < 0 && d.glasses <= 0 && d.phones < 0) {
			return;
		}
		if (state == State.BELLY) {
			return;
		}
		PetType t = d.petType();
		float px = d.size * t.sizeMul;
		float headFrac;
		float headW;
		if (t == PetType.WOLF) {
			headFrac = 0.70f;
			headW = 0.40f;
		} else if (t == PetType.CAT || t == PetType.OCELOT) {
			headFrac = 0.62f;
			headW = 0.34f;
		} else if (t == PetType.PARROT) {
			headFrac = 0.78f;
			headW = 0.30f;
		} else if (t == PetType.CHICKEN) {
			headFrac = 0.74f;
			headW = 0.26f;
		} else if (t == PetType.RABBIT) {
			headFrac = 0.72f;
			headW = 0.34f;
		} else if (t == PetType.PIG) {
			headFrac = 0.70f;
			headW = 0.45f;
		} else if (t == PetType.AXOLOTL) {
			headFrac = 0.60f;
			headW = 0.45f;
		} else if (t == PetType.HAMSTER) {
			headFrac = 0.60f;
			headW = 0.40f;
		} else {
			headFrac = 0.54f;
			headW = 0.42f;
		}
		if (state == State.SLEEP) {
			headFrac -= t == PetType.HAMSTER ? 0.40f : 0.22f;
		} else if (state == State.EAT || state == State.WHIMPER || state == State.CUPS) {
			headFrac -= 0.12f;
		}
		// siedzenie: głowa podnosi się i cofa razem z tułowiem, akcesoria płynnie jadą za nią
		boolean sitPose = state == State.SIT || state == State.PETTED || state == State.SHELTER
			|| state == State.WHIMPER || state == State.BATH;
		long nowN = System.nanoTime();
		float fdt = lastOutfitNanos == 0L ? 0f : Math.min(0.1f, (nowN - lastOutfitNanos) / 1.0e9f);
		lastOutfitNanos = nowN;
		float target = sitPose ? 1f : 0f;
		sitBlend += (target - sitBlend) * Math.min(1f, fdt * 10f);
		float sitUp;
		float sitBack;
		if (t == PetType.FOX) {
			sitUp = 0.26f;
			sitBack = 0.09f;
		} else if (t == PetType.WOLF) {
			sitUp = 0.18f;
			sitBack = 0.07f;
		} else if (t == PetType.CAT || t == PetType.OCELOT) {
			sitUp = 0.19f;
			sitBack = 0.06f;
		} else if (t == PetType.HAMSTER) {
			sitUp = 0.36f;
			sitBack = 0.13f;
		} else if (t == PetType.RABBIT) {
			sitUp = 0.12f;
			sitBack = 0.04f;
		} else {
			sitUp = -0.04f;
			sitBack = 0f;
		}
		if (state != State.SLEEP) {
			headFrac += sitUp * sitBlend;
		}
		float hw = headW * px;
		float backShift = state == State.SLEEP ? 0f : -dir * sitBack * px * sitBlend;
		float headDx = t == PetType.HAMSTER ? 0.18f : 0.10f;
		int cx = Math.round(x + dir * headDx * px + d.accDx * 2f + shake + backShift);
		int cy = Math.round(feet - bbH * px * headFrac + d.accDy * 2f);
		int u = Math.max(1, Math.round(px / 28f));
		int half = Math.round(hw / 2f);
		int neckY = cy + Math.round(hw * 0.42f);

		// obroża
		if (d.collar >= 0) {
			int c = dye(d.collar);
			box(g, cx - half - u, neckY, cx + half + u, neckY + 2 * u, c);
			box(g, cx - u, neckY + 2 * u, cx + u, neckY + 4 * u, 0xFFE8C040);
		}
		// szalik z ogonem
		if (d.scarf >= 0) {
			int sc = dye(d.scarf);
			int sy = neckY + (d.collar >= 0 ? 2 * u : 0);
			int sx0 = cx - half - 2 * u;
			int sx1 = cx + half + 2 * u;
			box(g, sx0, sy, sx1, sy + 3 * u, sc);
			for (int i = sx0; i < sx1; i += 4 * u) {
				g.fill(i, sy, Math.min(i + 2 * u, sx1), sy + 3 * u, mix(sc, 0.28f));
			}
			int tx = dir > 0 ? sx1 - 3 * u : sx0 + u;
			box(g, tx, sy + 3 * u, tx + 2 * u, sy + 8 * u, sc);
			g.fill(tx, sy + 6 * u, tx + 2 * u, sy + 7 * u, mix(sc, 0.28f));
			g.fill(tx, sy + 7 * u, tx + 2 * u, sy + 8 * u, mix(sc, 0.5f));
		}
		// kokardka przy uchu
		if (d.bow >= 0) {
			int bc = dye(d.bow);
			int bxc = cx - Math.round(half * 0.65f);
			int byc = cy - Math.round(hw * 0.38f);
			box(g, bxc - 4 * u, byc - 2 * u, bxc - u, byc + u, bc);
			box(g, bxc + u, byc - 2 * u, bxc + 4 * u, byc + u, bc);
			box(g, bxc - u, byc - u, bxc + u, byc + u, shade(bc, 0.7f));
		}
		// słuchawki
		// czapka dodatkowo unosi się z głową, gdy zwierzak siedzi
		int hb = cy - Math.round(hw * 0.46f) - (sitUp > 0f ? Math.round(sitBlend * 0.06f * px) : 0);
		if (d.phones >= 0) {
			int pc = dye(d.phones);
			int gray = 0xFF55585C;
			box(g, cx - half, hb - 2 * u, cx + half, hb, gray);
			g.fill(cx - half, hb, cx - half + u, cy, shade(gray, 0.8f));
			g.fill(cx + half - u, hb, cx + half, cy, shade(gray, 0.8f));
			box(g, cx - half - 2 * u, cy - u, cx - half + u, cy + 3 * u, pc);
			box(g, cx + half - u, cy - u, cx + half + 2 * u, cy + 3 * u, pc);
		}
		// okulary
		if (d.glasses > 0) {
			int ey = cy + Math.round(hw * 0.02f);
			int off = Math.round(half * 0.48f);
			if (d.glasses == 1) {
				int frame = 0xFF1D1D21;
				for (int k = -1; k <= 1; k += 2) {
					int ex = cx + k * off;
					box(g, ex - 2 * u, ey - u, ex + 2 * u, ey + 2 * u, frame);
					g.fill(ex - u, ey, ex + u, ey + u, 0xFFBFE6FF);
				}
				g.fill(cx - off + 2 * u, ey, cx + off - 2 * u, ey + u, frame);
			} else if (d.glasses == 2) {
				int black = 0xFF1D1D21;
				box(g, cx - Math.round(half * 0.85f), ey - u, cx + Math.round(half * 0.85f), ey + 2 * u, black);
				g.fill(cx - off, ey - u, cx - off + u, ey, 0xFF8C8C96);
				g.fill(cx + off, ey - u, cx + off + u, ey, 0xFF8C8C96);
			} else {
				for (int k = -1; k <= 1; k += 2) {
					int ex = cx + k * off;
					box(g, ex - 2 * u, ey - u, ex + 2 * u, ey + 2 * u, 0xFFF38BAA);
					g.fill(ex - u, ey - u, ex, ey, 0xFFF9FFFE);
				}
				g.fill(cx - off + 2 * u, ey, cx + off - 2 * u, ey + u, 0xFF1D1D21);
			}
			// zauszniki: ramiona sięgają od oprawki do uszu i zahaczają się za nimi
			int armCol = d.glasses == 3 ? 0xFFF38BAA : 0xFF1D1D21;
			int inner = d.glasses == 2 ? Math.round(half * 0.85f) : off + 2 * u;
			int outer = half + u;
			if (outer > inner) {
				for (int k = -1; k <= 1; k += 2) {
					int xa = cx + k * inner;
					int xb = cx + k * outer;
					g.fill(Math.min(xa, xb), ey, Math.max(xa, xb), ey + u, armCol);
					int hx = k > 0 ? xb : xb - u;
					g.fill(hx, ey, hx + u, ey + 3 * u, armCol);
					g.fill(hx, ey + 2 * u, hx + u, ey + 3 * u, shade(armCol, 0.7f));
				}
			}
		}
		// czapka
		if (d.hat == 1) {
			int rows = 7;
			for (int r = 0; r < rows; r++) {
				int hwRow = Math.max(u, Math.round((rows - r) * u * 0.9f));
				int col = (r / 2) % 2 == 0 ? 0xFFF38BAA : 0xFFFED83D;
				g.fill(cx - hwRow - 1, hb - (r + 1) * u, cx + hwRow + 1, hb - r * u, shade(col, 0.4f));
				g.fill(cx - hwRow, hb - (r + 1) * u, cx + hwRow, hb - r * u, col);
			}
			box(g, cx - u, hb - rows * u - 2 * u, cx + u, hb - rows * u, 0xFFF9FFFE);
		} else if (d.hat == 2) {
			int black = 0xFF1D1D21;
			box(g, cx - half - u, hb - u, cx + half + u, hb, black);
			box(g, cx - Math.round(half * 0.7f), hb - 7 * u, cx + Math.round(half * 0.7f), hb - u, black);
			g.fill(cx - Math.round(half * 0.7f), hb - 3 * u, cx + Math.round(half * 0.7f), hb - u, 0xFFB02E26);
		} else if (d.hat == 3) {
			int red = 0xFFB02E26;
			int tipX = cx + Math.round(dir * half * 0.6f);
			box(g, cx - half + u, hb - 5 * u, cx + half - u, hb - 2 * u, red);
			box(g, tipX - 2 * u, hb - 7 * u, tipX + 2 * u, hb - 5 * u, red);
			box(g, tipX - u, hb - 9 * u, tipX + u, hb - 7 * u, 0xFFF9FFFE);
			box(g, cx - half - u, hb - 2 * u, cx + half + u, hb, 0xFFF9FFFE);
		} else if (d.hat == 4) {
			int gold = 0xFFFED83D;
			box(g, cx - half, hb - 3 * u, cx + half, hb, gold);
			for (int k = -1; k <= 1; k++) {
				int pxk = cx + k * (half - u);
				box(g, pxk - u, hb - 5 * u, pxk + u, hb - 3 * u, gold);
			}
			g.fill(cx - 1, hb - 2 * u, cx + 1, hb - u, 0xFFB02E26);
		}
	}

	/** Chomik nie jest mobem z gry: rysuję go własnym pixel-artem (HamsterArt) zgodnie ze stanem. */
	private void drawHamster(GuiGraphicsExtractor g, float feet, float px, float shake) {
		HamsterArt.Pose pose;
		int eyes = HamsterArt.EYES_OPEN;
		boolean yawn = state == State.YAWN;
		boolean sad = state == State.WHIMPER || scared;
		float dip = 0f;
		switch (state) {
			case SLEEP:
				pose = HamsterArt.Pose.SLEEP;
				break;
			case BELLY:
				pose = HamsterArt.Pose.BELLY;
				break;
			case SIT:
			case PETTED:
			case SHELTER:
			case WHIMPER:
			case BATH:
				pose = HamsterArt.Pose.SIT;
				break;
			case EAT:
			case BOWL:
			case CUPS:
				pose = HamsterArt.Pose.EAT;
				dip = 1f;
				break;
			case HELD:
			case FALL:
				pose = HamsterArt.Pose.HELD;
				break;
			default:
				pose = HamsterArt.Pose.STAND;
				break;
		}
		if (state == State.PETTED || state == State.HAPPY || state == State.TRICK) {
			eyes = HamsterArt.EYES_HAPPY;
		} else if (state == State.SLEEP || yawn) {
			eyes = HamsterArt.EYES_CLOSED;
		}
		HamsterArt.draw(g, x + shake, feet, px, dir, pose, moving, running, eyes, yawn, sad, dip, stateTime, data.variant);
	}

	/** Pierwsza faza rysowania: sam zwierzak (model z gry) i jego ubranka. */
	void renderBody(GuiGraphicsExtractor g, boolean screenOpen, boolean backLayer) {
		int w = g.guiWidth();
		int h = g.guiHeight();
		frame(w, h);

		boolean hidden = state == State.HIDING;
		if (backLayer && !hidden) {
			return;
		}

		LivingEntity e = ensureEntity();
		if (e == null) {
			return;
		}

		float px = data.size * data.petType().sizeMul;
		float bbH = e.getBbHeight();
		float hop = 0f;
		if (state == State.HAPPY) {
			hop = -Math.abs((float) Math.sin(stateTime * 9f)) * 0.3f * px;
		}
		if (state == State.EAT) {
			// kęs: pyszczek podskakuje przy każdym ugryzieniu
			float kick = biteKick();
			hop = -kick * 0.035f * px;
		}
		if (state == State.BELLY) {
			PetType bt = data.petType();
			if (bt == PetType.CHICKEN || bt == PetType.HAMSTER) {
				hop = -(float) Math.abs(Math.sin(stateTime * 7f)) * 0.05f * px;
			} else {
				// odwrócony model (Dinnerbone) wisi 0,1 bloku nad ziemią: opuszczamy go, żeby grzbiet dotykał podłoża
				hop = 0.1f * px;
			}
		}
		if (state == State.SLEEP) {
			// spokojny oddech
			hop = -(float) Math.abs(Math.sin(System.nanoTime() / 6.0e8)) * 0.012f * px;
		}
		if (state == State.BATH) {
			hop = -Math.abs((float) Math.sin(stateTime * 5f)) * 0.03f * px;
		}
		if (state == State.TRICK) {
			hop = furnUse >= 0 ? (furnUse == 0 ? -Math.abs((float) Math.sin(stateTime * 9f)) * 0.05f * px
				: furnUse == 2 ? -Math.abs((float) Math.sin(stateTime * 6f)) * 0.1f * px : 0f)
				: digging ? -Math.abs((float) Math.sin(stateTime * 12f)) * 0.04f * px
				: trickKind == 1 ? -Math.abs((float) Math.sin(stateTime * 5f)) * 0.5f * px
				: -Math.abs((float) Math.sin(stateTime * 10f)) * 0.1f * px;
		}
		if (state == State.CHASE && pounceT > 0f) {
			// skok na kropkę lasera
			hop = -(float) Math.sin(Math.PI * (1f - pounceT / 0.45f)) * 0.35f * px;
		}
		// chód małych zwierzaków: podskoki królika, dziobanie kury, kołysanie reszty
		if (moving && hop == 0f) {
			PetType pt = data.petType();
			float amp = pt == PetType.RABBIT ? 0.14f : pt == PetType.PARROT ? 0.05f : pt == PetType.CHICKEN ? 0.03f
				: pt == PetType.AXOLOTL ? 0.04f : pt == PetType.PIG || pt == PetType.OCELOT ? 0.02f : 0f;
			hop = -(float) Math.abs(Math.sin(System.nanoTime() / (running ? 8.0e7 : 1.2e8))) * amp * px;
		}
		float feet = y - liftCur + hop - jumpLift;
		float cy = feet - bbH * px / 2f;
		lastFeet = feet;
		lastBbH = bbH;

		// drżenie ze strachu
		float shake = 0f;
		if (state == State.SHAKE) {
			shake = (float) Math.sin(System.nanoTime() / 1.5e7) * 4f;
		}
		if (scared && state != State.HIDING) {
			shake = (float) Math.sin(System.nanoTime() / 2.0e7) * 1.4f;
		}

		// patrzy w kierunku marszu (nie śledzi już kursora myszki)
		float mx = x + dir * 100f;
		float my = cy;
		// w trybie aportu patrzy na piłkę
		if (fetchMode && ballActive && (state == State.IDLE || state == State.SIT)) {
			mx = bx;
			my = by;
		}
		if (state == State.SLEEP) {
			my = cy + 120f;
		}
		if (state == State.EAT) {
			// głowa schylona do jedzenia i kiwa się przy gryzieniu
			my = cy + 70f + (float) Math.sin(stateTime * 16f) * 25f + biteKick() * 30f;
		}
		if (state == State.BOWL) {
			my = cy + 70f + (float) Math.sin(stateTime * 12f) * 18f;
		}
		if (state == State.YAWN) {
			// ziewa: głowa do góry
			my = cy - 90f;
		}
		if (state == State.WHIMPER) {
			// smutny: głowa opuszczona
			my = cy + 90f;
		}

		float halfH = (bbH / 2f + 0.7f) * px;
		int x0 = Math.round(x + shake - 1.4f * px);
		int x1 = Math.round(x + shake + 1.4f * px);
		int y0 = Math.round(cy - halfH);
		int y1 = Math.round(cy + halfH);
		// ukryty zwierzak jest rysowany w warstwie ZA paskami, widoczny normalnie w warstwie przedniej
		if (backLayer == hidden) {
			if (data.petType() == PetType.HAMSTER) {
				drawHamster(g, feet, px, shake);
			} else {
				InventoryScreen.extractEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.round(px), 0.0f, mx, my, e);
			}
		}

		hx0 = x - 0.6f * px;
		hx1 = x + 0.6f * px;
		hy0 = feet - bbH * px;
		hy1 = feet;
		if (backLayer || hidden) {
			return;
		}
		drawOutfit(g, feet, bbH, shake);
	}

	/** Druga faza (po przednim panelu posłania): nazwa, dymek, jedzenie, zabawki i cząsteczki. */
	void renderOverlay(GuiGraphicsExtractor g, boolean screenOpen) {
		Minecraft mc = Minecraft.getInstance();
		boolean hidden = state == State.HIDING;
		float px = data.size * data.petType().sizeMul;
		float feet = lastFeet;
		float bbH = lastBbH;

		Font font = mc.font;
		// gdy zwierzak siedzi (lub leży), nazwa i dymek są wyżej, żeby nie nachodziły na zwierzaka
		boolean sitLike = state == State.SIT || state == State.PETTED || state == State.SLEEP || state == State.SHELTER
			|| state == State.WHIMPER || state == State.BATH;
		float labelY = hy0 - 11f - (sitLike ? Math.max(8f, 0.18f * scaled()) : 0f);

		// nazwa
		if (!hidden && (data.showName || screenOpen)) {
			String name = data.name;
			int tw = font.width(name);
			g.text(font, name, Math.round(x - tw / 2f), Math.round(labelY), 0xFFFFFFFF);
		}

		// dymek
		if (bubble != null && bubbleTime > 0f) {
			String s = bubble.getString();
			int tw = font.width(s);
			int bx = Math.round(x - tw / 2f);
			int by = Math.round(labelY - 13f);
			g.fill(bx - 3, by - 2, bx + tw + 3, by + 10, 0xC0000000);
			g.text(font, s, bx, by, 0xFFFFFF55);
		}

		// głodny: ikona jedzenia nad głową
		if (!hidden && data.hunger < 25f && state != State.SLEEP && state != State.EAT && (bubble == null || bubbleTime <= 0f)) {
			float bob = (float) Math.sin(System.nanoTime() / 2.5e8) * 2f;
			ItemStack icon = data.petType().foods.get(0).stack();
			g.item(icon, Math.round(x - 8f), Math.round(labelY - 17f + bob));
		}

		// jedzenie przy pysku
		if (state == State.EAT && !eatingItem.isEmpty() && stateTime < 1.9f) {
			// jedzenie "wsuwa się" w pysk: zbliża się i opada z każdym kęsem
			float frac = Math.min(1f, stateTime / 1.9f);
			float kick = biteKick();
			float ix = x + dir * (0.62f - 0.22f * frac) * px - 8f;
			float iy = feet - bbH * px * (0.42f - 0.14f * frac) - 8f + kick * 3f;
			g.item(eatingItem, Math.round(ix), Math.round(iy));
		}

		if (!hidden) {
			drawFoamAndDirt(g);
		}

		// piłka
		if (ballActive) {
			drawToy(g);
		}
		if (laserMode) {
			drawLaser(g);
		}
		if (cupsMode) {
			drawCups(g);
		}

		// cząsteczki: serduszka, łzy i Z
		for (Particle p : particles) {
			if (p.text != null) {
				g.text(font, p.text, Math.round(p.x) - font.width(p.text) / 2, Math.round(p.y), p.textColor);
			} else if (p.color != 0) {
				int cx = Math.round(p.x);
				int cyy = Math.round(p.y);
				g.fill(cx, cyy, cx + 2, cyy + 2, p.color);
			} else if (p.heart) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED,
					Identifier.withDefaultNamespace("hud/heart/full"), Math.round(p.x - 4.5f), Math.round(p.y), 9, 9);
			} else {
				g.text(font, "z", Math.round(p.x), Math.round(p.y), 0xFFB0C8FF);
			}
		}
	}
}
