package de.loothub.client.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reine Lese-Logik ohne Minecraft (deshalb automatisch testbar): Geldbeträge im deutschen Format, Marktplatz- und
 * /sell-Meldungen, Fang-Meldungen beim Angeln.
 */
public final class Parse {
	private Parse() {
	}

	/**
	 * Zahl im OPSUCHT-Format: „1.234,56“, „94.750“ (Punkt als Tausendertrennung), „1234.5“, „12“. Unlesbar = 0.
	 */
	public static double money(String s) {
		if (s == null) {
			return 0;
		}
		String t = s.strip();
		if (t.contains(",")) {
			t = t.replace(".", "").replace(',', '.');
		} else if (t.indexOf('.') != t.lastIndexOf('.') || t.matches("\\d{1,3}(\\.\\d{3})+")) {
			t = t.replace(".", "");
		}
		try {
			return Double.parseDouble(t);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** „Du hast 1.234 $ erhalten“, beim /sell-Menü auch „… für 1.234 $ verkauft“. */
	private static final Pattern RECEIVED = Pattern.compile(
			"(?i)(?:du hast\\s+([\\d.,]+)\\s*\\$\\s+erhalten|f(?:ü|ue)r\\s+([\\d.,]+)\\s*\\$\\s+verkauft)");

	/** Betrag aus einer Marktplatz-/Verkaufs-Meldung, sonst null. */
	public static Double marketAmount(String line) {
		Matcher m = RECEIVED.matcher(line);
		if (!m.find()) {
			return null;
		}
		double v = money(m.group(1) != null ? m.group(1) : m.group(2));
		return v > 0 ? v : null;
	}

	private static final Pattern FULL = Pattern.compile(
			"Du hast (.+?) in der Größe (.+?) und der Seltenheit (.+?) gefangen", Pattern.CASE_INSENSITIVE);
	private static final Pattern NO_SIZE = Pattern.compile(
			"Du hast (.+?) (?:mit|in) der Seltenheit (.+?) gefangen", Pattern.CASE_INSENSITIVE);

	/** Fang-Meldung → {Fisch, Größe ("" wenn keine), Seltenheit}, sonst null. */
	/**
	 * Sonderfänge melden im Chat nur die Unterkategorie als „Seltenheit“ (z. B. „ARTEFAKTE“). Ergebnis
	 * {Kategorie, Unterkategorie} wie im Fanglager – z. B. {"Weltenbummler", "Artefakte"} – oder null bei normalen Fängen.
	 */
	public static String[] specialCatch(String rarity) {
		String r = rarity == null ? "" : rarity.strip().toLowerCase(java.util.Locale.ROOT);
		String cat = switch (r) {
			case "artefakte", "piraterie", "seltene lebewesen", "wertvolles" -> "Weltenbummler";
			case "verzaubert" -> "Magische Fische";
			default -> null;
		};
		if (cat == null) {
			return null;
		}
		StringBuilder b = new StringBuilder();
		boolean start = true;
		for (char c : r.toCharArray()) {
			b.append(start ? Character.toUpperCase(c) : c);
			start = c == ' ' || c == '-';
		}
		return new String[]{cat, b.toString()};
	}

	public static String[] fishCatch(String line) {
		Matcher m = FULL.matcher(line);
		if (m.find()) {
			return new String[]{fishName(m.group(1)), m.group(2).strip(), m.group(3).strip()};
		}
		Matcher n = NO_SIZE.matcher(line);
		if (n.find()) {
			return new String[]{fishName(n.group(1)), "", n.group(2).strip()};
		}
		return null;
	}

	/** Fischname ohne Verzierungen davor/dahinter (z. B. Sterne bei verzauberten Fängen: „⭐ Qualle ⭐“ → „Qualle“). */
	static String fishName(String raw) {
		String s = raw.strip();
		int a = 0, b = s.length();
		while (a < b && !Character.isLetterOrDigit(s.codePointAt(a))) {
			a += Character.charCount(s.codePointAt(a));
		}
		while (b > a && !Character.isLetterOrDigit(s.codePointBefore(b))) {
			b -= Character.charCount(s.codePointBefore(b));
		}
		String t = s.substring(a, b).strip();
		return t.isEmpty() ? s : t;
	}
}
