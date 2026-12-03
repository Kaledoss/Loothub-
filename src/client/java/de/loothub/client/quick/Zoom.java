package de.loothub.client.quick;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Zoom: solange die Zoom-Taste gedrückt ist, wird das Sichtfeld enger (Standard 4-fach).
 * Mit dem Mausrad lässt sich die Stärke beim Zoomen anpassen; die Kamera läuft dabei weich (wie in Filmansicht).
 */
public final class Zoom {
	private static final double MIN = 1.5, MAX = 50.0, START = 4.0;

	private static KeyMapping key;
	private static double target = START;
	private static double current = 1.0;
	private static long last;
	private static boolean smoothBefore;
	private static boolean active;

	private Zoom() {
	}

	public static void setKey(KeyMapping mapping) {
		key = mapping;
	}

	/** Wird gerade gezoomt (Taste gedrückt, kein Menü offen)? */
	public static boolean held() {
		Minecraft mc = Minecraft.getInstance();
		return key != null && mc.screen == null && mc.player != null && key.isDown();
	}

	/** Jeden Tick: Filmkamera während des Zoomens an, danach wieder wie vorher. */
	public static void tick(Minecraft mc) {
		boolean down = held();
		if (down && !active) {
			active = true;
			target = START;
			smoothBefore = mc.options.smoothCamera;
			mc.options.smoothCamera = true;
		} else if (!down && active) {
			active = false;
			mc.options.smoothCamera = smoothBefore;
		}
	}

	/** Sichtfeld anpassen – weich hinein und hinaus. */
	public static float fov(float fov) {
		long now = System.nanoTime();
		double dt = last == 0L ? 0.0 : Math.min((now - last) / 1.0e9, 0.1);
		last = now;
		double goal = held() ? target : 1.0;
		current += (goal - current) * (1.0 - Math.exp(-dt * 14.0));
		if (Math.abs(current - goal) < 0.001) {
			current = goal;
		}
		return current <= 1.0001 ? fov : (float) (fov / current);
	}

	/** Mausrad beim Zoomen: Stärke ändern statt Hotbar-Platz wechseln. true = verbraucht. */
	public static boolean scroll(double amount) {
		if (!held() || amount == 0.0) {
			return false;
		}
		target = Math.max(MIN, Math.min(MAX, target * (amount > 0 ? 1.25 : 0.8)));
		return true;
	}
}
