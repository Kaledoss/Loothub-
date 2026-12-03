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

	private static void layout(Minecraft client, Screen screen, int w, int h) {
		List<AbstractWidget> widgets = Screens.getButtons(screen);
		List<AbstractWidget> game = new ArrayList<>();
		for (AbstractWidget wd : widgets) {
			if (!(wd instanceof Button)) {
				continue;
			}
			if (HIDDEN.contains(key(wd))) {
				wd.visible = false;
				wd.active = false;
				continue;
			}
			game.add(wd);
		}

		List<Button> loot = new ArrayList<>();
		int online = de.loothub.client.friends.Friends.onlineCount();
		loot.add(Button.builder(online > 0 ? Component.translatable("loothub.pause.friends_online", online)
				: Component.translatable("loothub.pause.friends"),
				b -> client.setScreen(new de.loothub.client.friends.FriendsScreen())).build());
		loot.add(Button.builder(Component.translatable("loothub.pause.menu"),
				b -> client.setScreen(new de.loothub.client.jobs.JobHistoryScreen())).build());
		loot.add(Button.builder(Component.translatable("loothub.tab.cosmetics"),
				b -> client.setScreen(new CosmeticsScreen())).build());
		if (WidgetConfig.get().streamerMode) {
			loot.add(Button.builder(Component.translatable("loothub.tab.streamer"),
					b -> client.setScreen(new de.loothub.client.streamer.StreamerScreen())).build());
		}
		loot.add(Button.builder(Component.translatable("loothub.mods.button"),
				b -> client.setScreen(new ModManagerScreen(screen))).build());
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
			loot.add(Button.builder(Component.translatable("loothub.pause.shader"), b -> {
				client.setScreen(null);
				Lootlauncher.toggleShaders();
			}).build());
		}
		loot.add(Button.builder(Component.translatable("loothub.alltag.tab.cmdkeys"),
				b -> client.setScreen(new de.loothub.client.quick.CommandKeysScreen(screen))).build());
		loot.add(Button.builder(Component.translatable("loothub.info.title"),
				b -> client.setScreen(new de.loothub.client.quick.InfoHudScreen(screen))).build());
		loot.add(Button.builder(Component.translatable("loothub.pause.hud"),
				b -> client.setScreen(new HudLayoutScreen(screen))).build());
		loot.add(Button.builder(Component.translatable("loothub.pause.launcher"), b -> Lootlauncher.focusLauncher()).build());
		loot.add(Button.builder(Component.translatable("loothub.pause.switch_off"), b -> {
			WidgetConfig.get().lootPauseMenu = false;
			WidgetConfig.get().save();
			client.setScreen(screen); // neu aufbauen, diesmal normal
		}).build());

		int rows = Math.max(game.size(), loot.size());
		// Zeilen bei wenig Platz enger setzen, damit alles auf den Bildschirm passt
		int row = Math.max(14, Math.min(ROW, (h - 4 - 50) / Math.max(1, rows)));
		int btnH = Math.min(BTN_H, row - 2);
		int pw = COL_W * 2 + 30;
		int ph = 28 + rows * row + 22;
		int px = (w - pw) / 2;
		int py = Math.max(52, (h - ph) / 2 + 10);
		if (py + ph > h - 4) {
			py = Math.max(4, h - 4 - ph);
		}
		int lx = px + 10, rx = px + pw - 10 - COL_W, top = py + 24;

		// Rahmen zuerst einfügen, damit er hinter den Knöpfen gezeichnet wird
		widgets.add(0, new Panel(px, py, pw, ph, lx, rx));
		for (int i = 0; i < game.size(); i++) {
			AbstractWidget b = game.get(i);
			b.setX(lx);
			b.setY(top + i * row);
			b.setWidth(COL_W);
			b.setHeight(btnH);
		}
		for (int i = 0; i < loot.size(); i++) {
			Button b = loot.get(i);
			b.setX(rx);
			b.setY(top + i * row);
			b.setWidth(COL_W);
			b.setHeight(btnH);
			widgets.add(b);
		}
	}

	/** Rahmen und Überschriften (zeichnet nur, reagiert nicht auf Klicks). */
	private static final class Panel extends AbstractWidget {
		private final int lx, rx;

		Panel(int x, int y, int w, int h, int lx, int rx) {
			super(x, y, w, h, Component.empty());
			this.lx = lx;
			this.rx = rx;
			this.active = false;
		}

		@Override
		protected void renderWidget(GuiGraphics g, int mx, int my, float delta) {
			int x = getX(), y = getY(), w = getWidth(), h = getHeight();
			var font = Minecraft.getInstance().font;
			g.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.bg(LoothubScreen.RED_DARK));
			g.fill(x, y, x + w, y + h, Theme.bg(0xE6140B0D));
			g.fill(x + 4, y + 3, x + w - 4, y + 4, LoothubScreen.RED);
			g.drawString(font, Component.translatable("loothub.pause.col_game"), lx, y + 10, LoothubScreen.MUTED, false);
			g.drawString(font, Component.translatable("loothub.pause.col_loot"), rx, y + 10, 0xFFE2A13B, false);
			String info = info();
			g.drawString(font, info, x + (w - font.width(info)) / 2, y + h - 14, LoothubScreen.FAINT, false);
		}

		private static String info() {
			Minecraft mc = Minecraft.getInstance();
			List<String> parts = new ArrayList<>();
			if (mc.getCurrentServer() != null) {
				parts.add(mc.getCurrentServer().ip);
			}
			parts.add(mc.getUser().getName());
			parts.add("Lootlauncher " + Lootlauncher.version());
			return String.join(" · ", parts);
		}

		@Override
		protected void updateWidgetNarration(NarrationElementOutput out) {
			// nur Deko
		}
	}
}
