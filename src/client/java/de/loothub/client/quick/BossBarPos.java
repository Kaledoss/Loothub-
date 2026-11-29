package de.loothub.client.quick;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Verschiebbare Bossleiste: Minecraft zeichnet sie oben mittig (182 Pixel breit). Unter „HUD-Positionen“ lässt sie sich
 * verschieben; beim Zeichnen wird sie um den Abstand zur Standardlage versetzt.
 */
public final class BossBarPos {
	public static final int W = 182;
	public static final int H = 24;

	private BossBarPos() {
	}

	/** Versatz {dx, dy} zur Standardlage für die aktuelle Bildschirmgröße; {0, 0} = unverändert. */
	public static int[] offset(int screenW, int screenH) {
		WidgetConfig c = WidgetConfig.get();
		double fx = c.bossBarX, fy = c.bossBarY;
		if (Math.abs(fx - 0.5) < 1e-6 && fy <= 1e-6) {
			return new int[]{0, 0};
		}
		int x = (int) Math.round(fx * screenW - W / 2.0);
		int y = (int) Math.round(fy * Math.max(0, screenH - H));
		x = Math.max(0, Math.min(x, Math.max(0, screenW - W)));
		y = Math.max(0, Math.min(y, Math.max(0, screenH - H)));
		return new int[]{x - (screenW / 2 - 91), y};
	}
}
