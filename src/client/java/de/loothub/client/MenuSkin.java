package de.loothub.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import de.loothub.Loothub;
import de.loothub.client.jobs.WidgetConfig;

/**
 * Texturen für das Loothub-Fenster (Taste L): goldener Ornament-Rahmen, Holz in der Kategorie-Leiste, Karten mit
 * Goldrand im Inhalt, Knöpfe aus rotem Leder mit Goldkante und Trennlinien mit Edelstein. Rahmen und Karten liegen
 * in doppelter Auflösung vor und werden halb so groß gezeichnet, damit die Verzierungen fein bleiben.
 */
public final class MenuSkin {
	/** Menü-Themen: "" = Dunkel mit Goldrand, sonst Holz, Eis, Nether, Ende (Bilder von Ludo). */
	public static final String[] THEMES = {"", "wood", "ice", "nether", "end", "modern"};
	private static String theme = null;
	private static Identifier FRAME, CARD, WOOD, BUTTON, BUTTON_HOVER, BUTTON_OFF, GEM;

	/** Bilder des eingestellten Themas laden (bei Wechsel neu). */
	private static void sprites() {
		String t = de.loothub.client.jobs.WidgetConfig.get().menuTheme;
		if (t == null) {
			t = "";
		}
		if (t.equals(theme)) {
			return;
		}
		theme = t;
		String dir = t.isEmpty() ? "menu/" : "menu_" + t + "/";
		FRAME = id(dir + "frame");
		CARD = id(dir + "card");
		WOOD = id(dir + "wood");
		BUTTON = id(dir + "button");
		BUTTON_HOVER = id(dir + "button_hover");
		BUTTON_OFF = id(dir + "button_off");
		GEM = id(dir + "gem");
	}
	public static final int GOLD = 0xFFF2C14E;
	private static final int LINE_LIGHT = 0xFFE2BC84;
	private static final int LINE_DARK = 0xFF422111;
	/** Wie weit der Ornament-Rahmen über das Fenster hinausragt. */
	public static final int FRAME_OUT = 9;

	private MenuSkin() {
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(Loothub.MOD_ID, path);
	}

	// ------------------------------------------------------------------ Modern: flach, dunkel, runde Ecken, Blau

	/** Modernes Thema gewählt (wird per Code gezeichnet, ohne Bilder)? */
	public static boolean modern() {
		return on() && "modern".equals(WidgetConfig.get().menuTheme);
	}

	public static final int M_BG = 0xF816181D, M_EDGE = 0xFF2A2E36, M_SIDE = 0xFF121418, M_CARD = 0xFF1B1E24,
			M_BTN = 0xFF262A33, M_BTN_HOVER = 0xFF303643, M_BTN_OFF = 0xFF1C1F25, M_TEXT = 0xFFE6E8EC, M_MUTED = 0xFF8A909C;
	/** Akzent (Blau). */
	public static final int M_ACCENT = 0xFF4C8DFF, M_ACCENT_DARK = 0xFF2A3A5A;

	/** Rechteck mit leicht abgerundeten Ecken (2 Pixel). */
	public static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
		if (w < 4 || h < 4) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		g.fill(x + 2, y, x + w - 2, y + 1, color);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
		g.fill(x, y + 2, x + w, y + h - 2, color);
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
		g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
	}

	/** Abgerundetes Rechteck mit 1-Pixel-Rand. */
	public static void roundBorder(GuiGraphics g, int x, int y, int w, int h, int fill, int edge) {
		round(g, x, y, w, h, edge);
		round(g, x + 1, y + 1, w - 2, h - 2, fill);
	}

	/** Texturen eingeschaltet (Einstellung „Verziertes Menü“)? */
	public static boolean on() {
		return WidgetConfig.get().menuSkin;
	}

	private static void half(GuiGraphics g, Identifier sprite, int x, int y, int w, int h) {
		g.pose().pushMatrix();
		g.pose().scale(0.5F, 0.5F);
		g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x * 2, y * 2, w * 2, h * 2);
		g.pose().popMatrix();
	}

	/** Ornament-Rahmen samt Leder-Hintergrund um das ganze Fenster. */
	public static void frame(GuiGraphics g, int x, int y, int w, int h) {
		if (modern()) {
			roundBorder(g, x - 3, y - 3, w + 6, h + 6, M_BG, M_EDGE);
			return;
		}
		sprites();
		half(g, FRAME, x - FRAME_OUT, y - FRAME_OUT, w + 2 * FRAME_OUT, h + 2 * FRAME_OUT);
	}

	/** Kasten mit dünnem Goldrand (Inhalt, Abschnitte). */
	public static void card(GuiGraphics g, int x, int y, int w, int h) {
		if (modern()) {
			round(g, x, y, w, h, M_CARD);
			return;
		}
		sprites();
		half(g, CARD, x, y, w, h);
	}

	/** Dunkles Holz, gekachelt (Kategorie-Leiste). */
	public static void wood(GuiGraphics g, int x, int y, int w, int h) {
		if (modern()) {
			round(g, x, y, w, h, M_SIDE);
			return;
		}
		sprites();
		g.blitSprite(RenderPipelines.GUI_TEXTURED, WOOD, x, y, w, h);
	}

	/** Knopf aus rotem Leder mit Goldkante. */
	public static void button(GuiGraphics g, int x, int y, int w, int h, boolean active, boolean hover) {
		if (modern()) {
			round(g, x, y, w, h, !active ? M_BTN_OFF : hover ? M_BTN_HOVER : M_BTN);
			if (hover && active) {
				g.fill(x + 2, y + h - 1, x + w - 2, y + h, M_ACCENT); // feine blaue Linie beim Überfahren
			}
			return;
		}
		sprites();
		g.blitSprite(RenderPipelines.GUI_TEXTURED, !active ? BUTTON_OFF : hover ? BUTTON_HOVER : BUTTON, x, y, w, h);
	}

	/** Goldene Trennlinie mit Edelstein in der Mitte. */
	public static void divider(GuiGraphics g, int x1, int x2, int y) {
		if (modern()) {
			g.fill(x1, y + 1, x2, y + 2, M_EDGE);
			return;
		}
		g.fill(x1, y, x2, y + 1, LINE_LIGHT);
		g.fill(x1, y + 1, x2, y + 2, LINE_DARK);
		int cx = (x1 + x2) / 2;
		sprites();
		g.blitSprite(RenderPipelines.GUI_TEXTURED, GEM, cx - 5, y - 4, 10, 9);
	}

	/**
	 * Vanilla-Knöpfe eines Loot-Fensters als flache, abgerundete Knöpfe übermalen – in jedem Thema (Modern in Blau-Grau,
	 * sonst in den Loothub-Farben). Direkt nach {@code super.render} aufrufen, vor eigenen Auswahllisten.
	 */
	public static void roundButtons(GuiGraphics g, Font font, net.minecraft.client.gui.screens.Screen screen) {
		g.nextStratum();
		for (var c : screen.children()) {
			// ohne Beschriftung = eigens gezeichnete Felder (Farbfelder, Item-Plätze) – die bleiben, wie sie sind
			if (!(c instanceof Button b) || !b.visible || b.getHeight() < 10 || b.getMessage().getString().isEmpty()) {
				continue;
			}
			int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
			boolean hover = b.isHoveredOrFocused();
			if (modern()) {
				round(g, x, y, w, h, !b.active ? M_BTN_OFF : hover ? M_BTN_HOVER : M_BTN);
				if (hover && b.active) {
					g.fill(x + 2, y + h - 1, x + w - 2, y + h, M_ACCENT);
				}
			} else {
				int red = de.loothub.client.LoothubScreen.RED, dark = de.loothub.client.LoothubScreen.RED_DARK;
				roundBorder(g, x, y, w, h, !b.active ? 0xFF1E1416 : hover ? 0xFF3A2228 : 0xFF2A1A1E,
						!b.active ? 0xFF3A2A2C : hover ? red : dark);
			}
			int max = w - 8;
			Component msg = b.getMessage();
			Component shown = font.width(msg) > max
					? Component.literal(font.plainSubstrByWidth(msg.getString(), Math.max(0, max - font.width("…"))) + "…") : msg;
			int color = b.active ? (modern() ? M_TEXT : 0xFFFFFFFF) : (modern() ? 0xFF5A606C : 0xFF8E8284);
			g.drawString(font, shown, x + (w - font.width(shown)) / 2, y + (h - 8) / 2, color, false);
		}
	}

	/** Vanilla-Knöpfe des Fensters mit den Leder-Knöpfen übermalen (Beschriftung neu darüber). */
	public static void skinButtons(GuiGraphics g, Font font, Iterable<? extends net.minecraft.client.gui.components.Renderable> widgets) {
		for (var r : widgets) {
			if (!(r instanceof Button b) || !b.visible || b.getHeight() < 12) {
				continue;
			}
			button(g, b.getX(), b.getY(), b.getWidth(), b.getHeight(), b.active, b.isHoveredOrFocused());
			label(g, font, b, b.getMessage());
		}
	}

	private static void label(GuiGraphics g, Font font, AbstractWidget b, Component message) {
		int max = b.getWidth() - 8;
		String text = message.getString();
		Component shown = message;
		if (font.width(message) > max) {
			shown = Component.literal(font.plainSubstrByWidth(text, Math.max(0, max - font.width("…"))) + "…");
		}
		int color = b.active ? (modern() ? M_TEXT : 0xFFFFFFFF) : (modern() ? 0xFF5A606C : 0xFF8E8284);
		if (modern()) {
			g.drawString(font, shown, b.getX() + (b.getWidth() - font.width(shown)) / 2, b.getY() + (b.getHeight() - 8) / 2, color, false);
		} else {
			g.drawCenteredString(font, shown, b.getX() + b.getWidth() / 2, b.getY() + (b.getHeight() - 8) / 2, color);
		}
	}
}
