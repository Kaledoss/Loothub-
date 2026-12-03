package de.loothub.client.quick;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import de.loothub.client.LoothubScreen;
import de.loothub.client.Theme;
import de.loothub.client.jobs.WidgetConfig;

/**
 * Befehls-Tasten (nur mit Lootlauncher, erreichbar über das Esc-Menü): eine Taste – optional mit Shift/Strg/Alt –
 * schickt einen Befehl oder Text. Liste mit Seiten statt Scrollen.
 */
public class CommandKeysScreen extends Screen {
	private static final int ROW_H = 22;

	private final Screen parent;
	private CommandKeys.Entry binding;
	private int page;
	private int px, py, pw, ph, listTop;

	public CommandKeysScreen(Screen parent) {
		super(Component.translatable("loothub.alltag.tab.cmdkeys"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		pw = Math.min(420, width - 20);
		px = (width - pw) / 2;
		py = 24;
		ph = height - 48;
		List<CommandKeys.Entry> list = WidgetConfig.get().commandKeys;
		int cl = px + 10, cr = px + pw - 10;

		addRenderableWidget(Button.builder(Component.translatable("loothub.cmdkeys.add"), b -> {
			if (list.size() < CommandKeys.MAX) {
				var e = new CommandKeys.Entry();
				e.cmd = "/";
				list.add(e);
				binding = e; // gleich die Taste abfragen
				WidgetConfig.get().save();
				page = (list.size() - 1) / perPage();
				rebuildWidgets();
			}
		}).bounds(cl, py + 26, 130, 16).build()).active = list.size() < CommandKeys.MAX;

		listTop = py + 50;
		int per = perPage();
		int pages = Math.max(1, (list.size() + per - 1) / per);
		page = Math.max(0, Math.min(page, pages - 1));
		for (int i = page * per; i < Math.min(list.size(), (page + 1) * per); i++) {
			var e = list.get(i);
			int ry = listTop + (i - page * per) * ROW_H;
			Component keyLabel = binding == e ? Component.translatable("loothub.cmdkeys.press") : CommandKeys.label(e);
			addRenderableWidget(Button.builder(keyLabel, b -> {
				binding = binding == e ? null : e;
				rebuildWidgets();
			}).bounds(cl, ry + 2, 110, 16).tooltip(net.minecraft.client.gui.components.Tooltip.create(
					Component.translatable("loothub.cmdkeys.key.tip"))).build());
			EditBox box = addRenderableWidget(new EditBox(font, cl + 114, ry + 2, cr - cl - 114 - 22, 16,
					Component.translatable("loothub.cmdkeys.cmd")));
			box.setMaxLength(256);
			box.setHint(Component.translatable("loothub.cmdkeys.cmd").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
			box.setValue(e.cmd == null ? "" : e.cmd);
			box.setResponder(v -> {
				e.cmd = v;
				WidgetConfig.get().save();
			});
			addRenderableWidget(Button.builder(Component.literal("✕"), b -> {
				list.remove(e);
				if (binding == e) {
					binding = null;
				}
				WidgetConfig.get().save();
				rebuildWidgets();
			}).bounds(cr - 18, ry + 2, 18, 16).build());
		}

		int by = py + ph - 24;
		if (pages > 1) {
			addRenderableWidget(Button.builder(Component.literal("◀"), b -> {
				page--;
				rebuildWidgets();
			}).bounds(cl, by, 20, 16).build()).active = page > 0;
			addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
				page++;
				rebuildWidgets();
			}).bounds(cl + 24, by, 20, 16).build()).active = page < pages - 1;
		}
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(cr - 80, by, 80, 16).build());
	}

	private int perPage() {
		return Math.max(1, (py + ph - 30 - (py + 50)) / ROW_H);
	}

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xC0000000);
		de.loothub.client.MenuSkin.round(g, px - 1, py - 1, pw + 2, ph + 2, Theme.bg(LoothubScreen.RED_DARK));
		de.loothub.client.MenuSkin.round(g, px, py, pw, ph, Theme.bg(de.loothub.client.Palette.c(0xF0140B0D)));
		g.fill(px + 4, py + 3, px + pw - 4, py + 4, LoothubScreen.RED);
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		super.render(g, mx, my, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
		g.drawString(font, getTitle(), px + 10, py + 10, LoothubScreen.TEXT, false);
		g.drawString(font, font.plainSubstrByWidth(Component.translatable("loothub.cmdkeys.hint").getString(), pw - 160),
				px + 146, py + 30, LoothubScreen.MUTED, false);
		if (WidgetConfig.get().commandKeys.isEmpty()) {
			int y = listTop + 12;
			for (var line : font.split(Component.translatable("loothub.cmdkeys.empty"), pw - 40)) {
				g.drawString(font, line, px + 20, y, LoothubScreen.FAINT, false);
				y += 10;
			}
		}
	}

	@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent e) {
		if (binding != null) {
			if (CommandKeys.isModifier(e.key())) {
				return true; // auf die eigentliche Taste warten
			}
			if (e.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) {
				binding.key = 0;
				binding.mods = 0;
			} else {
				binding.key = e.key();
				binding.mods = e.modifiers() & 7;
			}
			binding = null;
			WidgetConfig.get().save();
			rebuildWidgets();
			return true;
		}
		return super.keyPressed(e);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
