package de.loothub.client;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Mods an/aus (nur mit Lootlauncher): zeigt die Mods, die der Lootlauncher mitbringt, und merkt gewünschte Änderungen
 * in config/loothub/lootlauncher-mods-wanted.json. Der Launcher übernimmt sie beim Beenden bzw. nächsten Start –
 * geladene Mods lassen sich im laufenden Spiel nicht austauschen. Auswahl je Mod als Dropdown (An/Aus).
 */
public class ModManagerScreen extends Screen {
	private record Entry(String id, String name, String desc, boolean enabled, boolean locked, List<String> requires) {
	}

	private static final int ROW = 34;
	private static final int OPT_H = 14;

	private final Screen parent;
	private final List<Entry> entries = new ArrayList<>();
	/** gewünschter Stand je Mod (Start: aktueller Stand plus schon gemerkte Wünsche) */
	private final Map<String, Boolean> wanted = new LinkedHashMap<>();
	private String openRow;
	private int page;
	private int perPage;
	private int px, py, pw, ph;
	private boolean loaded;

	public ModManagerScreen(Screen parent) {
		super(Component.translatable("loothub.mods.title"));
		this.parent = parent;
		load();
	}

	private static Path dir() {
		return FabricLoader.getInstance().getConfigDir().resolve("loothub");
	}

	private void load() {
		try {
			JsonObject root = JsonParser.parseString(Files.readString(dir().resolve("lootlauncher-mods.json"), StandardCharsets.UTF_8))
					.getAsJsonObject();
			for (JsonElement e : root.getAsJsonArray("mods")) {
				JsonObject o = e.getAsJsonObject();
				List<String> req = new ArrayList<>();
				if (o.has("requires") && o.get("requires").isJsonArray()) {
					for (JsonElement r : o.getAsJsonArray("requires")) {
						req.add(r.getAsString());
					}
				}
				Entry en = new Entry(o.get("id").getAsString(), o.get("name").getAsString(),
						o.has("desc") ? o.get("desc").getAsString() : "", o.get("enabled").getAsBoolean(),
						o.has("locked") && o.get("locked").getAsBoolean(), req);
				entries.add(en);
				wanted.put(en.id(), en.enabled());
			}
			loaded = true;
		} catch (Exception e) {
			loaded = false;
		}
		// schon gemerkte, noch nicht übernommene Wünsche
		try {
			JsonObject w = JsonParser.parseString(Files.readString(dir().resolve("lootlauncher-mods-wanted.json"), StandardCharsets.UTF_8))
					.getAsJsonObject().getAsJsonObject("mods");
			for (var it : w.entrySet()) {
				if (wanted.containsKey(it.getKey())) {
					wanted.put(it.getKey(), it.getValue().getAsBoolean());
				}
			}
		} catch (Exception ignored) {
			// keine offenen Wünsche
		}
	}

	private Entry entry(String id) {
		for (Entry e : entries) {
			if (e.id().equals(id)) {
				return e;
			}
		}
		return null;
	}

	/** An: Voraussetzungen mit einschalten. Aus: alles mit ausschalten, was diese Mod braucht. */
	private void set(String id, boolean on) {
		Entry e = entry(id);
		if (e == null || e.locked()) {
			return;
		}
		if (on) {
			List<String> stack = new ArrayList<>(List.of(id));
			while (!stack.isEmpty()) {
				String x = stack.remove(stack.size() - 1);
				Entry ex = entry(x);
				if (ex == null || Boolean.TRUE.equals(wanted.get(x)) && !x.equals(id)) {
					continue;
				}
				wanted.put(x, true);
				stack.addAll(ex.requires());
			}
		} else {
			wanted.put(id, false);
			boolean changed = true;
			while (changed) {
				changed = false;
				for (Entry d : entries) {
					if (Boolean.TRUE.equals(wanted.get(d.id())) && d.requires().stream().anyMatch(r -> Boolean.FALSE.equals(wanted.get(r)))) {
						wanted.put(d.id(), false);
						changed = true;
					}
				}
			}
		}
		save();
	}

	private void save() {
		JsonObject diff = new JsonObject();
		for (Entry e : entries) {
			boolean w = wanted.getOrDefault(e.id(), e.enabled());
			if (w != e.enabled()) {
				diff.addProperty(e.id(), w);
			}
		}
		try {
			Path f = dir().resolve("lootlauncher-mods-wanted.json");
			if (diff.size() == 0) {
				Files.deleteIfExists(f);
			} else {
				JsonObject root = new JsonObject();
				root.add("mods", diff);
				Files.createDirectories(dir());
				Files.writeString(f, root.toString(), StandardCharsets.UTF_8);
			}
		} catch (java.io.IOException ex) {
			de.loothub.Loothub.LOGGER.warn("Loothub: Mod-Auswahl nicht gespeichert", ex);
		}
	}

	private boolean pending() {
		for (Entry e : entries) {
			if (wanted.getOrDefault(e.id(), e.enabled()) != e.enabled()) {
				return true;
			}
		}
		return false;
	}

	@Override
	protected void init() {
		pw = Math.min(360, width - 20);
		px = (width - pw) / 2;
		py = 24;
		ph = height - 48;
		perPage = Math.max(1, (ph - 64) / ROW);
		int pages = Math.max(1, (entries.size() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);

		int bw = 70, bx = px + pw - 10 - bw;
		int first = page * perPage;
		int last = Math.min(entries.size(), first + perPage);
		int openIdx = -1;
		for (int i = first; i < last; i++) {
			if (entries.get(i).id().equals(openRow)) {
				openIdx = i;
			}
		}
		for (int i = first; i < last; i++) {
			Entry e = entries.get(i);
			int ry = py + 30 + (i - first) * ROW;
			if (openIdx >= 0 && i == openIdx + 1) {
				continue; // liegt unter der offenen Auswahlliste
			}
			Component label = e.locked() ? Component.translatable("loothub.mods.always")
					: Component.translatable(Boolean.TRUE.equals(wanted.get(e.id())) ? "loothub.mods.on" : "loothub.mods.off")
							.copy().append(" ▾");
			Button b = addRenderableWidget(Button.builder(label, btn -> {
				openRow = e.id().equals(openRow) ? null : e.id();
				rebuildWidgets();
			}).bounds(bx, ry + 3, bw, 16).build());
			b.active = !e.locked();
		}
		// offene Auswahlliste (Dropdown) unter dem Knopf
		if (openIdx >= 0) {
			Entry e = entries.get(openIdx);
			int oy = py + 30 + (openIdx - first) * ROW + 3 + 16;
			addRenderableWidget(Button.builder(Component.translatable("loothub.mods.on"), b -> {
				openRow = null;
				set(e.id(), true);
				rebuildWidgets();
			}).bounds(bx, oy, bw, OPT_H).build());
			addRenderableWidget(Button.builder(Component.translatable("loothub.mods.off"), b -> {
				openRow = null;
				set(e.id(), false);
				rebuildWidgets();
			}).bounds(bx, oy + OPT_H, bw, OPT_H).build());
		}

		int by = py + ph - 24;
		if (pages > 1) {
			addRenderableWidget(Button.builder(Component.literal("◀"), b -> {
				page = Math.max(0, page - 1);
				openRow = null;
				rebuildWidgets();
			}).bounds(px + 10, by, 20, 16).build()).active = page > 0;
			addRenderableWidget(Button.builder(Component.literal("▶"), b -> {
				page = Math.min(pages - 1, page + 1);
				openRow = null;
				rebuildWidgets();
			}).bounds(px + 34, by, 20, 16).build()).active = page < pages - 1;
		}
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(px + pw - 10 - 80, by, 80, 16).build());
	}

	@Override
	public void render(GuiGraphics g, int mx, int my, float delta) {
		de.loothub.client.MenuSkin.round(g, px, py, pw, ph, Theme.bg(de.loothub.client.Palette.c(0xF0140B0D)));
		g.fill(px + 4, py + 3, px + pw - 4, py + 4, LoothubScreen.RED);
		g.drawString(font, getTitle(), px + 10, py + 10, LoothubScreen.TEXT, false);
		if (!loaded) {
			g.drawString(font, Component.translatable("loothub.mods.none"), px + 10, py + 34, LoothubScreen.MUTED, false);
		} else {
			int first = page * perPage;
			int last = Math.min(entries.size(), first + perPage);
			int textW = pw - 20 - 80;
			for (int i = first; i < last; i++) {
				Entry e = entries.get(i);
				int ry = py + 30 + (i - first) * ROW;
				boolean w = wanted.getOrDefault(e.id(), e.enabled());
				int color = w ? LoothubScreen.TEXT : LoothubScreen.FAINT;
				g.drawString(font, ellipsize(e.name(), textW), px + 10, ry + 2, color, false);
				String sub = e.desc();
				if (!e.requires().isEmpty()) {
					List<String> names = new ArrayList<>();
					for (String r : e.requires()) {
						Entry re = entry(r);
						names.add(re != null ? re.name() : r);
					}
					sub += " · " + Component.translatable("loothub.mods.needs", String.join(", ", names)).getString();
				}
				int subColor = LoothubScreen.MUTED;
				if (w != e.enabled()) {
					sub = Component.translatable(w ? "loothub.mods.pending_on" : "loothub.mods.pending_off").getString();
					subColor = 0xFFE2A13B;
				}
				// Beschreibung auf bis zu zwei Zeilen
				var lines = font.split(Component.literal(sub), textW);
				for (int li = 0; li < Math.min(2, lines.size()); li++) {
					g.drawString(font, lines.get(li), px + 10, ry + 12 + li * 9, subColor, false);
				}
			}
			Component hint = Component.translatable(pending() ? "loothub.mods.restart" : "loothub.mods.hint");
			g.drawString(font, ellipsize(hint.getString(), pw - 20 - 90 - 60), px + 60, py + ph - 20,
					pending() ? 0xFFE2A13B : LoothubScreen.FAINT, false);
		}
		super.render(g, mx, my, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
	}

	private String ellipsize(String s, int w) {
		if (font.width(s) <= w) {
			return s;
		}
		while (!s.isEmpty() && font.width(s + "…") > w) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}

	@Override
	public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
		g.fill(0, 0, width, height, 0xA0000000);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
