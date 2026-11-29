package de.loothub.client.quick;

import java.util.HashSet;
import java.util.Set;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import org.lwjgl.glfw.GLFW;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Befehls-Tasten wie bei LabyMod: eine Taste (optional mit Shift/Strg/Alt) schickt einen festen Befehl oder Text in den
 * Chat – z. B. H → /home. Ein Druck = genau eine Nachricht (gedrückt halten wiederholt nicht), nur ohne offenes Menü.
 */
public final class CommandKeys {
	/** Eine Befehls-Taste: GLFW-Taste, Zusatztasten (1 = Shift, 2 = Strg, 4 = Alt) und der Befehl bzw. Text. */
	public static final class Entry {
		public int key;
		public int mods;
		public String cmd = "";
	}

	public static final int MAX = 30;
	private static final Set<Entry> HELD = new HashSet<>();
	private static long lastSent;

	private CommandKeys() {
	}

	public static void register() {
		// Befehls-Tasten gibt es nur mit dem Lootlauncher (eingestellt über dessen Esc-Menü)
		if (!de.loothub.client.Lootlauncher.ACTIVE) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(CommandKeys::tick);
	}

	private static void tick(Minecraft mc) {
		var list = WidgetConfig.get().commandKeys;
		if (mc.player == null || list.isEmpty()) {
			HELD.clear();
			return;
		}
		var w = mc.getWindow();
		int mods = (down(w, GLFW.GLFW_KEY_LEFT_SHIFT) || down(w, GLFW.GLFW_KEY_RIGHT_SHIFT) ? 1 : 0)
				| (down(w, GLFW.GLFW_KEY_LEFT_CONTROL) || down(w, GLFW.GLFW_KEY_RIGHT_CONTROL) ? 2 : 0)
				| (down(w, GLFW.GLFW_KEY_LEFT_ALT) || down(w, GLFW.GLFW_KEY_RIGHT_ALT) ? 4 : 0);
		for (Entry e : list) {
			if (e.key <= 0 || e.cmd == null || e.cmd.isBlank()) {
				continue;
			}
			boolean pressed = mc.screen == null && down(w, e.key) && mods == e.mods;
			if (!pressed) {
				HELD.remove(e);
				continue;
			}
			if (!HELD.add(e)) {
				continue; // gedrückt halten löst nur einmal aus
			}
			long now = System.currentTimeMillis();
			if (now - lastSent < 300) {
				continue; // nicht mehrere Befehle auf einmal
			}
			lastSent = now;
			send(mc, e.cmd.strip());
		}
	}

	private static boolean down(com.mojang.blaze3d.platform.Window w, int key) {
		return InputConstants.isKeyDown(w, key);
	}

	private static void send(Minecraft mc, String text) {
		if (text.startsWith("/")) {
			mc.player.connection.sendCommand(text.substring(1));
		} else {
			mc.player.connection.sendChat(text);
		}
	}

	/** Anzeige einer Taste samt Zusatztasten, z. B. „Strg + H“. */
	public static Component label(Entry e) {
		if (e.key <= 0) {
			return Component.translatable("loothub.cmdkeys.none");
		}
		String s = ((e.mods & 2) != 0 ? "Strg + " : "") + ((e.mods & 4) != 0 ? "Alt + " : "") + ((e.mods & 1) != 0 ? "Shift + " : "")
				+ InputConstants.Type.KEYSYM.getOrCreate(e.key).getDisplayName().getString();
		return Component.literal(s);
	}

	/** Reine Zusatztaste (Shift/Strg/Alt) – wartet auf die eigentliche Taste. */
	public static boolean isModifier(int key) {
		return key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT || key == GLFW.GLFW_KEY_LEFT_CONTROL
				|| key == GLFW.GLFW_KEY_RIGHT_CONTROL || key == GLFW.GLFW_KEY_LEFT_ALT || key == GLFW.GLFW_KEY_RIGHT_ALT;
	}
}
