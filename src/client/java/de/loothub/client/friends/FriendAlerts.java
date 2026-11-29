package de.loothub.client.friends;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.streamer.Alerts;

/**
 * Freundes-Meldungen (online, Ortswechsel, Anfragen, Neuigkeiten, Glücksbonus) als eigene Einblendung: frei
 * verschiebbar unter „HUD-Positionen“, ohne Ton, immer vor dem Chat.
 */
public final class FriendAlerts {
	private record Alert(String title, String sub) {
	}

	private static final Deque<Alert> QUEUE = new ArrayDeque<>();
	private static Alert current;
	private static long since;
	private static final long SHOW_MS = 4500, FADE_MS = 300;
	private static final int COLOR = 0x55E06A;

	private FriendAlerts() {
	}

	public static void show(String title, String sub) {
		if (QUEUE.size() < 20) {
			QUEUE.add(new Alert(title, sub));
		}
	}

	/** Größe der Beispiel-Einblendung (für „HUD-Positionen“). */
	public static int[] sampleSize(Font font) {
		return Alerts.boxSize(font, "Freund online", "Kaledoss ist online – auf CB1");
	}

	private static int[] pos(int sw, int sh, int w, int h) {
		WidgetConfig c = WidgetConfig.get();
		return new int[]{(int) Math.round(c.friendAlertX * Math.max(0, sw - w)), (int) Math.round(c.friendAlertY * Math.max(0, sh - h))};
	}

	public static void renderHud(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		long now = System.currentTimeMillis();
		if (current != null && now - since > SHOW_MS) {
			current = null;
		}
		if (current == null && !QUEUE.isEmpty()) {
			current = QUEUE.poll();
			since = now; // bewusst ohne Ton
		}
		if (current == null || mc.options.hideGui) {
			return;
		}
		long age = now - since;
		float a = Mth.clamp(age < FADE_MS ? age / (float) FADE_MS : age > SHOW_MS - FADE_MS ? (SHOW_MS - age) / (float) FADE_MS : 1f, 0f, 1f);
		int[] size = Alerts.boxSize(mc.font, current.title(), current.sub());
		int[] p = pos(g.guiWidth(), g.guiHeight(), size[0], size[1]);
		Alerts.drawBox(g, mc.font, current.title(), current.sub(), COLOR, p[0], p[1], a);
	}
}
