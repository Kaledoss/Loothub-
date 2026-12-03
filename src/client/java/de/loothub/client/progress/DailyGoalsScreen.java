package de.loothub.client.progress;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import de.loothub.client.jobs.WidgetConfig;

/** Eigene Tagesziele festlegen: Zähler (Auswahlliste), Ziel-Menge, Anzeige im Spiel an/aus und verschieben. */
final class DailyGoalsScreen extends Screen {
	private static final int ROW = 24, DD_ROW = 14;
	private final Screen parent;
	private final List<Button> statButtons = new ArrayList<>();
	/** Offene Auswahlliste: Index des Ziels oder -1. */
	private int open = -1;
	private int left, top, rowW;

	DailyGoalsScreen(Screen parent) {
		super(Component.translatable("loothub.daily.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		statButtons.clear();
		open = -1;
		WidgetConfig c = WidgetConfig.get();
		List<DailyGoals.Goal> goals = DailyGoals.list();
		rowW = Math.min(360, width - 40);
		left = width / 2 - rowW / 2;
		top = 52;
		int y = top;
		for (int i = 0; i < goals.size(); i++) {
			final int idx = i;
			DailyGoals.Goal g = goals.get(i);
			Button sb = addRenderableWidget(Button.builder(statLabel(g.stat), b -> open = open == idx ? -1 : idx)
					.bounds(left, y, 170, 18).build());
			statButtons.add(sb);
			EditBox box = new EditBox(font, left + 176, y + 1, 110, 16, Component.translatable("loothub.daily.amount"));
			box.setMaxLength(12);
			box.setValue(Long.toString(g.goal));
			box.setFilter(s -> s.isEmpty() || s.matches("[0-9]{0,12}"));
			box.setResponder(s -> {
				try {
					g.goal = s.isEmpty() ? 0 : Long.parseLong(s);
				} catch (NumberFormatException e) {
					g.goal = 0;
				}
				g.doneDay = "";
				WidgetConfig.get().save();
			});
			addRenderableWidget(box);
			addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
				DailyGoals.list().remove(idx);
				WidgetConfig.get().save();
				rebuildWidgets();
			}).bounds(left + 292, y, 18, 18).build());
			y += ROW;
		}
		if (goals.size() < DailyGoals.MAX) {
			addRenderableWidget(Button.builder(Component.translatable("loothub.daily.add"), b -> {
				DailyGoals.Goal g = new DailyGoals.Goal();
				DailyGoals.list().add(g);
				WidgetConfig.get().save();
				rebuildWidgets();
			}).bounds(left, y, 170, 18).build());
		}
		y += ROW + 6;
		addRenderableWidget(Button.builder(hudLabel(), b -> {
			c.dailyGoalsHud = !c.dailyGoalsHud;
			c.save();
			b.setMessage(hudLabel());
		}).bounds(left, y, 170, 18).build());
		addRenderableWidget(Button.builder(Component.translatable("loothub.daily.move"),
				b -> minecraft.setScreen(de.loothub.client.HudLayoutScreen.select(this, "loothub.hud.daily")))
				.bounds(left + 176, y, 134, 18).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose())
				.bounds(width / 2 - 50, height - 26, 100, 20).build());
	}

	private static Component statLabel(String stat) {
		return Component.empty().append(DailyGoals.statName(stat)).append(" ▾");
	}

	private static Component hudLabel() {
		return Component.translatable(WidgetConfig.get().dailyGoalsHud ? "loothub.daily.hud.on" : "loothub.daily.hud.off");
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (open >= 0 && open < statButtons.size()) {
			Button b = statButtons.get(open);
			int x = b.getX(), y = b.getY() + b.getHeight();
			if (e.x() >= x && e.x() < x + b.getWidth() && e.y() >= y && e.y() < y + DailyGoals.STATS.length * DD_ROW) {
				String stat = DailyGoals.STATS[(int) ((e.y() - y) / DD_ROW)];
				DailyGoals.Goal g = DailyGoals.list().get(open);
				g.stat = stat;
				g.doneDay = "";
				WidgetConfig.get().save();
				rebuildWidgets();
				return true;
			}
			if (!(e.x() >= x && e.x() < x + b.getWidth() && e.y() >= b.getY() && e.y() < y)) {
				open = -1; // daneben geklickt: Liste schließen
				return true;
			}
		}
		return super.mouseClicked(e, doubleClick);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredString(font, title, width / 2, 14, 0xFFFFFFFF);
		g.drawCenteredString(font, Component.translatable("loothub.daily.hint"), width / 2, 28, 0xFFA0A0A0);
		// Stand von heute je Ziel
		List<DailyGoals.Goal> goals = DailyGoals.list();
		for (int i = 0; i < goals.size(); i++) {
			DailyGoals.Goal q = goals.get(i);
			long have = DailyGoals.have(q.stat);
			boolean done = q.goal > 0 && have >= q.goal;
			String s = done ? "✔ " + DailyGoals.value(q.stat, have) : DailyGoals.value(q.stat, have);
			g.drawString(font, s, left + 316, top + i * ROW + 5, done ? 0xFF55E06A : 0xFFB9A9AB, false);
		}
		if (goals.isEmpty()) {
			g.drawString(font, Component.translatable("loothub.daily.empty"), left + 176, top + 5, 0xFF8A8A8A, false);
		} else {
			// Vorschau der Anzeige
			int py = top + (goals.size() + 2) * ROW + 12;
			if (py + DailyGoals.height(goals.size()) < height - 30) {
				DailyGoals.draw(g, font, width / 2 - DailyGoals.W / 2, py);
			}
		}
		// offene Auswahlliste zuletzt (über allem)
		if (open >= 0 && open < statButtons.size()) {
			Button b = statButtons.get(open);
			int x = b.getX(), y = b.getY() + b.getHeight();
			int h = DailyGoals.STATS.length * DD_ROW;
			g.fill(x - 1, y - 1, x + b.getWidth() + 1, y + h + 1, 0xFF8B8B8B);
			g.fill(x, y, x + b.getWidth(), y + h, 0xF0101010);
			for (int i = 0; i < DailyGoals.STATS.length; i++) {
				int ry = y + i * DD_ROW;
				boolean hover = mouseX >= x && mouseX < x + b.getWidth() && mouseY >= ry && mouseY < ry + DD_ROW;
				if (hover) {
					g.fill(x, ry, x + b.getWidth(), ry + DD_ROW, 0x40FFFFFF);
				}
				g.drawString(font, DailyGoals.statName(DailyGoals.STATS[i]), x + 4, ry + 3, 0xFFFFFFFF, false);
			}
		}
	}

	@Override
	public void onClose() {
		WidgetConfig.get().save();
		minecraft.setScreen(parent);
	}
}
