package de.loothub.client.progress;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.stats.StatsStore;

/**
 * Eigene Tagesziele: Man legt selbst fest, was man heute schaffen will (z. B. 2.000 Blöcke abbauen, 50 Fische,
 * 1 Mio. $ Job-Verdienst). Gezählt wird aus der Mod-Statistik von heute; um Mitternacht beginnt alles neu.
 * Anzeige als verschiebbare Liste mit Fortschrittsbalken, beim Erreichen eine kurze Einblendung. Nur lokal.
 */
public final class DailyGoals {
	/** Ein Tagesziel. */
	public static final class Goal {
		public String stat = "blocks";
		public long goal = 1000;
		/** Tag (yyyy-mm-dd), an dem das Ziel zuletzt erreicht wurde – für die einmalige Einblendung. */
		public String doneDay = "";
	}

	public static final String[] STATS = {"blocks", "placed", "mobs", "fish", "play", "dist", "jobmoney"};
	public static final int MAX = 5, W = 160;
	private static Map<String, Long> cache = Map.of();
	private static long cacheAt;
	private static int ticks;

	private DailyGoals() {
	}

	public static void register() {
		de.loothub.client.util.Guard.tick("DailyGoals", mc -> {
			if (++ticks % 40 != 0 || mc.player == null || list().isEmpty()) {
				return;
			}
			String day = LocalDate.now().toString();
			boolean changed = false;
			for (Goal g : list()) {
				if (!day.equals(g.doneDay) && have(g.stat) >= g.goal && g.goal > 0) {
					g.doneDay = day;
					changed = true;
					de.loothub.client.friends.FriendAlerts.show(Component.translatable("loothub.daily.done").getString(),
							Texts.goal(g.stat, g.goal).getString());
					mc.player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 0.4F, 1.4F);
				}
			}
			if (changed) {
				WidgetConfig.get().save();
			}
		});
	}

	public static List<Goal> list() {
		WidgetConfig c = WidgetConfig.get();
		if (c.dailyGoals == null) {
			c.dailyGoals = new ArrayList<>();
		}
		return c.dailyGoals;
	}

	/** Heutiger Stand eines Zählers (höchstens einmal pro Sekunde neu gerechnet). */
	public static long have(String stat) {
		long now = System.currentTimeMillis();
		if (now - cacheAt > 1000) {
			cacheAt = now;
			cache = today();
		}
		return cache.getOrDefault(stat, 0L);
	}

	private static Map<String, Long> today() {
		Map<String, Long> all = StatsStore.sum(StatsStore.Range.TODAY);
		long blocks = 0, placed = 0, mobs = 0;
		for (Map.Entry<String, Long> e : all.entrySet()) {
			String k = e.getKey();
			if (k.startsWith("mined.")) {
				blocks += e.getValue();
			} else if (k.startsWith("placed.")) {
				placed += e.getValue();
			} else if (k.startsWith("killed.")) {
				mobs += e.getValue();
			}
		}
		long distCm = 0;
		for (String k : new String[]{"general.walk", "general.sprint", "general.crouch", "general.swim", "general.elytra",
				"general.fly", "general.ride"}) {
			distCm += all.getOrDefault(k, 0L);
		}
		long dayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
		long fish = 0;
		for (var c : de.loothub.client.jobs.FishingLog.all()) {
			if (c.t >= dayStart) {
				fish++;
			}
		}
		double money = 0;
		for (var s : de.loothub.client.jobs.JobHistory.all()) {
			if (s.end >= dayStart) {
				money += s.money();
			}
		}
		Map<String, Long> out = new HashMap<>();
		out.put("blocks", blocks);
		out.put("placed", placed);
		out.put("mobs", mobs);
		out.put("fish", fish);
		out.put("play", all.getOrDefault("general.active_time", 0L) / 60_000L);
		out.put("dist", distCm / 100L);
		out.put("jobmoney", (long) Math.max(0, money));
		return out;
	}

	public static Component goalText(Goal g) {
		return Texts.goal(g.stat, g.goal);
	}

	public static Component statName(String stat) {
		return Texts.stat(stat);
	}

	public static String value(String stat, long v) {
		return Texts.value(stat, v);
	}

	public static int height(int n) {
		return 16 + n * 24;
	}

	/** Größe der Anzeige (für „HUD-Positionen“). */
	public static int[] size() {
		return new int[]{W, height(Math.max(1, Math.min(MAX, list().size())))};
	}

	public static void renderHud(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		WidgetConfig c = WidgetConfig.get();
		if (!c.dailyGoalsHud || list().isEmpty() || mc.options.hideGui || mc.player == null
				|| mc.screen instanceof de.loothub.client.HudLayoutScreen) {
			return;
		}
		int h = height(list().size());
		int x = (int) Math.round(c.dailyGoalX * (g.guiWidth() - W)), y = (int) Math.round(c.dailyGoalY * (g.guiHeight() - h));
		draw(g, mc.font, x, y);
	}

	/** Zeichnet die Liste an x/y. */
	public static void draw(GuiGraphics g, Font font, int x, int y) {
		List<Goal> goals = list();
		int h = height(goals.size());
		g.fill(x, y, x + W, y + h, 0x90000000);
		g.fill(x, y, x + 2, y + h, 0xFF6BD5FF);
		g.drawString(font, Component.translatable("loothub.daily.title"), x + 6, y + 4, 0xFF6BD5FF, true);
		int ry = y + 15;
		for (Goal q : goals) {
			long have = have(q.stat);
			boolean done = q.goal > 0 && have >= q.goal;
			String label = Texts.goal(q.stat, q.goal).getString();
			if (font.width(label) > W - 12) {
				label = font.plainSubstrByWidth(label, W - 16) + "…";
			}
			g.drawString(font, label, x + 6, ry + 1, done ? 0xFF55E06A : 0xFFFFFFFF, true);
			int bw = W - 12;
			double f = q.goal <= 0 ? 1 : have / (double) q.goal;
			g.fill(x + 6, ry + 12, x + 6 + bw, ry + 15, de.loothub.client.Palette.c(0xFF2A1B1E));
			g.fill(x + 6, ry + 12, x + 6 + (int) Math.round(bw * Math.min(1, f)), ry + 15,
					done ? 0xFF55E06A : 0xFF6BD5FF);
			String prog = done ? "✔" : Texts.value(q.stat, have) + " / " + Texts.value(q.stat, q.goal);
			g.drawString(font, prog, x + W - 6 - font.width(prog), ry + 16, de.loothub.client.Palette.c(0xFFB9A9AB), false);
			ry += 24;
		}
	}
}
