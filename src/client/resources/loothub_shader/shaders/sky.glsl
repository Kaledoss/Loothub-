// Nachthimmel: farbige Nebel und funkelnde, leicht unterschiedlich farbige Sterne.
// Alles wird zur Laufzeit berechnet und dreht sich mit Sonne und Mond mit (am Himmel fest).
uniform mat4 gbufferProjectionInverse;
uniform float viewWidth;
uniform float viewHeight;
uniform float frameTimeCounter;

float hash13(vec3 p) {
	p = fract(p * 0.1031);
	p += dot(p, p.zyx + 31.32);
	return fract((p.x + p.y) * p.z);
}

vec3 hash33(vec3 p) {
	p = fract(p * vec3(0.1031, 0.1030, 0.0973));
	p += dot(p, p.yxz + 33.33);
	return fract((p.xxy + p.yxx) * p.zyx);
}

float vnoise(vec3 p) {
	vec3 i = floor(p);
	vec3 f = fract(p);
	f = f * f * (3.0 - 2.0 * f);
	float a = mix(mix(hash13(i), hash13(i + vec3(1, 0, 0)), f.x), mix(hash13(i + vec3(0, 1, 0)), hash13(i + vec3(1, 1, 0)), f.x), f.y);
	float b = mix(mix(hash13(i + vec3(0, 0, 1)), hash13(i + vec3(1, 0, 1)), f.x), mix(hash13(i + vec3(0, 1, 1)), hash13(i + vec3(1, 1, 1)), f.x), f.y);
	return mix(a, b, f.z);
}

float fbm(vec3 p) {
	float v = 0.0;
	float amp = 0.5;
	for (int i = 0; i < 5; i++) {
		v += vnoise(p) * amp;
		p = p * 2.03 + vec3(1.7, 9.2, 3.1);
		amp *= 0.5;
	}
	return v;
}

// Blickrichtung (Welt) → Himmelskoordinaten, die mit der Sonnenbahn mitdrehen
vec3 skyCoords(vec3 dir, vec3 sunWorld) {
	float r = radians(sunPathRotation);
	// Drehachse der Sonnenbahn; Vorzeichen so, dass die Sonne immer senkrecht zur Achse steht
	vec3 a1 = vec3(0.0, sin(r), cos(r));
	vec3 a2 = vec3(0.0, -sin(r), cos(r));
	vec3 axis = abs(dot(sunWorld, a1)) < abs(dot(sunWorld, a2)) ? a1 : a2;
	vec3 e1 = normalize(sunWorld - axis * dot(sunWorld, axis));
	vec3 e2 = cross(axis, e1);
	return vec3(dot(dir, axis), dot(dir, e1), dot(dir, e2));
}

vec3 nebula(vec3 q) {
	vec3 p = q * 1.6;
	// verwirbelt: Nebel wirken wie Rauch statt wie Flecken
	vec3 warp = vec3(fbm(p + 3.1), fbm(p + 7.7), fbm(p + 1.3));
	float n = fbm(p * 1.4 + warp * 1.8);
	float detail = fbm(p * 4.0 + warp);
	// dichter entlang eines breiten Bands quer ueber den Himmel (wie die Milchstrasse)
	float band = exp(-pow(dot(q, normalize(vec3(0.35, 0.25, 1.0))) * 2.2, 2.0));
	float density = smoothstep(0.42, 0.85, n) * (0.35 + 0.65 * band);
	vec3 deep = vec3(0.10, 0.08, 0.38);
	vec3 violet = vec3(0.45, 0.14, 0.55);
	vec3 rose = vec3(0.85, 0.30, 0.55);
	vec3 col = mix(deep, violet, smoothstep(0.3, 0.7, detail));
	col = mix(col, rose, smoothstep(0.62, 0.85, n) * 0.6);
	return col * density * (0.6 + 0.6 * detail);
}

vec3 stars(vec3 q, float t) {
	vec3 sum = vec3(0.0);
	// zwei Ebenen: viele kleine und wenige helle Sterne
	for (int layer = 0; layer < 2; layer++) {
		float scale = layer == 0 ? 170.0 : 70.0;
		float chance = layer == 0 ? 0.03 : 0.012;
		vec3 p = q * scale;
		vec3 cell = floor(p);
		vec3 h = hash33(cell + float(layer) * 17.0);
		if (h.x < chance * STAR_AMOUNT) {
			vec3 center = cell + 0.25 + 0.5 * hash33(cell + 5.0);
			float d = length(p - center);
			float size = layer == 0 ? 0.16 : 0.22;
			float b = smoothstep(size, 0.0, d);
			// funkeln: jeder Stern in seinem eigenen Takt
			float tw = 0.65 + 0.35 * sin(t * (1.5 + h.y * 3.0) + h.z * 40.0);
			// Farbe: blaeulich, weiss oder warm
			vec3 col = h.y < 0.33 ? vec3(0.75, 0.85, 1.0) : (h.y < 0.75 ? vec3(1.0) : vec3(1.0, 0.85, 0.65));
			sum += col * b * tw * (layer == 0 ? 0.9 : 1.6);
		}
	}
	return sum;
}

// Blickrichtung dieses Bildpunkts in Weltrichtung
vec3 skyDir(mat4 modelViewInverse) {
	vec3 ndc = vec3(gl_FragCoord.xy / vec2(viewWidth, viewHeight), 1.0) * 2.0 - 1.0;
	vec4 v = gbufferProjectionInverse * vec4(ndc, 1.0);
	return normalize(mat3(modelViewInverse) * (v.xyz / v.w));
}

// Ein einziger Himmelsverlauf fuer alles (Himmel, leere Bereiche, Sichtweitenrand): oben die Himmelsfarbe,
// zum Horizont hin etwas Nebelfarbe – gedeckelt, damit Nachtsicht keinen grellen Streifen macht
vec3 skyGradient(vec3 dir, vec3 skyCol, vec3 fogCol) {
	vec3 fogSoft = mix(skyCol, fogCol, 0.55);
	// Nebelfarbe nie viel heller als der Himmel darueber (Nachtsicht, Regen)
	float cap = max(luma(skyCol) * 2.5 + 0.06, 0.08);
	float fl = luma(fogSoft);
	if (fl > cap) {
		fogSoft *= cap / fl;
	}
	return mix(fogSoft, skyCol, smoothstep(-0.05, 0.45, dir.y));
}

// Nachthimmel (Nebel + Sterne) fuer eine Blickrichtung; 0 am Tag. Laeuft auch unter dem Horizont weiter,
// damit Bereiche ohne geladene Chunks denselben Himmel zeigen.
vec3 nightSkyDir(vec3 dir, vec3 sunWorld, float sunH, float rain) {
	float night = 1.0 - smoothstep(-0.25, 0.05, sunH);
	if (night <= 0.0) {
		return vec3(0.0);
	}
	vec3 q = skyCoords(dir, sunWorld);
	float fade = night * (1.0 - rain * 0.9);
	vec3 c = vec3(0.0);
#ifdef NEBULAS
	c += nebula(q) * NEBULA_STRENGTH;
#endif
#ifdef CUSTOM_STARS
	c += stars(q, frameTimeCounter);
#endif
	return c * fade;
}

vec3 nightSky(mat4 modelViewInverse, vec3 sunView, float sunH, float rain) {
	return nightSkyDir(skyDir(modelViewInverse), normalize(mat3(modelViewInverse) * sunView), sunH, rain);
}

// ---------------------------------------------------------------- Tageshimmel (Fassung 12)

// Weiche Wolkendecke: die Blickrichtung trifft eine Ebene hoch oben; Dichte aus Rauschen, Schatten aus einer zweiten
// Probe ein Stueck Richtung Sonne (dichter dort = Licht muss durch mehr Wolke = dunkler). Ergebnis: rgb + Deckkraft.
// In der Daemmerung blendet die Decke aus, nachts ist sie unsichtbar (Nachthimmel unveraendert).
vec4 softClouds(vec3 dir, vec3 lightW, float sunH, vec3 skyCol, float rain) {
	float day = smoothstep(-0.06, 0.14, sunH);
	if (dir.y <= 0.0 || day <= 0.0) {
		return vec4(0.0);
	}
	vec2 uv = dir.xz / (dir.y + 0.08) * 1.4;
	float t = frameTimeCounter * 0.010;
	vec3 p = vec3(uv + vec2(t, t * 0.35), t * 0.25);
	float base = fbm(p * 0.85);
	float fine = vnoise(p * 5.0 + 11.0);
	float cover = mix(0.62, 0.42, CLOUD_AMOUNT) - rain * 0.12;
	float dens = smoothstep(cover, cover + 0.24, base + (fine - 0.5) * 0.10);
	if (dens <= 0.001) {
		return vec4(0.0);
	}
	// Licht von der Seite der Sonne: zwei Proben in Richtung Sonne (auf der Ebene)
	vec2 ls = normalize(lightW.xz + vec2(1e-4)) * 0.28;
	float s1 = smoothstep(cover, cover + 0.30, fbm((p + vec3(ls, 0.0)) * 0.85));
	float s2 = smoothstep(cover, cover + 0.30, fbm((p + vec3(ls * 2.2, 0.0)) * 0.85));
	float shadow = clamp(s1 * 0.6 + s2 * 0.4, 0.0, 1.0);
	float light = exp(-shadow * 1.6) * (1.0 - 0.30 * dens);

	// Farben: Sonnenseite warmweiss (tief stehend golden), Schattenseite kuehles Grau mit etwas Himmelsfarbe
	vec3 sunCol = mix(vec3(1.0, 0.68, 0.45), vec3(1.0, 0.98, 0.94), smoothstep(0.02, 0.35, sunH));
	vec3 shadeCol = mix(vec3(0.46, 0.50, 0.58), skyCol * 0.85, 0.35) * (1.0 - rain * 0.3);
	vec3 col = mix(shadeCol, sunCol * 1.05, light);
	// heller Rand, wo duenne Wolke vor der Sonne steht
	float toward = max(dot(dir, lightW), 0.0);
	col += sunCol * pow(toward, 10.0) * (1.0 - dens) * 0.8;
	col *= mix(0.45, 1.0, day);

	// zum Horizont hin weich in den Dunst
	float a = dens * smoothstep(0.0, 0.16, dir.y) * day * (1.0 - rain * 0.25);
	return vec4(col, clamp(a, 0.0, 0.97));
}

// Heller, leicht dunstiger Streifen am Horizont – nur am Tag
vec3 horizonHaze(vec3 col, vec3 dir, float sunH, vec3 skyCol, vec3 fogCol, float rain) {
	float day = smoothstep(-0.02, 0.18, sunH);
	if (day <= 0.0 || HORIZON_HAZE <= 0.0) {
		return col;
	}
	float band = exp(-abs(dir.y) * 9.0);
	vec3 bright = mix(fogCol, vec3(luma(skyCol) * 1.35 + 0.18), 0.55);
	bright = mix(bright, vec3(0.92, 0.94, 0.97), 0.25) * mix(0.75, 1.0, day);
	return mix(col, bright, clamp(band * HORIZON_HAZE * day * (1.0 - rain * 0.4), 0.0, 0.85));
}
