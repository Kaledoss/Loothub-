package de.loothub.client.cosmetics;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import de.loothub.Loothub;
import de.loothub.client.jobs.WidgetConfig;

/**
 * Kostüm-Sets: die aktuelle Cosmetics-Auswahl (Flügel, Farben, Aura, Krone, Augen, Spuren, Mini-Mes, Haustiere,
 * Hüte, ausgeblendete Rüstung) unter einem Namen speichern und mit einem Klick oder {@code /outfit <Name>} wieder
 * anziehen. Allgemeine Schalter (Cosmetics an/aus, Ego-Perspektive, Jahreszeiten …) gehören nicht dazu.
 */
public final class Outfits {
	/** Ein gespeichertes Kostüm-Set. */
	public static final class Outfit {
		public String name = "";
		/** Feldname → Wert (als JSON-Text). */
		public String data = "{}";
	}

	public static final int MAX = 8;
	private static final Gson GSON = new Gson();
	private static final String[] FIELDS = {"wings", "wingColor", "wingColorOuter", "auraColor", "auraLevels", "crown",
			"crownStyle", "eyeColor", "flyTrail", "riseTrail", "footsteps", "miniMes", "miniMeWings", "miniMeWingColor",
			"miniMeWingColorOuter", "miniMeHat", "miniMeEmotes", "miniMeLife", "miniMeTraits", "headSkins", "headPets",
			"pets", "petHat", "hideHelmet", "hideChest", "hideLegs", "hideBoots", "hideElytra"};

	private Outfits() {
	}

	public static List<Outfit> all() {
		WidgetConfig c = WidgetConfig.get();
		if (c.outfits == null) {
			c.outfits = new ArrayList<>();
		}
		return c.outfits;
	}

	/** Aktuelle Auswahl unter diesem Namen speichern (gleicher Name wird überschrieben). */
	public static boolean save(String name) {
		name = name == null ? "" : name.strip();
		if (name.isEmpty()) {
			return false;
		}
		WidgetConfig c = WidgetConfig.get();
		JsonObject o = new JsonObject();
		for (String f : FIELDS) {
			try {
				Field field = WidgetConfig.class.getField(f);
				o.add(f, GSON.toJsonTree(field.get(c), field.getGenericType()));
			} catch (ReflectiveOperationException | RuntimeException e) {
				Loothub.LOGGER.debug("Kostüm-Set: Feld {} fehlt", f);
			}
		}
		Outfit existing = find(name);
		if (existing == null) {
			if (all().size() >= MAX) {
				return false;
			}
			existing = new Outfit();
			existing.name = name;
			all().add(existing);
		}
		existing.data = o.toString();
		c.save();
		return true;
	}

	/** Kostüm-Set anziehen; true, wenn es das Set gibt. */
	public static boolean apply(String name) {
		Outfit o = find(name);
		if (o == null) {
			return false;
		}
		WidgetConfig c = WidgetConfig.get();
		try {
			JsonObject data = JsonParser.parseString(o.data).getAsJsonObject();
			for (String f : FIELDS) {
				JsonElement v = data.get(f);
				if (v == null) {
					continue;
				}
				try {
					Field field = WidgetConfig.class.getField(f);
					field.set(c, GSON.fromJson(v, field.getGenericType()));
				} catch (ReflectiveOperationException | RuntimeException e) {
					Loothub.LOGGER.debug("Kostüm-Set: {} nicht übernommen", f);
				}
			}
		} catch (RuntimeException e) {
			return false;
		}
		c.save(); // die geänderte Auswahl wird von selbst an den Cosmetics-Server gemeldet
		return true;
	}

	public static void delete(String name) {
		Outfit o = find(name);
		if (o != null) {
			all().remove(o);
			WidgetConfig.get().save();
		}
	}

	public static Outfit find(String name) {
		if (name == null) {
			return null;
		}
		for (Outfit o : all()) {
			if (o.name.equalsIgnoreCase(name.strip())) {
				return o;
			}
		}
		return null;
	}

	/** Trägt man gerade genau dieses Set? */
	public static boolean worn(Outfit o) {
		WidgetConfig c = WidgetConfig.get();
		try {
			JsonObject data = JsonParser.parseString(o.data).getAsJsonObject();
			for (String f : FIELDS) {
				JsonElement v = data.get(f);
				if (v == null) {
					continue;
				}
				Field field = WidgetConfig.class.getField(f);
				if (!GSON.toJsonTree(field.get(c), field.getGenericType()).equals(v)) {
					return false;
				}
			}
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}
}
