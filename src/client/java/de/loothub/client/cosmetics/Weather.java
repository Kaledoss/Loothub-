package de.loothub.client.cosmetics;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.BlockPos;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Wetter-Reaktionen der Begleiter: Regnet es dort, wo ein Spieler steht, halten Mini-Mes und Haustiere einen kleinen
 * Regenschirm über sich; bei Gewitter verstecken sie sich hinter dem Spieler. Nur Darstellung.
 */
public final class Weather {
	private record W(boolean rain, boolean storm, long at) {
	}

	private static final Map<Integer, W> CACHE = new HashMap<>();

	private Weather() {
	}

	private static W of(AvatarRenderState s) {
		WidgetConfig c = WidgetConfig.get();
		Minecraft mc = Minecraft.getInstance();
		if (!c.cosmetics || !c.weatherReactions || mc.level == null || !mc.level.isRaining()) {
			return null;
		}
		long now = System.currentTimeMillis();
		W w = CACHE.get(s.id);
		if (w == null || now - w.at() > 1_000L) {
			if (CACHE.size() > 200) {
				CACHE.clear();
			}
			boolean rain = mc.level.isRainingAt(BlockPos.containing(s.x, s.y + 2.2, s.z));
			w = new W(rain, rain && mc.level.isThundering(), now);
			CACHE.put(s.id, w);
		}
		return w;
	}

	/** Regnet es auf diesen Spieler? */
	public static boolean rain(AvatarRenderState s) {
		W w = of(s);
		return w != null && w.rain();
	}

	/** Gewitter über diesem Spieler? */
	public static boolean storm(AvatarRenderState s) {
		W w = of(s);
		return w != null && w.storm();
	}
}
