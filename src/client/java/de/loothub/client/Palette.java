package de.loothub.client;

/**
 * Farben je Menü-Thema: Im Thema „Modern“ werden die klassischen Loothub-Farben (Rot, Bordeaux-Dunkeltöne, rosa
 * Grautöne) auf Schiefergrau mit blauem Akzent umgestellt. Alle anderen Farben bleiben, wie sie sind – Gold (Taler),
 * Grün (erledigt) und Warnfarben behalten ihre Bedeutung.
 */
public final class Palette {
	private Palette() {
	}

	public static int c(int argb) {
		if (!MenuSkin.modern()) {
			return argb;
		}
		int a = argb & 0xFF000000, rgb = argb & 0xFFFFFF;
		int m = switch (rgb) {
			case 0xE23B3B -> 0x4C8DFF; // Akzent Rot → Blau
			case 0x8E1F26 -> 0x2A3A5A;
			case 0xB9A9AB -> 0xA0A6B2; // gedämpfter Text
			case 0xE8D8DA -> 0xE6E8EC;
			case 0x7A6A6C, 0x8E8284 -> 0x5A606C;
			case 0x0F0A0B, 0x140B0D, 0x110B0C -> 0x16181D; // Fenster
			case 0x170C0E, 0x130C0E, 0x120A0C -> 0x121418; // Leisten
			case 0x1C1315, 0x1A1012, 0x241416, 0x2A1619 -> 0x1E2128; // Karten
			case 0x3A1F23, 0x3A2A2C, 0x4A161B, 0x2A171A, 0x2A1C1E, 0x2A1B1E, 0x1C1214 -> 0x2A2E36; // Linien, Ränder
			case 0x4A3A3C -> 0x3A3F4A;
			case 0x7A2A31 -> 0x2F5FB8; // Statistik-Balken
			case 0x2E2124 -> 0x2A2E36;
			case 0x241A1C -> 0x1E2128;
			default -> -1;
		};
		return m < 0 ? argb : a | m;
	}
}
