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

	private static final int ROW = 18;
	private static final int OPT_H = 14;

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
		ph = Math.min(height - 20, 30 + rows.size() * ROW + 34);
		py = (height - ph) / 2;
		int bw = 70, bx = px + pw - 10 - bw;
		for (int i = 0; i < rows.size(); i++) {
			if (openRow >= 0 && i > openRow && i <= openRow + 2) {
				continue; // liegt unter der offenen Auswahlliste
			}
			Row r = rows.get(i);
			int idx = i;
			int ry = py + 26 + i * ROW;
			addRenderableWidget(Button.builder(Component.translatable(r.get().get() ? "loothub.mods.on" : "loothub.mods.off")
					.copy().append(" ▾"), b -> {
						openRow = openRow == idx ? -1 : idx;
						rebuildWidgets();
					}).bounds(bx, ry + 2, bw, 16).build());
		}
		if (openRow >= 0) {
			Row r = rows.get(openRow);
			int oy = py + 26 + openRow * ROW + 18;
			addRenderableWidget(Button.builder(Component.translatable("loothub.mods.on"), b -> pick(r, true))
					.bounds(bx, oy, bw, OPT_H).build());
			addRenderableWidget(Button.builder(Component.translatable("loothub.mods.off"), b -> pick(r, false))
					.bounds(bx, oy + OPT_H, bw, OPT_H).build());
		}
		int by = py + ph - 24;
		addRenderableWidget(Button.builder(Component.translatable("loothub.pause.hud"),
				b -> minecraft.setScreen(new de.loothub.client.HudLayoutScreen(this))).bounds(px + 10, by, 120, 16).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(px + pw - 90, by, 80, 16).build());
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
		g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, Theme.bg(LoothubScreen.RED_DARK));
		g.fill(px, py, px + pw, py + ph, Theme.bg(0xF0140B0D));
		g.fill(px + 4, py + 3, px + pw - 4, py + 4, LoothubScreen.RED);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		g.drawString(font, getTitle(), px + 10, py + 10, LoothubScreen.TEXT, false);
		for (int i = 0; i < rows.size(); i++) {
			Row r = rows.get(i);
			int ry = py + 26 + i * ROW;
			int x = px + (r.sub() ? 22 : 10);
			int color = r.sub() ? LoothubScreen.MUTED : LoothubScreen.TEXT;
			g.drawString(font, (r.sub() ? "· " : "") + Component.translatable("loothub.info.row." + r.key()).getString(),
					x, ry + 5, color, false);
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
