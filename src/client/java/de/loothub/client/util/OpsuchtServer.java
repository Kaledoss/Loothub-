package de.loothub.client.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

/**
 * Wo bin ich auf OPSUCHT? Liest die Seitenleiste („» Server“ → „CB1“) und ergänzt die Welt (Farmwelt, Farm-Nether,
 * Nether, End). Nur Anzeige, z. B. für Freunde („gerade auf CB1 · Farmwelt“).
 */
public final class OpsuchtServer {
	private static long checkedAt;
	private static String cached = "";

	private OpsuchtServer() {
	}

	/** Mit OPSUCHT verbunden (Serveradresse enthält „opsucht“)? */
	public static boolean connected() {
		var srv = Minecraft.getInstance().getCurrentServer();
		return srv != null && srv.ip != null && srv.ip.toLowerCase(Locale.ROOT).contains("opsucht");
	}

	/** Aktueller Ort, z. B. „CB1“ oder „CB3 · Farmwelt“; leer, wenn unbekannt. */
	public static String current() {
		long now = System.currentTimeMillis();
		if (now - checkedAt < 2_000L) {
			return cached;
		}
		checkedAt = now;
		try {
			cached = read();
		} catch (RuntimeException e) {
			cached = "";
		}
		return cached;
	}

	private static String read() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return "";
		}
		String server = sidebarServer(mc.level.getScoreboard());
		String world = world(mc);
		if (server.isEmpty()) {
			return world;
		}
		return world.isEmpty() || server.toLowerCase(Locale.ROOT).contains(world.toLowerCase(Locale.ROOT)) ? server : server + " · " + world;
	}

	/** Zeile unter „Server“ in der Seitenleiste (oder dahinter: „Server: CB1“). */
	private static String sidebarServer(Scoreboard sb) {
		Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (obj == null) {
			return "";
		}
		List<PlayerScoreEntry> entries = new ArrayList<>(sb.listPlayerScores(obj));
		entries.removeIf(PlayerScoreEntry::isHidden);
		entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed()
				.thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
		List<String> lines = new ArrayList<>();
		for (PlayerScoreEntry e : entries) {
			lines.add(clean(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(e.owner()), e.ownerName()).getString()));
		}
		for (int i = 0; i < lines.size(); i++) {
			String l = lines.get(i);
			String low = l.toLowerCase(Locale.ROOT);
			if (!low.startsWith("server")) {
				continue;
			}
			String rest = l.substring("server".length()).replaceFirst("^[\\s:»>-]+", "").strip();
			if (!rest.isEmpty()) {
				return rest;
			}
			return i + 1 < lines.size() ? lines.get(i + 1) : "";
		}
		return "";
	}

	/** Sonderzeichen vorn (»), Farbcodes und doppelte Leerzeichen weg. */
	private static String clean(String s) {
		s = s.replaceAll("§.", "").replaceAll("[\\p{So}\\p{Cn}]", "");
		s = s.replaceFirst("^[\\s»>•·\\-]+", "");
		return s.replaceAll("\\s+", " ").strip();
	}

	/** Welt nach Name und Art: Farmwelt, Farm-Nether, Farm-End, Nether, End – Oberwelt des CB bleibt leer. */
	private static String world(Minecraft mc) {
		String dim = mc.level.dimension().identifier().getPath().toLowerCase(Locale.ROOT);
		var dt = mc.level.dimensionType();
		boolean nether = dim.contains("nether") || (!dt.hasSkyLight() && dt.hasCeiling());
		boolean end = !nether && (dim.contains("end") || (!dt.hasSkyLight() && !dt.hasCeiling()));
		boolean farm = dim.contains("farm");
		if (farm) {
			return nether ? "Farm-Nether" : end ? "Farm-End" : "Farmwelt";
		}
		return nether ? "Nether" : end ? "End" : "";
	}
}
