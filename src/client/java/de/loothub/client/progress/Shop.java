package de.loothub.client.progress;

import java.util.List;
import java.util.Map;

import net.minecraft.network.chat.Component;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Shop-Artikel: Titel, Abzeichen und Fußspuren-Stile. Preise und Liste kommen vom Server. */
public final class Shop {
	/** Fußspuren-Stile aus dem Shop: Artikel → Wert in den Cosmetics. */
	public static final Map<String, String> STEPS = Map.ofEntries(Map.entry("c_hearts", "hearts"), Map.entry("c_notes", "notes"),
			Map.entry("c_snow", "snow"), Map.entry("c_magic", "magic"), Map.entry("c_soul", "soul"), Map.entry("c_stars", "stars"),
			Map.entry("c_cherry", "cherry"), Map.entry("c_glow", "glow"), Map.entry("c_totem", "totem"),
			Map.entry("c_rainbow", "rainbow"), Map.entry("c_candy", "candy"),
			Map.entry("c_eggs", "eggs"), Map.entry("c_bubbles", "bubbles"), Map.entry("c_spooky", "spooky"));
	/** Kronen-Stile aus dem Shop. */
	public static final Map<String, String> CROWNS = Map.of("k_flower", "flower", "k_ice", "ice", "k_nether", "nether",
			"k_halo", "halo", "k_holly", "holly", "k_easter", "easter", "k_shell", "shell", "k_pumpkin", "pumpkin");
	/** Haustiere aus dem Shop. */
	public static final Map<String, String> PETS = Map.of("p_phoenix", "phoenix", "p_golddragon", "golddragon", "p_xmaspenguin",
			"xmaspenguin", "p_chick", "chick", "p_bat", "bat", "p_parrot", "parrot", "p_starbear", "starbear", "p_crownbear", "crownbear");
	/** Mützen für Mini-Mes und Haustiere: Artikel „h_<mütze>“. */
	public static String hatItem(String hat) {
		return "h_" + hat;
	}

	/** Darf diese Mütze gewählt werden (gekauft)? */
	public static boolean hatAllowed(String hat) {
		return hat == null || hat.isEmpty() || owned(hatItem(hat));
	}

	/** Augen-Effekte aus dem Shop. */
	public static final Map<String, String> EYES = Map.of("e_rainbow", "rainbow");

	/** Shop-Artikel, die ein Cosmetic freischalten (nicht Titel/Abzeichen)? */
	public static boolean isCosmetic(String id) {
		return STEPS.containsKey(id) || CROWNS.containsKey(id) || PETS.containsKey(id) || EYES.containsKey(id) || id.startsWith("h_");
	}

	private Shop() {
	}

	/** Abzeichen der Reihe nach als Zeichen der Schrift loothub:badges (Pixel-Icons von Ludo). */
	private static final java.util.List<String> BADGE_ORDER = java.util.List.of("b_star", "b_heart", "b_diamond", "b_sun",
			"b_moon", "b_flower", "b_sword", "b_bolt", "b_note", "b_skull", "b_crown", "b_fire", "b_leaf", "b_shield", "b_potion",
			"b_emerald", "b_trident", "b_ores", "b_hunter");
	private static final net.minecraft.resources.Identifier BADGE_FONT =
			net.minecraft.resources.Identifier.fromNamespaceAndPath("loothub", "badges");

	/** Abzeichen als Pixel-Icon (eigene Schrift), oder null. */
	public static Component badge(String id) {
		int i = id == null ? -1 : BADGE_ORDER.indexOf(id);
		if (i < 0) {
			return null;
		}
		return Component.literal(String.valueOf((char) (0xE000 + i)))
				.withStyle(s -> s.withFont(new net.minecraft.network.chat.FontDescription.Resource(BADGE_FONT)));
	}

	/** Titel als goldener Text, oder null. */
	public static Component titleText(String id) {
		return titleText(id, "");
	}

	/** Titel mit Verzierung (Ludo-Bildchen links und gespiegelt rechts, Schrift loothub:titles). */
	private static final List<String> TITLE_ORDER = List.of("t_miner", "t_hunter", "t_angler", "t_builder", "t_explorer", "t_collector",
			"t_night", "t_trader", "t_lootking", "t_legend", "t_stormborn", "t_shadow", "t_deep", "t_dragonslayer", "t_archmaster",
			"t_emperor", "t_snowking", "t_eggseeker", "t_sunseeker", "t_pumpkinking", "a_blocks", "a_placed", "a_picked", "a_mobs", "a_fish",
			"a_play", "a_treasures", "a_jobmoney", "a_jumps", "a_dquests", "a_wquests", "a_login", "a_secrets");
	private static final net.minecraft.network.chat.FontDescription TITLE_FONT = new net.minecraft.network.chat.FontDescription.Resource(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("loothub", "titles"));

	private static Component ornament(String id, boolean right) {
		int i = TITLE_ORDER.indexOf(id);
		if (i < 0) {
			return null;
		}
		return Component.literal(String.valueOf((char) (0xE000 + i * 2 + (right ? 1 : 0))))
				.withStyle(s -> s.withFont(TITLE_FONT).withColor(0xFFFFFF));
	}

	/** Titel in seiner Farbe, links und rechts verziert. */
	public static Component titleText(String id, String color) {
		Component text = plainTitle(id, color);
		Component l = text == null ? null : ornament(id, false);
		if (l == null) {
			return text;
		}
		return Component.empty().append(l).append(" ").append(text).append(" ").append(ornament(id, true));
	}

	/** Titel in seiner Farbe (Gold ohne gekaufte Titelfarbe; Regenbogen läuft Buchstabe für Buchstabe durch). */
	private static Component plainTitle(String id, String color) {
		if (id == null || id.isEmpty()) {
			return null;
		}
		Component name = Component.translatable("loothub.lh.shop." + id);
		if ("tc_rainbow".equals(color)) {
			String text = name.getString();
			net.minecraft.network.chat.MutableComponent out = Component.empty();
			long t = System.currentTimeMillis() / 60;
			for (int i = 0; i < text.length(); i++) {
				int rgb = java.awt.Color.HSBtoRGB(((t + i * 4) % 100) / 100.0F, 0.75F, 1.0F) & 0xFFFFFF;
				out.append(Component.literal(String.valueOf(text.charAt(i))).withStyle(s -> s.withColor(rgb)));
			}
			return out;
		}
		int rgb = titleColor(color);
		return name.copy().withStyle(s -> s.withColor(rgb));
	}

	static int titleColor(String color) {
		return switch (color == null ? "" : color) {
			case "tc_emerald" -> 0x3DDC84;
			case "tc_ice" -> 0x7FE8FF;
			case "tc_fire" -> 0xFF6A2B;
			case "tc_violet" -> 0xB07CFF;
			default -> 0xF2C14E;
		};
	}

	/** Name eines Artikels für die Liste. */
	static Component name(String id) {
		return Component.translatable("loothub.lh.shop." + id);
	}

	/** Hat man diesen Artikel gekauft (laut letztem Abgleich)? */
	public static boolean owned(String id) {
		JsonObject s = Progress.state();
		if (s == null || !s.has("owned") || !s.get("owned").isJsonArray()) {
			return false;
		}
		for (JsonElement e : s.getAsJsonArray("owned")) {
			if (id.equals(e.getAsString())) {
				return true;
			}
		}
		return false;
	}

	/** Darf dieser Fußspuren-Stil gewählt werden (frei oder gekauft)? */
	public static boolean stepAllowed(String style) {
		return allowed(STEPS, style);
	}

	public static boolean crownAllowed(String style) {
		return allowed(CROWNS, style);
	}

	public static boolean petAllowed(String type) {
		return allowed(PETS, type);
	}

	public static boolean eyesAllowed(String effect) {
		return allowed(EYES, effect);
	}

	private static boolean allowed(Map<String, String> items, String value) {
		for (Map.Entry<String, String> e : items.entrySet()) {
			if (e.getValue().equals(value)) {
				return owned(e.getKey());
			}
		}
		return true;
	}
}
