package de.loothub.client.cosmetics;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

import de.loothub.Loothub;
import de.loothub.client.jobs.WidgetConfig;

/**
 * Mützen und Kopfschmuck für Mini-Mes und Haustiere. Jede Mütze ist ein Pixel-Bild von vorn (von Ludo gemalt); daraus
 * entsteht beim ersten Gebrauch ein Würfelmodell im Minecraft-Stil: runde Hüte werden Zeile für Zeile „gedrechselt“
 * (jede Bildzeile ein flacher Würfel, so breit wie die Zeile), Ohren, Schleifen und Geweihe werden als dünne Scheibe
 * ausgestanzt. Die Mütze passt sich der Kopfgröße an – auch bei Haustieren, deren Kopf im Modell gesucht wird.
 */
public final class Hats {
	private static final float PX = 1.0F / 16.0F;

	/** Bauart: gedrechselt (rund) oder ausgestanzt (flach). */
	private enum Mode {
		LATHE, FLAT
	}

	/**
	 * @param fit  breiteste Stelle der Mütze in Kopfbreiten
	 * @param sink wie weit die Mütze über den Kopf rutscht (Anteil der Kopfhöhe)
	 */
	private record Def(String id, Mode mode, float fit, float sink, boolean full) {
	}

	/** Regenschirm (Wetter-Reaktion, nicht im Shop). */
	public static final String UMBRELLA = "umbrella";
	/** Alle Mützen in Menü-Reihenfolge. */
	public static final List<String> ALL = new ArrayList<>();
	private static final Map<String, Def> DEFS = new HashMap<>();

	static {
		def("tophat", Mode.LATHE, 1.45F, 0.05F);
		def("wizard", Mode.LATHE, 1.55F, 0.08F);
		def("party", Mode.LATHE, 0.75F, 0.0F);
		def("cowboy", Mode.LATHE, 1.9F, 0.12F);
		def("beanie", Mode.LATHE, 1.12F, 0.32F);
		def("pirate", Mode.LATHE, 1.6F, 0.1F);
		def("chef", Mode.LATHE, 1.25F, 0.12F);
		def("propeller", Mode.LATHE, 1.4F, 0.25F);
		def("mushroom", Mode.LATHE, 1.55F, 0.1F);
		def("gradcap", Mode.LATHE, 1.5F, 0.12F);
		def("straw", Mode.LATHE, 1.9F, 0.12F);
		def("santa", Mode.LATHE, 1.2F, 0.2F);
		def("witch", Mode.LATHE, 1.8F, 0.1F);
		def("bow", Mode.FLAT, 0.95F, 0.0F);
		def("catears", Mode.FLAT, 1.0F, 0.0F);
		def("bunny", Mode.FLAT, 1.0F, 0.0F);
		def("antlers", Mode.FLAT, 1.6F, 0.0F);
		// Regenschirm (Wetter-Reaktion, nicht im Shop): schwebt über dem Kopf, Stiel nach unten
		DEFS.put(UMBRELLA, new Def(UMBRELLA, Mode.LATHE, 2.3F, 0.0F, true));
	}

	private static void def(String id, Mode mode, float fit, float sink) {
		ALL.add(id);
		DEFS.put(id, new Def(id, mode, fit, sink, false));
	}

	private Hats() {
	}

	/** Gibt es diese Mütze? */
	public static boolean known(String id) {
		return id != null && DEFS.containsKey(id) && !UMBRELLA.equals(id);
	}

	// ------------------------------------------------------------------ Feiertage

	private static long checkedAt;
	private static String seasonHat;

	/**
	 * Mütze, die Haustiere ohne eigene Mütze gerade zur Jahreszeit tragen (Weihnachten, Silvester, Halloween, Ostern),
	 * oder null. Abschaltbar mit „Jahreszeiten“ im Cosmetics-Menü.
	 */
	public static String seasonal() {
		WidgetConfig c = WidgetConfig.get();
		if (!c.cosmetics || !c.seasonalCosmetics) {
			return null;
		}
		long now = System.currentTimeMillis();
		if (now - checkedAt > 30_000L) {
			checkedAt = now;
			LocalDateTime d = LocalDateTime.now();
			int day = d.getDayOfMonth();
			LocalDate e = Season.easterSunday(d.getYear()), today = d.toLocalDate();
			if (d.getMonth() == Month.DECEMBER && day >= 5 && day <= 27) {
				seasonHat = "santa";
			} else if ((d.getMonth() == Month.DECEMBER && day == 31) || (d.getMonth() == Month.JANUARY && day == 1)) {
				seasonHat = "party";
			} else if ((d.getMonth() == Month.OCTOBER && day >= 24) || (d.getMonth() == Month.NOVEMBER && day <= 2)) {
				seasonHat = "witch";
			} else if (!today.isBefore(e.minusDays(3)) && !today.isAfter(e.plusDays(1))) {
				seasonHat = "bunny";
			} else {
				seasonHat = null;
			}
		}
		return seasonHat;
	}

	// ------------------------------------------------------------------ Modell aus dem Bild

	/** Ein Würfel der Mütze in Bildpixeln (x nach rechts, y nach unten, z nach hinten) samt Texturausschnitt. */
	private record Box(float x0, float y0, float z0, float x1, float y1, float z1, float u0, float v0, float u1, float v1,
			float cu, float cv) {
	}

	/** Fertiges Modell: Würfel, Bildgröße und breiteste Stelle. */
	private record Shape(Identifier tex, List<Box> boxes, int w, int h, float maxW, float bottom) {
	}

	private static final Map<String, Shape> SHAPES = new HashMap<>();
	private static final java.util.Set<String> FAILED = new java.util.HashSet<>();

	private static Shape shape(String id) {
		Shape s = SHAPES.get(id);
		if (s != null || FAILED.contains(id)) {
			return s;
		}
		Def def = DEFS.get(id);
		Identifier tex = Identifier.fromNamespaceAndPath(Loothub.MOD_ID, "textures/entity/hat/" + id + ".png");
		try {
			Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(tex);
			if (res.isEmpty()) {
				FAILED.add(id);
				return null;
			}
			try (InputStream in = res.get().open(); NativeImage img = NativeImage.read(in)) {
				s = build(def, tex, img);
			}
			SHAPES.put(id, s);
			return s;
		} catch (Exception e) {
			Loothub.LOGGER.warn("Mütze {} konnte nicht geladen werden", id, e);
			FAILED.add(id);
			return null;
		}
	}

	private static boolean solid(NativeImage img, int x, int y) {
		return ((img.getPixel(x, y) >>> 24) & 0xFF) > 100;
	}

	private static Shape build(Def def, Identifier tex, NativeImage img) {
		int w = img.getWidth(), h = img.getHeight();
		List<Box> boxes = new ArrayList<>();
		float maxW = 1;
		int[] rowW = new int[h];
		for (int y = 0; y < h; y++) {
			int a = -1, b = -1;
			for (int x = 0; x < w; x++) {
				if (solid(img, x, y)) {
					if (a < 0) {
						a = x;
					}
					b = x;
				}
			}
			if (a < 0) {
				continue;
			}
			maxW = Math.max(maxW, b + 1 - a);
			rowW[y] = b + 1 - a;
			float v0 = (float) y / h, v1 = (float) (y + 1) / h;
			if (def.mode() == Mode.LATHE) {
				// rund: Zeile als quadratische Scheibe um ihre eigene Mitte (so bleibt eine abgeknickte Spitze schief)
				float half = (b + 1 - a) / 2.0F;
				int c = (a + b) / 2;
				boxes.add(new Box(a, y, -half, b + 1, y + 1, half, (float) a / w, v0, (float) (b + 1) / w, v1,
						(c + 0.5F) / w, (y + 0.5F) / h));
			} else {
				// flach: jede zusammenhängende Strecke als dünne Scheibe
				float d = Math.max(1.0F, w / 16.0F);
				int x = a;
				while (x <= b) {
					while (x <= b && !solid(img, x, y)) {
						x++;
					}
					int s = x;
					while (x <= b && solid(img, x, y)) {
						x++;
					}
					if (x > s) {
						int c = (s + x - 1) / 2;
						boxes.add(new Box(s, y, -d / 2, x, y + 1, d / 2, (float) s / w, v0, (float) x / w, v1, (c + 0.5F) / w,
								(y + 0.5F) / h));
					}
				}
			}
		}
		// Unterkante: unterste Zeile, die breit genug ist (eine herabhängende Quaste zählt nicht)
		int bottom = h;
		for (int y = h - 1; y >= 0; y--) {
			if (def.full() ? rowW[y] > 0 : rowW[y] >= maxW * 0.25F) {
				bottom = y + 1;
				break;
			}
		}
		return new Shape(tex, boxes, w, h, maxW, bottom);
	}

	// ------------------------------------------------------------------ Zeichnen

	/**
	 * Mütze auf einen Kopf setzen. Der PoseStack steht im Raum des Kopfteils; die Kopfmaße sind in Modellpixeln
	 * (y nach unten, minY = Oberkante).
	 */
	public static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, String id, float minX, float minY,
			float minZ, float maxX, float maxY, float maxZ) {
		submit(poseStack, collector, light, id, minX, minY, minZ, maxX, maxY, maxZ, 0.0F);
	}

	/** Regenschirm über einem Kopf; {@code withHat}: höher, damit er über die Mütze passt. */
	public static void umbrella(PoseStack poseStack, SubmitNodeCollector collector, int light, float minX, float minY, float minZ,
			float maxX, float maxY, float maxZ, boolean withHat) {
		submit(poseStack, collector, light, UMBRELLA, minX, minY, minZ, maxX, maxY, maxZ, withHat ? 1.0F : 0.15F);
	}

	private static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, String id, float minX, float minY,
			float minZ, float maxX, float maxY, float maxZ, float lift) {
		Def def = id == null ? null : DEFS.get(id);
		Shape s = def == null ? null : shape(id);
		if (s == null || s.boxes().isEmpty()) {
			return;
		}
		float headW = Math.max(maxX - minX, maxZ - minZ), headH = maxY - minY;
		float k = headW * def.fit() / s.maxW(); // Modellpixel je Bildpixel
		float cx = (minX + maxX) / 2, cz = (minZ + maxZ) / 2;
		float base = minY + headH * (def.sink() - lift); // Unterkante der Mütze
		final float off = s.bottom(), half = s.w() / 2.0F;
		poseStack.pushPose();
		poseStack.translate(cx * PX, base * PX, cz * PX);
		poseStack.scale(k * PX, k * PX, k * PX);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutoutNoCull(s.tex()), (pose, vc) -> {
			for (Box b : s.boxes()) {
				box(pose, vc, light, b.x0() - half, b.y0() - off, b.z0(), b.x1() - half, b.y1() - off, b.z1(), b);
			}
		});
		poseStack.popPose();
	}

	private static void box(PoseStack.Pose pose, VertexConsumer vc, int light, float x0, float y0, float z0, float x1, float y1,
			float z1, Box t) {
		float u0 = t.u0(), u1 = t.u1(), v0 = t.v0(), v1 = t.v1(), cu = t.cu(), cv = t.cv();
		// vorn (−z): Bild wie gemalt
		quad(pose, vc, light, 0, 0, -1, x0, y1, z0, u0, v1, x1, y1, z0, u1, v1, x1, y0, z0, u1, v0, x0, y0, z0, u0, v0);
		// hinten (+z)
		quad(pose, vc, light, 0, 0, 1, x1, y1, z1, u1, v1, x0, y1, z1, u0, v1, x0, y0, z1, u0, v0, x1, y0, z1, u1, v0);
		// links (−x) und rechts (+x): dieselbe Zeile rundherum
		quad(pose, vc, light, -1, 0, 0, x0, y1, z1, u0, v1, x0, y1, z0, u1, v1, x0, y0, z0, u1, v0, x0, y0, z1, u0, v0);
		quad(pose, vc, light, 1, 0, 0, x1, y1, z0, u0, v1, x1, y1, z1, u1, v1, x1, y0, z1, u1, v0, x1, y0, z0, u0, v0);
		// oben und unten: Farbe aus der Zeilenmitte
		quad(pose, vc, light, 0, -1, 0, x0, y0, z0, cu, cv, x1, y0, z0, cu, cv, x1, y0, z1, cu, cv, x0, y0, z1, cu, cv);
		quad(pose, vc, light, 0, 1, 0, x0, y1, z1, cu, cv, x1, y1, z1, cu, cv, x1, y1, z0, cu, cv, x0, y1, z0, cu, cv);
	}

	private static void quad(PoseStack.Pose pose, VertexConsumer vc, int light, float nx, float ny, float nz, float ax, float ay,
			float az, float au, float av, float bx, float by, float bz, float bu, float bv, float cx, float cy, float cz, float cu,
			float cv, float dx, float dy, float dz, float du, float dv) {
		v(pose, vc, light, nx, ny, nz, ax, ay, az, au, av);
		v(pose, vc, light, nx, ny, nz, bx, by, bz, bu, bv);
		v(pose, vc, light, nx, ny, nz, cx, cy, cz, cu, cv);
		v(pose, vc, light, nx, ny, nz, dx, dy, dz, du, dv);
	}

	private static void v(PoseStack.Pose pose, VertexConsumer vc, int light, float nx, float ny, float nz, float x, float y, float z,
			float u, float w) {
		vc.addVertex(pose, x, y, z).setColor(0xFFFFFFFF).setUv(u, w).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
				.setNormal(pose, nx, ny, nz);
	}

	// ------------------------------------------------------------------ Kopf im Modell finden

	/** Weg von der Wurzel zum Kopfteil (mit Würfeln) und dessen Maße. */
	private record Anchor(List<ModelPart> path, float[] bounds) {
	}

	private static final Map<Model<?>, Anchor> ANCHORS = new IdentityHashMap<>();
	private static final Anchor NONE = new Anchor(List.of(), null);

	/** Mütze auf den Kopf eines Haustier-Modells setzen; das Modell muss schon in Pose sein (setupAnim). */
	public static void onModel(PoseStack poseStack, SubmitNodeCollector collector, int light, Model<?> model, String id) {
		onModel(poseStack, collector, light, model, id, false);
	}

	/** Wie oben; für den Regenschirm sagt {@code withHat}, ob darunter noch eine Mütze sitzt. */
	public static void onModel(PoseStack poseStack, SubmitNodeCollector collector, int light, Model<?> model, String id,
			boolean withHat) {
		if (reflectFailed) {
			return;
		}
		Anchor a;
		try {
			a = ANCHORS.computeIfAbsent(model, Hats::find);
		} catch (RuntimeException e) {
			// Modell anders gebaut als erwartet: Haustier-Mützen abschalten, die Haustiere bleiben
			Loothub.LOGGER.warn("Mützen: Kopf im Modell nicht gefunden", e);
			reflectFailed = true;
			return;
		}
		if (a.bounds() == null) {
			return;
		}
		poseStack.pushPose();
		for (ModelPart p : a.path()) {
			p.translateAndRotate(poseStack);
		}
		float[] b = a.bounds();
		if (UMBRELLA.equals(id)) {
			umbrella(poseStack, collector, light, b[0], b[1], b[2], b[3], b[4], b[5], withHat);
		} else {
			submit(poseStack, collector, light, id, b[0], b[1], b[2], b[3], b[4], b[5]);
		}
		poseStack.popPose();
	}

	private static Anchor find(Model<?> model) {
		ModelPart root = model.root();
		for (String name : new String[]{"head", "body", "cube"}) {
			List<ModelPart> path = new ArrayList<>();
			if (search(root, name, path)) {
				// Kopf ohne eigene Würfel (z. B. Wolf): das größte Unterteil mit Würfeln nehmen
				ModelPart last = path.get(path.size() - 1);
				while (cubes(last).isEmpty()) {
					ModelPart best = null;
					float vol = 0;
					for (ModelPart c : children(last).values()) {
						float v = volume(cubes(c));
						if (v > vol) {
							vol = v;
							best = c;
						}
					}
					if (best == null) {
						break;
					}
					path.add(best);
					last = best;
				}
				float[] b = bounds(cubes(last));
				if (b != null) {
					return new Anchor(path, b);
				}
			}
		}
		return NONE;
	}

	private static boolean search(ModelPart part, String name, List<ModelPart> path) {
		path.add(part);
		Map<String, ModelPart> ch = children(part);
		if (ch.containsKey(name)) {
			path.add(ch.get(name));
			return true;
		}
		for (ModelPart c : ch.values()) {
			if (search(c, name, path)) {
				return true;
			}
		}
		path.remove(path.size() - 1);
		return false;
	}

	/** Würfel- und Unterteil-Listen per Reflection (nach Typ gesucht – funktioniert unabhängig von den Feldnamen). */
	private static java.lang.reflect.Field cubesField, childrenField;
	private static boolean reflectFailed;

	private static void reflect() {
		if (cubesField != null || reflectFailed) {
			return;
		}
		try {
			for (java.lang.reflect.Field f : ModelPart.class.getDeclaredFields()) {
				if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
					continue;
				}
				if (List.class.isAssignableFrom(f.getType()) && cubesField == null) {
					f.setAccessible(true);
					cubesField = f;
				} else if (Map.class.isAssignableFrom(f.getType()) && childrenField == null) {
					f.setAccessible(true);
					childrenField = f;
				}
			}
			if (cubesField == null || childrenField == null) {
				reflectFailed = true;
			}
		} catch (RuntimeException e) {
			Loothub.LOGGER.warn("Mützen: Modellteile nicht lesbar", e);
			reflectFailed = true;
		}
	}

	@SuppressWarnings("unchecked")
	private static List<ModelPart.Cube> cubes(ModelPart p) {
		reflect();
		try {
			return reflectFailed ? List.of() : (List<ModelPart.Cube>) cubesField.get(p);
		} catch (IllegalAccessException e) {
			return List.of();
		}
	}

	@SuppressWarnings("unchecked")
	private static Map<String, ModelPart> children(ModelPart p) {
		reflect();
		try {
			return reflectFailed ? Map.of() : (Map<String, ModelPart>) childrenField.get(p);
		} catch (IllegalAccessException e) {
			return Map.of();
		}
	}

	private static float volume(List<ModelPart.Cube> cubes) {
		float v = 0;
		for (ModelPart.Cube c : cubes) {
			v += (c.maxX - c.minX) * (c.maxY - c.minY) * (c.maxZ - c.minZ);
		}
		return v;
	}

	private static float[] bounds(List<ModelPart.Cube> cubes) {
		if (cubes.isEmpty()) {
			return null;
		}
		float[] b = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (ModelPart.Cube c : cubes) {
			b[0] = Math.min(b[0], c.minX);
			b[1] = Math.min(b[1], c.minY);
			b[2] = Math.min(b[2], c.minZ);
			b[3] = Math.max(b[3], c.maxX);
			b[4] = Math.max(b[4], c.maxY);
			b[5] = Math.max(b[5], c.maxZ);
		}
		return b;
	}
}
