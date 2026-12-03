package de.loothub.client.stats;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;

import de.loothub.client.Fmt;
import de.loothub.client.jobs.FishingLog;
import de.loothub.client.jobs.JobHistory;
import de.loothub.client.jobs.WidgetConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Jahresrückblick: am 30. und 31. Dezember eine Zusammenfassung des Jahres – Spielzeit, Strecke, Abbau, Mobs, Geld,
 * Lieblingsjob, Fänge, Handel und die aktivsten Monate. Beim ersten Öffnen des Loothub-Menüs an diesen Tagen geht er
 * von selbst auf (einmal im Jahr), danach unter „⋯ Mehr“.
 */
public final class YearReview {
	private YearReview() {
	}

	/** Gibt es gerade einen Rückblick (30./31. Dezember)? Admins sehen ihn zum Testen immer. */
	public static boolean available() {
		LocalDate d = LocalDate.now();
		return (d.getMonthValue() == 12 && d.getDayOfMonth() >= 30) || de.loothub.client.progress.Progress.isAdmin();
	}

	/** Einmal im Jahr automatisch zeigen; true, wenn er jetzt geöffnet werden soll. */
	public static boolean shouldAutoOpen() {
		LocalDate d = LocalDate.now();
		WidgetConfig c = WidgetConfig.get();
		if (d.getMonthValue() != 12 || d.getDayOfMonth() < 30 || c.yearReviewSeen == d.getYear()) {
			return false;
		}
		c.yearReviewSeen = d.getYear();
		c.save();
		return true;
	}

	/** Hinweis beim Betreten eines Servers an diesen Tagen. */
	public static void register() {
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> {
			LocalDate d = LocalDate.now();
			if (d.getMonthValue() == 12 && d.getDayOfMonth() >= 30 && WidgetConfig.get().yearReviewSeen != d.getYear()) {
				mc.execute(() -> mc.getToastManager().addToast(new SystemToast(SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
						Component.translatable("loothub.year.toast.title", d.getYear()), Component.translatable("loothub.year.toast"))));
			}
		});
	}

	/** Die Zahlen eines Jahres. */
	static final class Data {
		int year;
		long playMs, distance, mined, placed, killed, deaths, jumps, trades;
		long[] monthPlay = new long[12];
		LocalDate bestDay;
		long bestDayMs;
		String topBlock = "", topMob = "";
		long topBlockN, topMobN;
		double money, xp;
		String favJob = "";
		long favJobMs;
		int catches;
		String bestCatch = "", bestRarity = "";
		int bestRank = -1;
	}

	static Data compute(int year) {
		Data d = new Data();
		d.year = year;
		Map<String, Long> blocks = new HashMap<>(), mobs = new HashMap<>();
		LocalDate end = LocalDate.now().getYear() == year ? LocalDate.now() : LocalDate.of(year, 12, 31);
		for (LocalDate day = LocalDate.of(year, 1, 1); !day.isAfter(end); day = day.plusDays(1)) {
			Map<String, Long> m = StatsStore.sumDay(day);
			if (m.isEmpty()) {
				continue;
			}
			long play = m.getOrDefault("general.play_time", 0L);
			d.playMs += play;
			d.monthPlay[day.getMonthValue() - 1] += play;
			if (play > d.bestDayMs) {
				d.bestDayMs = play;
				d.bestDay = day;
			}
			for (String k : new String[]{"walk", "sprint", "crouch", "swim", "climb", "elytra", "fly", "ride"}) {
				d.distance += m.getOrDefault("general." + k, 0L);
			}
			d.deaths += m.getOrDefault("general.deaths", 0L);
			d.jumps += m.getOrDefault("general.jumps", 0L);
			d.trades += m.getOrDefault("general.trades", 0L);
			for (var e : m.entrySet()) {
				String k = e.getKey();
				if (k.startsWith("mined.")) {
					d.mined += e.getValue();
					blocks.merge(k.substring(6), e.getValue(), Long::sum);
				} else if (k.startsWith("placed.")) {
					d.placed += e.getValue();
				} else if (k.startsWith("killed.")) {
					d.killed += e.getValue();
					mobs.merge(k.substring(7), e.getValue(), Long::sum);
				}
			}
		}
		for (var e : blocks.entrySet()) {
			if (e.getValue() > d.topBlockN) {
				d.topBlockN = e.getValue();
				d.topBlock = e.getKey();
			}
		}
		for (var e : mobs.entrySet()) {
			if (e.getValue() > d.topMobN) {
				d.topMobN = e.getValue();
				d.topMob = e.getKey();
			}
		}
		// Jobs: Geld, XP, Lieblingsjob (meiste aktive Zeit, ohne Markt)
		Map<String, Long> jobMs = new HashMap<>();
		for (JobHistory.Session s : JobHistory.all()) {
			if (yearOf(s.start) != year) {
				continue;
			}
			for (JobHistory.JobEntry e : s.jobs) {
				d.money += e.money;
				d.xp += e.xp;
				if (!"Markt".equals(e.job)) {
					jobMs.merge(e.job, e.activeMs, Long::sum);
				}
			}
		}
		for (var e : jobMs.entrySet()) {
			if (e.getValue() > d.favJobMs) {
				d.favJobMs = e.getValue();
				d.favJob = e.getKey();
			}
		}
		// Fänge: Anzahl und der seltenste
		for (FishingLog.Catch c : FishingLog.all()) {
			if (yearOf(c.t) != year) {
				continue;
			}
			d.catches++;
			int r = FishingLog.rank(c.rarity);
			if (r > d.bestRank) {
				d.bestRank = r;
				d.bestCatch = c.fish;
				d.bestRarity = c.rarity;
			}
		}
		return d;
	}

	private static int yearOf(long ms) {
		return java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).getYear();
	}

	private static String blockName(String id) {
		Identifier i = Identifier.tryParse(id);
		var b = i == null ? null : BuiltInRegistries.BLOCK.getOptional(i).orElse(null);
		return b == null ? id : b.getName().getString();
	}

	private static String mobName(String id) {
		if (id.startsWith("~")) {
			return id.substring(1);
		}
		Identifier i = Identifier.tryParse(id);
		var t = i == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(i).orElse(null);
		return t == null ? id : t.getDescription().getString();
	}

	/** Das Fenster mit dem Rückblick. */
	public static class ReviewScreen extends Screen {
		private final Screen parent;
		private Data data;

		public ReviewScreen(Screen parent) {
			super(Component.translatable("loothub.year.title", LocalDate.now().getYear()));
			this.parent = parent;
		}

		@Override
		protected void init() {
			if (data == null) {
				data = compute(LocalDate.now().getYear());
			}
			addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width / 2 - 50, height - 26, 100, 20).build());
		}

		@Override
		public void render(GuiGraphics g, int mx, int my, float delta) {
			super.render(g, mx, my, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
			Data d = data;
			int cx = width / 2;
			g.drawCenteredString(font, Component.translatable("loothub.year.title", d.year).withStyle(ChatFormatting.BOLD), cx, 10, 0xFFF2C14E);
			g.drawCenteredString(font, Component.translatable("loothub.year.sub"), cx, 22, 0xFF8A8A8A);
			// Kacheln: 3 Spalten
			String[][] tiles = {
					{tr("play"), Fmt.longDuration(d.playMs)},
					{tr("money"), Fmt.compact(d.money) + " $"},
					{tr("fav_job"), d.favJob.isEmpty() ? "–" : d.favJob + " · " + Fmt.longDuration(d.favJobMs)},
					{tr("distance"), StatsScreen.distance(d.distance)},
					{tr("mined"), Fmt.whole(d.mined) + (d.topBlock.isEmpty() ? "" : " · " + blockName(d.topBlock))},
					{tr("killed"), Fmt.whole(d.killed) + (d.topMob.isEmpty() ? "" : " · " + mobName(d.topMob))},
					{tr("catches"), Fmt.whole(d.catches) + (d.bestCatch.isEmpty() ? "" : " · " + d.bestCatch + " (" + d.bestRarity + ")")},
					{tr("trades"), Fmt.whole(d.trades)},
					{tr("best_day"), d.bestDay == null ? "–" : d.bestDay.getDayOfMonth() + "." + d.bestDay.getMonthValue() + ". · "
							+ Fmt.longDuration(d.bestDayMs)},
					{tr("placed"), Fmt.whole(d.placed)},
					{tr("jumps"), Fmt.whole(d.jumps)},
					{tr("deaths"), Fmt.whole(d.deaths)}};
			int cols = 3, tw = Math.min(170, (width - 40) / cols), th = 30, gx = cx - cols * tw / 2, gy = 38;
			for (int i = 0; i < tiles.length; i++) {
				int x = gx + (i % cols) * tw, y = gy + (i / cols) * (th + 4);
				g.fill(x + 2, y, x + tw - 2, y + th, 0x50000000);
				g.fill(x + 2, y, x + 4, y + th, 0xFFF2C14E);
				g.drawString(font, tiles[i][0], x + 8, y + 5, 0xFFB0B0B0);
				g.drawString(font, font.plainSubstrByWidth(tiles[i][1], tw - 14), x + 8, y + 17, 0xFFFFFFFF);
			}
			// Spielzeit je Monat
			int by = gy + 4 * (th + 4) + 10, bh = Math.max(30, height - by - 52), bw = Math.min(24, (width - 60) / 12);
			int bx = cx - 6 * bw;
			long max = 1;
			for (long v : d.monthPlay) {
				max = Math.max(max, v);
			}
			g.drawString(font, Component.translatable("loothub.year.months"), bx, by - 2, 0xFFB0B0B0);
			for (int m = 0; m < 12; m++) {
				int h = (int) (bh * d.monthPlay[m] / (double) max);
				int x = bx + m * bw;
				g.fill(x + 2, by + 10 + bh - h, x + bw - 2, by + 10 + bh, 0xFF55B0E0);
				g.drawCenteredString(font, String.valueOf(m + 1), x + bw / 2, by + 12 + bh, 0xFF8A8A8A);
			}
		}

		/** Eigener, deckender Hintergrund mit Rahmen – sonst scheinen HUD-Anzeigen durch und überschneiden sich. */
		@Override
		public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
			g.fill(0, 0, width, height, 0xC0000000);
			int cols = 3, tw = Math.min(170, (width - 40) / cols);
			int pw = cols * tw + 20, px = width / 2 - pw / 2, py = 4, ph = height - 34 - py;
			de.loothub.client.MenuSkin.round(g, px - 1, py - 1, pw + 2, ph + 2, de.loothub.client.Theme.bg(de.loothub.client.LoothubScreen.RED_DARK));
			de.loothub.client.MenuSkin.round(g, px, py, pw, ph, de.loothub.client.Theme.bg(de.loothub.client.Palette.c(0xF0140B0D)));
			g.fill(px + 4, py + 2, px + pw - 4, py + 3, de.loothub.client.LoothubScreen.RED);
		}

				private static String tr(String k) {
			return Component.translatable("loothub.year." + k).getString();
		}

		@Override
		public void onClose() {
			minecraft.setScreen(parent);
		}
	}

	public static void open(Screen parent) {
		Minecraft.getInstance().setScreen(new ReviewScreen(parent));
	}
}
