package de.loothub.client.progress;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import de.loothub.client.Fmt;

/**
 * Crafting-Rätsel: Ein Gegenstand wird gezeigt, das Rezept muss in die 3×3-Werkbank gelegt werden. Zutat unten anklicken,
 * dann Feld anklicken (Rechtsklick leert ein Feld). 90 Sekunden – jedes richtige Rezept gibt einen Punkt und 5 Sekunden.
 * Das Rezept darf irgendwo im Raster liegen und auch gespiegelt sein.
 */
final class CraftScreen extends ArcadeScreen {
	private record Recipe(Item result, String[] rows, Map<Character, Item> key) {
	}

	private static final List<Recipe> RECIPES = new ArrayList<>();

	private static void r(Item result, String rows, Object... key) {
		Map<Character, Item> m = new java.util.HashMap<>();
		for (int i = 0; i < key.length; i += 2) {
			m.put((Character) key[i], (Item) key[i + 1]);
		}
		RECIPES.add(new Recipe(result, rows.split("\\|"), m));
	}

	static {
		Item p = Items.OAK_PLANKS, s = Items.STICK, c = Items.COBBLESTONE, i = Items.IRON_INGOT, g = Items.GOLD_INGOT;
		r(Items.CRAFTING_TABLE, "PP|PP", 'P', p);
		r(Items.CHEST, "PPP|P P|PPP", 'P', p);
		r(Items.FURNACE, "CCC|C C|CCC", 'C', c);
		r(Items.TORCH, "K|S", 'K', Items.COAL, 'S', s);
		r(Items.STICK, "P|P", 'P', p);
		r(Items.WOODEN_PICKAXE, "PPP| S | S ", 'P', p, 'S', s);
		r(Items.STONE_PICKAXE, "CCC| S | S ", 'C', c, 'S', s);
		r(Items.IRON_PICKAXE, "III| S | S ", 'I', i, 'S', s);
		r(Items.DIAMOND_SWORD, "D|D|S", 'D', Items.DIAMOND, 'S', s);
		r(Items.IRON_SWORD, "I|I|S", 'I', i, 'S', s);
		r(Items.IRON_AXE, "II|IS| S", 'I', i, 'S', s);
		r(Items.IRON_SHOVEL, "I|S|S", 'I', i, 'S', s);
		r(Items.BOW, " ST|S T| ST", 'S', s, 'T', Items.STRING);
		r(Items.BUCKET, "I I| I ", 'I', i);
		r(Items.SHEARS, " I|I ", 'I', i);
		r(Items.LADDER, "S S|SSS|S S", 'S', s);
		r(Items.BREAD, "WWW", 'W', Items.WHEAT);
		r(Items.CAKE, "MMM|SES|WWW", 'M', Items.MILK_BUCKET, 'S', Items.SUGAR, 'E', Items.EGG, 'W', Items.WHEAT);
		r(Items.GOLDEN_APPLE, "GGG|GAG|GGG", 'G', g, 'A', Items.APPLE);
		r(Items.BOOKSHELF, "PPP|BBB|PPP", 'P', p, 'B', Items.BOOK);
		r(Items.TNT, "GSG|SGS|GSG", 'G', Items.GUNPOWDER, 'S', Items.SAND);
		r(Items.COMPASS, " I |IRI| I ", 'I', i, 'R', Items.REDSTONE);
		r(Items.CLOCK, " G |GRG| G ", 'G', g, 'R', Items.REDSTONE);
		r(Items.SHIELD, "PIP|PPP| P ", 'P', p, 'I', i);
		r(Items.FISHING_ROD, "  S| ST|S T", 'S', s, 'T', Items.STRING);
		r(Items.IRON_HELMET, "III|I I", 'I', i);
		r(Items.IRON_CHESTPLATE, "I I|III|III", 'I', i);
		r(Items.IRON_LEGGINGS, "III|I I|I I", 'I', i);
		r(Items.IRON_BOOTS, "I I|I I", 'I', i);
		r(Items.LANTERN, "NNN|NTN|NNN", 'N', Items.IRON_NUGGET, 'T', Items.TORCH);
		r(Items.CAMPFIRE, " S |SKS|LLL", 'S', s, 'K', Items.COAL, 'L', Items.OAK_LOG);
		r(Items.HOPPER, "I I|ICI| I ", 'I', i, 'C', Items.CHEST);
		r(Items.WHITE_BED, "WWW|PPP", 'W', Items.WHITE_WOOL, 'P', p);
		r(Items.ARROW, "F|S|E", 'F', Items.FLINT, 'S', s, 'E', Items.FEATHER);
		r(Items.PAINTING, "SSS|SWS|SSS", 'S', s, 'W', Items.WHITE_WOOL);
		r(Items.JUKEBOX, "PPP|PDP|PPP", 'P', p, 'D', Items.DIAMOND);
		r(Items.COOKIE, "WCW", 'W', Items.WHEAT, 'C', Items.COCOA_BEANS);
		r(Items.OAK_DOOR, "PP|PP|PP", 'P', p);
		r(Items.OAK_FENCE, "PSP|PSP", 'P', p, 'S', s);
		r(Items.STONE_BRICKS, "TT|TT", 'T', Items.STONE);
		r(Items.ANVIL, "BBB| I |III", 'B', Items.IRON_BLOCK, 'I', i);
		r(Items.CAULDRON, "I I|I I|III", 'I', i);
		r(Items.RAIL, "I I|ISI|I I", 'I', i, 'S', s);
		r(Items.PISTON, "PPP|CIC|CRC", 'P', p, 'C', c, 'I', i, 'R', Items.REDSTONE);
		r(Items.BOWL, "P P| P ", 'P', p);
		r(Items.GLASS_BOTTLE, "G G| G ", 'G', Items.GLASS);
		// Werkzeuge und Rüstung
		Item d = Items.DIAMOND;
		r(Items.GOLDEN_PICKAXE, "GGG| S | S ", 'G', g, 'S', s);
		r(Items.DIAMOND_PICKAXE, "DDD| S | S ", 'D', d, 'S', s);
		r(Items.DIAMOND_AXE, "DD|DS| S", 'D', d, 'S', s);
		r(Items.DIAMOND_SHOVEL, "D|S|S", 'D', d, 'S', s);
		r(Items.DIAMOND_HOE, "DD| S| S", 'D', d, 'S', s);
		r(Items.IRON_HOE, "II| S| S", 'I', i, 'S', s);
		r(Items.STONE_SWORD, "C|C|S", 'C', c, 'S', s);
		r(Items.WOODEN_SWORD, "P|P|S", 'P', p, 'S', s);
		r(Items.DIAMOND_HELMET, "DDD|D D", 'D', d);
		r(Items.DIAMOND_CHESTPLATE, "D D|DDD|DDD", 'D', d);
		r(Items.DIAMOND_LEGGINGS, "DDD|D D|D D", 'D', d);
		r(Items.DIAMOND_BOOTS, "D D|D D", 'D', d);
		r(Items.GOLDEN_HELMET, "GGG|G G", 'G', g);
		r(Items.CROSSBOW, "SIS|THT| S ", 'S', s, 'I', i, 'T', Items.STRING, 'H', Items.TRIPWIRE_HOOK);
		r(Items.SPYGLASS, "A|C|C", 'A', Items.AMETHYST_SHARD, 'C', Items.COPPER_INGOT);
		r(Items.LEAD, "TT |TB |  T", 'T', Items.STRING, 'B', Items.SLIME_BALL);
		r(Items.MAP, "AAA|ACA|AAA", 'A', Items.PAPER, 'C', Items.COMPASS);
		// Redstone
		r(Items.TRIPWIRE_HOOK, "I|S|P", 'I', i, 'S', s, 'P', p);
		r(Items.LEVER, "S|C", 'S', s, 'C', c);
		r(Items.REDSTONE_TORCH, "R|S", 'R', Items.REDSTONE, 'S', s);
		r(Items.DISPENSER, "CCC|CBC|CRC", 'C', c, 'B', Items.BOW, 'R', Items.REDSTONE);
		r(Items.DROPPER, "CCC|C C|CRC", 'C', c, 'R', Items.REDSTONE);
		r(Items.OBSERVER, "CCC|RRQ|CCC", 'C', c, 'R', Items.REDSTONE, 'Q', Items.QUARTZ);
		r(Items.NOTE_BLOCK, "PPP|PRP|PPP", 'P', p, 'R', Items.REDSTONE);
		r(Items.REPEATER, "TRT|SSS", 'T', Items.REDSTONE_TORCH, 'R', Items.REDSTONE, 'S', Items.STONE);
		r(Items.COMPARATOR, " T |TQT|SSS", 'T', Items.REDSTONE_TORCH, 'Q', Items.QUARTZ, 'S', Items.STONE);
		r(Items.DAYLIGHT_DETECTOR, "GGG|QQQ|LLL", 'G', Items.GLASS, 'Q', Items.QUARTZ, 'L', Items.OAK_SLAB);
		r(Items.TARGET, " R |RHR| R ", 'R', Items.REDSTONE, 'H', Items.HAY_BLOCK);
		r(Items.POWERED_RAIL, "G G|GSG|GRG", 'G', g, 'S', s, 'R', Items.REDSTONE);
		r(Items.MINECART, "I I|III", 'I', i);
		// Arbeitsblöcke
		r(Items.BARREL, "PLP|P P|PLP", 'P', p, 'L', Items.OAK_SLAB);
		r(Items.SMOKER, " L |LFL| L ", 'L', Items.OAK_LOG, 'F', Items.FURNACE);
		r(Items.BLAST_FURNACE, "III|IFI|SSS", 'I', i, 'F', Items.FURNACE, 'S', Items.SMOOTH_STONE);
		r(Items.LOOM, "TT|PP", 'T', Items.STRING, 'P', p);
		r(Items.COMPOSTER, "L L|L L|LLL", 'L', Items.OAK_SLAB);
		r(Items.CARTOGRAPHY_TABLE, "AA|PP|PP", 'A', Items.PAPER, 'P', p);
		r(Items.FLETCHING_TABLE, "FF|PP|PP", 'F', Items.FLINT, 'P', p);
		r(Items.SMITHING_TABLE, "II|PP|PP", 'I', i, 'P', p);
		r(Items.GRINDSTONE, "SLS|P P", 'S', s, 'L', Items.STONE_SLAB, 'P', p);
		r(Items.STONECUTTER, " I |SSS", 'I', i, 'S', Items.STONE);
		r(Items.ENCHANTING_TABLE, " B |DOD|OOO", 'B', Items.BOOK, 'D', d, 'O', Items.OBSIDIAN);
		r(Items.BREWING_STAND, " B |CCC", 'B', Items.BLAZE_ROD, 'C', c);
		r(Items.BEACON, "GGG|GNG|OOO", 'G', Items.GLASS, 'N', Items.NETHER_STAR, 'O', Items.OBSIDIAN);
		r(Items.ENDER_CHEST, "OOO|OEO|OOO", 'O', Items.OBSIDIAN, 'E', Items.ENDER_EYE);
		// Deko und Blöcke
		r(Items.ARMOR_STAND, "SSS| S |SBS", 'S', s, 'B', Items.SMOOTH_STONE_SLAB);
		r(Items.ITEM_FRAME, "SSS|SLS|SSS", 'S', s, 'L', Items.LEATHER);
		r(Items.FLOWER_POT, "B B| B ", 'B', Items.BRICK);
		r(Items.GLASS_PANE, "GGG|GGG", 'G', Items.GLASS);
		r(Items.IRON_BARS, "III|III", 'I', i);
		r(Items.JACK_O_LANTERN, "K|T", 'K', Items.CARVED_PUMPKIN, 'T', Items.TORCH);
		r(Items.SOUL_TORCH, "K|S|O", 'K', Items.COAL, 'S', s, 'O', Items.SOUL_SAND);
		r(Items.SOUL_CAMPFIRE, " S |SOS|LLL", 'S', s, 'O', Items.SOUL_SAND, 'L', Items.OAK_LOG);
		r(Items.SCAFFOLDING, "BTB|B B|B B", 'B', Items.BAMBOO, 'T', Items.STRING);
		r(Items.CANDLE, "T|H", 'T', Items.STRING, 'H', Items.HONEYCOMB);
		r(Items.WHITE_BANNER, "WWW|WWW| S ", 'W', Items.WHITE_WOOL, 'S', s);
		r(Items.OAK_STAIRS, "P  |PP |PPP", 'P', p);
		r(Items.STONE_SLAB, "TTT", 'T', Items.STONE);
		r(Items.SANDSTONE, "SS|SS", 'S', Items.SAND);
		r(Items.BRICKS, "BB|BB", 'B', Items.BRICK);
		r(Items.SNOW_BLOCK, "SS|SS", 'S', Items.SNOWBALL);
		r(Items.HAY_BLOCK, "WWW|WWW|WWW", 'W', Items.WHEAT);
		r(Items.IRON_BLOCK, "III|III|III", 'I', i);
		r(Items.OAK_BOAT, "P P|PPP", 'P', p);
		r(Items.LIGHTNING_ROD, "C|C|C", 'C', Items.COPPER_INGOT);
		// Essen
		r(Items.PAPER, "SSS", 'S', Items.SUGAR_CANE);
		r(Items.GOLDEN_CARROT, "NNN|NCN|NNN", 'N', Items.GOLD_NUGGET, 'C', Items.CARROT);
		r(Items.GLISTERING_MELON_SLICE, "NNN|NMN|NNN", 'N', Items.GOLD_NUGGET, 'M', Items.MELON_SLICE);
		// weitere Werkzeuge und Rüstungen
		Item l = Items.LEATHER;
		r(Items.GOLDEN_AXE, "GG|GS| S", 'G', g, 'S', s);
		r(Items.GOLDEN_SHOVEL, "G|S|S", 'G', g, 'S', s);
		r(Items.GOLDEN_SWORD, "G|G|S", 'G', g, 'S', s);
		r(Items.GOLDEN_HOE, "GG| S| S", 'G', g, 'S', s);
		r(Items.GOLDEN_CHESTPLATE, "G G|GGG|GGG", 'G', g);
		r(Items.GOLDEN_LEGGINGS, "GGG|G G|G G", 'G', g);
		r(Items.GOLDEN_BOOTS, "G G|G G", 'G', g);
		r(Items.STONE_AXE, "CC|CS| S", 'C', c, 'S', s);
		r(Items.STONE_SHOVEL, "C|S|S", 'C', c, 'S', s);
		r(Items.STONE_HOE, "CC| S| S", 'C', c, 'S', s);
		r(Items.WOODEN_AXE, "PP|PS| S", 'P', p, 'S', s);
		r(Items.WOODEN_SHOVEL, "P|S|S", 'P', p, 'S', s);
		r(Items.WOODEN_HOE, "PP| S| S", 'P', p, 'S', s);
		r(Items.LEATHER_HELMET, "LLL|L L", 'L', l);
		r(Items.LEATHER_CHESTPLATE, "L L|LLL|LLL", 'L', l);
		r(Items.LEATHER_LEGGINGS, "LLL|L L|L L", 'L', l);
		r(Items.LEATHER_BOOTS, "L L|L L", 'L', l);
		r(Items.TURTLE_HELMET, "TTT|T T", 'T', Items.TURTLE_SCUTE);
		r(Items.BRUSH, "F|C|S", 'F', Items.FEATHER, 'C', Items.COPPER_INGOT, 'S', s);
		r(Items.RECOVERY_COMPASS, "EEE|ECE|EEE", 'E', Items.ECHO_SHARD, 'C', Items.COMPASS);
		r(Items.BUNDLE, "T|L", 'T', Items.STRING, 'L', l);
		r(Items.CARROT_ON_A_STICK, "F | C", 'F', Items.FISHING_ROD, 'C', Items.CARROT);
		r(Items.WARPED_FUNGUS_ON_A_STICK, "F | W", 'F', Items.FISHING_ROD, 'W', Items.WARPED_FUNGUS);
		// Loren und Schienen
		r(Items.CHEST_MINECART, "C|M", 'C', Items.CHEST, 'M', Items.MINECART);
		r(Items.HOPPER_MINECART, "H|M", 'H', Items.HOPPER, 'M', Items.MINECART);
		r(Items.TNT_MINECART, "T|M", 'T', Items.TNT, 'M', Items.MINECART);
		r(Items.FURNACE_MINECART, "F|M", 'F', Items.FURNACE, 'M', Items.MINECART);
		r(Items.DETECTOR_RAIL, "I I|IPI|IRI", 'I', i, 'P', Items.STONE_PRESSURE_PLATE, 'R', Items.REDSTONE);
		r(Items.ACTIVATOR_RAIL, "ISI|ITI|ISI", 'I', i, 'S', s, 'T', Items.REDSTONE_TORCH);
		// Redstone und Türen
		r(Items.STONE_PRESSURE_PLATE, "TT", 'T', Items.STONE);
		r(Items.OAK_PRESSURE_PLATE, "PP", 'P', p);
		r(Items.HEAVY_WEIGHTED_PRESSURE_PLATE, "II", 'I', i);
		r(Items.LIGHT_WEIGHTED_PRESSURE_PLATE, "GG", 'G', g);
		r(Items.REDSTONE_LAMP, " R |RGR| R ", 'R', Items.REDSTONE, 'G', Items.GLOWSTONE);
		r(Items.CRAFTER, "III|ITI|RDR", 'I', i, 'T', Items.CRAFTING_TABLE, 'R', Items.REDSTONE, 'D', Items.DROPPER);
		r(Items.OAK_FENCE_GATE, "SPS|SPS", 'S', s, 'P', p);
		r(Items.OAK_TRAPDOOR, "PPP|PPP", 'P', p);
		r(Items.IRON_TRAPDOOR, "II|II", 'I', i);
		r(Items.IRON_DOOR, "II|II|II", 'I', i);
		r(Items.OAK_SIGN, "PPP|PPP| S ", 'P', p, 'S', s);
		// besondere Blöcke
		r(Items.LECTERN, "LLL| B | L ", 'L', Items.OAK_SLAB, 'B', Items.BOOKSHELF);
		r(Items.CHISELED_BOOKSHELF, "PPP|LLL|PPP", 'P', p, 'L', Items.OAK_SLAB);
		r(Items.END_CRYSTAL, "GGG|GEG|GTG", 'G', Items.GLASS, 'E', Items.ENDER_EYE, 'T', Items.GHAST_TEAR);
		r(Items.RESPAWN_ANCHOR, "OOO|GGG|OOO", 'O', Items.CRYING_OBSIDIAN, 'G', Items.GLOWSTONE);
		r(Items.CONDUIT, "NNN|NHN|NNN", 'N', Items.NAUTILUS_SHELL, 'H', Items.HEART_OF_THE_SEA);
		r(Items.BEEHIVE, "PPP|HHH|PPP", 'P', p, 'H', Items.HONEYCOMB);
		r(Items.SOUL_LANTERN, "NNN|NTN|NNN", 'N', Items.IRON_NUGGET, 'T', Items.SOUL_TORCH);
		r(Items.COBBLESTONE_WALL, "CCC|CCC", 'C', c);
		r(Items.SNOW, "SSS", 'S', Items.SNOW_BLOCK);
		// Blöcke aus 4 oder 9 Teilen
		r(Items.GLOWSTONE, "GG|GG", 'G', Items.GLOWSTONE_DUST);
		r(Items.QUARTZ_BLOCK, "QQ|QQ", 'Q', Items.QUARTZ);
		r(Items.CLAY, "CC|CC", 'C', Items.CLAY_BALL);
		r(Items.HONEY_BLOCK, "HH|HH", 'H', Items.HONEY_BOTTLE);
		r(Items.MUD_BRICKS, "MM|MM", 'M', Items.PACKED_MUD);
		r(Items.SLIME_BLOCK, "SSS|SSS|SSS", 'S', Items.SLIME_BALL);
		r(Items.DRIED_KELP_BLOCK, "KKK|KKK|KKK", 'K', Items.DRIED_KELP);
		r(Items.BONE_BLOCK, "BBB|BBB|BBB", 'B', Items.BONE_MEAL);
		r(Items.COAL_BLOCK, "KKK|KKK|KKK", 'K', Items.COAL);
		r(Items.GOLD_BLOCK, "GGG|GGG|GGG", 'G', g);
		r(Items.DIAMOND_BLOCK, "DDD|DDD|DDD", 'D', d);
		r(Items.EMERALD_BLOCK, "EEE|EEE|EEE", 'E', Items.EMERALD);
		r(Items.LAPIS_BLOCK, "LLL|LLL|LLL", 'L', Items.LAPIS_LAZULI);
		r(Items.REDSTONE_BLOCK, "RRR|RRR|RRR", 'R', Items.REDSTONE);
		r(Items.PACKED_ICE, "III|III|III", 'I', Items.ICE);
		r(Items.BLUE_ICE, "III|III|III", 'I', Items.PACKED_ICE);
	}

	private static final int ROUND_MS = 90_000, BONUS_MS = 5_000;

	private final Random random = new Random();
	private final Item[] grid = new Item[9];
	private final List<Item> palette = new ArrayList<>();
	private Recipe current;
	private Item selected;
	private long endAt;
	private int cell, flash;
	/** Aufgegeben: bis hierhin wird die Lösung gezeigt, danach kommt das nächste Rezept (ohne Punkt). */
	private long revealUntil;
	private static final long REVEAL_MS = 3_000L;
	private final Set<Integer> recent = new LinkedHashSet<>();

	CraftScreen(Screen parent) {
		super(parent, "craft");
		reset();
	}

	@Override
	protected int[] fieldSize(int maxW, int maxH) {
		cell = Math.max(20, Math.min(26, Math.min(maxW / 12, maxH / 8)));
		return new int[]{cell * 12, cell * 8};
	}

	@Override
	protected void reset() {
		recent.clear();
		next();
		endAt = 0;
	}

	@Override
	protected void begin() {
		if (!started) {
			endAt = System.currentTimeMillis() + ROUND_MS;
		}
		super.begin();
	}

	private void next() {
		revealUntil = 0;
		int idx;
		do {
			idx = random.nextInt(RECIPES.size());
		} while (recent.contains(idx));
		recent.add(idx);
		if (recent.size() > 12) {
			recent.remove(recent.iterator().next());
		}
		current = RECIPES.get(idx);
		java.util.Arrays.fill(grid, null);
		selected = null;
		// Zutaten des Rezepts plus ein paar falsche, gemischt
		Set<Item> set = new LinkedHashSet<>(current.key().values());
		List<Item> all = new ArrayList<>();
		for (Recipe r : RECIPES) {
			all.addAll(r.key().values());
		}
		Collections.shuffle(all, random);
		for (Item it : all) {
			if (set.size() >= 8) {
				break;
			}
			set.add(it);
		}
		palette.clear();
		palette.addAll(set);
		Collections.shuffle(palette, random);
	}

	@Override
	protected void step() {
		if (flash > 0) {
			flash--;
		}
		if (revealUntil > 0 && System.currentTimeMillis() >= revealUntil) {
			next();
		}
		if (System.currentTimeMillis() >= endAt) {
			gameOver();
		}
	}

	@Override
	protected String scoreText() {
		long left = started ? Math.max(0, endAt - System.currentTimeMillis()) : ROUND_MS;
		return Component.translatable("loothub.lh.mg.craft.score", Fmt.whole(score), left / 1000, Fmt.whole(best(game))).getString();
	}

	/** Liegt das Rezept im Raster (verschoben und/oder gespiegelt)? */
	private boolean matches() {
		for (boolean mirror : new boolean[]{false, true}) {
			int h = current.rows().length, w = 0;
			for (String row : current.rows()) {
				w = Math.max(w, row.length());
			}
			for (int oy = 0; oy + h <= 3; oy++) {
				for (int ox = 0; ox + w <= 3; ox++) {
					if (fits(ox, oy, w, h, mirror)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private boolean fits(int ox, int oy, int w, int h, boolean mirror) {
		for (int y = 0; y < 3; y++) {
			for (int x = 0; x < 3; x++) {
				Item want = null;
				int rx = x - ox, ry = y - oy;
				if (rx >= 0 && ry >= 0 && rx < w && ry < h) {
					String row = current.rows()[ry];
					int cx = mirror ? w - 1 - rx : rx;
					char ch = cx < row.length() ? row.charAt(cx) : ' ';
					want = ch == ' ' ? null : current.key().get(ch);
				}
				if (want != grid[y * 3 + x]) {
					return false;
				}
			}
		}
		return true;
	}

	// Layout: links das Ziel, Mitte das 3×3-Raster, unten die Zutaten
	private int gx() {
		return fx + cell * 4;
	}

	private int gy() {
		return fy + cell;
	}

	private int px(int i) {
		return fx + (fw - palette.size() * (cell + 4)) / 2 + i * (cell + 4);
	}

	private int py() {
		return fy + fh - cell - 8;
	}

	/** Knopf „Aufgeben“ unter dem Namen des Ziels: {x, y, Breite, Höhe}. */
	private int[] giveUpBox() {
		String label = Component.translatable("loothub.lh.mg.craft.giveup").getString();
		int w = font.width(label) + 10, h = 14;
		int cx = fx + cell + cell / 2;
		return new int[]{cx - w / 2, gy() + cell * 2 + 20, w, h};
	}

	/** Lösung ins Raster legen (oben links ausgerichtet). */
	private void showSolution() {
		java.util.Arrays.fill(grid, null);
		String[] rows = current.rows();
		for (int y = 0; y < rows.length && y < 3; y++) {
			for (int x = 0; x < rows[y].length() && x < 3; x++) {
				char ch = rows[y].charAt(x);
				grid[y * 3 + x] = ch == ' ' ? null : current.key().get(ch);
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
		if (over) {
			return super.mouseClicked(e, doubleClick);
		}
		double mx = e.x(), my = e.y();
		int[] b = giveUpBox();
		if (revealUntil == 0 && mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
			begin();
			showSolution();
			selected = null;
			revealUntil = System.currentTimeMillis() + REVEAL_MS;
			if (minecraft != null && minecraft.player != null) {
				minecraft.player.playSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.4F, 0.8F);
			}
			return true;
		}
		if (revealUntil > 0) {
			return true; // Lösung wird gerade gezeigt
		}
		for (int i = 0; i < palette.size(); i++) {
			if (mx >= px(i) && mx < px(i) + cell && my >= py() && my < py() + cell) {
				selected = palette.get(i);
				begin();
				click(1.4F);
				return true;
			}
		}
		int cx = (int) Math.floor((mx - gx()) / cell), cy = (int) Math.floor((my - gy()) / cell);
		if (mx >= gx() && my >= gy() && cx < 3 && cy < 3) {
			begin();
			int idx = cy * 3 + cx;
			grid[idx] = e.button() == 1 ? null : selected;
			click(e.button() == 1 ? 0.8F : 1.0F);
			if (matches()) {
				score++;
				flash = 10;
				endAt += BONUS_MS;
				if (minecraft != null && minecraft.player != null) {
					minecraft.player.playSound(SoundEvents.PLAYER_LEVELUP, 0.4F, 1.6F);
				}
				next();
			}
			return true;
		}
		return super.mouseClicked(e, doubleClick);
	}

	private void click(float pitch) {
		if (minecraft != null && minecraft.player != null) {
			minecraft.player.playSound(SoundEvents.WOOD_PLACE, 0.3F, pitch);
		}
	}

	@Override
	protected void drawField(GuiGraphics g, float partial) {
		// Werkbank-Holz (Ludo) als Untergrund
		for (int x = 0; x < fw; x += 128) {
			for (int y = 0; y < fh; y += 128) {
				g.blit(RenderPipelines.GUI_TEXTURED, tex("mg_wood"), fx + x, fy + y, 0f, 0f, 128, 128, 128, 128, 128, 128);
			}
		}
		g.fill(fx, fy, fx + fw, fy + fh, flash > 0 ? 0x4055E06A : 0x50000000);
		// Ziel
		int tx = fx + cell, ty = gy() + cell - 4;
		g.fill(tx - 4, ty - 4, tx + cell + 4, ty + cell + 4, 0xFF8B8B8B);
		g.fill(tx - 3, ty - 3, tx + cell + 3, ty + cell + 3, 0xFF373737);
		renderBig(g, new ItemStack(current.result()), tx, ty, cell);
		Component name = new ItemStack(current.result()).getHoverName();
		int nw = font.width(name);
		g.drawString(font, name, tx + cell / 2 - nw / 2, ty + cell + 8, 0xFFFFFFFF, true);
		// Aufgeben
		int[] b = giveUpBox();
		boolean hover = revealUntil == 0 && lastMouseX >= b[0] && lastMouseX < b[0] + b[2] && lastMouseY >= b[1]
				&& lastMouseY < b[1] + b[3];
		int edge = revealUntil > 0 ? 0xFF5A5A5A : hover ? 0xFFE23B3B : 0xFF8B8B8B;
		g.fill(b[0] - 1, b[1] - 1, b[0] + b[2] + 1, b[1] + b[3] + 1, edge);
		g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], 0xFF373737);
		String gl = Component.translatable("loothub.lh.mg.craft.giveup").getString();
		g.drawString(font, gl, b[0] + (b[2] - font.width(gl)) / 2, b[1] + 3, revealUntil > 0 ? 0xFF8A8A8A : 0xFFFFFFFF, true);
		g.drawString(font, "→", gx() - cell + 4, gy() + cell + cell / 2 - 4, 0xFFF2C14E, true);
		// Raster
		for (int i = 0; i < 9; i++) {
			int x = gx() + (i % 3) * cell, y = gy() + (i / 3) * cell;
			g.fill(x, y, x + cell, y + cell, 0xFF8B8B8B);
			g.fill(x + 1, y + 1, x + cell - 1, y + cell - 1, 0xFF373737);
			if (revealUntil > 0) {
				g.fill(x + 1, y + 1, x + cell - 1, y + cell - 1, 0x60E23B3B); // Lösung (aufgegeben)
			}
			if (grid[i] != null) {
				g.renderItem(new ItemStack(grid[i]), x + (cell - 16) / 2, y + (cell - 16) / 2);
			}
		}
		// Zutaten
		for (int i = 0; i < palette.size(); i++) {
			int x = px(i), y = py();
			boolean sel = palette.get(i) == selected;
			g.fill(x - 1, y - 1, x + cell + 1, y + cell + 1, sel ? 0xFFF2C14E : 0xFF8B8B8B);
			g.fill(x, y, x + cell, y + cell, 0xFF373737);
			g.renderItem(new ItemStack(palette.get(i)), x + (cell - 16) / 2, y + (cell - 16) / 2);
		}
	}

	private int lastMouseX, lastMouseY;

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		lastMouseX = mouseX;
		lastMouseY = mouseY;
		super.render(g, mouseX, mouseY, delta);
	}

	private static void renderBig(GuiGraphics g, ItemStack stack, int x, int y, int size) {
		float s = size / 16f;
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(s, s);
		g.renderItem(stack, 0, 0);
		g.pose().popMatrix();
	}

	static {
		// Gegenstände ohne Rezept-Zutat-Paar wären unlösbar – zur Sicherheit prüfen
		for (Recipe rc : RECIPES) {
			for (String row : rc.rows()) {
				for (char ch : row.toCharArray()) {
					if (ch != ' ' && !rc.key().containsKey(ch)) {
						throw new IllegalStateException("Rezept ohne Zutat: " + rc.result());
					}
				}
			}
		}
	}
}
