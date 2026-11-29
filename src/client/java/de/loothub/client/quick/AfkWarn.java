package de.loothub.client.quick;

import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.stats.OpsuchtAfk;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * Warnung kurz bevor man AFK wird: Wer eine Weile nichts tut (nicht läuft, sich nicht umschaut, nichts abbaut oder
 * benutzt), bekommt 30 Sekunden vor der AFK-Grenze einen Hinweis mit Ton – und dann alle 10 Sekunden erneut, bis man
 * sich bewegt. Die Grenze ist einstellbar (Standard 5 Minuten); meldet OPSUCHT einen als AFK, lernt die Mod die echte
 * Grenze daraus.
 */
public final class AfkWarn {
	private static final long WARN_BEFORE_MS = 30_000L, REPEAT_MS = 10_000L;
	private static double lx, ly, lz;
	private static float lyaw, lpitch;
	private static long activeAt = System.currentTimeMillis();
	private static long warnedAt;
	private static boolean wasAfk;
	private static volatile long idleAtDisconnect;

	private AfkWarn() {
	}

	public static void register() {
		de.loothub.client.util.Guard.tick("AfkWarn", AfkWarn::tick);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((h, mc) ->
				idleAtDisconnect = System.currentTimeMillis() - activeAt);
		// Wird man vom Server getrennt und steht „AFK“/„inaktiv“ im Grund, ist das auch eine Beobachtung
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			if (!(screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen ds)) {
				return;
			}
			try {
				String reason = ((de.loothub.client.mixin.DisconnectedScreenAccessor) ds).loothub$details().reason().getString();
				long idle = idleAtDisconnect;
				String r = reason.toLowerCase(java.util.Locale.ROOT);
				if (idle > 60_000L && (r.contains("afk") || r.contains("inaktiv") || r.contains("idle"))) {
					observe("kick", idle, reason);
				}
			} catch (RuntimeException ignored) {
				// anderer Trennungs-Bildschirm
			}
		});
	}

	/** Beobachtungen für den Loothub-Server: so lange war man untätig, als der Server einen als AFK gemeldet hat. */
	private static final java.util.List<com.google.gson.JsonObject> OBS = new java.util.ArrayList<>();

	private static synchronized void observe(String source, long idleMs, String text) {
		com.google.gson.JsonObject o = new com.google.gson.JsonObject();
		o.addProperty("s", source);
		o.addProperty("i", idleMs / 1000);
		if (text != null && !text.isBlank()) {
			o.addProperty("t", text.length() > 120 ? text.substring(0, 120) : text);
		}
		if (OBS.size() < 10) {
			OBS.add(o);
		}
		de.loothub.Loothub.LOGGER.info("[Loothub-AFK] als AFK erkannt ({}) nach {} s untätig", source, idleMs / 1000);
	}

	/** Für den nächsten Abgleich abholen (und leeren). */
	public static synchronized com.google.gson.JsonArray takeObservations() {
		com.google.gson.JsonArray a = new com.google.gson.JsonArray();
		OBS.forEach(a::add);
		OBS.clear();
		return a;
	}

	private static void tick(Minecraft mc) {
		if (mc.player == null) {
			activeAt = System.currentTimeMillis();
			return;
		}
		long now = System.currentTimeMillis();
		var p = mc.player;
		boolean moved = Math.abs(p.getX() - lx) > 0.05 || Math.abs(p.getY() - ly) > 0.3 || Math.abs(p.getZ() - lz) > 0.05
				|| Math.abs(p.getYRot() - lyaw) > 1F || Math.abs(p.getXRot() - lpitch) > 1F || p.swinging || p.isUsingItem()
				|| (mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen);
		if (moved) {
			lx = p.getX();
			ly = p.getY();
			lz = p.getZ();
			lyaw = p.getYRot();
			lpitch = p.getXRot();
			activeAt = now;
			warnedAt = 0;
		}
		WidgetConfig c = WidgetConfig.get();
		long idle = now - activeAt;
		// Grenze lernen: OPSUCHT meldet einen gerade als AFK → so lange war man untätig
		boolean afk = OpsuchtAfk.afk(mc);
		if (afk && !wasAfk && idle > 60_000L) {
			observe(OpsuchtAfk.source(), idle, OpsuchtAfk.lastText());
			int learned = (int) Math.round(idle / 1000.0 / 10.0) * 10; // auf 10 s gerundet
			if (c.afkLimitServer <= 0 && learned != c.afkLimitSec) {
				c.afkLimitSec = learned;
				c.save();
			}
		}
		wasAfk = afk;
		if (!c.afkWarn || afk) {
			return;
		}
		// gemeinsam ermittelte Grenze aller Loothub-Spieler hat Vorrang vor der eigenen Schätzung
		long limit = Math.max(60, c.afkLimitServer > 0 ? c.afkLimitServer : c.afkLimitSec) * 1000L;
		if (idle >= limit - WARN_BEFORE_MS && idle < limit + 5_000L && now - warnedAt >= REPEAT_MS) {
			warnedAt = now;
			long left = Math.max(0, (limit - idle) / 1000);
			mc.gui.setTitle(Component.translatable("loothub.afkwarn.title").withStyle(ChatFormatting.GOLD));
			mc.gui.setSubtitle(Component.translatable("loothub.afkwarn.sub", left));
			mc.gui.setTimes(0, 40, 10);
			p.playSound(SoundEvents.NOTE_BLOCK_BELL.value(), 1F, 1.2F);
		}
	}
}
