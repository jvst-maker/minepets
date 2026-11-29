package com.minepets;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Cała logika zwierzaka: autonomiczne zachowanie, potrzeby, interakcje i rysowanie na HUD.
 *
 * Zwierzak to prawdziwy mob z gry (wilk/kot/lis) rysowany tą samą metodą, którą gra rysuje
 * modele w ekwipunku. Animacja chodu pochodzi z oryginalnych modeli.
 */
public final class PetController {
	public enum State { IDLE, WALK, CHASE, SIT, SLEEP, EAT, HAPPY, PETTED, HELD, FALL, FETCH_GO, FETCH_BACK, GO_BED, BELLY, HIDE_GO, HIDING }

	/** zielony, żółty, niebieski, czerwony, pomarańczowy (kolory barwników z gry) */
	public static final int[] BED_COLORS = {0xFF5E7C16, 0xFFFED83D, 0xFF3C44AA, 0xFFB02E26, 0xFFF9801D};

	private static final PetController INSTANCE = new PetController();

	public static PetController get() {
		return INSTANCE;
	}

	public final PetData data = PetData.load();

	private State state = State.IDLE;
	private float stateTime;
	private float idleDur = 2f;
	private float sitDur = 5f;

	/** pozycja środka zwierzaka i jego stóp w pikselach GUI */
	private float x = -1f;
	private float y;
	private float vy;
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
		/** niezerowy = okruszek jedzenia w tym kolorze (ARGB) */
		int color;
	}

	private PetController() {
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
			say(Component.translatable("minepets.say.hide", data.name), 3f);
		} else {
			stopHide();
		}
	}

	private void stopHide() {
		hideMode = false;
		if (state == State.HIDE_GO || state == State.HIDING) {
			setState(State.IDLE);
		}
	}

	private void found() {
		hideMode = false;
		data.happiness = Math.min(100f, data.happiness + 10f);
		say(Component.translatable("minepets.say.found", data.name), 3.5f);
		play(data.petType().soundHappy, 1.2f, 0.7f);
		spawnHeart();
		spawnHeart();
		spawnHeart();
		setState(State.HAPPY);
	}

	private boolean wantsChase() {
		return (playMode && hasLook) || laserMode;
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

	private float bedLift() {
		return (BED_H - BED_FEET_ROW) * bedCell();
	}

	public boolean bedHit(double mx, double my) {
		if (!data.bedEnabled || lastW <= 0) {
			return false;
		}
		float ground = lastH - data.groundOffset;
		float top = ground - Math.max(BED_H * bedCell(), data.bedStyle == 1 ? 0.8f * data.size : 0f);
		return Math.abs(mx - bedCenter()) <= bedWidth() / 2f && my >= top && my <= ground + 6f;
	}

	public void setBedX(double mx) {
		if (lastW > 0) {
			data.bedX = (float) Math.max(0.05, Math.min(0.95, mx / lastW));
		}
	}

	private void startSleep() {
		if (data.bedEnabled && lastW > 0 && Math.abs(bedCenter() - x) > 24f) {
			targetX = bedCenter();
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
		// dłuższe głaskanie: zwierzak przewraca się na grzbiet i prosi o drapanie brzuszka
		strokeWindow = 2.5f;
		strokeCount++;
		if (state != State.BELLY && strokeCount >= 7 && state != State.HELD && state != State.FALL
			&& state != State.EAT) {
			setState(State.BELLY);
			petTimer = 1.2f;
			say(Component.translatable("minepets.say.belly", data.name), 3f);
			play(data.petType().soundHappy, 1.0f, 0.6f);
		}
		petReaction();
		spawnHeart();
	}

	private void petReaction() {
		if (state == State.BELLY) {
			petTimer = 1.2f;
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
			say(Component.translatable("minepets.say.full", data.name), 3f);
			play(data.petType().soundHungry, 1.2f, 0.4f);
			return false;
		}
		wake();
		eatFavorite = food.favorite();
		data.hunger = Math.min(100f, data.hunger + food.nutrition());
		data.happiness = Math.min(100f, data.happiness + food.joy() + (food.favorite() ? 8 : 0));
		eatingItem = food.stack();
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
		setState(State.HELD);
		play(data.petType().soundHungry, 1.3f, 0.4f);
	}

	public void moveHeld(double mx, double my) {
		if (state != State.HELD) {
			return;
		}
		x = (float) (mx + heldDx);
		y = (float) (my + heldDy);
		float dx = (float) mx - x;
		if (Math.abs(dx) > 2f) {
			dir = dx > 0 ? 1 : -1;
		}
	}

	public void release() {
		if (state == State.HELD) {
			vy = 0f;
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

	public void typeChanged(PetType previous) {
		if (data.name == null || data.name.isBlank() || data.name.equals(previous.defaultName)) {
			data.name = data.petType().defaultName;
		}
		entity = null;
	}

	public void save() {
		data.save();
	}

	// ------------------------------------------------------------------
	//  Logika
	// ------------------------------------------------------------------

	private void wake() {
		if (state == State.SLEEP || state == State.GO_BED) {
			setState(State.IDLE);
		}
	}

	private void setState(State s) {
		state = s;
		stateTime = 0f;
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
		float r = rng.nextFloat();
		if (data.wander && r < 0.55f) {
			float half = data.size * 0.6f;
			for (int i = 0; i < 6; i++) {
				targetX = half + rng.nextFloat() * Math.max(1f, w - 2f * half);
				if (Math.abs(targetX - x) > 70f) {
					break;
				}
			}
			setState(State.WALK);
		} else if (r < 0.8f) {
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
			x = w * 0.3f;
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
		data.hunger = Math.max(0f, data.hunger - dt / 75f);
		data.happiness = Math.max(0f, data.happiness - dt / (data.hunger < 20f ? 45f : 120f));
		if (state == State.SLEEP) {
			data.energy = Math.min(100f, data.energy + dt * 2f);
		} else {
			data.energy = Math.max(0f, data.energy - dt / 90f);
		}

		stateTime += dt;
		batCd -= dt;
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
		if (saveTimer > 30f) {
			saveTimer = 0f;
			data.save();
		}

		switch (state) {
			case IDLE:
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (wantsChase()) {
					setState(State.CHASE);
				} else if (stateTime > idleDur) {
					decide(w);
				}
				break;
			case WALK: {
				float dx = targetX - x;
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (Math.abs(dx) < 4f) {
					setState(State.IDLE);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(45f * (data.size / 56f) * dt, Math.abs(dx));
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
						play("entity.cat.ambient", 1.3f, 0.4f);
					}
				} else if (stateTime > 2.5f) {
					data.happiness = Math.min(100f, data.happiness + 2f);
					play(data.petType().soundHappy, 1.1f, 0.5f);
					spawnHeart();
					stateTime = 0f;
				}
				break;
			}
			case SIT:
				if (shouldFetch()) {
					setState(State.FETCH_GO);
				} else if (wantsChase()) {
					setState(State.CHASE);
				} else if (stateTime > sitDur) {
					if (data.energy < 50f && rng.nextFloat() < 0.5f) {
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
				if (data.energy >= 98f || stateTime > 180f) {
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
				if (caught && data.petType() == PetType.CAT) {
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
					spawnHeart();
					play(data.petType().soundHappy, 1.1f, 0.6f);
					setState(State.HAPPY);
				}
				break;
			}
			case GO_BED: {
				targetX = bedCenter();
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
				if (!hideMode) {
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
				if (!hideMode) {
					setState(State.IDLE);
				} else if (stateTime > 90f) {
					// nikt nie znalazł: sam wychodzi
					hideMode = false;
					say(Component.translatable("minepets.say.here", data.name), 3.5f);
					play(data.petType().soundHappy, 1.0f, 0.5f);
					setState(State.HAPPY);
				}
				break;
			case HELD:
				break;
			case FALL:
				vy += 900f * dt;
				y += vy * dt;
				if (y >= ground) {
					y = ground;
					vy = 0f;
					setState(State.IDLE);
				}
				break;
			default:
				break;
		}

		// głodny zwierzak się upomina
		if (data.hunger < 20f && hungryCd <= 0f && (state == State.IDLE || state == State.SIT || state == State.WALK)) {
			hungryCd = 45f;
			say(Component.translatable("minepets.say.hungry", data.name), 4f);
			play(data.petType().soundHungry, 1.0f, 0.5f);
		}

		x = Math.max(half, Math.min(w - half, x));
		if (state != State.HELD && state != State.FALL) {
			y = ground;
		}

		// stanie na posłaniu: zwierzak wchodzi na poduszkę
		float liftTarget = 0f;
		if (data.bedEnabled && state != State.HELD && state != State.FALL
			&& Math.abs(x - bedCenter()) < 11f * bedCell()) {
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
				p.vy += 240f * dt;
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
		boolean sitting = state == State.SIT || state == State.PETTED || sleeping;
		PetPoses.apply(e, sitting, sleeping);
		PetPoses.setUpsideDown(e, state == State.BELLY);

		// ruch "w świecie" steruje animacją chodu oryginalnego modelu
		float step = moving ? (running ? 0.22f : 0.11f) : 0f;
		e.xo = pseudoX;
		pseudoX += step;
		e.setPos(pseudoX, 0.0, 0.0);
		e.calculateEntityAnimation(false);
		e.tickCount++;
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

	private void drawBedSprite(GuiGraphics g, String[] rows, int x0, int y0, int cell, int col) {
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
		return BED_COLORS[Math.floorMod(data.bedColor, BED_COLORS.length)];
	}

	/** Tył posłania (i płotek kojca): rysowany PRZED zwierzakiem. */
	private void drawBed(GuiGraphics g, int h) {
		int cell = bedCell();
		int gy = Math.round(h - data.groundOffset);
		int x0 = Math.round(bedCenter()) - BED_W * cell / 2;
		int y0 = gy - BED_H * cell;

		if (data.bedStyle == 1) {
			// płotek kojca za posłaniem: słupki i dwie poprzeczki
			int bw = BED_W * cell;
			int ph = (BED_H + 4) * cell;
			int post = Math.max(3, cell * 2);
			int top = gy - ph;
			int wood = 0xFF8B5A2B;
			int woodDark = 0xFF5B3A1A;
			int woodLight = 0xFFA8733A;
			g.fill(x0, top + 2, x0 + bw, top + 2 + post, wood);
			g.fill(x0, top + 1 + post, x0 + bw, top + 2 + post, woodDark);
			int midY = top + ph / 2;
			g.fill(x0, midY, x0 + bw, midY + post, wood);
			g.fill(x0, midY + post - 1, x0 + bw, midY + post, woodDark);
			for (int i = 0; i < 4; i++) {
				int sx = x0 + (bw - post) * i / 3;
				g.fill(sx, top, sx + post, gy, woodLight);
				g.fill(sx + post - 1, top, sx + post, gy, woodDark);
			}
		}
		drawBedSprite(g, BED_BACK, x0, y0, cell, bedColor());
	}

	/** Przedni panel z kokardką: rysowany PO zwierzaku, więc zwierzak siedzi "w środku". */
	private void drawBedFront(GuiGraphics g, int h) {
		int cell = bedCell();
		int gy = Math.round(h - data.groundOffset);
		int x0 = Math.round(bedCenter()) - BED_W * cell / 2;
		int y0 = gy - BED_H * cell;
		drawBedSprite(g, BED_FRONT, x0, y0, cell, bedColor());
	}

	/** Kłębek wełny dla kota (pixel-art, obraca się w miarę toczenia). */
	private void drawYarn(GuiGraphics g, int cx, int cy) {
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
	private void drawToy(GuiGraphics g) {
		PetType t = data.petType();
		if (t == PetType.CAT) {
			drawYarn(g, Math.round(bx), Math.round(by));
		} else {
			g.renderItem(t == PetType.WOLF ? boneStack : ballStack, Math.round(bx - 8f), Math.round(by - 8f));
		}
	}

	private void drawLaser(GuiGraphics g) {
		int ix = Math.round(lx);
		int iy = Math.round(ly);
		g.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0x33FF2020);
		g.fill(ix - 2, iy - 2, ix + 3, iy + 3, 0x88FF3030);
		g.fill(ix - 1, iy - 1, ix + 2, iy + 2, 0xFFFF2020);
		g.fill(ix, iy, ix + 1, iy + 1, 0xFFFFC0C0);
	}

	public void renderHud(GuiGraphics g, boolean screenOpen, boolean backLayer) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			return;
		}
		if (!data.visible && !screenOpen) {
			return;
		}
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

		float px = data.size;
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
			hop = -(float) Math.abs(Math.sin(stateTime * 7f)) * 0.05f * px;
		}
		if (state == State.CHASE && pounceT > 0f) {
			// skok na kropkę lasera
			hop = -(float) Math.sin(Math.PI * (1f - pounceT / 0.45f)) * 0.35f * px;
		}
		float feet = y - liftCur + hop;
		float cy = feet - bbH * px / 2f;

		if (data.bedEnabled && !backLayer) {
			drawBed(g, h);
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

		float halfH = (bbH / 2f + 0.7f) * px;
		int x0 = Math.round(x - 1.4f * px);
		int x1 = Math.round(x + 1.4f * px);
		int y0 = Math.round(cy - halfH);
		int y1 = Math.round(cy + halfH);
		// ukryty zwierzak jest rysowany w warstwie ZA paskami, widoczny normalnie w warstwie przedniej
		if (backLayer == hidden) {
			InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.round(px), 0.0f, mx, my, e);
		}

		hx0 = x - 0.6f * px;
		hx1 = x + 0.6f * px;
		hy0 = feet - bbH * px;
		hy1 = feet;
		if (backLayer) {
			return;
		}

		if (data.bedEnabled) {
			drawBedFront(g, h);
		}

		Font font = mc.font;
		float labelY = hy0 - 11f;

		// nazwa
		if (!hidden && (data.showName || screenOpen)) {
			String name = data.name;
			int tw = font.width(name);
			g.drawString(font, name, Math.round(x - tw / 2f), Math.round(labelY), 0xFFFFFFFF);
		}

		// dymek
		if (bubble != null && bubbleTime > 0f) {
			String s = bubble.getString();
			int tw = font.width(s);
			int bx = Math.round(x - tw / 2f);
			int by = Math.round(labelY - 13f);
			g.fill(bx - 3, by - 2, bx + tw + 3, by + 10, 0xC0000000);
			g.drawString(font, s, bx, by, 0xFFFFFF55);
		}

		// głodny: ikona jedzenia nad głową
		if (!hidden && data.hunger < 25f && state != State.SLEEP && state != State.EAT && (bubble == null || bubbleTime <= 0f)) {
			float bob = (float) Math.sin(System.nanoTime() / 2.5e8) * 2f;
			ItemStack icon = data.petType().foods.get(0).stack();
			g.renderItem(icon, Math.round(x - 8f), Math.round(labelY - 17f + bob));
		}

		// jedzenie przy pysku
		if (state == State.EAT && !eatingItem.isEmpty() && stateTime < 1.9f) {
			// jedzenie "wsuwa się" w pysk: zbliża się i opada z każdym kęsem
			float frac = Math.min(1f, stateTime / 1.9f);
			float kick = biteKick();
			float ix = x + dir * (0.62f - 0.22f * frac) * px - 8f;
			float iy = feet - bbH * px * (0.42f - 0.14f * frac) - 8f + kick * 3f;
			g.renderItem(eatingItem, Math.round(ix), Math.round(iy));
		}

		// piłka
		if (ballActive) {
			drawToy(g);
		}
		if (laserMode) {
			drawLaser(g);
		}

		// cząsteczki: serduszka i Z
		for (Particle p : particles) {
			if (p.color != 0) {
				int cx = Math.round(p.x);
				int cyy = Math.round(p.y);
				g.fill(cx, cyy, cx + 2, cyy + 2, p.color);
			} else if (p.heart) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED,
					Identifier.withDefaultNamespace("hud/heart/full"), Math.round(p.x - 4.5f), Math.round(p.y), 9, 9);
			} else {
				g.drawString(font, "z", Math.round(p.x), Math.round(p.y), 0xFFB0C8FF);
			}
		}
	}
}
