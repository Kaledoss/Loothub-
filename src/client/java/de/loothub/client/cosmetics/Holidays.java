package de.loothub.client.cosmetics;

import java.time.LocalDate;
import java.time.LocalTime;

import de.loothub.client.jobs.WidgetConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;

/**
 * Feiertage: Rund um dich, deine Mini-Mes und Haustiere gibt es passende Effekte – Schneeflocken an Weihnachten,
 * Funken an Silvester (um Mitternacht ein Feuerwerk), Seelenflammen an Halloween, Frühlingsfunkeln an Ostern. Auch bei
 * anderen Loothub-Spielern mit Mini-Mes oder Haustieren in der Nähe. Nur Darstellung, nur auf deinem Bildschirm.
 */
public final class Holidays {
	private static int tick;

	private Holidays() {
	}

	public static void register() {
		de.loothub.client.util.Guard.tick("Holidays", Holidays::tick);
	}

	/** Heutiger Feiertag (xmas, nye, newyear, easter, halloween) oder null. */
	public static String today() {
		LocalDate d = LocalDate.now();
		int m = d.getMonthValue(), day = d.getDayOfMonth();
		if (m == 12 && day >= 24 && day <= 26) {
			return "xmas";
		}
		if (m == 12 && day == 31) {
			return "nye";
		}
		if (m == 1 && day == 1) {
			return "newyear";
		}
		if (m == 10 && day == 31) {
			return "halloween";
		}
		LocalDate easter = easter(d.getYear());
		if (d.equals(easter) || d.equals(easter.plusDays(1))) {
			return "easter";
		}
		return null;
	}

	/** Ostersonntag (Gauß/Meeus). */
	static LocalDate easter(int y) {
		int a = y % 19, b = y / 100, c = y % 100, d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
		int h = (19 * a + b - d - g + 15) % 30, i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7, m = (a + 11 * h + 22 * l) / 451;
		int month = (h + l - 7 * m + 114) / 31, day = (h + l - 7 * m + 114) % 31 + 1;
		return LocalDate.of(y, month, day);
	}

	private static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null || !WidgetConfig.get().holidayEffects || ++tick % 8 != 0) {
			return;
		}
		String h = today();
		if (h == null) {
			return;
		}
		// Mitternacht an Neujahr: eine Minute lang kräftiges Feuerwerk
		boolean midnight = "newyear".equals(h) && LocalTime.now().getHour() == 0 && LocalTime.now().getMinute() == 0;
		for (Player p : mc.level.players()) {
			if (p.distanceToSqr(mc.player) > 48 * 48 || (p != mc.player && !hasEntourage(p))
					|| (p == mc.player && FirstPerson.hideOwnParticles())) {
				continue;
			}
			spawn(mc, p, h, midnight);
		}
	}

	private static boolean hasEntourage(Player p) {
		java.util.Set<String> s = Cosmetics.resolve(p).set();
		return s != null && (s.contains(Cosmetics.PETS) || s.contains(Cosmetics.MINI_ME)) && Cosmetics.companionsShown(p);
	}

	private static void spawn(Minecraft mc, Player p, String h, boolean midnight) {
		var r = mc.level.random;
		ParticleOptions type = switch (h) {
			case "xmas" -> ParticleTypes.SNOWFLAKE;
			case "nye", "newyear" -> ParticleTypes.FIREWORK;
			case "halloween" -> ParticleTypes.SOUL_FIRE_FLAME;
			default -> ParticleTypes.HAPPY_VILLAGER;
		};
		int n = midnight ? 12 : "xmas".equals(h) ? 3 : 1;
		for (int i = 0; i < n; i++) {
			double x = p.getX() + (r.nextDouble() - 0.5) * 3.0, z = p.getZ() + (r.nextDouble() - 0.5) * 3.0;
			double y = "xmas".equals(h) ? p.getY() + 2.2 + r.nextDouble() : p.getY() + 0.3 + r.nextDouble() * 1.4;
			double vy = "xmas".equals(h) ? -0.03 : midnight ? 0.15 + r.nextDouble() * 0.2 : 0.01;
			mc.level.addParticle(type, x, y, z, (r.nextDouble() - 0.5) * (midnight ? 0.2 : 0.02), vy, (r.nextDouble() - 0.5) * (midnight ? 0.2 : 0.02));
		}
	}
}
