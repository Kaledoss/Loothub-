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

	private AfkWarn() {
	}

	public static void register() {
		de.loothub.client.util.Guard.tick("AfkWarn", AfkWarn::tick);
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
			int learned = (int) Math.round(idle / 1000.0 / 10.0) * 10; // auf 10 s gerundet
			if (learned != c.afkLimitSec) {
				c.afkLimitSec = learned;
				c.save();
			}
		}
		wasAfk = afk;
		if (!c.afkWarn || afk) {
			return;
		}
		long limit = Math.max(60, c.afkLimitSec) * 1000L;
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
