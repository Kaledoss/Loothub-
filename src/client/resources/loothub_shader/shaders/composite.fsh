#version 120
// Schritt 1: Dunst nach Entfernung und helle Stellen fuer das Gluehen heraussuchen
#include "/common.glsl"
#include "/sky.glsl"

uniform sampler2D colortex0;
uniform sampler2D depthtex0;
uniform sampler2D depthtex1;
uniform mat4 gbufferModelView;
uniform sampler2D colortex2;
uniform mat4 gbufferModelViewInverse;
uniform vec3 sunPosition;
uniform vec3 shadowLightPosition;
uniform mat4 gbufferProjection;
uniform vec3 upPosition;
uniform vec3 skyColor;
uniform vec3 fogColor;
uniform float far;
uniform int isEyeInWater;
uniform float nightVision;
uniform float rainStrength;
uniform vec3 cameraPosition;
uniform float frameTimeCounter;

varying vec2 texcoord;

void main() {
	vec3 color = texture2D(colortex0, texcoord).rgb;
	float depth = texture2D(depthtex0, texcoord).r;

	// Himmel auch dort, wo nichts gezeichnet ist (unter dem Horizont, nicht geladene Chunks), und weit entfernte
	// Landschaft am Rand der Sichtweite weich in diesen Himmel ausblenden – statt in die (mit Nachtsicht hellblaue) Nebelfarbe
	float maskV = texture2D(colortex2, texcoord).r;
	bool cloud = abs(maskV - 0.5) < 0.2;
	if (isEyeInWater == 0 && !cloud) {
		vec3 dir = skyDir(gbufferModelViewInverse);
		float sunH = dot(normalize(sunPosition), normalize(upPosition));
		float w;
		if (depth >= 1.0) {
			w = 1.0 - smoothstep(-0.04, 0.04, dir.y);
		} else {
			vec4 vp = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
			// schmaler Rand am Ende der Sichtweite (hoechstens 20 Bloecke)
			w = smoothstep(far - min(far * 0.2, 20.0), far - 2.0, length(vp.xyz / vp.w));
		}
		if (w > 0.0) {
			vec3 fill = skyGradient(dir, skyColor, fogColor) + nightSkyDir(dir, normalize(mat3(gbufferModelViewInverse) * sunPosition), sunH, rainStrength);
			color = mix(color, fill, w);
		}
	}

	// Tageshimmel: weiche Wolken und heller Dunst am Horizont (nur wo Himmel zu sehen ist; nachts unveraendert)
	float sunHC = dot(normalize(sunPosition), normalize(upPosition));
	vec3 lightW = normalize(mat3(gbufferModelViewInverse) * sunPosition);
	if (isEyeInWater == 0 && depth >= 1.0 && !cloud) {
		vec3 dir = skyDir(gbufferModelViewInverse);
		color = horizonHaze(color, dir, sunHC, skyColor, fogColor, rainStrength);
#ifdef SOFT_CLOUDS
		vec4 cl = softClouds(dir, lightW, sunHC, skyColor, rainStrength);
		color = mix(color, cl.rgb, cl.a);
#endif
	}

#ifdef WATER_SSR
	// Wasser spiegelt die Umgebung: vom Wasser aus dem gespiegelten Blick im Bild folgen, bis er auf etwas trifft;
	// trifft er nichts, spiegelt sich der Tageshimmel mit den Wolken
	float d1 = texture2D(depthtex1, texcoord).r;
	if (isEyeInWater == 0 && abs(maskV - 0.25) < 0.08 && depth < d1) {
		vec4 vp4 = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
		vec3 vp = vp4.xyz / vp4.w;
		vec3 wp = mat3(gbufferModelViewInverse) * vp;
		vec3 camW = (gbufferModelViewInverse * vec4(0.0, 0.0, 0.0, 1.0)).xyz;
		vec3 worldXZ = wp + camW;
		float dist0 = length(vp);
		// sanfte Wellen (in der Ferne glatt)
		float tt = frameTimeCounter;
		float calm = 1.0 - smoothstep(8.0, 64.0, dist0);
		vec2 wv = vec2(sin(worldXZ.x * 0.9 + tt * 1.3) + 0.5 * sin(worldXZ.z * 1.7 - tt * 1.9),
				cos(worldXZ.z * 0.8 + tt * 1.1) + 0.5 * cos(worldXZ.x * 1.5 + tt * 1.7)) * 0.035 * WATER_WAVES * calm;
		vec3 nW = normalize(vec3(wv.x, 1.0, wv.y));
		vec3 nV = mat3(gbufferModelView) * nW;
		vec3 v = normalize(vp);
		vec3 r = normalize(reflect(v, nV));
		float facing = clamp(dot(-v, nV), 0.0, 1.0);
		float fresnel = 0.02 + 0.98 * pow(1.0 - facing, 5.0);

		vec3 refl = vec3(0.0);
		float hit = 0.0;
		{
			// Strahl schrittweise verfolgen; Treffer nur auf Dingen UEBER Wasser (der Beckenboden unter der
			// Oberflaeche zaehlt nicht – sonst tauchen mitten im Wasser verzerrte Flecken vom Boden auf)
			vec3 pos = vp;
			float stepLen = 0.35 + dist0 * 0.015;
			vec3 stepv = r * stepLen;
			for (int i = 0; i < 40; i++) {
				pos += stepv;
				vec4 sp = gbufferProjection * vec4(pos, 1.0);
				if (sp.w <= 0.0) {
					break;
				}
				vec2 uv = sp.xy / sp.w * 0.5 + 0.5;
				if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {
					break;
				}
				float sd = texture2D(depthtex1, uv).r;
				if (sd < 1.0 && texture2D(depthtex0, uv).r >= sd - 0.00002) {
					vec4 sv = gbufferProjectionInverse * vec4(uv * 2.0 - 1.0, sd * 2.0 - 1.0, 1.0);
					float diff = sv.z / sv.w - pos.z; // > 0: Szene liegt vor dem Strahl
					if (diff > 0.0 && diff < stepLen * 1.6 + 0.3) {
						// Treffer verfeinern (halbieren), damit Kanten nicht treppig und verschoben wirken
						vec3 a = pos - stepv, b = pos;
						for (int j = 0; j < 5; j++) {
							vec3 m = (a + b) * 0.5;
							vec4 mp = gbufferProjection * vec4(m, 1.0);
							vec2 muv = mp.xy / mp.w * 0.5 + 0.5;
							vec4 mv = gbufferProjectionInverse * vec4(muv * 2.0 - 1.0, texture2D(depthtex1, muv).r * 2.0 - 1.0, 1.0);
							if (mv.z / mv.w - m.z > 0.0) {
								b = m;
							} else {
								a = m;
							}
						}
						vec4 bp = gbufferProjection * vec4(b, 1.0);
						uv = clamp(bp.xy / bp.w * 0.5 + 0.5, 0.0, 1.0);
						// Rand des Bildes weich ausblenden
						vec2 e = smoothstep(0.0, 0.1, uv) * smoothstep(0.0, 0.1, 1.0 - uv);
						hit = e.x * e.y;
						refl = texture2D(colortex0, uv).rgb;
						break;
					}
				}
				stepv *= 1.09;
				stepLen *= 1.09;
			}
		}
		vec3 rW = mat3(gbufferModelViewInverse) * r;
		if (hit < 1.0) {
			// Himmel in der Spiegelung (gleicher Verlauf, Dunst und Wolken wie oben)
			vec3 sk = skyGradient(rW, skyColor, fogColor);
			sk = horizonHaze(sk, rW, sunHC, skyColor, fogColor, rainStrength);
#ifdef SOFT_CLOUDS
			vec4 cr = softClouds(rW, lightW, sunHC, skyColor, rainStrength);
			sk = mix(sk, cr.rgb, cr.a);
#endif
			// nur am Tag ergaenzen; nachts bleibt die bisherige Spiegelung aus dem Wasser-Schritt
			float dayR = smoothstep(-0.02, 0.18, sunHC);
			refl = mix(mix(color, sk, dayR), refl, hit);
		}
		float amount = clamp(fresnel * WATER_REFLECT * 1.1, 0.0, 0.9) * mix(0.55, 1.0, hit);
		color = mix(color, refl, amount);
	}
#endif

	// Unter Wasser: Wasser schluckt mit der Entfernung erst Rot, dann Gruen; die Sicht truebt weich ein
	if (isEyeInWater == 1) {
		float dist = far;
		if (depth < 1.0) {
			vec4 vw = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
			dist = length(vw.xyz / vw.w);
		}
		// ruhige Wasserfarbe: etwas entsaettigt und nicht greller als noetig (Nachtsicht)
		vec3 wc = mix(vec3(luma(fogColor)), fogColor, 0.6);
		wc = mix(wc, vec3(0.06, 0.20, 0.26) * (0.3 + 2.0 * luma(fogColor)), 0.35);
		float wl = luma(wc);
		if (wl > 0.40) {
			wc *= 0.40 / wl;
		}
		// mit Nachtsicht etwas weiter sehen (gut ein Drittel), aber nicht glasklar
		float clear = UNDERWATER_FOG * (1.0 - 0.35 * clamp(nightVision, 0.0, 1.0));
#ifdef CAUSTICS
		// Lichtmuster: zwei bewegte Wellenlinien-Netze auf allem, was man unter Wasser sieht (tagsüber, nah am stärksten)
		if (depth < 1.0) {
			vec4 vw2 = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
			vec3 wp = mat3(gbufferModelViewInverse) * (vw2.xyz / vw2.w) + cameraPosition;
			vec2 p = wp.xz * 0.9 + wp.y * 0.25;
			float t = frameTimeCounter * 0.8;
			float c = 0.0;
			for (int i = 0; i < 2; i++) {
				vec2 q = p * (1.0 + float(i) * 0.7) + vec2(float(i) * 3.1, float(i) * 1.7);
				q += vec2(sin(q.y * 1.3 + t), cos(q.x * 1.1 - t * 0.9)) * 0.6;
				float v = abs(sin(q.x * 1.7 + sin(q.y * 1.1 + t * 0.7)) + sin(q.y * 1.9 + sin(q.x * 1.3 - t * 0.6)));
				c += pow(clamp(1.0 - v * 0.6, 0.0, 1.0), 6.0);
			}
			float day = smoothstep(-0.05, 0.25, dot(normalize(sunPosition), normalize(upPosition))) * (1.0 - rainStrength * 0.7);
			float near = exp(-dist * 0.06);
			color *= 1.0 + c * 0.55 * day * near * vec3(0.85, 1.0, 0.95);
		}
#endif
		vec3 absorb = exp(-dist * vec3(0.10, 0.04, 0.025) * clear);
		float murk = 1.0 - exp(-dist * 0.05 * clear);
		color = mix(color * absorb, wc, murk);
	}

	// Farbe des Sonnen- bzw. Mondlichts: tagsueber warmweiss, tief stehend golden-orange, nachts kuehl und schwach
	float sunUp = dot(normalize(sunPosition), normalize(upPosition));
	vec3 lightCol = sunUp > 0.0
			? mix(vec3(1.0, 0.52, 0.22), vec3(1.0, 0.90, 0.76), smoothstep(0.0, 0.40, sunUp))
			: vec3(0.35, 0.45, 0.70) * 0.35;
	float lightAmt = (sunUp > 0.0 ? smoothstep(-0.02, 0.10, sunUp) : 0.5 * smoothstep(0.02, 0.15, -sunUp)) * (1.0 - rainStrength * 0.85);

	// Dunst: nur auf Bloecken (nicht am Himmel), ueber Wasser, nimmt mit der Entfernung zu
	if (depth < 1.0 && isEyeInWater == 0 && HAZE > 0.0) {
		vec4 view = gbufferProjectionInverse * vec4(texcoord * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
		float dist = length(view.xyz / view.w);
		// in festen Bloecken statt relativ zur Sichtweite (sonst bei kleiner Sichtweite schon nach wenigen Bloecken dicht)
		float d = clamp(dist / 240.0, 0.0, 1.0);
		float amount = (1.0 - exp(-d * d * 4.0)) * HAZE * (1.0 + rainStrength * 0.6);
		// Dunst fast farblos (sonst faerbt der Abendhimmel alles lila)
		// Dunst in der (leicht entsaettigten) Himmelsfarbe statt als hellgrauer Schleier
		vec3 haze = mix(fogColor, vec3(luma(fogColor)), 0.3);
	if (SUN_GLOW > 0.0) {
		// in Richtung der Sonne leuchtet der Dunst warm auf (Streulicht), abgewandt bleibt er kuehl
		float toward = max(dot(normalize(view.xyz), normalize(shadowLightPosition)), 0.0);
		haze = mix(haze, lightCol * max(luma(fogColor) * 1.6, 0.25), pow(toward, 6.0) * SUN_GLOW * lightAmt);
	}
		color = mix(color, haze, clamp(amount, 0.0, 0.85));
	}

#if GODRAYS > 0
	// Lichtstrahlen: vom Bildpunkt Richtung Sonne/Mond nachschauen, wie viel freier Himmel dazwischen liegt
	if (isEyeInWater == 0 && lightAmt > 0.01) {
		vec4 sp = gbufferProjection * vec4(shadowLightPosition, 1.0);
		if (sp.w > 0.0) {
			vec2 sun = sp.xy / sp.w * 0.5 + 0.5;
			vec2 asp = vec2(viewWidth / viewHeight, 1.0);
			float fall = 1.0 - smoothstep(0.0, 0.85, length((texcoord - sun) * asp));
			if (fall > 0.0) {
				vec2 stepv = (sun - texcoord) / float(GODRAYS) * 0.9;
				float jitter = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453);
				vec2 uv = texcoord + stepv * jitter;
				float open = 0.0;
				for (int i = 0; i < GODRAYS; i++) {
					if (uv.x > 0.0 && uv.x < 1.0 && uv.y > 0.0 && uv.y < 1.0) {
						open += texture2D(depthtex0, uv).r >= 1.0 ? 1.0 : 0.0;
					}
					uv += stepv;
				}
				open /= float(GODRAYS);
				color += lightCol * open * fall * fall * GODRAY_STRENGTH * lightAmt;
			}
		}
	}
#endif

	// helle Stellen (weiche Schwelle)
	vec3 bright = vec3(0.0);
#ifdef BLOOM
	float l = luma(color);
	float knee = 0.05;
	float soft = clamp((l - BLOOM_THRESHOLD + knee) / (2.0 * knee), 0.0, 1.0);
	float w = max(soft * soft * knee * 2.0, l - BLOOM_THRESHOLD) / max(l, 0.0001);
	// nur Lichtquellen (Glowstone, Laternen, Lava, Sonne ...) - nicht jede weisse Wand
	float mask = maskV > 0.75 ? 1.0 : 0.0; // nur echte Lichtquellen (Wolken sind mit 0,5 markiert)
	bright = color * clamp(w, 0.0, 1.0) * mask;
#endif

	/*
	const int colortex0Format = RGBA16F;
	const int colortex1Format = RGBA16F;
	const bool colortex1Clear = true;
	const int colortex2Format = R8;
	const bool colortex2Clear = true;
	*/
	/* RENDERTARGETS: 0,1 */
	gl_FragData[0] = vec4(color, 1.0);
	gl_FragData[1] = vec4(bright, 1.0);
}
