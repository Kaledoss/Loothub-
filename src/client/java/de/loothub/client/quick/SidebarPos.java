package de.loothub.client.quick;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Verschiebbare Seitenleiste (Scoreboard, z. B. OPSUCHT mit Server, Spielern, Kristallen, Konto). Minecraft zeichnet sie
 * am rechten Rand, senkrecht mittig. Unter „HUD-Positionen“ lässt sie sich verschieben: gespeichert wird die Lage des
 * Kastens (rechter Rand und Mitte), beim Zeichnen wird die Leiste um den Abstand zur Standardlage versetzt.
 */
public final class SidebarPos {
	/** ungefähre Größe für den Kasten unter „HUD-Positionen“ */
	public static final int W = 120;
	public static final int H = 130;

	private SidebarPos() {
	}

	/** Versatz {dx, dy} zur Standardlage; {0, 0} = unverändert. */
	public static int[] offset(int screenW, int screenH) {
		WidgetConfig c = WidgetConfig.get();
		double fx = c.sidebarX, fy = c.sidebarY;
		if (fx >= 1.0 - 1e-6 && Math.abs(fy - 0.5) < 1e-6) {
			return new int[]{0, 0};
		}
		int dx = (int) Math.round((fx - 1.0) * Math.max(0, screenW - W));
		int dy = (int) Math.round((fy - 0.5) * Math.max(0, screenH - H));
		return new int[]{dx, dy};
	}
}
