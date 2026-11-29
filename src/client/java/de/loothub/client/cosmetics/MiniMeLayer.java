package de.loothub.client.cosmetics;

import net.minecraft.client.model.geom.ModelPart;

import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;


import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.util.Mth;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * Cosmetic „Mini-Me“: bis zu 6 kleine Ausgaben eines Spielers (eigener oder fremder Skin) mit eigenen Haltungen:
 * 1–2 sitzen auf den Schultern, 3–4 fliegen links und rechts hinterher, 5–6 krabbeln auf allen vieren links und rechts am Boden.
 * Jedes Mini-Me hat einen eigenen Render-Zustand, damit es nicht einfach die Laufbewegung des Spielers mitmacht.
 */
public final class MiniMeLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	private static final float SCALE = 0.342F;
	private final PlayerModel wide;
	private final PlayerModel slim;
	private final CrawlModel crawlWide;

	/** Normales Mini-Me-Modell mit Gesten (winken, jubeln, strecken). */
	private static final class EmoteModel extends PlayerModel {
		EmoteModel(net.minecraft.client.model.geom.ModelPart root, boolean slim) {
			super(root, slim);
		}

		@Override
		public void setupAnim(AvatarRenderState s) {
			super.setupAnim(s);
			chibi(this);
			float[] e = Emotes.of(s);
			if (e == null) {
				applyLife(s, false);
				return;
			}
			pose(this, s, e);
			applyLife(s, (int) e[0] == Emotes.DANGLE || (int) e[0] == Emotes.HOLD);
		}

		/** Lebendigkeit: Atmen, baumelnde Beine, nachziehende Arme/Beine, Arme schwingen beim Landen, zucken. */
		private void applyLife(AvatarRenderState s, boolean legsBusy) {
			Life.Pose lp = Life.pose(s);
			if (lp == null) {
				return;
			}
			float br = (lp.breath + 1F) * 0.5F;
			rightArm.zRot += 0.04F * br + lp.armSpread + 0.45F * lp.armSwing + lp.armIdleR;
			leftArm.zRot -= 0.04F * br + lp.armSpread + 0.45F * lp.armSwing + lp.armIdleL;
			// Trägheit beim Anlaufen/Anhalten (links etwas schwächer – nie ganz symmetrisch)
			rightArm.xRot += lp.armFwd;
			leftArm.xRot += lp.armFwd * 0.85F;
			head.xRot += 0.025F * lp.breath;
			head.zRot += lp.headTilt;
			if (!legsBusy) {
				rightLeg.xRot += lp.legR + lp.armFwd * 0.5F;
				leftLeg.xRot += lp.legL + lp.armFwd * 0.45F;
			}
			// Flug: Arme und Beine ziehen nach hinten
			rightArm.xRot += 0.6F * lp.armDrag;
			leftArm.xRot += 0.6F * lp.armDrag;
			rightLeg.xRot += 0.45F * lp.armDrag;
			leftLeg.xRot += 0.4F * lp.armDrag;
			// Schreck: Arme vors Gesicht
			if (lp.flinch > 0.01F) {
				float f = lp.flinch;
				rightArm.xRot = mix(rightArm.xRot, -1.9F, f);
				leftArm.xRot = mix(leftArm.xRot, -1.9F, f);
				rightArm.yRot = mix(rightArm.yRot, -0.5F, f);
				leftArm.yRot = mix(leftArm.yRot, 0.5F, f);
			}
		}

		private static float mix(float a, float b, float k) {
			return a + (b - a) * k;
		}
	}
	/** Pose einer Geste auf ein Spielermodell legen (Mini-Me oder, beim Emote-Rad, der Spieler selbst). */
	public static void pose(PlayerModel m, AvatarRenderState s, float[] e) {
		float p = e[1];
		float k = Emotes.steady((int) e[0]) ? 1.0F : Emotes.strength(e);
		float up = (float) Math.toRadians(-165.0);
		switch ((int) e[0]) {
			case Emotes.WAVE -> {
				m.rightArm.xRot = mix(m.rightArm.xRot, up, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.35F + (float) Math.sin(p * 28.0F) * 0.45F, k);
				m.head.zRot = mix(m.head.zRot, (float) Math.sin(p * 14.0F) * 0.08F, k);
			}
			case Emotes.CHEER -> {
				float pump = (float) Math.sin(p * 30.0F) * 0.25F;
				m.rightArm.xRot = mix(m.rightArm.xRot, up + pump, k);
				m.leftArm.xRot = mix(m.leftArm.xRot, up - pump, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.45F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.45F, k);
				m.head.xRot = mix(m.head.xRot, -0.35F, k);
			}
			case Emotes.YAWN -> {
				// strecken: beide Arme langsam nach oben, Kopf in den Nacken
				m.rightArm.xRot = mix(m.rightArm.xRot, up, k);
				m.leftArm.xRot = mix(m.leftArm.xRot, up, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.2F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.2F, k);
				m.head.xRot = mix(m.head.xRot, -0.5F, k);
			}
			case Emotes.SCRATCH -> {
				// am Kopf kratzen
				m.rightArm.xRot = mix(m.rightArm.xRot, (float) Math.toRadians(-150.0) + (float) Math.sin(p * 45.0F) * 0.12F, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.55F, k);
				m.head.zRot = mix(m.head.zRot, 0.12F, k);
			}
			case Emotes.HOLD -> {
				// beide Hände nach innen oben – halten sich am Kopf des Spielers fest
				m.rightArm.xRot = mix(m.rightArm.xRot, (float) Math.toRadians(-140.0), k);
				m.leftArm.xRot = mix(m.leftArm.xRot, (float) Math.toRadians(-140.0), k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.6F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.6F, k);
			}
			case Emotes.RAIN -> {
				// Hände über dem Kopf als Regenschutz
				m.rightArm.xRot = mix(m.rightArm.xRot, (float) Math.toRadians(-170.0), k);
				m.leftArm.xRot = mix(m.leftArm.xRot, (float) Math.toRadians(-170.0), k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.32F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.32F, k);
				m.head.xRot = mix(m.head.xRot, 0.2F, k);
			}
			case Emotes.SHIVER -> {
				// Arme vor der Brust verschränkt, zittert
				float j = (float) Math.sin(p * 40.0F) * 0.05F;
				m.rightArm.xRot = mix(m.rightArm.xRot, -0.95F + j, k);
				m.leftArm.xRot = mix(m.leftArm.xRot, -0.95F - j, k);
				m.rightArm.yRot = mix(m.rightArm.yRot, -0.65F, k);
				m.leftArm.yRot = mix(m.leftArm.yRot, 0.65F, k);
				m.head.zRot = mix(m.head.zRot, j, k);
			}
			case Emotes.FAN -> {
				// sich Luft zufächeln
				m.rightArm.xRot = mix(m.rightArm.xRot, -1.7F + (float) Math.sin(p * 60.0F) * 0.35F, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.35F, k);
				m.head.xRot = mix(m.head.xRot, -0.15F, k);
			}
			case Emotes.NOD -> {
				// Gespräch: abwechselnd erzählen (nicken, mit der Hand gestikulieren) und zuhören (Kopf schief)
				Life.Pose lp = Life.pose(s);
				float sd = lp == null ? 1F : lp.side;
				boolean talking = (p < 0.5F) == (sd > 0);
				if (talking) {
					m.head.xRot += (float) Math.sin(p * 40.0F) * 0.14F * k;
					ModelPart arm = sd > 0 ? m.rightArm : m.leftArm;
					arm.xRot = mix(arm.xRot, -0.9F + (float) Math.sin(p * 25.0F) * 0.25F, k);
				} else {
					m.head.zRot = mix(m.head.zRot, sd * 0.18F, k);
				}
			}
			case Emotes.HIGHFIVE -> {
				// innerer Arm hoch und zur Mitte – in der Mitte des Verlaufs „klatscht“ es
				Life.Pose lp = Life.pose(s);
				float sd = lp == null ? 1F : lp.side;
				ModelPart arm = sd > 0 ? m.rightArm : m.leftArm;
				float in = 0.3F + 0.5F * (float) Math.sin(p * Math.PI);
				arm.xRot = mix(arm.xRot, (float) Math.toRadians(-170.0), k);
				arm.zRot = mix(arm.zRot, sd > 0 ? -in : in, k);
			}
			case Emotes.TIRED -> {
				m.head.xRot = mix(m.head.xRot, 0.55F, k);
				m.head.zRot = mix(m.head.zRot, (float) Math.sin(p * 0.6F) * 0.08F, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, 0.02F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, -0.02F, k);
			}
			case Emotes.POKE -> {
				// Krabbler spielen: abwechselnd anstupsen
				Life.Pose lp = Life.pose(s);
				float sd = lp == null ? 1F : lp.side;
				boolean mine = ((int) (p * 6)) % 2 == (sd > 0 ? 0 : 1);
				ModelPart arm = sd > 0 ? m.rightArm : m.leftArm;
				arm.xRot = mix(arm.xRot, mine ? -1.5F + (float) Math.sin(p * 60.0F) * 0.3F : -0.3F, k);
				arm.yRot = mix(arm.yRot, sd > 0 ? 0.6F : -0.6F, k);
				m.head.zRot = mix(m.head.zRot, (float) Math.sin(p * 30.0F) * 0.12F, k);
			}
			case Emotes.DANCE -> {
				// tanzen: weiche, fließende Bewegung – Arme schwingen versetzt (wie Wellen), Kopf wippt nach,
				// Beine federn im Takt. Alles sinusförmig, keine harten Wechsel.
				float ph = p * 40.0F;
				float a = (float) Math.sin(ph), b = (float) Math.sin(ph + 1.6F), bob = (float) Math.sin(ph * 2F);
				m.rightArm.xRot = mix(m.rightArm.xRot, -1.6F + a * 1.1F, k);
				m.leftArm.xRot = mix(m.leftArm.xRot, -1.6F - a * 1.1F, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, -0.45F - b * 0.25F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.45F - b * 0.25F, k);
				m.head.zRot = mix(m.head.zRot, (float) Math.sin(ph - 0.8F) * 0.16F, k); // folgt dem Körper etwas später
				m.head.xRot = mix(m.head.xRot, -0.1F + bob * 0.08F, k);
				m.rightLeg.xRot += a * 0.3F * k;
				m.leftLeg.xRot -= a * 0.3F * k;
			}
			case Emotes.BOW -> {
				// verbeugen: Kopf tief, eine Hand vor den Bauch, die andere zur Seite
				m.head.xRot = mix(m.head.xRot, 0.9F, k);
				m.rightArm.xRot = mix(m.rightArm.xRot, -0.9F, k);
				m.rightArm.yRot = mix(m.rightArm.yRot, 0.5F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, 0.6F, k);
			}
			case Emotes.CLAP -> {
				// klatschen: beide Hände vor der Brust zusammen und auseinander
				float open = 0.35F + 0.35F * (float) Math.abs(Math.sin(p * 35.0F));
				m.rightArm.xRot = mix(m.rightArm.xRot, -1.3F, k);
				m.leftArm.xRot = mix(m.leftArm.xRot, -1.3F, k);
				m.rightArm.yRot = mix(m.rightArm.yRot, -open, k);
				m.leftArm.yRot = mix(m.leftArm.yRot, open, k);
				m.head.xRot = mix(m.head.xRot, -0.15F, k);
			}
			case Emotes.FACEPALM -> {
				// Hand vors Gesicht, Kopf gesenkt und kopfschüttelnd
				m.rightArm.xRot = mix(m.rightArm.xRot, -2.1F, k);
				m.rightArm.yRot = mix(m.rightArm.yRot, -0.5F, k);
				m.rightArm.zRot = mix(m.rightArm.zRot, 0.25F, k);
				m.head.xRot = mix(m.head.xRot, 0.35F, k);
				m.head.yRot = mix(m.head.yRot, (float) Math.sin(p * 18.0F) * 0.2F, k);
			}
			case Emotes.HEART -> {
				// Herz: beide Arme über dem Kopf zusammen, leichtes Wiegen
				m.rightArm.xRot = mix(m.rightArm.xRot, (float) Math.toRadians(-160.0), k);
				m.leftArm.xRot = mix(m.leftArm.xRot, (float) Math.toRadians(-160.0), k);
				m.rightArm.zRot = mix(m.rightArm.zRot, 0.55F, k);
				m.leftArm.zRot = mix(m.leftArm.zRot, -0.55F, k);
				m.head.zRot = mix(m.head.zRot, (float) Math.sin(p * 10.0F) * 0.12F, k);
			}
			case Emotes.GAME -> {
				// Schere-Stein-Papier: dreimal die Faust schütteln, dann weich ins Ergebnis übergehen
				Life.Pose lp = Life.pose(s);
				float sd = lp == null ? 1F : lp.side;
				int slot = lp == null ? 0 : lp.slot;
				ModelPart arm = sd > 0 ? m.rightArm : m.leftArm;
				float r = Math.min(1F, Math.max(0F, (p - 0.5F) / 0.12F)); // 0 = schütteln, 1 = Ergebnis
				r = r * r * (3F - 2F * r);
				float shake = -1.2F + (float) Math.sin(Math.min(p, 0.5F) / 0.5F * Math.PI * 6) * 0.35F;
				if (Emotes.wins(slot)) {
					float pump = (float) Math.sin(p * 30.0F) * 0.25F;
					arm.xRot = mix(arm.xRot, mix(shake, up + pump, r), k);
					ModelPart other = sd > 0 ? m.leftArm : m.rightArm;
					other.xRot = mix(other.xRot, up - pump, k * r);
					m.head.xRot = mix(m.head.xRot, mix(0.2F, -0.3F, r), k);
				} else {
					m.rightArm.xRot = mix(m.rightArm.xRot, mix(sd > 0 ? shake : m.rightArm.xRot, -2.1F, r), k);
					m.rightArm.yRot = mix(m.rightArm.yRot, -0.5F, k * r);
					if (sd < 0) {
						m.leftArm.xRot = mix(m.leftArm.xRot, shake, k * (1F - r));
					}
					m.head.xRot = mix(m.head.xRot, mix(0.2F, 0.4F, r), k);
				}
			}
			case Emotes.DANGLE -> {
				// Beine baumeln abwechselnd
				// ohne festen Takt: jedes Bein für sich, mal ruhiger, mal schwungvoller
				m.rightLeg.xRot += Life.noise(p * 0.07F, 91) * 0.45F;
				m.leftLeg.xRot += Life.noise(p * 0.064F, 92) * 0.45F;
			}
			default -> {
			}
		}
	}

	private static float mix(float a, float b, float k) {
		return a + (b - a) * k;
	}

	/** Ist das eines der Mini-Me-Modelle (nicht das Spielermodell)? */
	public static boolean mini(Object model) {
		return model instanceof EmoteModel || model instanceof CrawlModel;
	}

	private final CrawlModel crawlSlim;

	/** Chibi-Maße: Kopf groß, Rumpf und Arme kurz, Beine kurz. */
	private static final float HEAD = 1.8F, BODY = 0.75F, LEGS = 0.8F;
	/** Der verkürzte Rumpf beginnt so viel tiefer (Pixel), damit die Hüfte an ihrem Platz bleibt (Sitzen auf der Schulter). */
	private static final float DROP = 12.0F * (1.0F - BODY);
	/** Um so viel (Blöcke) stehen die Füße wegen der kürzeren Beine höher – stehende Mini-Mes werden so weit abgesenkt. */
	static final float FOOT_LIFT = 12.0F * (1.0F - LEGS) / 16.0F * SCALE;

	/**
	 * Chibi-Proportionen wie bei Sammelfiguren: sehr großer Kopf, kurzer, etwas rundlicher Rumpf, kurze Arme und
	 * Beine. Die Hüfte bleibt an ihrem Platz, damit Sitzen und Liegen weiter passen.
	 */
	private static void chibi(PlayerModel m) {
		m.head.y += DROP;
		m.head.xScale = m.head.yScale = m.head.zScale = HEAD;
		m.body.y += DROP;
		m.body.yScale = BODY;
		m.body.xScale = 1.1F;
		m.body.zScale = 1.15F;
		m.rightArm.y += DROP;
		m.leftArm.y += DROP;
		m.rightArm.yScale = m.leftArm.yScale = BODY;
		m.rightLeg.yScale = m.leftLeg.yScale = LEGS;
	}

	/**
	 * Mini-Me auf allen vieren: Arme und Beine stehen senkrecht zum Körper (nach dem Vorkippen also zum Boden), der Kopf
	 * schaut nach vorn. Arme und Beine greifen über Kreuz abwechselnd vor (rechter Arm mit linkem Bein).
	 * Phase steckt in {@code walkAnimationPos}, Ausschlag (0..1) in {@code walkAnimationSpeed}.
	 */
	private static final class CrawlModel extends PlayerModel {
		CrawlModel(net.minecraft.client.model.geom.ModelPart root, boolean slim) {
			super(root, slim);
		}

		@Override
		public void setupAnim(AvatarRenderState s) {
			super.setupAnim(s);
			chibi(this);
			float p = s.walkAnimationPos;
			float amp = 0.18F + 0.4F * s.walkAnimationSpeed;
			float swing = (float) Math.sin(p) * amp;
			float down = (float) (-Math.PI / 2);
			rightArm.xRot = down + swing;
			leftLeg.xRot = down + swing * 0.8F;
			leftArm.xRot = down - swing;
			rightLeg.xRot = down - swing * 0.8F;
			rightArm.yRot = rightArm.zRot = leftArm.yRot = leftArm.zRot = 0.0F;
			rightLeg.yRot = rightLeg.zRot = leftLeg.yRot = leftLeg.zRot = 0.0F;
			// Kopf nach vorn, nickt beim Krabbeln leicht mit
			head.xRot = (float) Math.toRadians(-80.0) + (float) Math.sin(p * 2.0F) * 0.04F * (1.0F + s.walkAnimationSpeed);
			head.yRot = (float) Math.sin(p * 0.25F) * 0.15F;
			head.zRot = 0.0F;
			body.xRot = body.yRot = body.zRot = 0.0F;
		}
	}

	public MiniMeLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
		super(parent);
		this.wide = new EmoteModel(models.bakeLayer(ModelLayers.PLAYER), false);
		this.slim = new EmoteModel(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
		this.crawlWide = new CrawlModel(models.bakeLayer(ModelLayers.PLAYER), false);
		this.crawlSlim = new CrawlModel(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float yRot, float xRot) {
		long t0 = de.loothub.client.util.Perf.start();
		submitInner(poseStack, collector, light, state, yRot, xRot);
		de.loothub.client.util.Perf.end("Kosmetik: Mini-Mes", t0);
	}

	private void submitInner(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float yRot, float xRot) {
		if (LayerGuard.off("Mini-Mes")) {
			return;
		}
		try {
			draw(poseStack, collector, light, state, yRot, xRot);
			drawOnHead(poseStack, collector, light, state);
		} catch (RuntimeException | LinkageError e) {
			LayerGuard.fail("Mini-Mes", e); // nur diese Ebene abschalten, nicht das Spiel abstürzen lassen
		}
	}

	private void draw(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state,
			float yRot, float xRot) {
		boolean firstPerson = FirstPerson.is(state);
		if ((state.isInvisible && !firstPerson) || !Cosmetics.has(state, Cosmetics.MINI_ME) || state.skin == null) {
			return;
		}
		List<String> skins = Cosmetics.miniMes(state);
		float t = state.ageInTicks;
		for (int i = 0; i < skins.size() && i < 6; i++) {
			String other = skins.get(i);
			if (other == null) {
				continue; // Platz frei
			}
			if (firstPerson && i < 2) {
				continue; // Ego-Perspektive: Schulter-Mini-Mes säßen direkt vor der Kamera
			}
			PlayerSkin skin = state.skin;
			if (!other.isEmpty()) {
				PlayerSkin s = SkinLookup.get(other);
				if (s == null && !SkinLookup.gaveUp(other)) {
					continue; // erst zeigen, wenn der richtige Skin da ist – nicht zwischendurch mit falschem Skin
				}
				if (s != null) {
					skin = s; // fremder Skin (nicht gefunden: eigener)
				}
			}
			float side = i % 2 == 0 ? 1.0F : -1.0F; // gerade = rechts, ungerade = links (Modellraum)
			AvatarRenderState mini = miniState(state.id, i, skin, t);
			// Platz-Haltung: Position (x, y, z) und Neigung (vorn/hinten, seitlich)
			float tx, ty, tz, rx, rz = 0.0F, ry = 0.0F, ownSpeed = 0.0F;
			// Nachziehen: beim Drehen schwenken sie hinterher, beim Laufen bleiben sie etwas zurück
			float lag = Motion.yawLag(state);
			float fwd = Mth.clamp(Motion.forward(state), -0.3F, 0.7F);
			float vy = Mth.clamp(Motion.vertical(state), -0.6F, 0.6F);
			float fly = Motion.fly(state);
			if (i < 2) {
				// sitzend auf der Schulter (Reit-Haltung: Beine nach vorn)
				tx = side * 0.52F; // weit genug außen, damit der große Chibi-Kopf nicht im Kopf des Spielers steckt
				// Hüfte auf der Schulter: Halspunkt liegt eine Rumpflänge (12 px × SCALE) darüber
				ty = (state.isCrouching ? 0.075F : -0.105F) - 0.75F * SCALE + Life.noise(t * 0.03F, i * 13 + 1) * 0.01F;
				tz = 0.0F;
				rx = -fwd * 20.0F; // beim Loslaufen leicht nach hinten
				rz = Mth.clamp(lag * 0.3F, -12.0F, 12.0F); // wackelt beim Drehen mit
				ty -= Math.abs((float) Math.sin(state.walkAnimationPos * 0.6662F)) * 0.03F * state.walkAnimationSpeed;
				ty += vy * 0.35F; // Trägheit: beim Absprung kurz eingedrückt, beim Fallen kurz angehoben
			} else if (i < 4) {
				// fliegend: schräg hinter dem Spieler, weich schwebend und leicht nach vorn geneigt
				// weiter außen und höher als die Schulter-Mini-Mes, damit sie nicht dahinter verschwinden
				// deutlich weiter weg, damit ihre Flügel nicht durch den Spieler (oder seine Flügel) gehen
				tx = side * (1.7F + Life.noise(t * 0.015F, i * 13 + 2) * 0.12F);
				ty = -0.85F + Life.noise(t * 0.022F, i * 13 + 3) * 0.13F;
				tz = 1.15F;
				rx = 15.0F + Math.max(0.0F, fwd) * 60.0F;
				rx = rx + (75.0F - rx) * fly; // fliegt der Spieler, liegen sie auch waagerecht in der Luft
				rz = side * Life.noise(t * 0.016F, i * 13 + 4) * 6.0F + Mth.clamp(lag * 0.4F, -20.0F, 20.0F);
			} else {
				// krabbelnd auf allen vieren: Rumpf waagerecht in Beinlänge über dem Boden, Kopf nach vorn
				tx = side * 1.0F; // etwas Abstand zum Spieler
				ty = 1.5F - 0.75F * SCALE;
				tz = -0.2F;
				rx = 90.0F;
				if (fly > 0.0F) {
					// fliegt der Spieler, fliegen auch die Krabbler mit – unter den anderen, etwas weiter hinten
					tx += (side * 0.75F - tx) * fly;
					ty += (0.25F + Life.noise(t * 0.025F, i * 13 + 5) * 0.07F - ty) * fly;
					tz += (1.1F - tz) * fly;
					rx += (75.0F - rx) * fly;
				}
			}
			// AFK: liegt der Spieler, legen sich die Mini-Mes neben ihn und schlafen mit
			float lie = de.loothub.client.quick.AfkView.lying(state);
			if (lie > 0.001F) {
				// alle zusammengekuschelt in einer Reihe auf der gelben Wolke neben dem Spieler
				float[] bed = {BED_X, BED_Z0 + i * BED_STEP};
				tx = tx + (bed[0] - tx) * lie;
				ty = ty + (1.5F - 0.25F * SCALE - BED_H - ty) * lie;
				tz = tz + (bed[1] - tz) * lie;
				rx = rx + (-90.0F - rx) * lie; // auf dem Rücken
				rz = rz * (1.0F - lie);
			}
			int env = Motion.env(state);
			boolean idleLong = Motion.idle(state) > 5.0F;
			boolean swimming = i >= 4 && (env & Motion.ENV_WATER) != 0 && fly < 0.5F && lie < 0.5F;
			// Krabbler setzen sich hin, wenn der Spieler eine Weile stillsteht
			boolean sitDown = i >= 4 && idleLong && !swimming && fly < 0.5F && lie < 0.5F;
			boolean preview = CosmeticsPreviewScreen.is(state);
			// Besuch: bei einem anderen Spieler mit Mini-Mes ab und zu zueinander laufen und winken
			Visits.Visit visit = i >= 2 && lie < 0.5F && fly < 0.5F && !swimming && !preview ? Visits.of(state, i, side) : null;
			// Spielen: das erste krabbelnde Mini-Me rennt im Kreis, die Haustiere jagen es
			float play = i >= 4 && lie < 0.5F && !swimming && visit == null && Play.runner(state) == i ? Play.angle(state)
					: Float.NaN;
			if (visit != null || !Float.isNaN(play)) {
				sitDown = false;
			}
			if (sitDown) {
				rx = 0.0F;
			}
			if (i >= 2) {
				// eigenständig: folgt seinem Platz gefedert, schwebt/krabbelt etwas herum, schaut in Laufrichtung;
				// am Boden klettern sie Stufen hoch statt durch Blöcke zu laufen
				boolean air = i < 4 || fly > 0.5F;
				if (visit != null) {
					tx = visit.x();
					tz = visit.z();
				} else if (!Float.isNaN(play)) {
					float[] c = Play.at(play);
					tx = c[0];
					tz = c[1];
				} else if (lie < 0.5F && !sitDown && !preview) {
					// herumstreifen statt starr am Platz zu kleben
					float[] r = Roam.offset(state.id, i, t, side, air ? 1.1F : 1.6F);
					tx += r[0];
					tz += r[1];
				}
				float[] f = preview ? new float[]{tx, ty, tz, 0.0F, 0.0F}
						: Followers.follow(state, i, tx, ty, tz, !Float.isNaN(play) ? 12.0F : air ? 4.5F : 7.0F,
						air ? 0.12F : (sitDown || visit != null || !Float.isNaN(play) ? 0.0F : 0.06F),
						air ? 0.5F : 0.0F, !air && lie < 0.5F && !swimming);
				tx = f[0];
				ty = f[1];
				tz = f[2];
				ry = f[3];
				ownSpeed = f[4];
				if (visit != null && visit.progress() > 0.2F && visit.progress() < 0.85F && ownSpeed < 0.6F) {
					ry = visit.yaw(); // angekommen: zum Besuch drehen
				}
			}
			boolean sleeping = lie > 0.5F;
			// das erste schwebende Mini-Me sitzt auf einer kleinen Wolke, das zweite fliegt frei (fliegt der Spieler, beide frei)
			float cloud = i == 2 && !sleeping ? Mth.clamp(1.0F - fly * 2.0F, 0.0F, 1.0F) : 0.0F;
			if (cloud > 0.5F) {
				rx = rx * (1.0F - cloud) + (5.0F + Math.max(0.0F, fwd) * 12.0F) * cloud; // aufrecht sitzen, beim Tempo leicht vor
			}
			if ((i < 2 || sitDown || cloud > 0.5F) && !sleeping) {
				mini.isPassenger = true;
			} else if (swimming) {
				mini.swimAmount = 1.0F;
				mini.walkAnimationPos = t * 0.35F + i;
				mini.walkAnimationSpeed = 0.8F;
			} else if (i >= 4 && !sleeping) {
				mini.walkAnimationPos = crawlPhase(state, i);
				// krabbelt mit, wenn der Spieler läuft – und auch, wenn es selbst zu einem neuen Platz unterwegs ist
				mini.walkAnimationSpeed = Math.min(1.0F, Math.max(state.walkAnimationSpeed * 1.5F, ownSpeed * 2.5F));
			}
			boolean crawling = i >= 4 && !sleeping && fly < 0.5F && !sitDown && !swimming;
			if (!sleeping && !crawling && !swimming) {
				look(mini, state, i, side, t, sitDown);
			}
			// Lebendigkeit: natürlicher Blick, Federn beim Landen, Wippen im Flug, Reaktionen
			String trait = Cosmetics.miniMeTrait(state, i);
			int mate = i ^ 1;
			boolean partner = mate < skins.size() && skins.get(mate) != null;
			Life.Frame life = Life.step(state, mini, i, i < 2 ? 0 : i < 4 ? 1 : 2, t, sleeping, mini.yRot, mini.xRot, side, trait,
					tx, ty, tz);
			if (!sleeping && !crawling && !swimming && life.look()) {
				mini.yRot = life.lookYaw();
				mini.xRot = life.lookPitch();
			}
			ty += life.dy();
			rz += life.rz();
			if (!sleeping && !crawling && !swimming) {
				ry += life.ry(); // Körper dreht verzögert ein Stück mit dem Blick
			}
			float[] emote = crawling || swimming ? null : Emotes.pick(state, i, sleeping, i < 2 || sitDown, partner, trait);
			if (emote != null && (emote[0] == Emotes.NOD || emote[0] == Emotes.POKE || emote[0] == Emotes.HIGHFIVE
					|| emote[0] == Emotes.GAME)) {
				// zum Partner drehen (der sitzt/fliegt/krabbelt auf der anderen Seite)
				float k = Emotes.envelope(emote[1]);
				k = Math.min(1F, k * 2F);
				mini.yRot += (side * 70F - mini.yRot) * k;
				mini.xRot += ((emote[0] == Emotes.HIGHFIVE ? -20F : 5F) - mini.xRot) * k;
			}
			if (visit != null && !crawling) {
				float vp = visit.progress();
				if (vp > 0.25F && vp < 0.55F) {
					emote = new float[]{Emotes.WAVE, (vp - 0.25F) / 0.3F};
				} else if (vp >= 0.6F && vp < 0.8F) {
					emote = new float[]{Emotes.HIGHFIVE, (vp - 0.6F) / 0.2F};
				}
			}
			Emotes.attach(mini, emote);
			if (emote != null && emote[0] == Emotes.CHEER) {
				ty -= Math.abs((float) Math.sin(emote[1] * Math.PI * 4.0)) * 0.12F; // Freudensprünge
			}
			if (emote != null && emote[0] == Emotes.DANCE) {
				float k = Emotes.strength(emote); // sanft einblenden, in der Schleife voll
				ty -= (0.5F + 0.5F * (float) Math.sin(emote[1] * 80.0)) * 0.05F * k; // federn im Takt
				rz += (float) Math.sin(emote[1] * 40.0) * 7F * k; // Hüftschwung, gleicher Takt wie die Arme
				ry += (float) Math.sin(emote[1] * 6.0) * 25F * k; // langsam hin und her drehen
			}
			if (emote != null && emote[0] == Emotes.BOW) {
				rx += 25F * Emotes.strength(emote); // ganzer Körper nach vorn
			}
			if (emote != null && emote[0] == Emotes.GAME && Emotes.wins(i)) {
				float r = Mth.clamp((emote[1] - 0.5F) / 0.12F, 0F, 1F); // weich einsetzende Freudensprünge
				ty -= Math.abs((float) Math.sin((emote[1] - 0.5F) * Math.PI * 6.0)) * 0.1F * r * Emotes.envelope(emote[1]);
			}
			poseStack.pushPose();
			BodyPose.undo(poseStack, state, i >= 2);
			poseStack.translate(tx, ty, tz);
			if (ry != 0.0F) {
				poseStack.mulPose(Axis.YP.rotationDegrees(ry));
			}
			poseStack.mulPose(Axis.XP.rotationDegrees(rx));
			if (rz != 0.0F) {
				poseStack.mulPose(Axis.ZP.rotationDegrees(rz));
			}
			if (!mini.isPassenger && !sleeping && !crawling) {
				poseStack.translate(0.0F, FOOT_LIFT, 0.0F); // kürzere Beine: Füße wieder auf den Boden
			}
			poseStack.scale(SCALE, SCALE, SCALE);
			if (life.sx() != 1F || life.sy() != 1F) {
				// um die Füße (bzw. beim Sitzen um die Hüfte) stauchen/strecken
				float pivot = mini.isPassenger ? 0.75F : 1.5F;
				poseStack.translate(0F, pivot, 0F);
				poseStack.scale(life.sx(), life.sy(), life.sx());
				poseStack.translate(0F, -pivot, 0F);
			}
			if (cloud > 0.01F) {
				Cloud.submit(poseStack, collector, t + i * 40.0F, light, cloud);
			}
			boolean slimSkin = skin.model() == PlayerModelType.SLIM;
			PlayerModel model = crawling ? (slimSkin ? crawlSlim : crawlWide) : (slimSkin ? slim : wide);
			collector.submitModel(model, mini, poseStack, RenderTypes.entityTranslucent(skin.body().texturePath()), light,
					OverlayTexture.NO_OVERLAY, 0, null);
			// in der Vorschau (Drehteller) immer, damit man sie schon vor Dezember sieht
			String hat = Cosmetics.miniHat(state);
			boolean umbrella = !preview && Weather.rain(state);
			if (hat != null || umbrella || Season.headwear() || (preview && Season.enabled())) {
				// Kopfhaltung jetzt schon ausrechnen (das Modell bewegt sich erst beim Zeichnen), Mütze daraufsetzen
				model.setupAnim(mini);
				poseStack.pushPose();
				model.root().translateAndRotate(poseStack);
				model.head.translateAndRotate(poseStack);
				if (hat != null) {
					Hats.submit(poseStack, collector, light, hat, -4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F); // eigene Mütze geht vor
				} else {
					Season.submitHeadwear(poseStack, collector, light, preview);
				}
				if (umbrella) {
					Hats.umbrella(poseStack, collector, light, -4.0F, -8.0F, -4.0F, 4.0F, 0.0F, 4.0F, hat != null || Season.headwear());
				}
				poseStack.popPose();
			}
			String wings = Cosmetics.miniMeWing(state, i);
			if (wings != null) {
				// liegt der Körper waagerecht (krabbelnd oder in Flug-Haltung), Flügel tiefer an den Rücken und
				// nach hinten legen – sonst ragen sie vorn durch den Kopf
				float flat = crawling ? 1.0F : sleeping ? 0.0F : Mth.clamp((rx - 30.0F) / 45.0F, 0.0F, 1.0F);
				if (flat > 0.0F) {
					poseStack.translate(0.0F, 0.3F * flat, 0.05F * flat);
					poseStack.mulPose(Axis.XP.rotationDegrees(-55.0F * flat));
				}
				// Flügel je Haltung: fliegend offen und lebhaft, sitzend halb offen, krabbelnd/schlafend angelegt
				Wings.Pose wp = sleeping ? new Wings.Pose(0.1F, t * 0.05F + i, 0.1F, 0.0F)
						: (i == 2 || i == 3 || fly > 0.5F) ? new Wings.Pose(0.9F, t * 0.25F + i * 1.3F, 0.8F, -ry)
						: crawling ? new Wings.Pose(0.35F, t * 0.08F + i, 0.2F, 0.0F)
						: new Wings.Pose(0.5F, t * 0.1F + i, 0.35F, 0.0F);
				poseStack.translate(0.0F, DROP / 16.0F, 0.0F); // Rücken beginnt beim Chibi-Rumpf tiefer
				Wings.submit(poseStack, collector, wings, wp, light, Cosmetics.miniMeWingColor(state, i),
						Cosmetics.miniMeWingColorOuter(state, i));
			}
			// Privatnachricht: kurz ein Briefumschlag über dem ersten Mini-Me
			float mail = Emotes.envelope();
			if (mail >= 0 && Motion.local(state) && i == firstSlot(skins) && Life.amount() > 0) {
				float rise = mail * 0.5F;
				float fade = mail < 0.15F ? mail / 0.15F : mail > 0.8F ? (1F - mail) / 0.2F : 1F;
				poseStack.pushPose();
				poseStack.translate(0F, -1.1F - rise, 0F);
				poseStack.mulPose(Axis.YP.rotationDegrees(t * 6F));
				int a = Math.max(0, Math.min(255, (int) (fade * 255)));
				int argb = (a << 24) | 0xFFFFFF;
				collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(ENVELOPE), (pose, vc) -> {
					float[][] v = {{-0.35F, -0.35F, 0F, 0F}, {0.35F, -0.35F, 1F, 0F}, {0.35F, 0.35F, 1F, 1F}, {-0.35F, 0.35F, 0F, 1F}};
					for (int q = 0; q < 4; q++) { // Vorderseite
						vc.addVertex(pose, v[q][0], v[q][1], 0F).setColor(argb).setUv(v[q][2], v[q][3])
								.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0F, 0F, 1F);
					}
					for (int q = 3; q >= 0; q--) { // Rückseite
						vc.addVertex(pose, v[q][0], v[q][1], 0F).setColor(argb).setUv(v[q][2], v[q][3])
								.setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0F, 0F, -1F);
					}
				});
				poseStack.popPose();
			}
			poseStack.popPose();
		}
		// Schlafplatz: eine gelbe Wolke neben dem Spieler, auf der die Mini-Mes liegen
		float lieAll = de.loothub.client.quick.AfkView.lying(state);
		if (lieAll > 0.3F) {
			poseStack.pushPose();
			BodyPose.undo(poseStack, state, true);
			poseStack.translate(BED_X, 1.5F - BED_H * 0.5F, BED_Z0 + BED_STEP * 2.5F);
			Cloud.submit(poseStack, collector, t, light, Mth.clamp((lieAll - 0.3F) / 0.4F, 0.0F, 1.0F), 0.0F, 1.6F);
			poseStack.popPose();
		}
	}

	/**
	 * Blickkontakt: im eigenen Takt schaut jedes Mini-Me mal zum Spieler hoch, mal dorthin, wohin der Spieler schaut,
	 * mal neugierig umher – mit weichen Übergängen.
	 */
	private static void look(AvatarRenderState mini, AvatarRenderState player, int i, float side, float t, boolean grounded) {
		float sec = t / 20.0F + i * 1.7F;
		float cyc = sec % 10.0F;
		// Blick zum Spieler (Kopf): Richtung Mitte und je nach Platz nach oben/unten
		float toYaw = side * (i < 2 ? 50.0F : 35.0F);
		float toPitch = i < 2 ? -25.0F : i < 4 ? 12.0F : -40.0F;
		float[][] targets = {
				{toYaw, toPitch},
				{Mth.clamp(player.yRot, -60.0F, 60.0F), Mth.clamp(player.xRot, -40.0F, 40.0F)},
				{(float) Math.sin(sec * 0.7F) * 60.0F, (float) Math.sin(sec * 0.5F + i) * 15.0F}};
		int a = cyc < 3.5F ? 0 : cyc < 6.5F ? 1 : 2;
		int b = (a + 1) % 3;
		float edge = a == 0 ? 3.5F : a == 1 ? 6.5F : 10.0F;
		float blend = Mth.clamp((cyc - (edge - 0.6F)) / 0.6F, 0.0F, 1.0F);
		blend = blend * blend * (3.0F - 2.0F * blend);
		mini.yRot = targets[a][0] + (targets[b][0] - targets[a][0]) * blend;
		mini.xRot = targets[a][1] + (targets[b][1] - targets[a][1]) * blend;
	}

	private static final net.minecraft.resources.Identifier ENVELOPE =
			net.minecraft.resources.Identifier.withDefaultNamespace("textures/item/paper.png");

	private static int firstSlot(List<String> skins) {
		for (int k = 0; k < skins.size(); k++) {
			if (skins.get(k) != null) {
				return k;
			}
		}
		return -1;
	}

	/** Krabbel-Takt: langsam im Stand, schneller wenn der Spieler läuft; beide Mini-Mes leicht versetzt. */
	private static float crawlPhase(AvatarRenderState state, int slot) {
		return state.ageInTicks * 0.12F + state.walkAnimationPos * 0.9F + slot * 1.7F;
	}

	/** Schlafplätze (x, z) neben dem Spieler, wenn er in der AFK-Ansicht liegt. */
	/** Schlafplatz (AFK): Wolke neben dem Spieler, Mini-Mes in einer Reihe darauf. */
	private static final float BED_X = 1.15F, BED_Z0 = -0.55F, BED_STEP = 0.22F, BED_H = 0.2F;

	/** Dreht (x, z) um die Hochachse (Grad) – für das Hinterherschwenken. */
	/** Größe eines Mini-Mes auf dem Kopf (etwas kleiner als auf der Schulter). */
	private static final float HEAD_SCALE = 0.27F;

	/**
	 * Mini-Me auf einem Kopf-Platz: sitzt oben auf dem Kopf (Beine nach vorn), dreht und nickt mit. Sind beide Kopf-Plätze
	 * belegt, sitzt es neben dem anderen. Legt sich der Spieler hin (AFK), legt es sich neben ihn.
	 */
	private void drawOnHead(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state) {
		if (state.isInvisible || state.skin == null || FirstPerson.is(state)) {
			return; // Ego-Perspektive: säße direkt vor der Kamera
		}
		boolean both = Cosmetics.headFull(state);
		float t = state.ageInTicks;
		float lie = de.loothub.client.quick.AfkView.lying(state);
		for (int slot = 0; slot < Cosmetics.MAX_HEAD; slot++) {
			if (!Cosmetics.HEAD_MINI.equals(Cosmetics.headPet(state, slot))) {
				continue;
			}
			PlayerSkin skin = state.skin;
			String other = Cosmetics.headSkin(state, slot);
			if (!other.isEmpty()) {
				PlayerSkin found = SkinLookup.get(other);
				if (found == null && !SkinLookup.gaveUp(other)) {
					continue; // erst zeigen, wenn der richtige Skin da ist
				}
				if (found != null) {
					skin = found; // nicht gefunden: eigener Skin
				}
			}
			float s = HEAD_SCALE;
			AvatarRenderState mini = miniState(state.id, 8 + slot, skin, t);
			poseStack.pushPose();
			if (lie > 0.5F) {
				mini.isPassenger = false;
				BodyPose.undo(poseStack, state, true);
				poseStack.translate(slot == 0 ? -0.9F : 0.9F, 1.5F - 0.25F * s, 0.4F);
				poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F)); // auf dem Rücken
			} else {
				mini.isPassenger = true; // Sitzhaltung: Beine nach vorn
				getParentModel().head.translateAndRotate(poseStack);
				float dx = both ? (slot == 0 ? -0.19F : 0.19F) : 0.0F;
				// Hüfte (eine Rumpflänge unter dem Hals) genau auf die Kopfoberseite (8 Pixel über dem Drehpunkt)
				poseStack.translate(dx, -0.5F - 0.75F * s + (float) Math.sin(t * 0.08F + slot) * 0.006F, 0.04F);
				if (both) {
					poseStack.mulPose(Axis.ZP.rotationDegrees(slot == 0 ? 6.0F : -6.0F)); // leicht zueinander geneigt
				}
			}
			poseStack.scale(s, s, s);
			PlayerModel model = skin.model() == PlayerModelType.SLIM ? slim : wide;
			collector.submitModel(model, mini, poseStack, RenderTypes.entityTranslucent(skin.body().texturePath()), light,
					OverlayTexture.NO_OVERLAY, 0, null);
			poseStack.popPose();
		}
	}

	private static float[] rotateY(float x, float z, float degrees) {
		double a = Math.toRadians(degrees);
		float c = (float) Math.cos(a), s = (float) Math.sin(a);
		return new float[]{x * c - z * s, x * s + z * c};
	}

	/** Eigener Zustand für ein Mini-Me: ruhige Grundhaltung, Skin-Ebenen sichtbar; macht nicht mit (kein Abbauen). */
	/** Zustände je Mini-Me wiederverwenden statt jedes Bild neu anzulegen (weniger Speicher-Müll, flüssiger). */
	private static final java.util.Map<Long, AvatarRenderState> MINI_STATES = new java.util.HashMap<>();

	private static AvatarRenderState miniState(int playerId, int slot, PlayerSkin skin, float t) {
		long key = ((long) playerId << 4) | slot;
		AvatarRenderState mini = MINI_STATES.get(key);
		if (mini == null) {
			if (MINI_STATES.size() > 600) {
				MINI_STATES.clear();
			}
			mini = new AvatarRenderState();
			MINI_STATES.put(key, mini);
		}
		mini.isPassenger = false;
		mini.swimAmount = 0.0F;
		mini.walkAnimationPos = 0.0F;
		mini.walkAnimationSpeed = 0.0F;
		mini.yRot = 0.0F;
		mini.xRot = 0.0F;
		mini.skin = skin;
		mini.ageInTicks = t;
		mini.showHat = true;
		mini.showJacket = true;
		mini.showLeftSleeve = true;
		mini.showRightSleeve = true;
		mini.showLeftPants = true;
		mini.showRightPants = true;
		return mini;
	}
}
