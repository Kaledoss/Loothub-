package de.loothub.client.quick;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Info-Anzeigen wie bei LabyMod (für den Lootlauncher, wo LabyMod fehlt), jede einzeln an/aus und unter
 * „HUD-Positionen“ verschiebbar:
 * <ul>
 * <li>Info-Liste: Uhrzeit, Weltzeit, Tempo, Live-Zuschauer (Twitch)</li>
 * <li>Koordinaten mit Biom</li>
 * <li>Rüstung &amp; Haltbarkeit: Hand, Rüstungsteile, Zweithand</li>
 * </ul>
 */
public final class InfoHud {
	public static final int LINE = 10;
	public static final int ARMOR_ROW = 18;

	private static double lastX = Double.NaN, lastZ;
	private static double speed;
	private static long lastTick = -1;

	private InfoHud() {
	}

	private static int label() {
		return 0xFFE23B3B;
	}

	// ------------------------------------------------------------------ Info-Liste

	/** Zeilen der Info-Liste als {Name, Wert}. */
	static List<String[]> infoLines(boolean sample) {
		WidgetConfig c = WidgetConfig.get();
		Minecraft mc = Minecraft.getInstance();
		List<String[]> out = new ArrayList<>();
		if (c.infoClock) {
			LocalTime t = LocalTime.now();
			out.add(new String[]{tr("clock"), String.format("%02d:%02d", t.getHour(), t.getMinute())});
		}
		if (c.infoWorldTime) {
			String v = "06:00";
			if (mc.level != null) {
				long day = Math.floorMod(mc.level.getDayTime() + 6000L, 24_000L);
				v = String.format("%02d:%02d", day / 1000, (day % 1000) * 60 / 1000);
			}
			out.add(new String[]{tr("world_time"), v});
		}
		if (c.infoSpeed) {
			out.add(new String[]{tr("speed"), String.format("%.2f %s", sample ? 4.32 : speed, tr("bps"))});
		}
		if (c.infoViewers) {
			String v = de.loothub.client.streamer.LiveViewers.text();
			if (!v.isEmpty() || sample) {
				out.add(new String[]{tr("viewers"), v.isEmpty() ? "123" : v});
			}
		}
		return out;
	}

	public static int[] infoSize(Font font) {
		int w = 60;
		for (String[] l : infoLines(true)) {
			w = Math.max(w, font.width(l[0] + " » " + l[1]));
		}
		return new int[]{w + 4, Math.max(1, infoLines(true).size()) * LINE + 2};
	}

	// ------------------------------------------------------------------ Koordinaten

	static List<String[]> coordLines(boolean sample) {
		Minecraft mc = Minecraft.getInstance();
		List<String[]> out = new ArrayList<>();
		if (mc.player == null || sample) {
			out.add(new String[]{"X", "3134"});
			out.add(new String[]{"Y", "-61"});
			out.add(new String[]{"Z", "14541"});
		} else {
			var p = mc.player.blockPosition();
			out.add(new String[]{"X", String.valueOf(p.getX())});
			out.add(new String[]{"Y", String.valueOf(p.getY())});
			out.add(new String[]{"Z", String.valueOf(p.getZ())});
		}
		if (WidgetConfig.get().coordsBiome) {
			out.add(new String[]{"", sample || mc.level == null || mc.player == null ? "Forest" : biome(mc)});
		}
		return out;
	}

	private static String biome(Minecraft mc) {
		return mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(k -> {
			String t = k.toString();
			int a = t.lastIndexOf(" / ");
			int b = t.lastIndexOf(']');
			String id = a >= 0 && b > a ? t.substring(a + 3, b).strip() : "";
			return de.loothub.client.jobs.FishingLog.biomeName(id);
		}).orElse("–");
	}

	public static int[] coordSize(Font font) {
		int w = 50;
		for (String[] l : coordLines(true)) {
			w = Math.max(w, font.width(l[1] + (l[0].isEmpty() ? "" : " « " + l[0])));
		}
		return new int[]{w + 4, coordLines(true).size() * LINE + 2};
	}

	// ------------------------------------------------------------------ Rüstung & Haltbarkeit

	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
			EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};

	static List<ItemStack> armorItems(boolean sample) {
		Minecraft mc = Minecraft.getInstance();
		List<ItemStack> out = new ArrayList<>();
		if (sample || mc.player == null) {
			out.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
			out.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_CHESTPLATE));
			out.add(new ItemStack(net.minecraft.world.item.Items.DIAMOND_BOOTS));
			return out;
		}
		for (EquipmentSlot s : SLOTS) {
			ItemStack st = mc.player.getItemBySlot(s);
			if (!st.isEmpty() && st.isDamageableItem()) {
				out.add(st);
			}
		}
		return out;
	}

	private static String durText(ItemStack st, boolean hand) {
		int max = st.getMaxDamage();
		int left = max - st.getDamageValue();
		if (hand) {
			return left + "/" + max;
		}
		return Math.round(left * 100.0 / Math.max(1, max)) + "%";
	}

	private static int durColor(ItemStack st) {
		double f = (st.getMaxDamage() - st.getDamageValue()) / (double) Math.max(1, st.getMaxDamage());
		return f > 0.5 ? 0xFFFFFFFF : f > 0.2 ? 0xFFF2C14E : 0xFFE23B3B;
	}

	public static int[] armorSize(Font font) {
		return new int[]{80, Math.max(1, armorItems(true).size()) * ARMOR_ROW};
	}

	// ------------------------------------------------------------------ Zeichnen

	public static void renderHud(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		WidgetConfig c = WidgetConfig.get();
		if (mc.player == null || mc.options.hideGui) {
			return;
		}
		updateSpeed(mc);
		Font font = mc.font;
		int sw = g.guiWidth(), sh = g.guiHeight();
		if (c.infoListOn) {
			int[] s = infoSize(font);
			int[] p = pos(c.infoListX, c.infoListY, s, sw, sh);
			drawInfo(g, font, p[0], p[1], false);
		}
		if (c.coordsOn) {
			int[] s = coordSize(font);
			int[] p = pos(c.coordsX, c.coordsY, s, sw, sh);
			drawCoords(g, font, p[0], p[1], s[0], false);
		}
		if (c.armorHudOn) {
			int[] s = armorSize(font);
			int[] p = pos(c.armorX, c.armorY, s, sw, sh);
			drawArmor(g, font, p[0], p[1], false);
		}
	}

	/** Lage wie unter „HUD-Positionen“ (Rand 2, nicht zentriert). */
	private static int[] pos(double fx, double fy, int[] s, int sw, int sh) {
		int m = 2;
		int x = (int) Math.round(m + fx * Math.max(0, sw - s[0] - 2 * m));
		int y = (int) Math.round(m + fy * Math.max(0, sh - s[1] - 2 * m));
		return new int[]{x, y};
	}

	public static void drawInfo(GuiGraphics g, Font font, int x, int y, boolean sample) {
		int yy = y + 1;
		for (String[] l : infoLines(sample)) {
			String head = l[0] + " » ";
			g.drawString(font, head, x + 2, yy, label(), true);
			g.drawString(font, l[1], x + 2 + font.width(head), yy, 0xFFFFFFFF, true);
			yy += LINE;
		}
	}

	/** Koordinaten rechtsbündig („3134 « X“), Biom darunter. */
	public static void drawCoords(GuiGraphics g, Font font, int x, int y, int w, boolean sample) {
		int yy = y + 1;
		for (String[] l : coordLines(sample)) {
			if (l[0].isEmpty()) {
				g.drawString(font, l[1], x + w - 2 - font.width(l[1]), yy, label(), true);
			} else {
				String tail = " « " + l[0];
				int tw = font.width(tail);
				g.drawString(font, tail, x + w - 2 - tw, yy, label(), true);
				g.drawString(font, l[1], x + w - 2 - tw - font.width(l[1]), yy, 0xFFFFFFFF, true);
			}
			yy += LINE;
		}
	}

	public static void drawArmor(GuiGraphics g, Font font, int x, int y, boolean sample) {
		List<ItemStack> items = armorItems(sample);
		Minecraft mc = Minecraft.getInstance();
		int yy = y;
		for (int i = 0; i < items.size(); i++) {
			ItemStack st = items.get(i);
			boolean hand = !sample && mc.player != null && st == mc.player.getMainHandItem() || sample && i == 0;
			g.renderItem(st, x, yy);
			g.drawString(font, durText(st, hand), x + 19, yy + 4, durColor(st), true);
			yy += ARMOR_ROW;
		}
	}

	private static void updateSpeed(Minecraft mc) {
		long tick = mc.level == null ? -1 : mc.level.getGameTime();
		if (tick == lastTick) {
			return;
		}
		double x = mc.player.getX(), z = mc.player.getZ();
		if (!Double.isNaN(lastX) && lastTick >= 0 && tick - lastTick < 20) {
			double d = Math.hypot(x - lastX, z - lastZ) / Math.max(1, tick - lastTick) * 20.0;
			speed = speed * 0.8 + d * 0.2; // geglättet
			if (speed < 0.005) {
				speed = 0;
			}
		}
		lastX = x;
		lastZ = z;
		lastTick = tick;
	}

	private static String tr(String k) {
		return Component.translatable("loothub.info." + k).getString();
	}
}
