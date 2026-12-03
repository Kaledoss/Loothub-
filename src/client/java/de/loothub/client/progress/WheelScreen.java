package de.loothub.client.progress;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;

import de.loothub.Loothub;

/**
 * Glücksrad am Wochenende: einmal drehen, das Rad läuft aus und bleibt auf dem Gewinn stehen (Taler oder eine noch
 * fehlende Mütze). Das Ergebnis würfelt der Loothub-Server aus; die Chancen stehen unter dem Rad.
 */
final class WheelScreen extends Screen {
	private static final int TEX = 160;
	private static final Identifier WHEEL = Identifier.fromNamespaceAndPath(Loothub.MOD_ID, "dynamic/wheel");
	private static boolean made;
	private static final int[] COLORS = {0xFFE23B3B, 0xFFF2C14E, 0xFF3FA7D6, 0xFF59C36A, 0xFFE07B39, 0xFFB07CFF, 0xFFFF6FA5, 0xFF8A4FFF};

	private final Screen parent;
	private Button spin;
	/** Drehung in Grad (im Uhrzeigersinn). */
	private float angle;
	private long last;
	/** 0 = wartet, 1 = dreht (Antwort ausstehend), 2 = läuft aus, 3 = steht. */
	private int phase;
	private float easeFrom, easeDist, easeTime, easeT;
	private int lastSeg = -1;
	private String message = "";

	WheelScreen(Screen parent) {
		super(Component.translatable("loothub.wheel.title"));
		this.parent = parent;
	}

	private static JsonObject wheel() {
		JsonObject s = Progress.state();
		return s != null && s.has("wheel") && s.get("wheel").isJsonObject() ? s.getAsJsonObject("wheel") : null;
	}

	private static int segments() {
		JsonObject w = wheel();
		return w == null ? 8 : Math.max(2, w.getAsJsonArray("segs").size());
	}

	@Override
	protected void init() {
		texture();
		JsonObject w = wheel();
		boolean done = w != null && w.get("done").getAsBoolean();
		if (done && phase == 0) {
			angle = restAngle(w.get("i").getAsInt());
			phase = 3;
		}
		spin = addRenderableWidget(Button.builder(Component.translatable("loothub.wheel.spin"), b -> start())
				.bounds(width / 2 - 104, height - 30, 100, 20).build());
		spin.active = w != null && w.get("open").getAsBoolean() && !done && phase == 0;
		addRenderableWidget(Button.builder(Component.translatable("gui.back"), b -> onClose()).bounds(width / 2 + 4, height - 30, 100, 20).build());
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	/** Winkel, bei dem Feld i genau unter dem Zeiger oben steht. */
	private static float restAngle(int i) {
		float seg = 360.0F / segments();
		return ((-(i + 0.5F) * seg) % 360 + 360) % 360;
	}

	private void start() {
		phase = 1;
		spin.active = false;
		message = "";
		Progress.wheel(err -> {
			JsonObject w = wheel();
			if (err != null || w == null || !w.get("done").getAsBoolean()) {
				phase = 0;
				message = Component.translatable("loothub.lh.error." + (err == null ? "error" : err)).getString();
				return;
			}
			// auslaufen lassen: mindestens vier Runden, Startgeschwindigkeit wie beim Drehen
			float target = restAngle(w.get("i").getAsInt());
			float now = ((angle % 360) + 360) % 360;
			easeFrom = angle;
			easeDist = ((target - now) % 360 + 360) % 360 + 360 * 4;
			easeTime = 3 * easeDist / 720.0F;
			easeT = 0;
			phase = 2;
		});
	}

	private static void texture() {
		if (made) {
			return;
		}
		made = true;
		int n = segments();
		NativeImage img = new NativeImage(TEX, TEX, true);
		float c = TEX / 2.0F, r = c - 1;
		for (int y = 0; y < TEX; y++) {
			for (int x = 0; x < TEX; x++) {
				float dx = x + 0.5F - c, dy = y + 0.5F - c;
				float d = (float) Math.sqrt(dx * dx + dy * dy);
				int col;
				if (d > r) {
					col = 0;
				} else if (d > r - 5) {
					col = ((int) (Math.atan2(dy, dx) * 12) & 1) == 0 ? 0xFFC8902A : 0xFFF2C14E; // goldener Rand
				} else if (d < 13) {
					col = d < 10 ? 0xFFF2C14E : 0xFF7A4E12; // Nabe
				} else {
					double a = Math.toDegrees(Math.atan2(dx, -dy)); // 0 = oben, im Uhrzeigersinn
					a = (a + 360) % 360;
					int seg = (int) (a / (360.0 / n));
					double edge = a - seg * (360.0 / n);
					col = edge < 0.9 || edge > 360.0 / n - 0.9 ? 0xFF2A1A12 : COLORS[seg % COLORS.length];
					if (d > r - 9) {
						col = darker(col);
					}
				}
				img.setPixel(x, y, col);
			}
		}
		DynamicTexture tex = new DynamicTexture(() -> "Loothub Glücksrad", img);
		tex.upload();
		net.minecraft.client.Minecraft.getInstance().getTextureManager().register(WHEEL, tex);
	}

	private static int darker(int argb) {
		int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
		return 0xFF000000 | (r * 4 / 5 << 16) | (g * 4 / 5 << 8) | (b * 4 / 5);
	}

	private static Component label(String seg) {
		return seg.equals("hat") ? Component.translatable("loothub.wheel.seg.hat") : Component.literal(seg);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
		long now = System.currentTimeMillis();
		float dt = last == 0 ? 0 : Math.min(0.1F, (now - last) / 1000.0F);
		last = now;
		if (phase == 1) {
			angle += 720 * dt;
		} else if (phase == 2) {
			easeT = Math.min(easeTime, easeT + dt);
			float t = easeT / easeTime;
			angle = easeFrom + easeDist * (1 - (1 - t) * (1 - t) * (1 - t));
			if (easeT >= easeTime) {
				phase = 3;
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.0F));
			}
		}
		// Klicken beim Überfahren der Felder
		int n = segments();
		int segNow = (int) Math.floor((((-angle) % 360 + 360) % 360) / (360.0F / n));
		if (segNow != lastSeg) {
			if (lastSeg >= 0 && (phase == 1 || phase == 2)) {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.6F, 0.25F));
			}
			lastSeg = segNow;
		}

		g.drawCenteredString(font, Component.translatable("loothub.wheel.title"), width / 2, 10, 0xFFF2C14E);
		JsonObject w = wheel();
		if (w == null) {
			g.drawCenteredString(font, Component.translatable("loothub.lh.off"), width / 2, height / 2, de.loothub.client.Palette.c(0xFFB9A9AB));
			return;
		}
		int cx = width / 2, cy = 26 + (height - 26 - 70) / 2;
		int r = Math.max(40, Math.min((height - 26 - 70) / 2, 110));
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate((float) Math.toRadians(angle));
		g.blit(RenderPipelines.GUI_TEXTURED, WHEEL, -r, -r, 0f, 0f, 2 * r, 2 * r, TEX, TEX, TEX, TEX);
		JsonArray segs = w.getAsJsonArray("segs");
		float seg = 360.0F / n;
		for (int i = 0; i < n && i < segs.size(); i++) {
			g.pose().pushMatrix();
			g.pose().rotate((float) Math.toRadians((i + 0.5F) * seg));
			Component l = label(segs.get(i).getAsString());
			g.drawString(font, l, -font.width(l) / 2, -(int) (r * 0.72F), 0xFFFFFFFF, true);
			g.pose().popMatrix();
		}
		g.pose().popMatrix();
		// Zeiger oben
		for (int k = 0; k < 9; k++) {
			g.fill(cx - (9 - k), cy - r - 6 + k, cx + (9 - k), cy - r - 5 + k, k == 0 ? 0xFF2A1A12 : 0xFFFFFFFF);
		}
		// Ergebnis, Hinweis und Chancen
		int ty = cy + r + 6;
		if (phase == 3 && w.get("done").getAsBoolean()) {
			String item = w.get("item").getAsString();
			Component won = !item.isEmpty() ? Component.translatable("loothub.wheel.won.hat", Shop.name(item))
					: Component.translatable("loothub.wheel.won.taler", w.get("p").getAsInt());
			g.drawCenteredString(font, won, cx, ty, 0xFFF2C14E);
			if (!item.isEmpty()) {
				g.drawCenteredString(font, Component.translatable("loothub.wheel.hat.hint"), cx, ty + 11, de.loothub.client.Palette.c(0xFFB9A9AB));
			}
		} else if (!message.isEmpty()) {
			g.drawCenteredString(font, message, cx, ty, de.loothub.client.Palette.c(0xFFE23B3B));
		} else if (!w.get("open").getAsBoolean()) {
			g.drawCenteredString(font, Component.translatable("loothub.wheel.closed"), cx, ty, de.loothub.client.Palette.c(0xFFB9A9AB));
		} else if (phase == 0) {
			g.drawCenteredString(font, Component.translatable("loothub.wheel.ready"), cx, ty, 0xFFFFFFFF);
		}
		JsonArray odds = w.getAsJsonArray("odds");
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < segs.size() && i < odds.size(); i++) {
			if (sb.length() > 0) {
				sb.append("  ·  ");
			}
			sb.append(label(segs.get(i).getAsString()).getString()).append(": ")
					.append(String.valueOf(odds.get(i).getAsDouble()).replace(".0", "").replace('.', ',')).append(" %");
		}
		Component oddsLine = Component.translatable("loothub.wheel.odds", sb.toString());
		g.drawCenteredString(font, oddsLine, cx, height - 44, 0xFF8A8A8A);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
