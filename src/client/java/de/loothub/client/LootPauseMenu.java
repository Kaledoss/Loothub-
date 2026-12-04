package de.loothub.client;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Eigenes Esc-Menü, wenn der Lootlauncher das Spiel gestartet hat: Loothub-Rahmen mit zwei Spalten –
 * links die Minecraft-Knöpfe (die echten Knöpfe des Spielmenüs, nur neu angeordnet, damit alles wie gewohnt
 * funktioniert, auch „Mods“ von Mod Menu), rechts die Lootlauncher-Knöpfe. „Normales Menü“ schaltet zurück.
 */
public final class LootPauseMenu {
	private static final int COL_W = 150;
	private static final int ROW = 22;
	private static final int BTN_H = 20;
	/** selten gebraucht – im eigenen Menü ausgeblendet */
	private static final List<String> HIDDEN = List.of("menu.sendFeedback", "menu.reportBugs");

	private LootPauseMenu() {
	}

	public static void register() {
		if (!Lootlauncher.ACTIVE) {
			return;
		}
		de.loothub.client.util.Guard.tick("LootPauseMenu", mc -> LoothubScreen.forgetReturnIfClosed());
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof PauseScreen pause) || !pause.showsPauseMenu()) {
				return;
			}
			if (WidgetConfig.get().lootPauseMenu) {
				layout(client, screen, w, h);
			} else {
				Screens.getButtons(screen).add(Button.builder(Component.translatable("loothub.pause.switch_on"), b -> {
					WidgetConfig.get().lootPauseMenu = true;
					WidgetConfig.get().save();
					client.setScreen(screen); // neu aufbauen
				}).bounds(4, 4, 120, 16).build());
			}
		});
	}

	private static String key(AbstractWidget w) {
		return w.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : "";
	}

	/** Ein Platz im Menü: echter Knopf darunter (für Klicks und Tastatur), gezeichnet wird er vom {@link Skin}. */
	private record Slot(AbstractWidget button, int kind, String title, String sub, net.minecraft.world.item.Item icon, int badge) {
		Slot(AbstractWidget button, int kind, String title, String sub, net.minecraft.world.item.Item icon) {
			this(button, kind, title, sub, icon, 0);
		}
	}

	private static final int GAME = 0, DANGER = 1, TILE = 2, SMALL = 3, QUEST = 4, GROUP = 5, CHIP = 6;

	/** OPSUCHT-Server-Schnellwahl: Gruppe, Befehlsanfang, Anzahl. */
	private static final String[][] SERVERS = {{"CB", "cb", "6"}, {"Farmwelt", "farm-", "12"}, {"Nether", "nether-", "2"},
			{"End", "end-", "2"}};
	/** Aufgeklappte Gruppe der Schnellwahl (-1 = keine); bleibt nur beim Neuaufbau durch einen Klick erhalten. */
	private static int openGroup = -1;
	private static boolean rebuilding;

	private static void layout(Minecraft client, Screen screen, int w, int h) {
		List<AbstractWidget> widgets = Screens.getButtons(screen);
		List<AbstractWidget> game = new ArrayList<>();
		AbstractWidget leave = null;
		boolean opsucht = de.loothub.client.util.OpsuchtServer.connected();
		List<Button> replaced = new ArrayList<>();
		for (AbstractWidget wd : widgets) {
			if (wd instanceof net.minecraft.client.gui.components.StringWidget) {
				wd.visible = false; // Titel „Spielmenü“ – steht jetzt im eigenen Kopf
				continue;
			}
			if (!(wd instanceof Button)) {
				continue;
			}
			String k = key(wd);
			if (HIDDEN.contains(k)) {
				wd.visible = false;
				wd.active = false;
				continue;
			}
			if (k.equals("menu.disconnect") || k.equals("menu.returnToMenu") || k.equals("menu.quit")) {
				leave = wd;
				continue;
			}
			// auf OPSUCHT: statt Fortschritten und Statistik von Minecraft die von Loothub
			if (opsucht && (k.equals("gui.advancements") || k.equals("gui.stats"))) {
				wd.visible = false;
				wd.active = false;
				Button lh = k.equals("gui.advancements")
						? Button.builder(Component.translatable("loothub.lh.tab.ach"),
								b -> LoothubScreen.openFrom(screen, de.loothub.client.progress.ProgressScreen.achievements())).build()
						: Button.builder(Component.translatable("loothub.tab.stats"),
								b -> LoothubScreen.openFrom(screen, new de.loothub.client.stats.StatsScreen())).build();
				replaced.add(lh);
				game.add(lh);
				continue;
			}
			game.add(wd);
		}

		// Kacheln (Lootlauncher)
		List<Slot> tiles = new ArrayList<>();
		int online = de.loothub.client.friends.Friends.onlineCount();
		Slot friendsTile = tile(Component.translatable("loothub.pause.friends").getString(),
				Component.translatable("loothub.pause.sub.friends", online).getString(), net.minecraft.world.item.Items.CAKE,
				b -> LoothubScreen.openFrom(screen, new de.loothub.client.friends.FriendsScreen()));
		// ungelesene Freundes-Neuigkeiten als roter Zähler auf der Kachel
		tiles.add(new Slot(friendsTile.button(), TILE, friendsTile.title(), friendsTile.sub(), friendsTile.icon(),
				de.loothub.client.friends.Friends.unread()));
		tiles.add(tile("Loothub", Component.translatable("loothub.pause.sub.menu").getString(),
				net.minecraft.world.item.Items.NETHER_STAR, b -> LoothubScreen.openFrom(screen, new de.loothub.client.jobs.JobHistoryScreen())));
		tiles.add(tile(Component.translatable("loothub.tab.quests").getString(),
				Component.translatable("loothub.pause.sub.extras").getString(), net.minecraft.world.item.Items.EXPERIENCE_BOTTLE,
				b -> LoothubScreen.openFrom(screen, new de.loothub.client.progress.ProgressScreen())));
		tiles.add(tile(Component.translatable("loothub.tab.cosmetics").getString(),
				Component.translatable("loothub.pause.sub.cosmetics").getString(), net.minecraft.world.item.Items.ARMOR_STAND,
				b -> LoothubScreen.openFrom(screen, new CosmeticsScreen())));
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
			tiles.add(tile(Component.translatable("loothub.pause.sub.shader_title").getString(),
					Component.translatable(Lootlauncher.shadersOn() ? "loothub.mods.on" : "loothub.mods.off").getString(),
					net.minecraft.world.item.Items.GLOWSTONE_DUST, b -> {
						client.setScreen(null);
						Lootlauncher.toggleShaders();
					}));
		}
		tiles.add(tile(Component.translatable("loothub.info.title").getString(),
				Component.translatable("loothub.pause.sub.info").getString(), net.minecraft.world.item.Items.COMPASS,
				b -> client.setScreen(new de.loothub.client.quick.InfoHudScreen(screen))));
		tiles.add(tile("Mods", Component.translatable("loothub.pause.sub.mods").getString(), net.minecraft.world.item.Items.COMPARATOR,
				b -> client.setScreen(new ModManagerScreen(screen))));
		if (WidgetConfig.get().streamerMode) {
			tiles.add(tile(Component.translatable("loothub.tab.streamer").getString(), "Twitch",
					net.minecraft.world.item.Items.AMETHYST_CLUSTER, b -> LoothubScreen.openFrom(screen, new de.loothub.client.streamer.StreamerScreen())));
		}
		// kleine Leiste darunter
		List<Slot> small = new ArrayList<>();
		small.add(smallSlot(Component.translatable("loothub.alltag.tab.cmdkeys").getString(),
				b -> client.setScreen(new de.loothub.client.quick.CommandKeysScreen(screen))));
		small.add(smallSlot(Component.translatable("loothub.pause.hud").getString(), b -> client.setScreen(new HudLayoutScreen(screen))));
		small.add(smallSlot(Component.translatable("loothub.pause.launcher").getString(), b -> Lootlauncher.focusLauncher()));
		small.add(smallSlot(Component.translatable("loothub.pause.switch_off").getString(), b -> {
			WidgetConfig.get().lootPauseMenu = false;
			WidgetConfig.get().save();
			client.setScreen(screen); // neu aufbauen, diesmal normal
		}));

		// Maße: links Spiel, Mitte Kacheln, rechts Vorschau (fällt auf kleinen Bildschirmen weg)
		int pw = Math.min(w - 12, 600);
		int leftW = Math.max(110, Math.min(140, pw / 4));
		int rightW = pw >= 470 ? Math.min(140, pw / 4) : 0;
		int pad = 8, gap = 8;
		int ph = Math.min(h - 12, 280);
		int px = (w - pw) / 2, py = (h - ph) / 2;
		List<Slot> all = new ArrayList<>();

		// links: Spielknöpfe
		int lx = px + pad, ly = py + pad + 22;
		int rowH = Math.max(14, Math.min(20, (ph - pad * 2 - 22 - 14 - 22) / Math.max(1, game.size())));
		widgets.addAll(replaced);
		for (AbstractWidget b : game) {
			place(b, lx, ly, leftW - 4, rowH - 2);
			all.add(new Slot(b, GAME, b.getMessage().getString(), "", null));
			ly += rowH;
		}
		if (leave != null) {
			place(leave, lx, py + ph - pad - 14 - 20, leftW - 4, 18);
			all.add(new Slot(leave, DANGER, leave.getMessage().getString(), "", null));
		}

		// Mitte: Kopf, Kacheln, kleine Leiste
		int cx = px + pad + leftW + gap;
		int cw = pw - pad * 2 - leftW - gap - (rightW > 0 ? rightW + gap : 0);
		int headH = 30;
		int smallY = small.isEmpty() ? py + ph - pad + 6 : py + ph - pad - 18; // ohne Leiste reichen die Kacheln bis unten
		int tilesTop = py + pad + headH + 6;
		if (!rebuilding) {
			openGroup = -1;
		}
		rebuilding = false;
		List<Slot> chips = new ArrayList<>();
		if (opsucht) {
			// Server-Schnellwahl: vier Gruppen; ein Klick klappt die Nummern auf, eine Nummer schickt „/server …“
			// aktueller Server aus der Seitenleiste, z. B. „FARMWELT 10“, „CB 2“, „NETHER 1“, „END 2“
			String cur = de.loothub.client.util.OpsuchtServer.current().toLowerCase(java.util.Locale.ROOT);
			java.util.regex.Matcher cm = java.util.regex.Pattern.compile("\\b(cb|farmwelt|nether|end)\\s*-?\\s*(\\d+)").matcher(cur);
			String curGroup = cm.find() ? cm.group(1) : "";
			int curNum = curGroup.isEmpty() ? -1 : Integer.parseInt(cm.group(2));
			int gw = (cw - 3 * 4) / 4;
			for (int gi = 0; gi < SERVERS.length; gi++) {
				final int idx = gi;
				String[] grp = SERVERS[gi];
				boolean here = curGroup.equals(grp[0].toLowerCase(java.util.Locale.ROOT));
				Button gb = Button.builder(Component.literal(grp[0] + " ▾"), b -> {
					openGroup = openGroup == idx ? -1 : idx;
					rebuilding = true;
					client.setScreen(screen);
				}).build();
				place(gb, cx + gi * (gw + 4), tilesTop, gw, 16);
				widgets.add(gb);
				String label = here && curNum > 0 ? grp[0] + " " + curNum + " ▾" : grp[0] + " ▾";
				all.add(new Slot(gb, GROUP, label, here ? "here" : (openGroup == gi ? "open" : ""), null));
			}
			if (openGroup >= 0) {
				String[] grp = SERVERS[openGroup];
				int n = Integer.parseInt(grp[2]);
				int perRow = 6, chw = (cw - (perRow - 1) * 4) / perRow;
				for (int k = 1; k <= n; k++) {
					String cmd = "server " + grp[1] + k;
					Button cb = Button.builder(Component.literal(Integer.toString(k)), b -> {
						client.setScreen(null);
						if (client.player != null) {
							client.player.connection.sendCommand(cmd); // nur auf deinen Klick
						}
					}).build();
					place(cb, cx + ((k - 1) % perRow) * (chw + 4), tilesTop + 20 + ((k - 1) / perRow) * 20, chw, 16);
					boolean chipHere = curGroup.equals(grp[0].toLowerCase(java.util.Locale.ROOT)) && curNum == k;
					chips.add(new Slot(cb, CHIP, Integer.toString(k), grp[0], null, chipHere ? 1 : 0));
				}
			}
			tilesTop += 22;
		}
		int cols = 3, rows = (tiles.size() + cols - 1) / cols;
		int tw = (cw - (cols - 1) * 6) / cols;
		int th = Math.max(26, (smallY - 6 - tilesTop - (rows - 1) * 6) / rows);
		for (int i = 0; i < tiles.size(); i++) {
			Slot t = tiles.get(i);
			place(t.button(), cx + (i % cols) * (tw + 6), tilesTop + (i / cols) * (th + 6), tw, th);
			widgets.add(t.button());
			all.add(t);
		}
		int sw = small.isEmpty() ? 0 : (cw - (small.size() - 1) * 4) / small.size();
		for (int i = 0; i < small.size(); i++) {
			Slot t = small.get(i);
			place(t.button(), cx + i * (sw + 4), smallY, sw, 18);
			widgets.add(t.button());
			all.add(t);
		}
		if (!chips.isEmpty()) {
			// aufgeklappte Nummern liegen über den Kacheln: die darunter solange nicht anklickbar
			for (Slot t : all) {
				if (t.kind() == TILE || t.kind() == SMALL) {
					t.button().active = false;
				}
			}
			// echte Knöpfe der Nummern VOR den Kacheln einreihen, damit sie den Klick bekommen
			for (Slot c : chips) {
				widgets.add(0, c.button());
			}
		}
		// Quest-Zeile im Kopf: Klick öffnet die Quests
		Button questBtn = Button.builder(Component.translatable("loothub.lh.tab.quests"),
				b -> LoothubScreen.openFrom(screen, de.loothub.client.progress.ProgressScreen.quests())).build();
		place(questBtn, cx + 28, py + pad + 15, cw - 32, 11);
		questBtn.active = de.loothub.client.progress.Progress.questLine() != null;
		widgets.add(questBtn);
		all.add(new Slot(questBtn, QUEST, "", "", null));
		// Zeichnung über allem (die echten Knöpfe liegen darunter und bekommen die Klicks)
		all.addAll(chips); // zuletzt gezeichnet = obenauf
		widgets.add(new Skin(px, py, pw, ph, leftW, rightW, cx, cw, headH, all));
	}

	private static void place(AbstractWidget b, int x, int y, int w, int h) {
		b.setX(x);
		b.setY(y);
		b.setWidth(w);
		b.setHeight(h);
	}

	private static Slot tile(String title, String sub, net.minecraft.world.item.Item icon, Button.OnPress press) {
		return new Slot(Button.builder(Component.literal(title), press).build(), TILE, title, sub, icon);
	}

	private static Slot smallSlot(String title, Button.OnPress press) {
		return new Slot(Button.builder(Component.literal(title), press).build(), SMALL, title, "", null);
	}

	/** Das ganze Menü in Loothub-Optik: Leiste, Kopf, Kacheln, Vorschau. Zeichnet nur, reagiert nicht auf Klicks. */
	private static final class Skin extends AbstractWidget {
		private final int leftW, rightW, cx, cw, headH;
		private final List<Slot> slots;
		private final long openedAt = System.currentTimeMillis();
		private float angle = 200.0F;
		private long lastFrame = System.currentTimeMillis();

		Skin(int x, int y, int w, int h, int leftW, int rightW, int cx, int cw, int headH, List<Slot> slots) {
			super(x, y, w, h, Component.empty());
			this.leftW = leftW;
			this.rightW = rightW;
			this.cx = cx;
			this.cw = cw;
			this.headH = headH;
			this.slots = slots;
			this.active = false;
		}

		@Override
		public boolean isMouseOver(double mx, double my) {
			return false; // Klicks gehen an die Knöpfe darunter
		}

		@Override
		protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
			var font = Minecraft.getInstance().font;
			boolean modern = MenuSkin.modern();
			int accent = modern ? MenuSkin.M_ACCENT : LoothubScreen.RED;
			int panel = modern ? 0xF4121418 : Theme.bg(0xF0140B0D);
			int side = modern ? 0xFF16191F : 0xFF1A0F12;
			int card = modern ? 0xFF1B2230 : 0xFF24161A;
			int cardHover = modern ? 0xFF243049 : 0xFF33202A;
			int edge = modern ? 0xFF2A3550 : LoothubScreen.RED_DARK;
			int text = 0xFFE8EAF0, muted = 0xFF8A8F9C;
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			// beim Öffnen weich einblenden
			float a = Math.min(1F, (System.currentTimeMillis() - openedAt) / 180F);
			g.fill(0, 0, g.guiWidth(), g.guiHeight(), ((int) (0x70 * a) << 24));
			MenuSkin.round(g, x, y, w, h, panel);
			// links: Leiste
			int pad = 8;
			MenuSkin.round(g, x + 4, y + 4, leftW, h - 8, side);
			g.fill(x + pad, y + pad + 2, x + pad + 10, y + pad + 12, accent);
			g.drawString(font, "Lootlauncher", x + pad + 14, y + pad + 3, text, false);
			String foot = footer();
			if (font.width(foot) > leftW - 10) {
				foot = font.plainSubstrByWidth(foot, leftW - 14) + "…";
			}
			g.drawString(font, foot, x + pad, y + h - pad - 9, muted, false);
			boolean chipPanel = false;
			for (Slot s : slots) {
				AbstractWidget b = s.button();
				int bx = b.getX(), by = b.getY(), bw = b.getWidth(), bh = b.getHeight();
				boolean hover = b.active && mx >= bx && mx < bx + bw && my >= by && my < by + bh || b.isFocused();
				switch (s.kind()) {
					case GAME, DANGER -> {
						if (hover) {
							g.fill(bx, by, bx + bw, by + bh, modern ? 0xFF2A3550 : 0xFF3A2228);
							g.fill(bx, by, bx + 2, by + bh, accent);
						}
						int col = !b.active ? 0xFF5A5E68 : s.kind() == DANGER ? 0xFFE26A6A : hover ? text : 0xFFB8BCC8;
						String t = fit(font, s.title(), bw - 10);
						g.drawString(font, t, bx + 7, by + (bh - 8) / 2, col, false);
					}
					case TILE -> {
						MenuSkin.round(g, bx - 1, by - 1, bw + 2, bh + 2, hover ? accent : edge);
						MenuSkin.round(g, bx, by, bw, bh, hover ? cardHover : card);
						boolean roomy = bh >= 36;
						if (s.icon() != null) {
							g.renderItem(new net.minecraft.world.item.ItemStack(s.icon()), bx + 6, by + (roomy ? 5 : (bh - 16) / 2));
						}
						int tx = roomy ? bx + 6 : bx + 26;
						int ty = roomy ? by + bh - 21 : by + (bh - 18) / 2;
						g.drawString(font, fit(font, s.title(), bw - (tx - bx) - 4), tx, ty, text, false);
						g.drawString(font, fit(font, s.sub(), bw - (tx - bx) - 4), tx, ty + 10, muted, false);
						if (s.badge() > 0) {
							String n = s.badge() > 99 ? "99+" : Integer.toString(s.badge());
							int nw = Math.max(11, font.width(n) + 6);
							MenuSkin.round(g, bx + bw - nw - 3, by + 3, nw, 11, 0xFFE23B3B);
							g.drawString(font, n, bx + bw - 3 - nw + (nw - font.width(n)) / 2, by + 5, 0xFFFFFFFF, false);
						}
					}
					case GROUP -> {
						boolean here = s.sub().equals("here"), isOpen = s.sub().equals("open");
						MenuSkin.round(g, bx, by, bw, bh, here ? accent : hover || isOpen ? cardHover : card);
						String t = fit(font, s.title(), bw - 6);
						g.drawString(font, t, bx + (bw - font.width(t)) / 2, by + (bh - 8) / 2, here ? 0xFF04203F : text, false);
					}
					case CHIP -> {
						if (!chipPanel) {
							chipPanel = true;
							int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = 0, maxY = 0;
							for (Slot c : slots) {
								if (c.kind() == CHIP) {
									minX = Math.min(minX, c.button().getX());
									minY = Math.min(minY, c.button().getY());
									maxX = Math.max(maxX, c.button().getX() + c.button().getWidth());
									maxY = Math.max(maxY, c.button().getY() + c.button().getHeight());
								}
							}
							MenuSkin.round(g, minX - 5, minY - 5, maxX - minX + 10, maxY - minY + 10, accent);
							MenuSkin.round(g, minX - 4, minY - 4, maxX - minX + 8, maxY - minY + 8, side);
						}
						boolean cur = s.badge() == 1; // dort bist du gerade
						MenuSkin.round(g, bx, by, bw, bh, hover || cur ? accent : card);
						String t = s.sub() + " " + s.title();
						t = font.width(t) <= bw - 4 ? t : s.title();
						g.drawString(font, t, bx + (bw - font.width(t)) / 2, by + (bh - 8) / 2, hover || cur ? 0xFF04203F : text, false);
					}
					case QUEST -> {
						questHover = hover && b.active; // wird im Kopf gezeichnet
					}
					default -> {
						MenuSkin.round(g, bx, by, bw, bh, hover ? cardHover : side);
						String t = fit(font, s.title(), bw - 6);
						g.drawString(font, t, bx + (bw - font.width(t)) / 2, by + (bh - 8) / 2, hover ? text : 0xFFB8BCC8, false);
					}
				}
			}
			// Kopf: Begrüßung und laufende Quest
			Minecraft mc = Minecraft.getInstance();
			int hy = y + pad;
			MenuSkin.round(g, cx, hy, cw, headH, side);
			g.fill(cx + 5, hy + 5, cx + 25, hy + 25, accent); // Rahmen um den Kopf
			if (mc.player != null) {
				net.minecraft.client.gui.components.PlayerFaceRenderer.draw(g, mc.player.getSkin(), cx + 6, hy + 6, 18);
			}
			String welcome = Component.translatable("loothub.pause.welcome", mc.getUser().getName()).getString();
			g.drawString(font, fit(font, welcome, cw - 36), cx + 30, hy + 6, text, false);
			if (System.currentTimeMillis() - questAt > 1000) {
				questAt = System.currentTimeMillis();
				questCache = de.loothub.client.progress.Progress.questLine();
			}
			String quest = questCache;
			String line = quest != null ? Component.translatable("loothub.pause.quest", quest).getString()
					: "Lootlauncher " + Lootlauncher.version();
			String shown = fit(font, line, cw - 36);
			g.drawString(font, shown, cx + 30, hy + 17, questHover ? text : muted, false);
			if (questHover) {
				g.fill(cx + 30, hy + 26, cx + 30 + font.width(shown), hy + 27, accent); // anklickbar: öffnet die Quests
			}
			// rechts: Charakter und Werte von heute
			if (rightW > 0) {
				int rx = x + w - 4 - rightW;
				MenuSkin.round(g, rx, y + 4, rightW, h - 8, side);
				int statsH = 4 * 11 + 6;
				int boxY = y + pad, boxH = h - pad * 2 - statsH - 4;
				MenuSkin.round(g, rx + 4, boxY, rightW - 8, boxH, card);
				long now = System.currentTimeMillis();
				angle = (angle + Math.min(0.1F, (now - lastFrame) / 1000F) * 25F) % 360F;
				lastFrame = now;
				if (boxH > 40) {
					de.loothub.client.cosmetics.CosmeticsPreviewScreen.drawPlayer(g, angle, rx + 4, boxY, rx + rightW - 4, boxY + boxH);
				}
				long[] today = today();
				int sy = boxY + boxH + 6;
				g.drawString(font, Component.translatable("loothub.pause.today"), rx + 8, sy, muted, false);
				sy += 11;
				sy = stat(g, font, rx, rightW, sy, Component.translatable("loothub.pause.playtime").getString(),
						today[0] >= 60 ? (today[0] / 60) + " h " + (today[0] % 60) + " min" : today[0] + " min", text, muted);
				sy = stat(g, font, rx, rightW, sy, Component.translatable("loothub.pause.jobmoney").getString(),
						Fmt.compact(today[1]) + " $", text, muted);
				stat(g, font, rx, rightW, sy, Component.translatable("loothub.pause.jobxp").getString(), Fmt.compact(today[2]), text, muted);
			}
			if (a < 1F) {
				// weiches Einblenden: anfangs ein dunkler Schleier über dem Menü
				g.fill(x, y, x + w, y + h, ((int) (0xC0 * (1F - a)) << 24) | 0x0A0C10);
			}
		}

		private static int stat(GuiGraphics g, net.minecraft.client.gui.Font font, int rx, int rw, int sy, String label, String value,
				int text, int muted) {
			g.drawString(font, fit(font, label, rw - 16 - font.width(value) - 4), rx + 8, sy, muted, false);
			g.drawString(font, value, rx + rw - 8 - font.width(value), sy, text, false);
			return sy + 11;
		}

		private static String fit(net.minecraft.client.gui.Font font, String s, int max) {
			if (s == null || max <= 0) {
				return "";
			}
			return font.width(s) <= max ? s : font.plainSubstrByWidth(s, Math.max(0, max - font.width("…"))) + "…";
		}

		private boolean questHover;
		private static String questCache;
		private static long questAt;
		private static long[] todayCache;
		private static long todayAt;

		/** Heute: {Spielzeit in Minuten, Job-Verdienst, Job-XP} – höchstens einmal pro Sekunde neu gerechnet. */
		private static long[] today() {
			long now = System.currentTimeMillis();
			if (todayCache == null || now - todayAt > 1000) {
				todayAt = now;
				todayCache = computeToday();
			}
			return todayCache;
		}

		private static long[] computeToday() {
			long playMin = de.loothub.client.stats.StatsStore.sum(de.loothub.client.stats.StatsStore.Range.TODAY)
					.getOrDefault("general.active_time", 0L) / 60_000L;
			long dayStart = java.time.LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
			double money = 0, xp = 0;
			for (var s : de.loothub.client.jobs.JobHistory.all()) {
				if (s.end >= dayStart) {
					money += s.money();
					xp += s.xp();
				}
			}
			return new long[]{playMin, (long) Math.max(0, money), (long) Math.max(0, xp)};
		}

		private static String footerCache;
		private static long footerAt;

		private static String footer() {
			long now = System.currentTimeMillis();
			if (footerCache == null || now - footerAt > 1000) {
				footerAt = now;
				footerCache = computeFooter();
			}
			return footerCache;
		}

		private static String computeFooter() {
			Minecraft mc = Minecraft.getInstance();
			List<String> parts = new ArrayList<>();
			String srv = de.loothub.client.util.OpsuchtServer.current();
			if (srv != null && !srv.isEmpty()) {
				parts.add(srv);
			} else if (mc.getCurrentServer() != null) {
				parts.add(mc.getCurrentServer().ip);
			}
			parts.add(java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
			int online = de.loothub.client.friends.Friends.onlineCount();
			if (online > 0) {
				parts.add(Component.translatable("loothub.pause.sub.friends", online).getString());
			}
			return String.join(" · ", parts);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			// nur Deko
		}
	}
}
