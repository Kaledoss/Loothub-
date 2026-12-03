package de.loothub.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

import org.lwjgl.glfw.GLFW;

/**
 * Zusammenarbeit mit dem Lootlauncher. Startet der Lootlauncher das Spiel, gibt er Java-Eigenschaften mit
 * ({@code -Dlootlauncher=true}, Version, lokale Schnittstelle, Schlüssel) und legt
 * {@code config/loothub/lootlauncher.json} mit den im Launcher gewählten Hotkeys ab.
 * Ohne Lootlauncher bleibt alles wie bisher; die neuen Tasten sind dann frei belegbar und anfangs leer.
 */
public final class Lootlauncher {
	/** Wurde das Spiel vom Lootlauncher gestartet? */
	public static final boolean ACTIVE = Boolean.getBoolean("lootlauncher");

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

	private static KeyMapping friendsKey;
	private static KeyMapping shaderKey;
	private static KeyMapping focusKey;
	private static KeyMapping zoomKey;
	/** /lootmods öffnet die Mod-Verwaltung erst im nächsten Tick – sonst schließt der Chat sie gleich wieder. */
	private static volatile boolean openMods;

	private Lootlauncher() {
	}

	/** Fenstertitel mit „· Lootlauncher“ (nur einmal anhängen). */
	public static String title(String title) {
		if (!ACTIVE || title == null || title.endsWith(" · Lootlauncher")) {
			return title;
		}
		return title + " · Lootlauncher";
	}

	public static String version() {
		return System.getProperty("lootlauncher.version", "");
	}

	/** Tasten anlegen; mit Lootlauncher nach dem Start die Belegung aus dem Launcher übernehmen. */
	public static void register(KeyMapping.Category category, KeyMapping menuKey) {
		friendsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.loothub.friends", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
		shaderKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.loothub.shader_toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
		// Zoom: in Loothub+ ohne Taste, mit dem Lootlauncher standardmäßig auf C (im Launcher frei belegbar)
		zoomKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.loothub.zoom", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
		de.loothub.client.quick.Zoom.setKey(zoomKey);
		if (ACTIVE && "maximized".equals(System.getProperty("lootlauncher.window"))) {
			// Fenster maximieren (im Launcher einstellbar) – erst wenn das Spiel läuft: vorher ist GLFW noch nicht
			// gestartet, und jeder GLFW-Aufruf ließe Minecraft beim Start abstürzen
			ClientLifecycleEvents.CLIENT_STARTED.register(client -> maximize());
		}
		if (ACTIVE) {
			// nur sinnvoll, wenn ein Launcher da ist, den man nach vorn holen kann
			focusKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
					"key.loothub.focus_launcher", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_UNKNOWN, category));
			ClientLifecycleEvents.CLIENT_STARTED.register(client -> applyHotkeys(menuKey));
		}

		if (ACTIVE) {
			// „Mods an/aus“ im Mod-Menü (Mod Menu) und als Befehl /lootmods
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
				if (!"com.terraformersmc.modmenu.gui.ModsScreen".equals(screen.getClass().getName())) {
					return;
				}
				net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(screen).add(
						net.minecraft.client.gui.components.Button.builder(
								net.minecraft.network.chat.Component.translatable("loothub.mods.button"),
								b -> client.setScreen(new ModManagerScreen(screen)))
								.bounds(w - 108, 20, 104, 20).build());
			});
			net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback.EVENT.register((dispatcher, ctx) ->
					dispatcher.register(net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal("lootmods")
							.executes(c -> {
								openMods = true;
								return 1;
							})));
		}

		de.loothub.client.util.Guard.tick("Lootlauncher", mc -> {
			de.loothub.client.quick.Zoom.tick(mc);
			if (openMods && mc.screen == null) {
				openMods = false;
				mc.setScreen(new ModManagerScreen(null));
			}
			while (friendsKey.consumeClick()) {
				if (mc.screen == null) {
					mc.setScreen(new de.loothub.client.friends.FriendsScreen());
				}
			}
			while (shaderKey.consumeClick()) {
				if (mc.screen == null) {
					toggleShaders();
				}
			}
			while (focusKey != null && focusKey.consumeClick()) {
				focusLauncher();
			}
		});
	}

	/** Minecraft-Fenster maximieren (nicht Vollbild). true = erledigt. */
	private static boolean maximize() {
		try {
			long handle = GLFW.glfwGetCurrentContext();
			if (handle == 0L) {
				return false;
			}
			if (GLFW.glfwGetWindowAttrib(handle, GLFW.GLFW_MAXIMIZED) == GLFW.GLFW_FALSE
					&& GLFW.glfwGetWindowMonitor(handle) == 0L) {
				GLFW.glfwMaximizeWindow(handle);
			}
			return true;
		} catch (RuntimeException | LinkageError e) {
			de.loothub.Loothub.LOGGER.warn("Loothub: Fenster ließ sich nicht maximieren", e);
			return true;
		}
	}

	/** Belegung aus config/loothub/lootlauncher.json übernehmen (null = keine Taste). */
	private static void applyHotkeys(KeyMapping menuKey) {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("loothub").resolve("lootlauncher.json");
		if (!Files.isRegularFile(file)) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			if (!root.has("hotkeys") || !root.get("hotkeys").isJsonObject()) {
				return;
			}
			JsonObject keys = root.getAsJsonObject("hotkeys");
			apply(keys, "open_loothub", menuKey);
			apply(keys, "open_friends", friendsKey);
			apply(keys, "toggle_shader", shaderKey);
			apply(keys, "focus_launcher", focusKey);
			apply(keys, "zoom", zoomKey);
			// liegt „Schnellleiste speichern“ auf derselben Taste wie der Zoom, dort die Taste freigeben
			net.minecraft.client.Options o = net.minecraft.client.Minecraft.getInstance().options;
			if (!zoomKey.isUnbound() && o.keySaveHotbarActivator.same(zoomKey)) {
				o.keySaveHotbarActivator.setKey(InputConstants.UNKNOWN);
				o.save();
			}
			KeyMapping.resetMapping();
			de.loothub.Loothub.LOGGER.info("Loothub: Hotkeys aus dem Lootlauncher {} übernommen", version());
		} catch (RuntimeException | java.io.IOException e) {
			de.loothub.Loothub.LOGGER.warn("Loothub: Hotkeys aus dem Lootlauncher nicht lesbar", e);
		}
	}

	private static void apply(JsonObject keys, String id, KeyMapping mapping) {
		if (mapping == null || !keys.has(id)) {
			return;
		}
		JsonElement v = keys.get(id);
		InputConstants.Key key = InputConstants.UNKNOWN;
		if (v != null && v.isJsonPrimitive()) {
			try {
				key = InputConstants.getKey(v.getAsString());
			} catch (RuntimeException e) {
				key = InputConstants.UNKNOWN;
			}
		}
		mapping.setKey(key);
	}

	/** Läuft gerade ein Iris-Shaderpack? */
	public static boolean shadersOn() {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			return false;
		}
		try {
			Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			Object api = apiClass.getMethod("getInstance").invoke(null);
			return (boolean) apiClass.getMethod("isShaderPackInUse").invoke(api);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Iris-Shader an/aus – egal welches Shaderpack gewählt ist. Ohne Iris passiert nichts. */
	public static void toggleShaders() {
		if (!FabricLoader.getInstance().isModLoaded("iris")) {
			return;
		}
		try {
			Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
			Object api = apiClass.getMethod("getInstance").invoke(null);
			boolean inUse = (boolean) apiClass.getMethod("isShaderPackInUse").invoke(api);
			Object cfg = apiClass.getMethod("getConfig").invoke(api);
			Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig")
					.getMethod("setShadersEnabledAndApply", boolean.class).invoke(cfg, !inUse);
		} catch (ReflectiveOperationException | RuntimeException e) {
			de.loothub.Loothub.LOGGER.warn("Loothub: Shader ließen sich nicht umschalten", e);
		}
	}

	/** Bittet den Lootlauncher, sein Fenster nach vorn zu holen (läuft im Hintergrund). */
	public static void focusLauncher() {
		String bridge = System.getProperty("lootlauncher.bridge", "");
		String token = System.getProperty("lootlauncher.token", "");
		if (!bridge.startsWith("http://127.0.0.1:") || token.isEmpty()) {
			return;
		}
		HttpRequest req = HttpRequest.newBuilder(URI.create(bridge + "/v1/focus"))
				.timeout(Duration.ofSeconds(3))
				.header("X-Lootlauncher-Token", token)
				.POST(HttpRequest.BodyPublishers.noBody())
				.build();
		HTTP.sendAsync(req, HttpResponse.BodyHandlers.discarding()).exceptionally(e -> null);
		// Minecraft verlässt den Vollbildmodus nicht von selbst – sonst bliebe der Launcher dahinter
		Minecraft mc = Minecraft.getInstance();
		if (mc.getWindow().isFullscreen()) {
			mc.getWindow().toggleFullScreen();
		}
	}
}
