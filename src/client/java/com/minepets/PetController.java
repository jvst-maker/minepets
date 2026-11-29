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

/**
 * Cała logika zwierzaka: autonomiczne zachowanie, potrzeby, interakcje i rysowanie na HUD.
 *
 * Zwierzak to prawdziwy mob z gry (wilk/kot/lis) rysowany tą samą metodą, którą gra rysuje
 * modele w ekwipunku. Animacja chodu pochodzi z oryginalnych modeli.
 */
public final class PetController {
	public enum State { IDLE, WALK, CHASE, SIT, SLEEP, EAT, HAPPY, PETTED, HELD, FALL }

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
	}

	public void clearLook() {
		hasLook = false;
	}

	public void setPlayMode(boolean on) {
		playMode = on;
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
		wake();
		data.happiness = Math.min(100f, data.happiness + 1f);
		petReaction();
	}

	/** Głaskanie (przeciąganie myszy po zwierzaku). */
	public void stroke() {
		wake();
		data.happiness = Math.min(100f, data.happiness + 2.5f);
		petReaction();
		spawnHeart();
	}

	private void petReaction() {
		if (state != State.HELD && state != State.FALL && state != State.EAT) {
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
		if (state == State.SLEEP) {
			setState(State.IDLE);
		} else {
			playMode = false;
			setState(State.SLEEP);
		}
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
		if (state == State.SLEEP) {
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

	private void decide(int w) {
		if (data.energy < 25f) {
			setState(State.SLEEP);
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
				if (playMode && hasLook) {
					setState(State.CHASE);
				} else if (stateTime > idleDur) {
					decide(w);
				}
				break;
			case WALK: {
				float dx = targetX - x;
				if (Math.abs(dx) < 4f) {
					setState(State.IDLE);
				} else {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(45f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
				}
				break;
			}
			case CHASE: {
				if (!playMode || !hasLook) {
					setState(State.IDLE);
					break;
				}
				float dx = lookX - x;
				if (Math.abs(dx) > 14f) {
					dir = dx > 0f ? 1 : -1;
					x += dir * Math.min(120f * (data.size / 56f) * dt, Math.abs(dx));
					moving = true;
					running = true;
				} else if (stateTime > 2.5f) {
					data.happiness = Math.min(100f, data.happiness + 2f);
					play(data.petType().soundHappy, 1.1f, 0.5f);
					spawnHeart();
					stateTime = 0f;
				}
				break;
			}
			case SIT:
				if (playMode && hasLook) {
					setState(State.CHASE);
				} else if (stateTime > sitDur) {
					if (data.energy < 50f && rng.nextFloat() < 0.5f) {
						setState(State.SLEEP);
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
				if (eatSounds < 3 && stateTime > 0.2f + eatSounds * 0.7f) {
					eatSounds++;
					play("entity.generic.eat", 0.9f + rng.nextFloat() * 0.3f, 0.5f);
				}
				if (stateTime > 2.4f) {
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

	public void renderHud(GuiGraphics g, boolean screenOpen) {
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
		float feet = y + hop;
		float cy = feet - bbH * px / 2f;

		// dokąd patrzy: za kursorem (gdy ekran otwarty), inaczej w kierunku marszu
		float mx = x + dir * 100f;
		float my = cy;
		if (hasLook && state != State.WALK && state != State.CHASE && state != State.SLEEP && state != State.HELD) {
			mx = lookX;
			my = lookY;
		}
		if (state == State.SLEEP || state == State.EAT) {
			my = cy + 120f;
		}

		float halfH = (bbH / 2f + 0.7f) * px;
		int x0 = Math.round(x - 1.4f * px);
		int x1 = Math.round(x + 1.4f * px);
		int y0 = Math.round(cy - halfH);
		int y1 = Math.round(cy + halfH);
		InventoryScreen.renderEntityInInventoryFollowsMouse(g, x0, y0, x1, y1, Math.round(px), 0.0f, mx, my, e);

		hx0 = x - 0.6f * px;
		hx1 = x + 0.6f * px;
		hy0 = feet - bbH * px;
		hy1 = feet;

		Font font = mc.font;
		float labelY = hy0 - 11f;

		// nazwa
		if (data.showName || screenOpen) {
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
		if (data.hunger < 25f && state != State.SLEEP && state != State.EAT && (bubble == null || bubbleTime <= 0f)) {
			float bob = (float) Math.sin(System.nanoTime() / 2.5e8) * 2f;
			ItemStack icon = data.petType().foods.get(0).stack();
			g.renderItem(icon, Math.round(x - 8f), Math.round(labelY - 17f + bob));
		}

		// jedzenie przy pysku
		if (state == State.EAT && !eatingItem.isEmpty()) {
			float bob = (float) Math.sin(stateTime * 14f) * 1.5f;
			int ix = Math.round(x + dir * 0.55f * px - 8f);
			int iy = Math.round(feet - bbH * px * 0.35f - 8f + bob);
			g.renderItem(eatingItem, ix, iy);
		}

		// cząsteczki: serduszka i Z
		for (Particle p : particles) {
			if (p.heart) {
				g.blitSprite(RenderPipelines.GUI_TEXTURED,
					Identifier.withDefaultNamespace("hud/heart/full"), Math.round(p.x - 4.5f), Math.round(p.y), 9, 9);
			} else {
				g.drawString(font, "z", Math.round(p.x), Math.round(p.y), 0xFFB0C8FF);
			}
		}
	}
}
