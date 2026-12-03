package de.loothub.client.quick;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import de.loothub.client.LoothubScreen;
import de.loothub.client.Theme;
import de.loothub.client.jobs.WidgetConfig;

/** Info-Anzeigen an/aus (je als Dropdown An/Aus) und Sprung zu „HUD-Positionen“. */
public class InfoHudScreen extends Screen {
	private record Row(String key, boolean sub, Supplier<Boolean> get, Consumer<Boolean> set) {
	}

	private static final int OPT_H = 16;
	/** Zeilenabstand – passt sich der Bildschirmhöhe an, damit nichts übereinanderliegt. */
	private int row = 22;

	private final Screen parent;
	private final List<Row> rows;
	private int openRow = -1;
	private int px, py, pw, ph;

	public InfoHudScreen(Screen parent) {
		super(Component.translatable("loothub.info.title"));
		this.parent = parent;
		WidgetConfig c = WidgetConfig.get();
		rows = List.of(
				new Row("list", false, () -> c.infoListOn, v -> c.infoListOn = v),
				new Row("clock", true, () -> c.infoClock, v -> c.infoClock = v),
				new Row("world_time", true, () -> c.infoWorldTime, v -> c.infoWorldTime = v),
				new Row("speed", true, () -> c.infoSpeed, v -> c.infoSpeed = v),
				new Row("viewers", true, () -> c.infoViewers, v -> c.infoViewers = v),
				new Row("coords", false, () -> c.coordsOn, v -> c.coordsOn = v),
				new Row("biome", true, () -> c.coordsBiome, v -> c.coordsBiome = v),
				new Row("armor", false, () -> c.armorHudOn, v -> c.armorHudOn = v),
				new Row("durbar", false, () -> c.durBarOn, v -> c.durBarOn = v),
				new Row("durbar_damaged", true, () -> c.durBarOnlyDamaged, v -> c.durBarOnlyDamaged = v));
	}

	@Override
	protected void init() {
		pw = Math.min(320, width - 20);
		px = (width - pw) / 2;
		row = Math.max(18, Math.min(22, (height - 20 - 30 - 34) / rows.size()));
		ph = Math.min(height - 20, 30 + rows.size() * row + 34);
		py = (height - ph) / 2;
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			int idx = i;
			addRenderableWidget(Button.builder(Component.translatable(r.get().get() ? "loothub.mods.on" : "loothub.mods.off")
					.copy().append(" ▾"), b -> openRow = openRow == idx ? -1 : idx)
					.bounds(bx(), rowY(i) + 1, BW, 16).build());
		}
		int by = py + ph - 24;
		addRenderableWidget(Button.builder(Component.translatable("loothub.pause.hud"),
				b -> minecraft.setScreen(new de.loothub.client.HudLayoutScreen(this))).bounds(px + 10, by, 120, 16).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(px + pw - 90, by, 80, 16).build());
	}

	private static final int BW = 70;

	private int bx() {
		return px + pw - 10 - BW;
	}

	private int rowY(int i) {
		return py + 26 + i * row;
	}

	/** Obere Kante der offenen Auswahlliste – klappt nach oben auf, wenn unten kein Platz ist. */
	private int listY() {
		int below = rowY(openRow) + 18;
		return below + 2 * OPT_H <= py + ph - 28 ? below : rowY(openRow) - 2 * OPT_H;
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent e, boolean doubleClick) {
		if (openRow >= 0) {
			int x = bx(), y = listY();
			if (e.x() >= x && e.x() < x + BW && e.y() >= y && e.y() < y + 2 * OPT_H) {
				pick(rows.get(openRow), e.y() < y + OPT_H);
				return true;
			}
			int by = rowY(openRow) + 1;
			if (!(e.x() >= x && e.x() < x + BW && e.y() >= by && e.y() < by + 16)) {
				openRow = -1; // daneben geklickt: Liste schließen
				return true;
			}
		}
		return super.mouseClicked(e, doubleClick);
	}

	private void pick(Row r, boolean on) {
		r.set().accept(on);
		WidgetConfig.get().save();
		openRow = -1;
		rebuildWidgets();
	}

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xA0000000);
		de.loothub.client.MenuSkin.round(g, px - 1, py - 1, pw + 2, ph + 2, Theme.bg(LoothubScreen.RED_DARK));
		de.loothub.client.MenuSkin.round(g, px, py, pw, ph, Theme.bg(0xF0140B0D));
		g.fill(px + 4, py + 3, px + pw - 4, py + 4, LoothubScreen.RED);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
		g.drawString(font, getTitle(), px + 10, py + 10, LoothubScreen.TEXT, false);
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			int ry = rowY(i);
			int x = px + (r.sub() ? 22 : 10);
			int color = r.sub() ? LoothubScreen.MUTED : LoothubScreen.TEXT;
			g.drawString(font, (r.sub() ? "· " : "") + Component.translatable("loothub.info.row." + r.key()).getString(),
					x, ry + 5, color, false);
		}
		// offene Auswahlliste über allem: deutlich abgesetzt, aktuelle Wahl markiert
		if (openRow >= 0) {
			boolean cur = rows.get(openRow).get().get();
			int x = bx(), y = listY();
			de.loothub.client.MenuSkin.round(g, x - 1, y - 1, BW + 2, 2 * OPT_H + 2, LoothubScreen.RED);
			for (int k = 0; k < 2; k++) {
				boolean on = k == 0;
				int oy = y + k * OPT_H;
				boolean hover = mx >= x && mx < x + BW && my >= oy && my < oy + OPT_H;
				g.fill(x, oy, x + BW, oy + OPT_H, hover ? 0xFF3A2A2C : 0xFF1A1012);
				String t = (on == cur ? "✔ " : "") + Component.translatable(on ? "loothub.mods.on" : "loothub.mods.off").getString();
				g.drawCenteredString(font, t, x + BW / 2, oy + 4, on ? 0xFF55E06A : 0xFFE26A6A);
			}
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
