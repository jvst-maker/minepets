package com.minepets;

import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.google.gson.reflect.TypeToken;
import com.google.gson.Gson;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Własne tłumaczenia moda: język można zmienić flagą, niezależnie od języka gry. */
final class Tr {
	/** Kody języków w kolejności flag (pionowo). */
	static final String[] CODES = {"pl_pl", "en_gb", "de_de", "fr_fr", "es_es", "ru_ru"};
	static final String[] NAMES = {"Polski", "English (UK)", "Deutsch", "Français", "Español", "Русский"};

	private static final Gson GSON = new Gson();
	private static final Map<String, Map<String, String>> CACHE = new HashMap<>();

	private Tr() {
	}

	private static Map<String, String> load(String code) {
		return CACHE.computeIfAbsent(code, c -> {
			try (var in = Tr.class.getResourceAsStream("/assets/minepets/lang/" + c + ".json")) {
				if (in != null) {
					Type type = new TypeToken<Map<String, String>>() {
					}.getType();
					Map<String, String> m = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), type);
					if (m != null) {
						return m;
					}
				}
			} catch (Exception e) {
				System.err.println("[MinePets] Nie udało się wczytać języka " + c + ": " + e);
			}
			return new HashMap<>();
		});
	}

	/** Aktualny kod języka: wybrany flagą albo (domyślnie) język gry. */
	static String code() {
		String c = PetManager.get().main().lang;
		if (c == null || c.isEmpty()) {
			try {
				c = Minecraft.getInstance().options.languageCode;
			} catch (Exception e) {
				c = "en_us";
			}
		}
		return c == null ? "en_us" : c.toLowerCase(Locale.ROOT);
	}

	/** Indeks flagi odpowiadającej aktualnemu językowi (-1 gdy brak). */
	static int activeIndex() {
		String c = code();
		if (c.equals("en_us")) {
			c = "en_gb";
		}
		for (int i = 0; i < CODES.length; i++) {
			if (CODES[i].equals(c)) {
				return i;
			}
		}
		return -1;
	}

	static void set(String code) {
		PetData m = PetManager.get().main();
		m.lang = code;
		PetManager.get().save();
	}

	static MutableComponent t(String key, Object... args) {
		String s = load(code()).get(key);
		if (s == null) {
			s = load("en_us").get(key);
		}
		if (s == null) {
			return Component.translatable(key, args);
		}
		Object[] conv = new Object[args.length];
		for (int i = 0; i < args.length; i++) {
			conv[i] = args[i] instanceof Component c ? c.getString() : args[i];
		}
		try {
			return Component.literal(String.format(Locale.ROOT, s, conv));
		} catch (Exception e) {
			return Component.literal(s);
		}
	}
}
