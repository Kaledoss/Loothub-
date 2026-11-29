package de.loothub.client.quick;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;

import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.mixin.AbstractContainerScreenAccessor;
import de.loothub.client.mixin.SlotAccessor;

/**
 * Markt-Overlay für Marktplatz ({@code /markt}) und Auktionshaus ({@code /ah}): dasselbe Server-Menü, nur im
 * Loothub-Stil – größere Felder, jedes Feld beschriftet, Preise direkt unter den Items, Schnellwechsel zwischen
 * Marktplatz und Auktionshaus. Alle Klicks (Links, Rechts, Shift, Ziehen, Zifferntasten) gehen unverändert an den
 * Server, weil nur die Slots verschoben und neu gezeichnet werden – es klickt nie etwas von selbst.
 */
public final class MarketOverlay {
	private static final int PAD = 8, HEAD = 22, INV_GAP = 16;
	private static final int FRAME_BG = 0xF60F0A0B, FRAME_EDGE = 0xFF4A161B, TITLE_BG = 0xFF170C0E, GOLD = 0xFFF2C14E,
			de.loothub.client.Palette.c(MUTED) = de.loothub.client.Palette.c(0xFFB9A9AB), RED = de.loothub.client.Palette.c(0xFFE23B3B);
	private static final Pattern PRICE = Pattern.compile(
			"(Kaufpreis|Verkaufspreis|Preis pro Item|Preis|Sofortkaufpreis|Aktuelles Gebot|Startgebot|Mindestgebot)\\s*:\\s*([\\d.,]+)\\s*\\$");

	/** Maße je geöffnetem Menü. */
	private record Layout(int cw, int ch, int rows, boolean names, boolean prices) {
	}

	private static final Map<Screen, Layout> LAYOUTS = new WeakHashMap<>();
	/** Ursprüngliche Slot-Plätze (zum Zurückschalten auf die Original-Ansicht). */
	private static final Map<Screen, int[]> ORIGINAL = new WeakHashMap<>();
	/** In dieser Sitzung über den Knopf abgeschaltet (dann gibt es im Original einen Knopf zum Wiedereinschalten). */
	private static boolean switchedOff;

	private MarketOverlay() {
	}

	/** Marktplatz- oder Auktionshaus-Menü von OPSUCHT? */
	public static boolean isMarket(Screen screen) {
		if (!(screen instanceof ContainerScreen cs) || !(cs.getMenu() instanceof ChestMenu)) {
			return false;
		}
		String t = screen.getTitle().getString().toLowerCase(Locale.ROOT);
		return t.contains("marktplatz") || t.contains("auktionshaus") || t.contains("auktion erstellen") || t.contains("deine übersicht")
				|| t.contains("kaufauftrag") || t.contains("verkaufsauftrag");
	}

	private static boolean on() {
		WidgetConfig c = WidgetConfig.get();
		return c.marketOverlay;
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!isMarket(screen)) {
				return;
			}
			ContainerScreen cs = (ContainerScreen) screen;
			if (!on()) {
				restore(cs);
				if (switchedOff) {
					AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) cs;
					Screens.getButtons(screen).add(Button.builder(Component.translatable("loothub.market.overlay.on"), b -> toggle(cs))
							.bounds(acc.loothub$leftPos() + acc.loothub$imageWidth() - 90, Math.max(2, acc.loothub$topPos() - 18), 90, 14).build());
				}
				return;
			}
			layout(cs, w, h);
		});
	}

	private static void toggle(ContainerScreen cs) {
		WidgetConfig c = WidgetConfig.get();
		c.marketOverlay = !c.marketOverlay;
		switchedOff = !c.marketOverlay;
		c.save();
		Minecraft mc = Minecraft.getInstance();
		cs.resize(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
	}

	private static void restore(ContainerScreen cs) {
		int[] o = ORIGINAL.remove(cs);
		LAYOUTS.remove(cs);
		if (o == null) {
			return;
		}
		List<Slot> slots = cs.getMenu().slots;
		for (int i = 0; i < slots.size() && 2 * i + 1 < o.length; i++) {
			((SlotAccessor) slots.get(i)).loothub$setX(o[2 * i]);
			((SlotAccessor) slots.get(i)).loothub$setY(o[2 * i + 1]);
		}
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) cs;
		int rows = ((ChestMenu) cs.getMenu()).getRowCount();
		acc.loothub$setImageWidth(176);
		acc.loothub$setImageHeight(114 + rows * 18);
		acc.loothub$setLeftPos((cs.width - 176) / 2);
		acc.loothub$setTopPos((cs.height - (114 + rows * 18)) / 2);
	}

	private static void layout(ContainerScreen cs, int w, int h) {
		ChestMenu menu = (ChestMenu) cs.getMenu();
		int rows = menu.getRowCount();
		List<Slot> slots = menu.slots;
		if (!ORIGINAL.containsKey(cs)) {
			int[] o = new int[slots.size() * 2];
			for (int i = 0; i < slots.size(); i++) {
				o[2 * i] = slots.get(i).x;
				o[2 * i + 1] = slots.get(i).y;
			}
			ORIGINAL.put(cs, o);
		}
		// Feldgröße an den Platz anpassen: groß mit Namen und Preis, notfalls kleiner
		int invH = 4 * 18 + 4;
		int cw = Math.max(20, Math.min(42, (w - 2 * PAD - 20) / 9));
		int ch = Math.max(20, Math.min(34, (h - HEAD - INV_GAP - invH - PAD - 16) / Math.max(1, rows)));
		Layout lay = new Layout(cw, ch, rows, ch >= 30 && cw >= 30, ch >= 24);
		LAYOUTS.put(cs, lay);
		int iw = 9 * cw + 2 * PAD, ih = HEAD + rows * ch + INV_GAP + invH + PAD;
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) cs;
		acc.loothub$setImageWidth(iw);
		acc.loothub$setImageHeight(ih);
		acc.loothub$setLeftPos((w - iw) / 2);
		acc.loothub$setTopPos(Math.max(4, (h - ih) / 2));
		int container = rows * 9;
		for (int i = 0; i < slots.size(); i++) {
			SlotAccessor s = (SlotAccessor) slots.get(i);
			if (i < container) {
				int col = i % 9, row = i / 9;
				s.loothub$setX(PAD + col * cw + (cw - 16) / 2);
				s.loothub$setY(HEAD + row * ch + 2);
			} else {
				int j = i - container; // 0–26 Inventar, 27–35 Schnellleiste
				int col = j % 9, row = j < 27 ? j / 9 : 3;
				int x0 = (iw - 9 * 18) / 2;
				s.loothub$setX(x0 + col * 18 + 1);
				s.loothub$setY(HEAD + rows * ch + INV_GAP + row * 18 + (row == 3 ? 4 : 0) + 1);
			}
		}
		// Kopfzeile: Schnellwechsel und Original-Ansicht
		int left = acc.loothub$leftPos(), top = acc.loothub$topPos();
		int bx = left + iw - PAD;
		bx = headButton(cs, bx, top, "loothub.market.overlay.off", () -> toggle(cs));
		bx = headButton(cs, bx, top, "loothub.market.go.ah", () -> command("ah"));
		headButton(cs, bx, top, "loothub.market.go.markt", () -> command("markt"));
	}

	private static int headButton(ContainerScreen cs, int right, int top, String key, Runnable action) {
		Font font = Minecraft.getInstance().font;
		Component label = Component.translatable(key);
		int bw = font.width(label) + 10;
		Screens.getButtons(cs).add(Button.builder(label, b -> action.run()).bounds(right - bw, top + 4, bw, 14).build());
		return right - bw - 3;
	}

	private static void command(String cmd) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.connection.sendCommand(cmd);
		}
	}

	/**
	 * Für andere Loothub-Knöpfe an Kisten-Fenstern: Höhe der Zeile „Inventar“ (absolut), wenn das Overlay dieses Fenster
	 * umgebaut hat, sonst -1 (dann gilt das normale Kisten-Maß).
	 */
	public static int inventoryLabelY(AbstractContainerScreen<?> screen) {
		Layout lay = LAYOUTS.get(screen);
		if (lay == null || !on()) {
			return -1;
		}
		return ((AbstractContainerScreenAccessor) screen).loothub$topPos() + HEAD + lay.rows() * lay.ch() + 3;
	}

	// ------------------------------------------------------------------ Suche: Item aus dem Inventar ablegen

	/** Feld „Suche“ im Marktplatz (Schild), oder -1. */
	private static int searchSlot(ContainerScreen cs) {
		Layout lay = LAYOUTS.get(cs);
		if (lay == null || !cs.getTitle().getString().toLowerCase(Locale.ROOT).contains("marktplatz")) {
			return -1;
		}
		List<Slot> slots = cs.getMenu().slots;
		for (int i = 0; i < lay.rows() * 9 && i < slots.size(); i++) {
			ItemStack st = slots.get(i).getItem();
			if (!st.isEmpty() && st.getHoverName().getString().strip().equalsIgnoreCase("Suche")) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Mit einem Item aus dem Inventar auf ein Marktplatz-Feld klicken: das Item landet auf der „Suche“ – wie im
	 * Original, nur muss man nicht genau das Schild treffen. Ein Klick des Spielers wird umgelenkt, sonst nichts.
	 */
	public static boolean redirect(AbstractContainerScreen<?> screen, Slot slot, int slotId, int button,
			net.minecraft.world.inventory.ClickType type) {
		if (!(screen instanceof ContainerScreen cs) || !on() || slot == null || type != net.minecraft.world.inventory.ClickType.PICKUP
				|| cs.getMenu().getCarried().isEmpty()) {
			return false;
		}
		int search = searchSlot(cs);
		Layout lay = LAYOUTS.get(cs);
		if (search < 0 || slotId == search || slotId < 0 || slotId >= lay.rows() * 9) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.gameMode == null || mc.player == null) {
			return false;
		}
		mc.gameMode.handleInventoryMouseClick(cs.getMenu().containerId, search, button, type, mc.player);
		return true;
	}

	// ------------------------------------------------------------------ Zeichnen

	/** Hintergrund statt der Kisten-Textur (absolute Koordinaten). true = gezeichnet. */
	public static boolean drawBackground(ContainerScreen cs, GuiGraphics g, int mouseX, int mouseY) {
		Layout lay = LAYOUTS.get(cs);
		if (lay == null || !on()) {
			return false;
		}
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) cs;
		int l = acc.loothub$leftPos(), t = acc.loothub$topPos(), w = acc.loothub$imageWidth(), h = acc.loothub$imageHeight();
		g.fill(l - 1, t - 1, l + w + 1, t + h + 1, de.loothub.client.Palette.c(FRAME_EDGE));
		g.fill(l, t, l + w, t + h, de.loothub.client.Palette.c(FRAME_BG));
		g.fill(l, t, l + w, t + HEAD - 4, de.loothub.client.Palette.c(TITLE_BG));
		g.fill(l, t + HEAD - 5, l + w, t + HEAD - 4, RED);
		List<Slot> slots = cs.getMenu().slots;
		int container = lay.rows() * 9;
		Slot hovered = acc.loothub$hoveredSlot();
		int search = cs.getMenu().getCarried().isEmpty() ? -1 : searchSlot(cs);
		for (int i = 0; i < slots.size(); i++) {
			Slot s = slots.get(i);
			if (i < container) {
				int col = i % 9, row = i / 9;
				int x = l + PAD + col * lay.cw(), y = t + HEAD + row * lay.ch();
				ItemStack st = s.getItem();
				int bg = st.isEmpty() ? 0x18FFFFFF : roleColor(st);
				g.fill(x + 1, y, x + lay.cw() - 1, y + lay.ch() - 2, bg);
				if (i == search) {
					// Item in der Hand: die Suche leuchtet – hier (oder irgendwo im Markt) ablegen
					int a = (int) (120 + 100 * Math.sin(System.currentTimeMillis() / 180.0));
					g.fill(x + 1, y, x + lay.cw() - 1, y + lay.ch() - 2, (a << 24) | 0xF2C14E);
				}
				if (s == hovered && !st.isEmpty()) {
					g.fill(x + 1, y, x + lay.cw() - 1, y + 1, GOLD);
					g.fill(x + 1, y + lay.ch() - 3, x + lay.cw() - 1, y + lay.ch() - 2, GOLD);
				}
			} else {
				g.fill(l + s.x - 1, t + s.y - 1, l + s.x + 17, t + s.y + 17, de.loothub.client.Palette.c(0xFF1C1214));
				g.fill(l + s.x, t + s.y, l + s.x + 16, t + s.y + 16, de.loothub.client.Palette.c(0xFF2A1C1E));
			}
		}
		return true;
	}

	/** Farbe eines Feldes nach seiner Aufgabe: Angebot mit Preis, Zurück/Blättern, sonstige Knöpfe. */
	private static int roleColor(ItemStack st) {
		String id = st.getItem().toString();
		String name = st.getHoverName().getString().toLowerCase(Locale.ROOT);
		if (id.contains("door") || name.contains("zurück") || name.contains("seite") || name.contains("weiter")) {
			return 0xFF1C2433;
		}
		if (prices(st).isEmpty()) {
			return de.loothub.client.Palette.c(0xFF2A1619);
		}
		return 0xFF231A12;
	}

	/** Beschriftungen (Koordinaten relativ zum Fenster). true = gezeichnet. */
	public static boolean drawLabels(AbstractContainerScreen<?> screen, GuiGraphics g, int mouseX, int mouseY) {
		Layout lay = LAYOUTS.get(screen);
		if (lay == null || !on() || !(screen instanceof ContainerScreen cs)) {
			return false;
		}
		Font font = Minecraft.getInstance().font;
		String title = cs.getTitle().getString();
		int cut = title.indexOf('»');
		String clean = (cut >= 0 ? title.substring(cut + 1) : title).strip();
		g.drawString(font, Component.literal("Loothub ").withStyle(s -> s.withColor(GOLD))
				.append(Component.literal("» " + clean).withStyle(s -> s.withColor(0xE8D8DA))), PAD, 6, 0xFFFFFFFF, false);
		List<Slot> slots = cs.getMenu().slots;
		int container = lay.rows() * 9;
		searchSlotCached = cs.getMenu().getCarried().isEmpty() ? -1 : searchSlot(cs);
		for (int i = 0; i < container && i < slots.size(); i++) {
			ItemStack st = slots.get(i).getItem();
			if (st.isEmpty()) {
				continue;
			}
			int col = i % 9, row = i / 9;
			int x = PAD + col * lay.cw(), y = HEAD + row * lay.ch() + 19;
			List<String[]> pr = lay.prices() ? prices(st) : List.of();
			if (lay.names() && pr.size() < 2) {
				boolean dropHere = i == searchSlotCached;
				String label = dropHere ? Component.translatable("loothub.market.search.drop").getString() : st.getHoverName().getString();
				small(g, font, fit(font, label, lay.cw() - 2), x + lay.cw() / 2, y, dropHere ? GOLD : de.loothub.client.Palette.c(0xFFE8D8DA));
				y += 6;
			}
			for (int k = 0; k < pr.size() && k < 2; k++) {
				String[] p = pr.get(k);
				int color = p[0].startsWith("V") ? 0xFF55E06A : GOLD;
				small(g, font, fit(font, p[0] + p[1], lay.cw() - 2), x + lay.cw() / 2, y, color);
				y += 6;
			}
		}
		int iw = ((AbstractContainerScreenAccessor) cs).loothub$imageWidth();
		g.drawString(font, Component.translatable("loothub.market.inventory"), (iw - 9 * 18) / 2, HEAD + lay.rows() * lay.ch() + 5,
				de.loothub.client.Palette.c(MUTED), false);
		return true;
	}

	private static int searchSlotCached = -1;
	private static final float SMALL = 0.55F;

	private static void small(GuiGraphics g, Font font, String text, int cx, int y, int color) {
		g.pose().pushMatrix();
		g.pose().translate(cx, y);
		g.pose().scale(SMALL, SMALL);
		g.drawString(font, text, -font.width(text) / 2, 0, color, false);
		g.pose().popMatrix();
	}

	/** Text kürzen, bis er (verkleinert) in die Breite passt. */
	private static String fit(Font font, String s, int width) {
		int max = (int) (width / SMALL);
		if (font.width(s) <= max) {
			return s;
		}
		while (s.length() > 1 && font.width(s + "…") > max) {
			s = s.substring(0, s.length() - 1);
		}
		return s.strip() + "…";
	}

	/** Preise aus der Beschreibung: [Kürzel, Betrag], z. B. ["K ", "1,1$"]. */
	static List<String[]> prices(ItemStack st) {
		var lore = st.get(DataComponents.LORE);
		List<String[]> out = new ArrayList<>();
		if (lore == null) {
			return out;
		}
		for (Component line : lore.lines()) {
			Matcher m = PRICE.matcher(line.getString());
			if (!m.find()) {
				continue;
			}
			String key = switch (m.group(1)) {
				case "Kaufpreis" -> "K ";
				case "Verkaufspreis" -> "V ";
				case "Aktuelles Gebot", "Startgebot", "Mindestgebot" -> "Gebot ";
				case "Sofortkaufpreis" -> "Sofort ";
				default -> "";
			};
			String[] entry = {key, compact(m.group(2)) + "$"};
			if (key.isEmpty() && !out.isEmpty() && out.get(out.size() - 1)[0].isEmpty()) {
				out.set(out.size() - 1, entry); // „Preis pro Item“, dann „Preis“: der Gesamtpreis zählt
			} else {
				out.add(entry);
			}
		}
		return out;
	}

	/** Große Beträge kurz: 80.000.000 → „80 Mio“, 12.384,0 → „12,4 Tsd“. */
	private static String compact(String raw) {
		double v;
		try {
			v = Double.parseDouble(raw.replace(".", "").replace(',', '.'));
		} catch (NumberFormatException e) {
			return raw;
		}
		if (v >= 1_000_000) {
			return trim(v / 1_000_000) + " Mio ";
		}
		if (v >= 10_000) {
			return trim(v / 1_000) + " Tsd ";
		}
		return raw;
	}

	private static String trim(double v) {
		String s = String.format(Locale.GERMANY, "%.1f", v);
		return s.endsWith(",0") ? s.substring(0, s.length() - 2) : s;
	}
}
