package de.loothub.client.cosmetics;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Eigenständige Bewegung für Begleiter (fliegende/krabbelnde Mini-Mes, Haustiere). Ihre Position wird relativ zum
 * Spieler geführt (Abstand in Weltrichtungen): Läuft, sprintet oder fliegt der Spieler, bewegen sie sich exakt mit –
 * kein Zurückfallen, kein Ruckeln. Gefedert wird nur der Platz um den Spieler: beim Drehen schwenken sie weich
 * hinterher, dazu schweben sie in ihrem eigenen Takt herum und schauen in ihre Bewegungsrichtung.
 */
public final class Followers {
	private static final class F {
		/** Abstand zum Spieler (Welt-Achsen) und dessen Änderungstempo. */
		double ox, oy, oz, vx, vy, vz;
		float yaw;
		long last;
		boolean init;
		int player;
		/** Zwischengespeicherte Bodenhöhe (nicht jedes Bild neu suchen). */
		double ground;
		long groundAt;
	}

	private static final Map<Long, F> MAP = new HashMap<>();
	/** Begleiter je Spieler – das Auseinanderschieben prüft nur diese statt aller. */
	private static final Map<Integer, java.util.List<F>> BY_PLAYER = new HashMap<>();
	private static long lastCleanup;
	/** Mindestabstand zwischen zwei Begleitern bzw. zum Spieler (Blöcke). */
	private static final double SPACING = 0.75, BODY = 0.65;

	private Followers() {
	}

	/** Oberkante des Bodens an (x, z), gesucht von etwas über {@code refY} nach unten; sonst refY. */
	public static double groundY(double x, double refY, double z) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null) {
			return refY;
		}
		int bx = Mth.floor(x), bz = Mth.floor(z);
		int top = Mth.floor(refY + 1.2);
		for (int by = top; by >= top - 4; by--) {
			net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(bx, by, bz);
			var shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				double h = by + shape.max(net.minecraft.core.Direction.Axis.Y);
				if (h <= refY + 1.25) {
					return h;
				}
			}
		}
		return refY;
	}

	/** Weltpunkt → Ebenen-Raum des Spielers (aufrecht; für Ziele wie andere Tiere). */
	/** Halbe Breite und Höhe eines Begleiters (Mini-Me ≈ 0,3 × 0,65 Blöcke). */
	private static final double HALF_W = 0.16, HEIGHT = 0.62;

	/**
	 * Wände und Böden schieben den Begleiter weg: Steckt er in einem Block, wird er zuerst auf die Oberkante gehoben
	 * (Boden, Stufe), sonst schrittweise zum Spieler hin geschoben (Wand) – dort ist ja Platz.
	 */
	private static void unstuck(AvatarRenderState s, F f, double px, double py, double pz) {
		var level = net.minecraft.client.Minecraft.getInstance().level;
		if (level == null || !blocked(level, s.x + f.ox, s.y + f.oy, s.z + f.oz)) {
			return;
		}
		// erst versuchen, nur die Bewegung in die Wand zurückzunehmen (bleibt an der Wand stehen, ohne Zittern)
		if (!blocked(level, s.x + px, s.y + f.oy, s.z + f.oz)) {
			f.ox = px;
			f.vx = 0.0;
			return;
		}
		if (!blocked(level, s.x + f.ox, s.y + f.oy, s.z + pz)) {
			f.oz = pz;
			f.vz = 0.0;
			return;
		}
		if (!blocked(level, s.x + px, s.y + py, s.z + pz)) {
			f.ox = px;
			f.oy = py;
			f.oz = pz;
			f.vx = f.vy = f.vz = 0.0;
			return;
		}
		// Boden/Stufe: knapp darüber frei?
		for (double up = 0.1; up <= 0.6; up += 0.1) {
			if (!blocked(level, s.x + f.ox, s.y + f.oy + up, s.z + f.oz)) {
				f.oy += up;
				f.vy = Math.max(0.0, f.vy);
				return;
			}
		}
		// Wand: zum Spieler hin, bis frei
		for (int i = 1; i <= 8; i++) {
			double k = 1.0 - i / 8.0;
			if (!blocked(level, s.x + f.ox * k, s.y + f.oy * k, s.z + f.oz * k)) {
				f.ox *= k;
				f.oy *= k;
				f.oz *= k;
				f.vx = f.vy = f.vz = 0.0;
				return;
			}
		}
	}

	/** Steckt ein Begleiter mit den Füßen bei (x, y, z) in einem festen Block? */
	private static boolean blocked(net.minecraft.world.level.Level level, double x, double y, double z) {
		double x0 = x - HALF_W, x1 = x + HALF_W, y0 = y + 0.02, y1 = y + HEIGHT, z0 = z - HALF_W, z1 = z + HALF_W;
		for (int bx = Mth.floor(x0); bx <= Mth.floor(x1); bx++) {
			for (int by = Mth.floor(y0); by <= Mth.floor(y1); by++) {
				for (int bz = Mth.floor(z0); bz <= Mth.floor(z1); bz++) {
					net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(bx, by, bz);
					var shape = level.getBlockState(pos).getCollisionShape(level, pos);
					if (shape.isEmpty()) {
						continue;
					}
					for (var box : shape.toAabbs()) {
						if (box.maxX + bx > x0 && box.minX + bx < x1 && box.maxY + by > y0 && box.minY + by < y1
								&& box.maxZ + bz > z0 && box.minZ + bz < z1) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	public static float[] worldToLayer(AvatarRenderState s, double wx, double wy, double wz) {
		double theta = Math.toRadians(180.0F - s.bodyRot);
		double c = Math.cos(theta), sn = Math.sin(theta);
		double dx = wx - s.x, dz = wz - s.z;
		double lx = dx * c - dz * sn, lz = dx * sn + dz * c;
		return new float[]{(float) -lx, (float) (1.501 - (wy - s.y)), (float) lz};
	}

	/** Ebenen-Raum des Spielers → Weltpunkt. */
	public static double[] layerToWorld(AvatarRenderState s, float x, float y, float z) {
		double theta = Math.toRadians(180.0F - s.bodyRot);
		double c = Math.cos(theta), sn = Math.sin(theta);
		double X = -x, Z = z;
		return new double[]{s.x + X * c + Z * sn, s.y + 1.501 - y, s.z - X * sn + Z * c};
	}

	/**
	 * @param tx,ty,tz Zielplatz im Ebenen-Raum (aufrecht, y nach unten, Füße bei 1,5, +z = hinter dem Spieler)
	 * @param stiffness wie fest die Feder zieht (höher = folgt enger)
	 * @param wander wie weit er um seinen Platz herumschwebt (Blöcke)
	 * @param wanderY Anteil des Herumschwebens in der Höhe (0 = bleibt am Boden)
	 * @return {x, y, z, Drehung relativ zum Spieler in Grad, eigenes Tempo relativ zum Spieler (Blöcke/s)}
	 */
	public static float[] follow(AvatarRenderState s, int slot, float tx, float ty, float tz, float stiffness, float wander,
			float wanderY) {
		return follow(s, slot, tx, ty, tz, stiffness, wander, wanderY, false);
	}

	/** Mit {@code ground}: folgt der Bodenhöhe unter sich (klettert Stufen hoch, geht Absätze hinunter). */
	public static float[] follow(AvatarRenderState s, int slot, float tx, float ty, float tz, float stiffness, float wander,
			float wanderY, boolean ground) {
		if (Weather.storm(s)) {
			// Gewitter: eng hinter den Spieler drängen und kaum herumlaufen
			tx *= 0.3F;
			tz = Math.max(tz, 0.55F) + 0.25F;
			wander *= 0.15F;
			stiffness = Math.max(stiffness, 9.0F);
		}
		long key = ((long) s.id << 5) | slot;
		F f = MAP.get(key);
		if (f == null) {
			f = new F();
			f.player = s.id;
			MAP.put(key, f);
			BY_PLAYER.computeIfAbsent(s.id, k -> new java.util.ArrayList<>(4)).add(f);
		}
		long now = System.nanoTime();
		float t = now / 1.0e9F;
		float seed = slot * 1.73F + (s.id % 97) * 0.31F;
		// Zielplatz mit Herumschweben (jeder Begleiter in seinem eigenen Takt)
		float wx = tx + (float) Math.sin(t * 0.55F + seed) * wander;
		float wy = ty + (float) Math.sin(t * 0.83F + seed * 2.1F) * wander * wanderY;
		float wz = tz + (float) Math.cos(t * 0.47F + seed * 0.7F) * wander;
		double theta = Math.toRadians(180.0F - s.bodyRot);
		double c = Math.cos(theta), sn = Math.sin(theta);
		// Ziel-Abstand in Weltrichtungen (Ebenen-Raum → Welt, ohne Spielerposition)
		double X = -wx, Z = wz;
		double gx = X * c + Z * sn;
		double gz = -X * sn + Z * c;
		double gy = 1.501 - wy;
		if (ground && f.init) {
			if (now - f.groundAt > 100_000_000L) {
				f.ground = groundY(s.x + f.ox, s.y, s.z + f.oz) - s.y;
				f.groundAt = now;
			}
			gy += Mth.clamp(f.ground, -2.0, 1.2);
		}
		float dt = f.last == 0 ? 0.0F : Math.min(0.05F, (now - f.last) / 1.0e9F);
		if (!f.init || (now - f.last) > 2_000_000_000L) {
			f.ox = gx;
			f.oy = gy;
			f.oz = gz;
			f.vx = f.vy = f.vz = 0;
			f.yaw = s.bodyRot;
			f.init = true;
			f.last = now;
		} else if (dt > 0.002F) {
			f.last = now;
			// gedämpfte Feder auf den Abstand: weich, ohne langes Nachschwingen
			double damp = 2.0 * Math.sqrt(stiffness) * 0.85;
			f.vx += (stiffness * (gx - f.ox) - damp * f.vx) * dt;
			f.vy += (stiffness * (gy - f.oy) - damp * f.vy) * dt;
			f.vz += (stiffness * (gz - f.oz) - damp * f.vz) * dt;
			// Abstand halten: Begleiter desselben Spielers schieben sich sanft auseinander, und keiner läuft durch
			// den Spieler hindurch – so schneiden sie sich nicht
			double push = Math.max(12.0, stiffness * 3.0);
			for (F o : BY_PLAYER.getOrDefault(f.player, java.util.List.of())) {
				if (o == f || !o.init || now - o.last > 500_000_000L) {
					continue;
				}
				double dx = f.ox - o.ox, dy = f.oy - o.oy, dz = f.oz - o.oz;
				double d = Math.sqrt(dx * dx + dy * dy * 0.5 + dz * dz);
				if (d < SPACING) {
					if (d < 1.0e-4) {
						dx = (f.player + slot) % 2 == 0 ? 0.01 : -0.01;
						d = 0.01;
					}
					double k = push * (SPACING - d) / d;
					f.vx += dx * k * dt;
					f.vz += dz * k * dt;
				}
			}
			double hd = Math.sqrt(f.ox * f.ox + f.oz * f.oz);
			if (hd < BODY && f.oy > -0.3 && f.oy < 2.0) {
				double k = push * (BODY - hd) / Math.max(hd, 1.0e-3);
				f.vx += (hd < 1.0e-3 ? 0.01 : f.ox) * k * dt;
				f.vz += (hd < 1.0e-3 ? 0.0 : f.oz) * k * dt;
			}
			double px = f.ox, py = f.oy, pz = f.oz;
			f.ox += f.vx * dt;
			f.oy += f.vy * dt;
			f.oz += f.vz * dt;
			unstuck(s, f, px, py, pz);
			// Blickrichtung: bewegt er sich selbst (Aufholen, Herumschweben), in diese Richtung – sonst wie der Spieler
			double own = Math.sqrt(f.vx * f.vx + f.vz * f.vz);
			float want = own > 1.0 ? (float) Math.toDegrees(Math.atan2(-f.vx, f.vz)) : s.bodyRot;
			f.yaw += Mth.wrapDegrees(want - f.yaw) * (1.0F - (float) Math.exp(-dt * 4.0F));
		}
		// Welt-Abstand → Ebenen-Raum
		double lx = f.ox * c - f.oz * sn, lz = f.ox * sn + f.oz * c;
		if (now - lastCleanup > 10_000_000_000L) {
			lastCleanup = now;
			long cut = now - 30_000_000_000L;
			MAP.values().removeIf(v -> v.last < cut);
			BY_PLAYER.values().forEach(l -> l.removeIf(v -> v.last < cut));
			BY_PLAYER.values().removeIf(java.util.List::isEmpty);
		}
		return new float[]{(float) -lx, (float) (1.501 - f.oy), (float) lz, Mth.wrapDegrees(f.yaw - s.bodyRot),
				(float) Math.sqrt(f.vx * f.vx + f.vz * f.vz)};
	}
}
