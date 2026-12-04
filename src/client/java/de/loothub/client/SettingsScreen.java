package de.loothub.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import de.loothub.client.jobs.JobTracker;
import de.loothub.client.jobs.JobWidget;
import de.loothub.client.jobs.JobWidgetEditScreen;
import de.loothub.client.jobs.WidgetConfig;

/**
 * Seite „Einstellungen“ (auch über {@code /loothub}): oben Version und Update-Stand, darunter Karten mit
 * Schalter links und Beschreibung rechts – Auto-Update, Preise im Tooltip, Statistik und Job-Widget.
 */
public class SettingsScreen extends LoothubScreen {
	private static final int CARD = 0xE01C1315;
	private static final int CARD_EDGE = 0xFF3A1F23;
	private static final int TRACK_OFF = 0xFF3A2A2C;
	private static final int GREEN = 0xFF5BD68A;
	private static final int GOLD = 0xFFFFC040;
	private static final int GAP = 6;

	/** Ein Schalter auf einer Karte. */
	private record Toggle(int x, int y, BooleanSupplier get, Consumer<Boolean> set) {
		static final int W = 30;
		static final int H = 12;

		boolean contains(double mx, double my) {
			return mx >= x && mx < x + W && my >= y && my < y + H;
		}
	}

	/**
	 * Eine Karte: Titel + optionaler Schalter links, Beschreibung rechts. {@code compact}: einfache Zeile (Titel links,
	 * Beschreibung einzeilig in der Mitte, ganze Beschreibung als Tooltip, Schalter rechts).
	 */
	private record Card(int y, int h, String titleKey, String descKey, Toggle toggle, boolean compact) {
		int gap() {
			return compact ? ROW_GAP : GAP;
		}
	}

	/** Aufklappbare Gruppe: Kopfzeile bei {@code y}; {@code toggles} = Schalter darin (für „3 von 5 an“). */
	private record Group(int y, String key, boolean open, List<BooleanSupplier> toggles) {
	}

	/** Höhe einer kompakten Zeile und Abstand dazwischen; Höhe der Gruppen-Kopfzeile. */
	private static final int ROW_H = 22, ROW_GAP = 2, HEADER_H = 18;
	/** Gruppen, die der Spieler gegenüber der Grundeinstellung auf- oder zugeklappt hat (gilt bis zum Neustart). */
	private static final java.util.Set<String> FLIPPED = new java.util.HashSet<>();

	/** Kästchen für eine Zeile des Job-Widgets. */
	private record Check(int x, int y, int w, String label, BooleanSupplier get, Consumer<Boolean> set) {
		boolean contains(double mx, double my) {
			return mx >= x && mx < x + w && my >= y - 1 && my < y + 10;
		}
	}

	private final List<Card> cards = new ArrayList<>();
	/** Abschnitts-Überschriften: {y} und Schlüssel (bei der Suche ausgeblendet). */
	private final List<Object[]> sections = new ArrayList<>();
	/** Gruppen nach dem Aufbau (mit Zustand und Schaltern). */
	private final List<Group> groups = new ArrayList<>();
	private final List<Check> checks = new ArrayList<>();
	private final List<net.minecraft.client.gui.components.AbstractWidget> buttons = new ArrayList<>();
	/** Scroll-Position bleibt beim Neuaufbau (Fenstergröße, Scrollen) erhalten. */
	private static int scroll;
	private int contentH;
	private boolean needsRebuild;
	private int rowsLabelY;
	/** Position der kleinen Farbfelder auf den drei Farbknöpfen. */
	private final int[][] colorSwatches = new int[3][];
	private int[] invHudSwatch;
	private int musicCardY;
	private Button resetButton;
	private long resetFeedbackUntil;
	private int versionY;
	private int labelW;

	/** Reiter der Einstellungen. */
	private enum Tab {
		GENERAL("loothub.settings.tab.general"),
		LOOK("loothub.settings.tab.look"),
		PACK("loothub.settings.tab.pack"),
		CHAT("loothub.settings.tab.chat"),
		INVENTORY("loothub.settings.tab.inventory"),
		JOBS("loothub.settings.tab.jobs"),
		EXTRAS("loothub.settings.tab.extras");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	/** Suche über alle Einstellungen: Treffer (Reiter, Karte, Abstand zum Anfang des Reiters). */
	private record Result(Tab tab, String titleKey, String descKey, int offset) {
	}

	private static final int SEARCH_W = 110;
	private static String query = "";
	private static boolean searchFocused;
	private List<Result> index;
	private boolean indexing;
	private net.minecraft.client.gui.components.EditBox searchBox;

	private static final int TAB_H = 22;
	private static Tab tab = Tab.GENERAL;
	/** Gruppen des Inventar-Reiters. */
	private static final String[] INV_SUBS = {"loothub.settings.inv.sub.menus", "loothub.settings.inv.sub.tools",
			"loothub.settings.inv.sub.display", "loothub.settings.inv.sub.quick"};
	/** Oberkante des scrollbaren Bereichs (unter den Reitern). */
	private int top;

	public SettingsScreen() {
		super(Page.SETTINGS);
		home = true; // beim Öffnen immer die Übersicht
		scroll = 0;
	}

	@Override
	protected void initPage() {
		pickButton = null;
		cards.clear();
		checks.clear();
		sections.clear();
		groups.clear();
		buttons.clear();
		WidgetConfig c = WidgetConfig.get();
		labelW = Math.min(130, cw / 3);
		colorSwatches[0] = colorSwatches[1] = colorSwatches[2] = null;
		invHudSwatch = null;

		// Einmal alle Reiter durchgehen und die Karten für die Suche merken
		if (index == null && !indexing) {
			indexing = true;
			Tab saved = tab;
			int savedScroll = scroll;
			List<Result> idx = new ArrayList<>();
			for (Tab t : Tab.values()) {
				tab = t;
				scroll = 0;
				rebuildWidgets();
				int on = 0, all = 0;
				boolean fresh = false;
				for (Card cd : cards) {
					idx.add(new Result(t, cd.titleKey(), cd.descKey(), cd.y() - top));
					if (cd.toggle() != null) {
						all++;
						on += cd.toggle().get().getAsBoolean() ? 1 : 0;
					}
					fresh |= isNew(cd.titleKey());
				}
				TAB_ON[t.ordinal()] = on;
				TAB_ALL[t.ordinal()] = all;
				TAB_NEW[t.ordinal()] = fresh;
			}
			tab = saved;
			scroll = savedScroll;
			needsRebuild = false;
			index = idx;
			indexing = false;
			rebuildWidgets();
			return;
		}

		// Reiter oben (fest, scrollt nicht mit), rechts daneben die Suche
		int tabX = cl;
		int searchW = Math.min(SEARCH_W, cw / 4);
		int tabW = (cw - searchW - 24 - (Tab.values().length - 1) * 3) / Tab.values().length;
		// ★: nur Lieblings-Einstellungen zeigen
		Button favB = Button.builder(Component.literal(favOnly ? "★" : "☆").withStyle(favOnly ? ChatFormatting.GOLD : ChatFormatting.GRAY), b -> {
			favOnly = !favOnly;
			scroll = 0;
			rebuildWidgets();
		}).bounds(cr - searchW - 20, ct, 16, 16).tooltip(net.minecraft.client.gui.components.Tooltip.create(
				Component.translatable(WidgetConfig.get().settingsFavs.isEmpty() ? "loothub.settings.fav.empty" : "loothub.settings.fav.filter"))).build();
		addRenderableWidget(favB);
		searchBox = new net.minecraft.client.gui.components.EditBox(font, cr - searchW, ct, searchW, 16,
				Component.translatable("loothub.settings.search"));
		searchBox.setMaxLength(40);
		searchBox.setHint(Component.translatable("loothub.settings.search").withStyle(ChatFormatting.DARK_GRAY));
		searchBox.setValue(query);
		searchBox.setResponder(v -> {
			if (!v.equals(query)) {
				query = v;
				searchFocused = true;
				scroll = 0;
				needsRebuild = true; // im nächsten Tick neu aufbauen (nicht mitten in der Eingabe)
			}
		});
		addRenderableWidget(searchBox);
		if (searchFocused) {
			setFocused(searchBox);
		}
		// Bei der Suche: Reiter ohne Treffer überspringen
		if (searching() && matchCount(tab) == 0) {
			for (Tab t : Tab.values()) {
				if (matchCount(t) > 0) {
					tab = t;
					scroll = 0;
					break;
				}
			}
		}
		tiles.clear();
		chipList.clear();
		boolean showHome = home && !searching() && !indexing;
		if (searching()) {
			// Suche/Favoriten: Reiter mit Trefferzahl wie bisher
			for (Tab t : Tab.values()) {
				int n = searching() ? matchCount(t) : -1;
				Component label = n < 0 ? Component.translatable(t.key)
						: Component.translatable(t.key).append(Component.literal(" (" + n + ")").withStyle(n > 0 ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
				Button tb = Button.builder(label, b -> {
					tab = t;
					scroll = 0;
					rebuildWidgets();
				}).bounds(tabX, ct, tabW, 16).build();
				tb.active = t != tab && n != 0;
				addRenderableWidget(tb);
				tabX += tabW + 3;
			}
		} else if (!showHome && !indexing) {
			// Kategorie: zurück zur Übersicht
			addRenderableWidget(Button.builder(Component.translatable("loothub.settings.home.back"), b -> goHome())
					.bounds(cl, ct, 74, 16).build());
		}
		if (showHome) {
			// Startseite: Kacheln je Kategorie (+ Favoriten)
			int cols = cw >= 330 ? 3 : 2;
			int tw = (cw - (cols - 1) * 6) / cols, th = 40;
			int ty0 = ct + TAB_H;
			Tab[] all = Tab.values();
			for (int i = 0; i <= all.length; i++) {
				int x = cl + (i % cols) * (tw + 6), y = ty0 + (i / cols) * (th + 6);
				if (y + th > cb) {
					break;
				}
				final Tab t = i < all.length ? all[i] : null;
				Button tb = Button.builder(t != null ? Component.translatable(t.key) : Component.translatable("loothub.settings.home.favs"), b -> {
					if (t == null) {
						favOnly = true;
					} else {
						tab = t;
					}
					home = false;
					scroll = 0;
					rebuildWidgets();
				}).bounds(x, y, tw, th).build();
				addRenderableWidget(tb);
				tiles.add(new Tile(tb, t));
			}
			top = cb; // keine Liste darunter
			contentH = 0;
			return;
		}
		top = ct + TAB_H + (searching() || indexing ? 0 : 20); // in einer Kategorie: Zeile mit Sprungmarken
		int y = top - scroll;
		int contentStart = y;

		switch (tab) {
			case GENERAL -> {
				// Versionsblock
				versionY = y;
				int bw = 100;
				buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.update_now"), b -> Updater.checkAgain())
						.bounds(cr - 8 - bw, versionY + 24, bw, 16).build()));
				int ww = 150;
				buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.welcome.open"),
						b -> minecraft.setScreen(new de.loothub.client.WelcomeScreen(this)))
						.bounds(cr - 8 - bw - 4 - ww, versionY + 24, ww, 16).build()));
				y = versionY + 50;
				y = section(y, "loothub.settings.section.general");
				// Sprache von Loothub (Dropdown)
				{
					int lY = y;
					int lDescX = cl + labelW + 12;
					int lW = Math.min(200, cr - 8 - lDescX);
					buttons.add(addRenderableWidget(Button.builder(languageLabel(), b -> openPicker(b,
							new String[]{"auto", "de_de", "en_us"}, "loothub.settings.language.", v -> {
								WidgetConfig.get().loothubLanguage = v;
								WidgetConfig.get().save();
								LoothubLanguage.tick();
								rebuildWidgets();
							})).bounds(lDescX, lY + 20, lW, 16).build()));
					y = cardNoToggle(lY, 40, "loothub.settings.language", "loothub.settings.language.tooltip");
				}
				y = card(y, 40, "loothub.settings.update_check", "loothub.settings.update_check.tooltip",
						() -> c.updateCheck, v -> c.updateCheck = v);
				{
					int hY = y;
					int hDescX = cl + labelW + 12;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.hud_layout.open"),
							b -> minecraft.setScreen(new HudLayoutScreen(this)))
							.bounds(hDescX, hY + 24, Math.min(160, cr - 8 - hDescX), 16).build()));
					y = cardNoToggle(hY, 46, "loothub.settings.hud_layout", "loothub.settings.hud_layout.tooltip");
				}
				y = card(y, 40, "loothub.settings.stats", "loothub.settings.stats.tooltip",
						() -> c.statsEnabled, v -> c.statsEnabled = v);
				y = card(y, 40, "loothub.settings.itemdex", "loothub.settings.itemdex.tooltip",
						() -> c.itemdexEnabled, v -> c.itemdexEnabled = v);
				y = section(y, "loothub.settings.section.everyday");
				y = card(y, 40, "loothub.settings.timers", "loothub.settings.timers.tooltip",
						() -> c.timersEnabled, v -> c.timersEnabled = v);
				y = card(y, 40, "loothub.settings.food_hud", "loothub.settings.food_hud.tooltip",
						() -> c.foodHud, v -> c.foodHud = v);
				y = card(y, 40, "loothub.settings.villager_trade", "loothub.settings.villager_trade.tooltip",
						() -> c.villagerTrade, v -> c.villagerTrade = v);
				y = card(y, 40, "loothub.settings.market_overlay", "loothub.settings.market_overlay.tooltip",
						() -> c.marketOverlay, v -> c.marketOverlay = v);
				y = card(y, 40, "loothub.settings.afk_warn", "loothub.settings.afk_warn.tooltip",
						() -> c.afkWarn, v -> c.afkWarn = v);
				y = section(y, "loothub.settings.tab.sounds");
				y = sounds(y, c);
			}
			case LOOK -> {
				y = section(y, "loothub.settings.section.world");
				// Farbschema und Deckkraft
				{
					int thY = y;
					int tDescX = cl + labelW + 12;
					int tW = Math.min(300, cr - 8 - tDescX);
					// Drei Farbknöpfe: innen, außen, pulsieren – je ein Farbwähler
					int third = (tW - 8) / 3;
					String[] keys = {"inner", "outer", "pulse"};
					for (int i = 0; i < 3; i++) {
						String key = keys[i];
						buttons.add(addRenderableWidget(Button.builder(
										Component.translatable("loothub.settings.theme." + key), b -> {
											int current = switch (key) {
												case "inner" -> Theme.inner();
												case "outer" -> Theme.outer();
												default -> Theme.pulse();
											};
											minecraft.setScreen(new ColorPickerScreen(this,
													Component.translatable("loothub.settings.theme." + key + ".title"), current, rgb -> {
												switch (key) {
													case "inner" -> c.colorInner = rgb;
													case "outer" -> c.colorOuter = rgb;
													default -> c.colorPulse = rgb;
												}
												c.save();
												Theme.applyColors();
												if (key.equals("inner")) {
													Theme.applyPack();
												}
											}));
										})
								.bounds(tDescX + i * (third + 4), thY + 18, third, 16).build()));
						colorSwatches[i] = new int[]{tDescX + i * (third + 4) + third - 12, thY + 22};
			}
					buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
							tDescX, thY + 38, tW, 16, Component.empty(), (c.backgroundOpacity - 0.1) / 0.9) {
						{
							updateMessage();
						}

						@Override
						protected void updateMessage() {
							setMessage(Component.translatable("loothub.settings.theme.opacity", (int) Math.round((0.1 + value * 0.9) * 100)));
						}

						@Override
						protected void applyValue() {
							c.backgroundOpacity = 0.1 + value * 0.9;
						}
					}));
					y = cardNoToggle(thY, 60, "loothub.settings.theme", "loothub.settings.theme.tooltip");
				}
				y = card(y, 40, "loothub.settings.crown", "loothub.settings.crown.tooltip",
						() -> c.loothubCrown, v -> c.loothubCrown = v);
				y = card(y, 40, "loothub.settings.menu_skin", "loothub.settings.menu_skin.tooltip",
						() -> c.menuSkin, v -> {
							c.menuSkin = v;
							de.loothub.client.Theme.applyColors();
							minecraft.execute(() -> rebuildWidgets());
						});
				// Menü-Thema (Dropdown)
				{
					int mY = y;
					int mDescX = cl + labelW + 12;
					int mW = Math.min(200, cr - 8 - mDescX);
					String cur = c.menuTheme == null || c.menuTheme.isEmpty() ? "dark" : c.menuTheme;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.menu_theme." + cur).append(" ▾"),
							b -> openPicker(b, new String[]{"dark", "wood", "ice", "nether", "end", "modern"}, "loothub.settings.menu_theme.", v -> {
								WidgetConfig.get().menuTheme = v.equals("dark") ? "" : v;
								if (v.equals("modern")) {
									WidgetConfig.get().menuSkin = true; // Modern wird über das verzierte Menü gezeichnet
								}
								WidgetConfig.get().save();
								de.loothub.client.Theme.applyColors();
								rebuildWidgets();
							})).bounds(mDescX, mY + 20, mW, 16).build()));
					y = cardNoToggle(mY, 40, "loothub.settings.menu_theme", "loothub.settings.menu_theme.tooltip");
				}
				y = card(y, 40, "loothub.settings.progress", "loothub.settings.progress.tooltip",
						() -> c.progress, v -> c.progress = v);
				y = card(y, 40, "loothub.settings.progress_titles", "loothub.settings.progress_titles.tooltip",
						() -> c.progressTitles, v -> c.progressTitles = v);
				y = card(y, 40, "loothub.settings.connected_textures", "loothub.settings.connected_textures.tooltip",
						() -> c.connectedTextures, v -> {
							c.connectedTextures = v;
							de.loothub.client.quick.ConnectedTextures.refresh();
						});
				{
					// Block-Info: an/aus, Werkzeug/Preis einzeln, Größe; verschieben im Chat
					int liY = y;
					int lDescX = cl + labelW + 12;
					int lW = Math.min(300, cr - 8 - lDescX);
					int third = (lW - 12) / 4;
					buttons.add(addRenderableWidget(Button.builder(lookLabel("tool", c.lookInfoTool), b -> {
						c.lookInfoTool = !c.lookInfoTool;
						b.setMessage(lookLabel("tool", c.lookInfoTool));
					}).bounds(lDescX, liY + 38, third, 16).build()));
					buttons.add(addRenderableWidget(Button.builder(lookLabel("price", c.lookInfoPrice), b -> {
						c.lookInfoPrice = !c.lookInfoPrice;
						b.setMessage(lookLabel("price", c.lookInfoPrice));
					}).bounds(lDescX + third + 4, liY + 38, third, 16).build()));
					buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
							lDescX + 2 * (third + 4), liY + 38, third, 16, Component.empty(), (c.lookInfoScale - 0.5) / 1.5) {
						{
							updateMessage();
						}

						@Override
						protected void updateMessage() {
							setMessage(Component.translatable("loothub.settings.look_info.size", (int) Math.round((0.5 + value * 1.5) * 100)));
						}

						@Override
						protected void applyValue() {
							c.lookInfoScale = (float) (0.5 + value * 1.5);
						}
					}));
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.look_info.move"),
							b -> minecraft.setScreen(new de.loothub.client.quick.LookInfoEditScreen(this)))
							.bounds(lDescX + 3 * (third + 4), liY + 38, third, 16).build()));
					buttons.add(addRenderableWidget(Button.builder(lookLabel("contents", c.lookInfoContents), b -> {
						c.lookInfoContents = !c.lookInfoContents;
						b.setMessage(lookLabel("contents", c.lookInfoContents));
					}).bounds(lDescX, liY + 58, 2 * third + 4, 16).build()));
					y = card(liY, 80, "loothub.settings.look_info", "loothub.settings.look_info.tooltip",
							() -> c.lookInfo, v -> c.lookInfo = v);
				}
				y = section(y, "loothub.settings.section.players");
				y = card(y, 40, "loothub.settings.hide_head", "loothub.settings.hide_head.tooltip",
						() -> c.hideOwnHeadItem, v -> c.hideOwnHeadItem = v);
				y = card(y, 40, "loothub.settings.hide_cape", "loothub.settings.hide_cape.tooltip",
						() -> c.hideOwnCape, v -> c.hideOwnCape = v);
				y = card(y, 40, "loothub.settings.fly_pose", "loothub.settings.fly_pose.tooltip",
						() -> c.flyPose, v -> c.flyPose = v);
				y = card(y, 40, "loothub.settings.hide_offhand", "loothub.settings.hide_offhand.tooltip",
						() -> c.hideOffhandBackpack, v -> c.hideOffhandBackpack = v);
				y = card(y, 40, "loothub.settings.afk_view", "loothub.settings.afk_view.tooltip",
						() -> c.afkView, v -> c.afkView = v);
			}
			case PACK -> {
				y = card(y, 40, "loothub.settings.inventory_design", "loothub.settings.inventory_design.tooltip",
						() -> c.inventoryDesign, v -> {
							c.inventoryDesign = v;
							Theme.setPackActive(v);
						});
				y = card(y, 40, "loothub.settings.inventory_anim", "loothub.settings.inventory_anim.tooltip",
						() -> c.inventoryAnim, v -> c.inventoryAnim = v);
				y = card(y, 40, "loothub.settings.pulse", "loothub.settings.pulse.tooltip",
						() -> c.pulseBorders, v -> c.pulseBorders = v);
				// Leuchtende Erze: an/aus + Stärke + Reichweite
				int oreY = y;
				int oDescX = cl + labelW + 12;
				int oW = Math.min(300, cr - 8 - oDescX);
				int half = (oW - 4) / 2;
				buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
						oDescX, oreY + 38, half, 16, Component.empty(), c.oreGlowStrength / 100.0) {
					{
						updateMessage();
					}

					@Override
					protected void updateMessage() {
						setMessage(Component.translatable("loothub.settings.ore_glow.strength", (int) Math.round(value * 100)));
					}

					@Override
					protected void applyValue() {
						c.oreGlowStrength = (int) Math.round(value * 100);
					}
				}));
				buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
						oDescX + half + 4, oreY + 38, half, 16, Component.empty(), (c.oreGlowRange - 4) / 28.0) {
					{
						updateMessage();
					}

					@Override
					protected void updateMessage() {
						setMessage(Component.translatable("loothub.settings.ore_glow.range", 4 + (int) Math.round(value * 28)));
					}

					@Override
					protected void applyValue() {
						c.oreGlowRange = 4 + (int) Math.round(value * 28);
					}
				}));
				// Erz-Auswahl als Kästchen
				String[] kinds = de.loothub.client.quick.OreGlow.KINDS;
				int oCols = 5;
				int oColW = (cr - 8 - oDescX) / oCols;
				for (int i = 0; i < kinds.length; i++) {
					String k = kinds[i];
					checks.add(new Check(oDescX + (i % oCols) * oColW, oreY + 60 + (i / oCols) * 14, oColW - 4,
							Component.translatable("loothub.ore." + k).getString(),
							() -> c.oreGlowOff == null || !c.oreGlowOff.contains(k), v -> {
								if (c.oreGlowOff == null) {
									c.oreGlowOff = new java.util.ArrayList<>();
								}
								c.oreGlowOff.remove(k);
								if (!v) {
									c.oreGlowOff.add(k);
								}
							}));
				}
				int oRows = (kinds.length + oCols - 1) / oCols;
				y = card(oreY, 64 + oRows * 14, "loothub.settings.ore_glow", "loothub.settings.ore_glow.tooltip",
						() -> c.glowingOres, v -> c.glowingOres = v);
				// eigenes Shaderpack (Iris)
				boolean iris = de.loothub.client.quick.ShaderPack.irisLoaded();
				y = card(y, 40, "loothub.settings.shader", iris ? "loothub.settings.shader.tooltip" : "loothub.settings.shader.no_iris",
						de.loothub.client.quick.ShaderPack::active, v -> de.loothub.client.quick.ShaderPack.set(v));
			}
			case CHAT -> {
				y = section(y, "loothub.settings.section.chat_window");
				y = card(y, 40, "loothub.settings.chat_time", "loothub.settings.chat_time.tooltip",
						() -> c.chatTimestamps, v -> c.chatTimestamps = v);
				y = card(y, 40, "loothub.settings.chat_copy", "loothub.settings.chat_copy.tooltip",
						() -> c.chatCopy, v -> c.chatCopy = v);
				y = card(y, 40, "loothub.settings.chat_mention", "loothub.settings.chat_mention.tooltip",
						() -> c.chatMention, v -> c.chatMention = v);
				y = card(y, 40, "loothub.settings.chat_mention_sound", "loothub.settings.chat_mention_sound.tooltip",
						() -> c.chatMentionSound, v -> c.chatMentionSound = v);
				y = card(y, 40, "loothub.settings.custom_chat", "loothub.settings.custom_chat.tooltip",
						() -> c.customChat, v -> {
							c.customChat = v;
							de.loothub.client.quick.CustomChat.invalidate();
						});
				{
					int fy = y;
					int fDescX = cl + labelW + 12;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.chat_filter.edit",
									c.chatFilterWords == null ? 0 : c.chatFilterWords.size()),
							b -> minecraft.setScreen(new de.loothub.client.quick.ChatFilterScreen(this)))
							.bounds(fDescX, fy + 34, Math.min(160, cr - 8 - fDescX), 16).build()));
					y = card(y, 56, "loothub.settings.chat_filter", "loothub.settings.chat_filter.tooltip",
							() -> c.chatFilter, v -> c.chatFilter = v);
				}
				y = section(y, "loothub.settings.section.chat_tools");
				{
					int cY = y;
					int cDescX = cl + labelW + 12;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.composer.open"),
							b -> minecraft.setScreen(new de.loothub.client.quick.ChatComposerScreen("")))
							.bounds(cDescX, cY + 30, Math.min(160, cr - 8 - cDescX), 16).build()));
					y = cardNoToggle(cY, 52, "loothub.settings.composer", "loothub.settings.composer.tooltip");
				}
			}
			case INVENTORY -> {
				// vier aufklappbare Gruppen statt einer langen Liste
				y = section(y, INV_SUBS[0]);
				{
					y = card(y, 40, "loothub.settings.tooltip_prices", "loothub.settings.tooltip_prices.tooltip",
							() -> c.tooltipPrices, v -> c.tooltipPrices = v);
					y = card(y, 40, "loothub.settings.amount_shortcut", "loothub.settings.amount_shortcut.tooltip",
							() -> c.amountShortcut, v -> c.amountShortcut = v);
					y = card(y, 40, "loothub.settings.rename_window", "loothub.settings.rename_window.tooltip",
							() -> c.renameWindow, v -> c.renameWindow = v);
					y = card(y, 40, "loothub.settings.sign_window", "loothub.settings.sign_window.tooltip",
							() -> c.signWindow, v -> c.signWindow = v);
					{
						int aY = y;
						int aDescX = cl + labelW + 12;
						buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
								aDescX, aY + 34, Math.min(200, cr - 8 - aDescX), 16, Component.empty(),
								(Math.max(1, Math.min(60, c.auctionAlarmMinutes)) - 1) / 59.0) {
							{
								updateMessage();
							}

							@Override
							protected void updateMessage() {
								setMessage(Component.translatable("loothub.settings.auction_alarm.minutes", 1 + (int) Math.round(value * 59)));
							}

							@Override
							protected void applyValue() {
								c.auctionAlarmMinutes = 1 + (int) Math.round(value * 59);
							}
						}));
						y = card(aY, 56, "loothub.settings.auction_alarm", "loothub.settings.auction_alarm.tooltip",
								() -> c.auctionAlarm, v -> c.auctionAlarm = v);
					}
				}
				y = section(y, INV_SUBS[1]);
				{
					y = card(y, 40, "loothub.settings.inv_sort", "loothub.settings.inv_sort.tooltip",
							() -> c.invSort, v -> c.invSort = v);
					y = card(y, 40, "loothub.settings.inv_move", "loothub.settings.inv_move.tooltip",
							() -> c.invMove, v -> c.invMove = v);
					y = card(y, 40, "loothub.settings.auto_refill", "loothub.settings.auto_refill.tooltip",
							() -> c.autoRefill, v -> c.autoRefill = v);
					y = card(y, 40, "loothub.settings.tool_saver", "loothub.settings.tool_saver.tooltip",
							() -> c.toolSaver, v -> c.toolSaver = v);
					// Werkzeugschutz: Schalter, Regler für die Grenze, Kästchen je Werkzeugart
					{
						int tpY = y;
						int tDescX = cl + labelW + 12;
						int tW = cr - 8 - tDescX;
						List<String[]> kinds = de.loothub.client.quick.ToolProtection.KINDS;
						int tCols = 4;
						int tRows = (kinds.size() + tCols - 1) / tCols;
						int tColW = tW / tCols;
						buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
								tDescX, tpY + 24, Math.min(220, tW), 16, Component.empty(), (c.toolProtectionPercent - 1) / 99.0) {
							{
								updateMessage();
							}

							@Override
							protected void updateMessage() {
								setMessage(Component.translatable("loothub.settings.tool_protection.min", 1 + (int) Math.round(value * 99)));
							}

							@Override
							protected void applyValue() {
								c.toolProtectionPercent = 1 + (int) Math.round(value * 99);
							}
						}));
						for (int i = 0; i < kinds.size(); i++) {
							String id = kinds.get(i)[0];
							checks.add(new Check(tDescX + (i % tCols) * tColW, tpY + 46 + (i / tCols) * 14, tColW - 4, kinds.get(i)[1],
									() -> !c.toolProtectionOff.contains(id), v -> {
										c.toolProtectionOff.remove(id);
										if (!v) {
											c.toolProtectionOff.add(id);
										}
									}));
				}
						y = card(tpY, 50 + tRows * 14, "loothub.settings.tool_protection", "loothub.settings.tool_protection.tooltip",
								() -> c.toolProtection, v -> c.toolProtection = v);
					}
					y = card(y, 40, "loothub.settings.durability_numbers", "loothub.settings.durability_numbers.tooltip",
							() -> c.durabilityNumbers, v -> c.durabilityNumbers = v);
					y = card(y, 40, "loothub.settings.drop_protection", "loothub.settings.drop_protection.tooltip",
							() -> c.dropProtection, v -> c.dropProtection = v);
					y = card(y, 40, "loothub.settings.pickup_warning", "loothub.settings.pickup_warning.tooltip",
							() -> c.pickupWarning, v -> c.pickupWarning = v);
					y = card(y, 40, "loothub.settings.no_break_particles", "loothub.settings.no_break_particles.tooltip",
							() -> c.noBreakParticles, v -> c.noBreakParticles = v);
					y = card(y, 40, "loothub.settings.flat_items", "loothub.settings.flat_items.tooltip",
							() -> c.flatItems, v -> c.flatItems = v);
					y = card(y, 40, "loothub.settings.hide_fresh_drops", "loothub.settings.hide_fresh_drops.tooltip",
							() -> c.hideFreshDrops, v -> c.hideFreshDrops = v);
				}
				y = section(y, INV_SUBS[2]);
				{
					{
						// Hotbar-Animationen: an/aus + Stil (Auswahlliste)
						int hY = y;
						int hDescX = cl + labelW + 12;
						Button style = addRenderableWidget(Button.builder(hotbarStyleLabel(), b -> openPicker(b,
								new String[]{"smooth", "bouncy"}, "loothub.settings.hotbar_anim.style.", v -> {
									WidgetConfig.get().hotbarAnimStyle = v;
									WidgetConfig.get().save();
									b.setMessage(hotbarStyleLabel());
								})).bounds(hDescX, hY + 34, Math.min(160, cr - 8 - hDescX), 16).build());
						buttons.add(style);
						y = card(hY, 56, "loothub.settings.hotbar_anim", "loothub.settings.hotbar_anim.tooltip",
								() -> c.hotbarAnim, v -> c.hotbarAnim = v);
					}
					y = card(y, 40, "loothub.settings.rarity_frames", "loothub.settings.rarity_frames.tooltip",
							() -> c.rarityFrames, v -> c.rarityFrames = v);
					y = card(y, 40, "loothub.settings.compressor_icon", "loothub.settings.compressor_icon.tooltip",
							() -> c.compressorIcon, v -> c.compressorIcon = v);
					// Inventar über der Hotbar: Schalter, Farbe, Deckkraft
					{
						int ihY = y;
						int iDescX = cl + labelW + 12;
						int iW = Math.min(300, cr - 8 - iDescX);
						int half = (iW - 4) / 2;
						buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.inv_hud.color"),
										b -> minecraft.setScreen(new ColorPickerScreen(this,
												Component.translatable("loothub.settings.inv_hud.color"), c.invHudColor, rgb -> {
											c.invHudColor = rgb;
											c.save();
										})))
								.bounds(iDescX, ihY + 30, half, 16).build()));
						invHudSwatch = new int[]{iDescX + half - 12, ihY + 34};
						buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
								iDescX + half + 4, ihY + 30, half, 16, Component.empty(), c.invHudOpacity) {
							{
								updateMessage();
							}

							@Override
							protected void updateMessage() {
								setMessage(Component.translatable("loothub.settings.theme.opacity", (int) Math.round(value * 100)));
							}

							@Override
							protected void applyValue() {
								c.invHudOpacity = value;
							}
						}));
						buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.job_widget.move"),
										b -> minecraft.setScreen(new de.loothub.client.quick.InventoryHudEditScreen(this)))
								.bounds(iDescX, ihY + 50, half, 16).build()));
						y = card(ihY, 72, "loothub.settings.inv_hud", "loothub.settings.inv_hud.tooltip",
								() -> c.invHudEnabled, v -> c.invHudEnabled = v);
					}
					y = card(y, 40, "loothub.settings.sell_highlight", "loothub.settings.sell_highlight.tooltip",
							() -> c.sellHighlight, v -> c.sellHighlight = v);
					y = card(y, 40, "loothub.settings.container_value", "loothub.settings.container_value.tooltip",
							() -> c.containerValue, v -> c.containerValue = v);
				}
				y = section(y, INV_SUBS[3]);
				{
					{
						int oy = y;
						int oDx = cl + labelW + 12;
						buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.offhand.edit",
										c.offhandItems == null ? 0 : c.offhandItems.size()),
								b -> minecraft.setScreen(new de.loothub.client.quick.OffhandFilterScreen(this)))
								.bounds(oDx, oy + 34, Math.min(160, cr - 8 - oDx), 16).build()));
						y = card(y, 56, "loothub.settings.offhand", "loothub.settings.offhand.tooltip",
								() -> c.offhandFilter, v -> c.offhandFilter = v);
					}
					y = card(y, 40, "loothub.settings.quick_panel", "loothub.settings.quick_panel.tooltip",
							() -> c.quickPanelEnabled, v -> c.quickPanelEnabled = v);
					// Knöpfe der Befehls-Leiste einzeln an/aus
					List<de.loothub.client.quick.QuickCommand> qcs = c.quickCommands == null ? List.of() : c.quickCommands;
					int qCols = 4;
					int qRows = Math.max(1, (qcs.size() + qCols - 1) / qCols);
					int qDescX = cl + labelW + 12;
					int qColW = (cr - 8 - qDescX) / qCols;
					for (int i = 0; i < qcs.size(); i++) {
						de.loothub.client.quick.QuickCommand q = qcs.get(i);
						String label = q.label == null || q.label.isBlank() ? "/" + q.command : q.label;
						checks.add(new Check(qDescX + (i % qCols) * qColW, y + 22 + (i / qCols) * 14, qColW - 4, label,
								() -> !q.hidden, v -> q.hidden = !v));
					}
					int qBtnY = y + 24 + qRows * 14;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.quickedit.open"),
									b -> minecraft.setScreen(new de.loothub.client.quick.QuickButtonsScreen(this)))
							.bounds(qDescX, qBtnY, Math.min(200, cr - 8 - qDescX), 16).build()));
					y = cardNoToggle(y, 48 + qRows * 14, "loothub.settings.quick_buttons", "loothub.settings.quick_buttons.tooltip");
				}
			}
			case JOBS -> {
				y = section(y, "loothub.settings.section.jobs");
				// Job-Widget: Schalter + zwei Knöpfe unter der Beschreibung + Kästchen für jede Zeile
				int jobY = y;
				y = card(jobY, 64 + ((JobWidget.ROW_IDS.size() + 3) / 4) * 14, "loothub.settings.section.job_widget", "loothub.settings.job_widget.tooltip",
						() -> c.jobWidgetEnabled, v -> c.jobWidgetEnabled = v);
				int descX = cl + labelW + 12;
				int half = (cr - 8 - descX - 4) / 2;
				buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.job_widget.move"),
								b -> minecraft.setScreen(new JobWidgetEditScreen(this)))
						.bounds(descX, jobY + 36, half, 16).build()));
				resetButton = add(Button.builder(Component.translatable("loothub.settings.job_session.reset"), b -> {
							JobTracker.reset();
							resetFeedbackUntil = System.currentTimeMillis() + 2000;
							b.setMessage(Component.translatable("loothub.settings.job_session.reset.done").withStyle(ChatFormatting.GREEN));
						})
						.bounds(descX + half + 4, jobY + 36, half, 16).build());
				buttons.add(resetButton);

				rowsLabelY = jobY + 60;
				List<String> ids = JobWidget.ROW_IDS;
				int perRow = 4;
				int colW = (cr - 8 - descX) / perRow;
				for (int i = 0; i < ids.size(); i++) {
					int col = i % perRow;
					int row = i / perRow;
					String id = ids.get(i);
					checks.add(new Check(descX + col * colW, jobY + 60 + row * 14, colW - 4, rowLabel(id),
							() -> c.jobRowVisible(id), v -> c.setJobRowVisible(id, v)));
				}

				// Jobschatz-Zähler: Stand korrigieren
				{
					int tY = y;
					int tx = cl + labelW + 12;
					net.minecraft.client.gui.components.EditBox treasureBox = new net.minecraft.client.gui.components.EditBox(
							font, tx, tY + 26, 100, 16, Component.translatable("loothub.settings.treasure"));
					treasureBox.setMaxLength(7);
					treasureBox.setValue(String.valueOf((long) c.treasureXp));
					treasureBox.setResponder(t -> {
						try {
							c.treasureXp = Math.max(0, Math.min(99_999, Long.parseLong(t.strip().replace(".", ""))));
						} catch (NumberFormatException ignored) {
							// nur Zahlen übernehmen
						}
					});
					buttons.add(addRenderableWidget(treasureBox));
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.treasure.reset"), b -> {
						c.treasureXp = 0;
						c.treasureChances = 0;
						c.treasuresFound = 0;
						c.save();
						rebuildWidgets();
					}).bounds(tx + 106, tY + 26, 110, 16).build()));
					y = cardNoToggle(tY, 50, "loothub.settings.treasure", "loothub.settings.treasure.tooltip");
				}
				y = card(y, 40, "loothub.settings.market_sales", "loothub.settings.market_sales.tooltip",
						() -> c.marketSales, v -> c.marketSales = v);
				y = section(y, "loothub.settings.section.fishing");
				y = card(y, 40, "loothub.settings.fish_chat_hide", "loothub.settings.fish_chat_hide.tooltip",
						() -> c.fishChatHide, v -> c.fishChatHide = v);
				// Angler-Prestige (Pflichtauswahl für den Rucksack-Wert im Job-Tracker)
				{
					int pY = y;
					int pDescX = cl + labelW + 12;
					int pW = Math.min(200, cr - 8 - pDescX);
					String cur = c.anglerPrestige < 0 ? "none" : String.valueOf(c.anglerPrestige);
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.angler_prestige." + cur).append(" ▾"),
							b -> openPicker(b, new String[]{"0", "1", "2"},
									"loothub.settings.angler_prestige.", v -> {
										WidgetConfig.get().anglerPrestige = Integer.parseInt(v);
										WidgetConfig.get().save();
										rebuildWidgets();
									})).bounds(pDescX, pY + 34, pW, 16).build()));
					y = cardNoToggle(pY, 56, "loothub.settings.angler_prestige", "loothub.settings.angler_prestige.tooltip");
				}
				{
					// Fang-Einblendung: an/aus, Seltenheiten als Kästchen, Test und Verschieben
					int fY = y;
					int fDescX = cl + labelW + 12;
					int fW = Math.min(240, cr - 8 - fDescX);
					int fHalf = (fW - 4) / 2;
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.streamer.alert.test"),
							b -> de.loothub.client.jobs.FishAlert.test()).bounds(fDescX, fY + 34, fHalf, 16).build()));
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.fish_alert.move"),
							b -> minecraft.setScreen(HudLayoutScreen.select(this, "loothub.hud.fish")))
							.bounds(fDescX + fHalf + 4, fY + 34, fHalf, 16).build()));
					List<String> rar = de.loothub.client.jobs.FishAlert.rarities();
					int fCols = 4;
					int fColW = (cr - 8 - fDescX) / fCols;
					for (int i = 0; i < rar.size(); i++) {
						String k = rar.get(i);
						String label = k.isEmpty() ? k : Character.toUpperCase(k.charAt(0)) + k.substring(1);
						checks.add(new Check(fDescX + (i % fCols) * fColW, fY + 56 + (i / fCols) * 14, fColW - 4, label,
								() -> de.loothub.client.jobs.FishAlert.shows(k),
								v -> de.loothub.client.jobs.FishAlert.setShows(k, v)));
					}
					int fRows = (rar.size() + fCols - 1) / fCols;
					y = card(fY, 60 + fRows * 14, "loothub.settings.fish_alert", "loothub.settings.fish_alert.tooltip",
							() -> c.fishAlert, v -> c.fishAlert = v);
				}
				{
					// OPSUCHT-Fangton stumm: gelernte Töne als Kästchen (angehakt = stumm)
					int mY = y;
					int mDescX = cl + labelW + 12;
					List<String> learned = de.loothub.client.jobs.FishSounds.learnedSounds();
					for (int i = 0; i < learned.size(); i++) {
						String id = learned.get(i);
						String label = id.substring(id.indexOf(':') + 1);
						checks.add(new Check(mDescX + (i % 2) * ((cr - 8 - mDescX) / 2), mY + 40 + (i / 2) * 14,
								(cr - 8 - mDescX) / 2 - 4, label,
								() -> !WidgetConfig.get().fishSoundAllowed.contains(id),
								v -> {
									WidgetConfig.get().fishSoundAllowed.remove(id);
									if (!v) {
										WidgetConfig.get().fishSoundAllowed.add(id);
									}
								}));
					}
					buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.fish_sound.reset"),
							b -> {
								de.loothub.client.jobs.FishSounds.reset();
								rebuildWidgets();
							}).bounds(cr - 8 - 90, mY + 22, 90, 14).build()));
					int mRows = learned.isEmpty() ? 1 : (learned.size() + 1) / 2;
					y = card(mY, 46 + mRows * 14, learned.isEmpty() ? "loothub.settings.fish_sound" : "loothub.settings.fish_sound",
							learned.isEmpty() ? "loothub.settings.fish_sound.learning" : "loothub.settings.fish_sound.tooltip",
							() -> c.fishSoundMute, v -> c.fishSoundMute = v);
				}
				y = card(y, 40, "loothub.settings.bait_warning", "loothub.settings.bait_warning.tooltip",
						() -> c.baitWarning, v -> c.baitWarning = v);
			}
			case EXTRAS -> {
				y = section(y, "loothub.settings.section.music");
				y = card(y, 70, "loothub.settings.music", "loothub.settings.music.tooltip",
						() -> c.musicEnabled, v -> {
							c.musicEnabled = v;
							de.loothub.client.music.YtMusic.ensure(v);
						});
				musicCardY = y - 70 - GAP;
				buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.job_widget.move"),
								b -> minecraft.setScreen(new de.loothub.client.music.MusicEditScreen(this)))
						.bounds(cl + labelW + 12, musicCardY + 48, Math.min(160, cr - 20 - cl - labelW), 16).build()));
				// Pokémon Community Game (Twitch): nur der Schalter – Kanal, Name, Token & Co. stehen oben im Pokédex
				y = section(y, "loothub.settings.section.twitch");
				y = card(y, 40, "loothub.settings.pcg", "loothub.settings.pcg.tooltip",
						() -> c.pcgEnabled, v -> {
							c.pcgEnabled = v;
							de.loothub.client.pcg.TwitchChat.ensure(v, c.pcgChannel, c.pcgUser);
						});
				y = card(y, 40, "loothub.settings.pcg_sound", "loothub.settings.pcg_sound.tooltip",
						() -> c.pcgSound, v -> c.pcgSound = v);
				y = card(y, 40, "loothub.settings.pokedex_page", "loothub.settings.pokedex_page.tooltip",
						() -> c.pokedexPage, v -> c.pokedexPage = v);
				y = card(y, 40, "loothub.settings.streamer", "loothub.settings.streamer.tooltip",
						() -> c.streamerMode, v -> {
							c.streamerMode = v;
							de.loothub.client.streamer.Streamer.apply();
						});

			}
				}

		if (searching()) {
			y -= hideUnmatched();
		} else if (!indexing) {
			y -= collapseGroups(y);
		}
		// Scrollen: Inhalt höher als der sichtbare Bereich?
		contentH = y - GAP - contentStart;
		int max = maxScroll();
		if (scroll > max) {
			scroll = max;
			needsRebuild = true;
		}
		for (net.minecraft.client.gui.components.AbstractWidget b : buttons) {
			b.visible = b.getY() >= top && b.getY() + b.getHeight() <= cb;
		}
		if (cards.isEmpty() && searching()) {
			versionY = -10000;
		}
		if (!searching() && !indexing) {
			// Sprungmarken zu den Gruppen dieser Kategorie
			List<Object[]> marks = new ArrayList<>();
			if (!groups.isEmpty()) {
				for (Group gr : groups) {
					marks.add(new Object[]{gr.y(), gr.key()});
				}
			} else {
				marks.addAll(sections);
			}
			int mx = cl, my = ct + TAB_H;
			for (Object[] mk : marks) {
				int offset = (int) mk[0] - (top - scroll);
				Component label = Component.translatable((String) mk[1]);
				int w = font.width(label) + 12;
				if (mx + w > cr) {
					break;
				}
				Button chip = Button.builder(label, b -> {
					scroll = Math.max(0, Math.min(maxScroll(), offset));
					rebuildWidgets();
				}).bounds(mx, my, w, 14).build();
				addRenderableWidget(chip);
				chipList.add(new Object[]{chip, offset});
				mx += w + 4;
			}
		}
	}

	/** Startseite der Einstellungen (Kacheln) statt der Reiter-Leiste. */
	private static boolean home = true;
	private static final int[] TAB_ON = new int[Tab.values().length], TAB_ALL = new int[Tab.values().length];
	private static final boolean[] TAB_NEW = new boolean[Tab.values().length];

	private record Tile(Button button, Tab tab) {
	}

	private final List<Tile> tiles = new ArrayList<>();
	/** Sprungmarken: {Knopf, Abstand vom Anfang}. */
	private final List<Object[]> chipList = new ArrayList<>();

	private void goHome() {
		home = true;
		favOnly = false;
		scroll = 0;
		index = null; // Zahlen „x von y an“ neu zählen
		rebuildWidgets();
	}

	private static net.minecraft.world.item.Item tileIcon(Tab t) {
		if (t == null) {
			return net.minecraft.world.item.Items.NETHER_STAR;
		}
		return switch (t) {
			case GENERAL -> net.minecraft.world.item.Items.COMPARATOR;
			case LOOK -> net.minecraft.world.item.Items.PAINTING;
			case PACK -> net.minecraft.world.item.Items.ITEM_FRAME;
			case CHAT -> net.minecraft.world.item.Items.WRITABLE_BOOK;
			case INVENTORY -> net.minecraft.world.item.Items.CHEST;
			case JOBS -> net.minecraft.world.item.Items.FISHING_ROD;
			case EXTRAS -> net.minecraft.world.item.Items.JUKEBOX;
		};
	}

	/** Kacheln der Startseite über die Knöpfe zeichnen (Icon, Titel, Stichworte, „x von y an“). */
	private void renderTiles(GuiGraphics g, int mouseX, int mouseY) {
		if (tiles.isEmpty()) {
			return;
		}
		g.nextStratum();
		boolean modern = MenuSkin.modern();
		int accent = modern ? MenuSkin.M_ACCENT : RED;
		int card = modern ? 0xFF1B2230 : de.loothub.client.Theme.bg(0xFF24161A);
		int cardHover = modern ? 0xFF243049 : de.loothub.client.Theme.bg(0xFF33202A);
		int edge = modern ? 0xFF2A3550 : de.loothub.client.Theme.bg(RED_DARK);
		for (Tile t : tiles) {
			Button b = t.button();
			int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
			boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
			MenuSkin.round(g, x - 1, y - 1, w + 2, h + 2, hover ? accent : edge);
			MenuSkin.round(g, x, y, w, h, hover ? cardHover : card);
			g.renderItem(new net.minecraft.world.item.ItemStack(tileIcon(t.tab())), x + 6, y + (h - 16) / 2);
			String title = (t.tab() != null ? Component.translatable(t.tab().key) : Component.translatable("loothub.settings.home.favs")).getString();
			String sub;
			if (t.tab() == null) {
				sub = Component.translatable("loothub.settings.home.favs.sub", WidgetConfig.get().settingsFavs.size()).getString();
			} else {
				int i = t.tab().ordinal();
				sub = Component.translatable("loothub.settings.home.sub." + t.tab().name().toLowerCase(java.util.Locale.ROOT)).getString();
				if (TAB_ALL[i] > 0) {
					sub += " · " + Component.translatable("loothub.settings.home.count", TAB_ON[i], TAB_ALL[i]).getString();
				}
			}
			int tx = x + 28, max = w - 32;
			g.drawString(font, fitText(title, max), tx, y + h / 2 - 10, TEXT, false);
			g.drawString(font, fitText(sub, max), tx, y + h / 2 + 2, de.loothub.client.Palette.c(MUTED), false);
			if (t.tab() != null && TAB_NEW[t.tab().ordinal()]) {
				String n = Component.translatable("loothub.settings.home.new").getString();
				int nw = font.width(n) + 6;
				MenuSkin.round(g, x + w - nw - 3, y + 3, nw, 11, 0xFFE23B3B);
				g.drawString(font, n, x + w - nw, y + 5, 0xFFFFFFFF, false);
			}
		}
	}

	/** Sprungmarken: aktuelle Gruppe hervorheben. */
	private void renderChips(GuiGraphics g, int mouseX, int mouseY) {
		if (chipList.isEmpty()) {
			return;
		}
		g.nextStratum();
		boolean modern = MenuSkin.modern();
		int accent = modern ? MenuSkin.M_ACCENT : RED;
		int idle = modern ? 0xFF1B2230 : de.loothub.client.Theme.bg(0xFF24161A);
		int current = 0;
		for (int i = 0; i < chipList.size(); i++) {
			if ((int) chipList.get(i)[1] <= scroll + 4) {
				current = i;
			}
		}
		for (int i = 0; i < chipList.size(); i++) {
			Button b = (Button) chipList.get(i)[0];
			int x = b.getX(), y = b.getY(), w = b.getWidth(), h = b.getHeight();
			boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
			boolean cur = i == current;
			MenuSkin.round(g, x, y, w, h, cur ? accent : hover ? (modern ? 0xFF243049 : 0xFF3A2228) : idle);
			String t = b.getMessage().getString();
			g.drawString(font, t, x + (w - font.width(t)) / 2, y + 3, cur ? (modern ? 0xFF04203F : 0xFFFFFFFF) : TEXT, false);
		}
		// Name der Kategorie neben „‹ Übersicht“
		if (!searching()) {
			g.drawString(font, Component.translatable(tab.key), cl + 82, ct + 4, TEXT, false);
		}
	}

	private String fitText(String s, int max) {
		return font.width(s) <= max ? s : font.plainSubstrByWidth(s, Math.max(0, max - font.width("…"))) + "…";
	}

	/** Klänge: Lautstärke je Gruppe und Timer-Ton (im Reiter „Allgemein“). */
	private int sounds(int y, WidgetConfig c) {
		int descX = cl + labelW + 12;
		int sW = Math.min(320, cr - 8 - descX);
		int halfW = (sW - 4) / 2;
		de.loothub.client.Sounds.Group[] groups = de.loothub.client.Sounds.Group.values();
		int volY = y;
		for (int i = 0; i < groups.length; i++) {
			de.loothub.client.Sounds.Group grp = groups[i];
			int sx = descX + (i % 2) * (halfW + 4);
			int sy = volY + 30 + (i / 2) * 20;
			buttons.add(addRenderableWidget(new net.minecraft.client.gui.components.AbstractSliderButton(
					sx, sy, halfW, 16, Component.empty(), de.loothub.client.Sounds.volume(grp)) {
				{
					updateMessage();
				}

				@Override
				protected void updateMessage() {
					setMessage(Component.translatable(grp.key()).append(": " + (int) Math.round(value * 100) + " %"));
				}

				@Override
				protected void applyValue() {
					de.loothub.client.Sounds.setVolume(grp, (int) Math.round(value * 100));
				}
			}));
		}
		y = cardNoToggle(volY, 34 + ((groups.length + 1) / 2) * 20, "loothub.settings.sound_volume",
				"loothub.settings.sound_volume.tooltip");
		// Timer-Ton: Auswahl (Dropdown) + Anhören
		int tY = y;
		Button pick = addRenderableWidget(Button.builder(timerSoundLabel(), b -> {
			openPicker(b, de.loothub.client.Sounds.TIMER_SOUNDS, "loothub.sound.timer.", v -> {
				WidgetConfig.get().timerSoundType = v;
				WidgetConfig.get().save();
				b.setMessage(timerSoundLabel());
				de.loothub.client.Sounds.timer(v);
			});
		}).bounds(descX, tY + 30, halfW, 16).build());
		buttons.add(pick);
		buttons.add(addRenderableWidget(Button.builder(Component.translatable("loothub.settings.sound.listen"),
				b -> de.loothub.client.Sounds.timer(WidgetConfig.get().timerSoundType))
				.bounds(descX + halfW + 4, tY + 30, halfW, 16).build()));
		y = card(tY, 52, "loothub.settings.timer_sound", "loothub.settings.timer_sound.tooltip",
				() -> c.timerSound, v -> c.timerSound = v);
		return y;
	}

	/** Ordner im Datei-Explorer öffnen (Windows, macOS, Linux). */
	static void openFolder(java.nio.file.Path dir) {
		String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
		String path = dir.toAbsolutePath().toString();
		String[] cmd = os.contains("win") ? new String[]{"explorer", path}
				: os.contains("mac") ? new String[]{"open", path}
				: new String[]{"xdg-open", path};
		try {
			new ProcessBuilder(cmd).start();
		} catch (java.io.IOException e) {
			de.loothub.Loothub.LOGGER.warn("Ordner konnte nicht geöffnet werden: {}", path, e);
		}
	}

	private int maxScroll() {
		return Math.max(0, contentH - (cb - top));
	}

	private static String rowLabel(String id) {
		String s = Component.translatable("loothub.job.row." + id).getString();
		return s.endsWith(":") ? s.substring(0, s.length() - 1) : s;
	}

	private static boolean searching() {
		return !query.isBlank() || favOnly;
	}

	/** Nur Lieblings-Einstellungen (★) zeigen. */
	private static boolean favOnly;

	private static boolean fav(String titleKey) {
		return WidgetConfig.get().settingsFavs.contains(titleKey);
	}

	/** Einstellungen, die mit dieser Version neu dazugekommen sind (Titel-Schlüssel → Version). */
	private static final java.util.Map<String, String> NEW_IN = java.util.Map.of(
			"loothub.settings.market_overlay", "1.1.2",
			"loothub.settings.afk_warn", "1.1.2");

	private static boolean isNew(String titleKey) {
		String v = NEW_IN.get(titleKey);
		return v != null && Updater.currentVersion().startsWith(v);
	}

	private static final java.util.Map<String, String> HAY = new java.util.HashMap<>();
	private static String hayLang = "";

	/**
	 * Suche: Titel, Beschreibung, Reiter und Gruppe; ohne Rücksicht auf Umlaute/Groß-/Kleinschreibung („ae“ = „ä“),
	 * mit Wortanfängen, einem Tippfehler bei längeren Wörtern und Begriffen in der anderen Sprache („backpack“ findet
	 * den Rucksack). Alle Wörter der Suche müssen passen.
	 */
	private static boolean matches(String titleKey, String descKey, Tab t) {
		if (favOnly && !fav(titleKey)) {
			return false;
		}
		if (query.isBlank()) {
			return true;
		}
		String lang = net.minecraft.client.Minecraft.getInstance().options.languageCode;
		if (!lang.equals(hayLang)) {
			HAY.clear();
			hayLang = lang;
		}
		String hay = HAY.computeIfAbsent(titleKey + "|" + descKey + "|" + t, k -> {
			String sec = SECTION_OF.get(titleKey);
			return " " + fold(Component.translatable(titleKey).getString() + " " + Component.translatable(descKey).getString()
					+ " " + Component.translatable(t.key).getString() + " " + (sec == null ? "" : Component.translatable(sec).getString())) + " ";
		});
		for (String word : fold(query).split(" ")) {
			if (!word.isEmpty() && !wordMatches(hay, word)) {
				return false;
			}
		}
		return true;
	}

	static String fold(String s) {
		return de.loothub.client.util.Search.fold(s);
	}

	private static boolean wordMatches(String hay, String word) {
		return de.loothub.client.util.Search.wordMatches(hay, word);
	}

	private int matchCount(Tab t) {
		int n = 0;
		if (index != null) {
			for (Result r : index) {
				if (r.tab() == t && matches(r.titleKey(), r.descKey(), t)) {
					n++;
				}
			}
		}
		return n;
	}

	/**
	 * Suche: Karten ohne Treffer samt ihrer Knöpfe ausblenden und den Rest nach oben rücken.
	 * @return wie viele Pixel weggefallen sind
	 */
	private int hideUnmatched() {
		List<int[]> gone = new ArrayList<>();
		if (tab == Tab.GENERAL) {
			gone.add(new int[]{versionY, versionY + 50});
		}
		for (Card cd : cards) {
			if (!matches(cd.titleKey(), cd.descKey(), tab)) {
				gone.add(new int[]{cd.y(), cd.y() + cd.h() + cd.gap()});
			}
		}
		versionY = -100000;
		return removeRanges(gone);
	}

	/** Ist die Gruppe offen? Grundeinstellung: die erste Gruppe eines Reiters offen, die anderen zu. */
	private static boolean groupOpen(String key, boolean first) {
		return first != FLIPPED.contains(key);
	}

	/**
	 * Gruppen bilden: jede Überschrift wird zur Kopfzeile (mit „x von n an“); zugeklappte Gruppen verschwinden samt
	 * Inhalt, der Rest rückt nach oben.
	 * @return wie viele Pixel weggefallen sind
	 */
	private int collapseGroups(int end) {
		List<int[]> gone = new ArrayList<>();
		for (int i = 0; i < sections.size(); i++) {
			int gy = (int) sections.get(i)[0];
			String key = (String) sections.get(i)[1];
			int ge = i + 1 < sections.size() ? (int) sections.get(i + 1)[0] : end;
			List<BooleanSupplier> toggles = new ArrayList<>();
			for (Card cd : cards) {
				if (cd.y() >= gy && cd.y() < ge && cd.toggle() != null) {
					toggles.add(cd.toggle().get());
				}
			}
			boolean open = groupOpen(key, i == 0);
			groups.add(new Group(gy, key, open, toggles));
			if (!open) {
				gone.add(new int[]{gy + HEADER_H + ROW_GAP, ge});
			}
		}
		int removed = removeRanges(gone);
		List<Group> moved = new ArrayList<>();
		for (Group gr : groups) {
			moved.add(new Group(shiftY(gone, gr.y()), gr.key(), gr.open(), gr.toggles()));
		}
		groups.clear();
		groups.addAll(moved);
		return removed;
	}

	/** Neue Lage einer Höhe, wenn die Bereiche {@code gone} wegfallen (-100000 = liegt in einem weggefallenen Bereich). */
	private static int shiftY(List<int[]> gone, int yy) {
		int d = 0;
		for (int[] g : gone) {
			if (yy >= g[1]) {
				d += g[1] - g[0];
			} else if (yy >= g[0]) {
				return -100000;
			}
		}
		return yy - d;
	}

	/** Bereiche entfernen: Karten, Kästchen und Knöpfe darin verschwinden, alles darunter rückt nach oben. */
	private int removeRanges(List<int[]> gone) {
		if (gone.isEmpty()) {
			return 0;
		}
		java.util.function.IntUnaryOperator shift = yy -> shiftY(gone, yy);
		List<Card> old = new ArrayList<>(cards);
		cards.clear();
		for (Card cd : old) {
			int ny = shift.applyAsInt(cd.y());
			if (ny < -50000) {
				continue;
			}
			Toggle t = cd.toggle();
			cards.add(new Card(ny, cd.h(), cd.titleKey(), cd.descKey(),
					t == null ? null : new Toggle(t.x(), t.y() - cd.y() + ny, t.get(), t.set()), cd.compact()));
		}
		List<Check> ch = new ArrayList<>(checks);
		checks.clear();
		for (Check c : ch) {
			int ny = shift.applyAsInt(c.y());
			if (ny > -50000) {
				checks.add(new Check(c.x(), ny, c.w(), c.label(), c.get(), c.set()));
			}
		}
		for (net.minecraft.client.gui.components.AbstractWidget b : buttons) {
			b.setY(shift.applyAsInt(b.getY()));
		}
		for (int i = 0; i < colorSwatches.length; i++) {
			if (colorSwatches[i] != null) {
				colorSwatches[i][1] = shift.applyAsInt(colorSwatches[i][1]);
			}
		}
		if (invHudSwatch != null) {
			invHudSwatch[1] = shift.applyAsInt(invHudSwatch[1]);
		}
		rowsLabelY = shift.applyAsInt(rowsLabelY);
		musicCardY = shift.applyAsInt(musicCardY);
		if (versionY > -50000) {
			versionY = shift.applyAsInt(versionY);
		}
		int total = 0;
		for (int[] g : gone) {
			total += g[1] - g[0];
		}
		return total;
	}

	private Button add(Button b) {
		buttons.add(addRenderableWidget(b));
		return b;
	}

	/** Karte ohne eigenen Schalter (Schalter liegen als Kästchen in der Karte). */
	private int cardNoToggle(int y, int h, String titleKey, String descKey) {
		cards.add(new Card(y, h, titleKey, descKey, null, false));
		return y + h + GAP;
	}

	// ------------------------------------------------------------------ Auswahlliste (Dropdown)

	private static final int PICK_ROW = 14;
	private Button pickButton;
	private String[] pickOptions;
	private String pickKeyPrefix;
	private Consumer<String> pickSet;

	private static Component hotbarStyleLabel() {
		return Component.translatable("loothub.settings.hotbar_anim.style")
				.append(Component.translatable("loothub.settings.hotbar_anim.style." + WidgetConfig.get().hotbarAnimStyle)).append(" ▾");
	}

	private static Component languageLabel() {
		return Component.translatable("loothub.settings.language." + LoothubLanguage.choice()).append(" ▾");
	}

	private static Component timerSoundLabel() {
		return Component.translatable("loothub.settings.timer_sound.pick")
				.append(Component.translatable("loothub.sound.timer." + WidgetConfig.get().timerSoundType)).append(" ▾");
	}

	private void openPicker(Button b, String[] options, String keyPrefix, Consumer<String> set) {
		if (pickButton == b) {
			pickButton = null;
			return;
		}
		pickButton = b;
		pickOptions = options;
		pickKeyPrefix = keyPrefix;
		pickSet = set;
	}

	private void renderPicker(GuiGraphics g, int mx, int my) {
		if (pickButton == null || !pickButton.visible) {
			return;
		}
		g.nextStratum();
		int x = pickButton.getX(), y = pickButton.getY() + pickButton.getHeight(), w = pickButton.getWidth();
		g.fill(x, y, x + w, y + pickOptions.length * PICK_ROW + 2, 0xF0120A0C);
		g.fill(x, y, x + w, y + 1, de.loothub.client.Palette.c(0xFFE23B3B));
		for (int i = 0; i < pickOptions.length; i++) {
			int ry = y + 1 + i * PICK_ROW;
			boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + PICK_ROW;
			if (hover) {
				g.fill(x + 1, ry, x + w - 1, ry + PICK_ROW, 0x30FFFFFF);
			}
			g.drawString(font, Component.translatable(pickKeyPrefix + pickOptions[i]), x + 6, ry + 3, hover ? 0xFFFFFFFF : TEXT, false);
		}
	}

	/** Klick in die offene Auswahlliste: Wahl übernehmen. true = Klick verbraucht. */
	private boolean clickPicker(double mx, double my) {
		if (pickButton == null) {
			return false;
		}
		int x = pickButton.getX(), y = pickButton.getY() + pickButton.getHeight(), w = pickButton.getWidth();
		Button b = pickButton;
		pickButton = null;
		if (mx >= x && mx < x + w && my >= y + 1 && my < y + 1 + pickOptions.length * PICK_ROW) {
			pickSet.accept(pickOptions[(int) ((my - y - 1) / PICK_ROW)]);
			return true;
		}
		return mx >= b.getX() && mx < b.getX() + b.getWidth() && my >= b.getY() && my < b.getY() + b.getHeight();
	}

	/** Überschrift über einer Gruppe von Karten. */
	private int section(int y, String key) {
		currentSection = key;
		if (searching()) {
			return y;
		}
		sections.add(new Object[]{y, key});
		return y + HEADER_H + ROW_GAP;
	}

	/** Gruppe (Überschrift), in der eine Karte steht – damit die Suche auch Gruppennamen wie „Angeln“ findet. */
	private static final java.util.Map<String, String> SECTION_OF = new java.util.HashMap<>();
	private static String currentSection;

	private int card(int y, int h, String titleKey, String descKey, BooleanSupplier get, Consumer<Boolean> set) {
		if (currentSection != null) {
			SECTION_OF.put(titleKey, currentSection);
		}
		if (h == 40) {
			// einfacher Schalter ohne weitere Knöpfe: kompakte Zeile
			Toggle t = new Toggle(cr - 8 - Toggle.W, y + (ROW_H - Toggle.H) / 2, get, set);
			cards.add(new Card(y, ROW_H, titleKey, descKey, t, true));
			return y + ROW_H + ROW_GAP;
		}
		int tx = cl + 8 + (labelW - Toggle.W) / 2;
		Toggle t = new Toggle(tx, y + 20, get, set);
		cards.add(new Card(y, h, titleKey, descKey, t, false));
		return y + h + GAP;
	}

	@Override
	public void tick() {
		super.tick();
		if (needsRebuild) {
			needsRebuild = false;
			rebuildWidgets();
			return;
		}
		if (resetFeedbackUntil > 0 && System.currentTimeMillis() > resetFeedbackUntil) {
			resetFeedbackUntil = 0;
			resetButton.setMessage(Component.translatable("loothub.settings.job_session.reset"));
		}
	}

	// ------------------------------------------------------------------ Zeichnen

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.renderBackground(g, mouseX, mouseY, delta);
		// Karten-Hintergründe unter den Knöpfen
		g.enableScissor(cl, top, cr, cb);
		if (tab == Tab.GENERAL) {
			box(g, cl, versionY, cw, 44);
		}
		for (Card card : cards) {
			box(g, cl, card.y(), cw, card.h());
			if (!card.compact()) {
				g.fill(cl + labelW + 6, card.y() + 5, cl + labelW + 7, card.y() + card.h() - 5, de.loothub.client.Theme.bg(CARD_EDGE));
			}
		}
		for (Group gr : groups) {
			// Gruppen-Kopf wie im Esc-Menü: abgerundet, farbiger Balken links
			boolean modern = MenuSkin.modern();
			MenuSkin.round(g, cl, gr.y(), cw, HEADER_H, modern ? 0xFF16191F : de.loothub.client.Theme.bg(0xF0261719));
			g.fill(cl, gr.y() + 2, cl + 2, gr.y() + HEADER_H - 2, modern ? MenuSkin.M_ACCENT : 0xFFE2A13B);
		}
		g.disableScissor();
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		g.enableScissor(cl, top, cr, cb);
		if (tab == Tab.GENERAL) {
			renderVersion(g);
		}
		for (Group gr : groups) {
			boolean hover = mouseX >= cl && mouseX < cr && mouseY >= gr.y() && mouseY < gr.y() + HEADER_H
					&& mouseY >= top && mouseY < cb;
			if (hover) {
				g.fill(cl, gr.y(), cr, gr.y() + HEADER_H - 1, 0x18FFFFFF);
			}
			g.drawString(font, gr.open() ? "▾" : "▸", cl + 6, gr.y() + 5, 0xFFE2A13B, false);
			g.drawString(font, Component.translatable(gr.key()), cl + 18, gr.y() + 5, 0xFFE2A13B, false);
			if (!gr.toggles().isEmpty()) {
				int on = 0;
				for (BooleanSupplier b : gr.toggles()) {
					on += b.getAsBoolean() ? 1 : 0;
				}
				Component cnt = Component.translatable("loothub.settings.group.count", on, gr.toggles().size());
				g.drawString(font, cnt, cr - 8 - font.width(cnt), gr.y() + 5, on > 0 ? de.loothub.client.Palette.c(MUTED) : de.loothub.client.Palette.c(FAINT), false);
			}
		}
		if (searching() && cards.isEmpty()) {
			Component none = Component.translatable("loothub.settings.search.none");
			g.drawString(font, none, cl + (cw - font.width(none)) / 2, top + 20, de.loothub.client.Palette.c(FAINT), false);
		}
		List<FormattedCharSequence> rowTip = null;
		for (Card card : cards) {
			if (card.compact()) {
				// kompakte Zeile: Titel | Beschreibung (eine Zeile) | Schalter
				String title = Component.translatable(card.titleKey()).getString();
				boolean nw = isNew(card.titleKey());
				String shownTitle = ellipsize(title, labelW - 2 - (nw ? 22 : 0));
				g.drawString(font, shownTitle, cl + 8, card.y() + 7, TEXT, false);
				if (nw) {
					newBadge(g, cl + 10 + font.width(shownTitle), card.y() + 6);
				}
				int descX = cl + labelW + 12;
				String desc = Component.translatable(card.descKey()).getString();
				g.drawString(font, ellipsize(desc, card.toggle().x() - 22 - descX), descX, card.y() + 7, de.loothub.client.Palette.c(MUTED), false);
				star(g, card, mouseX, mouseY);
				drawToggle(g, card.toggle(), mouseX, mouseY, false);
				if (mouseX >= cl && mouseX < card.toggle().x() - 4 && mouseY >= card.y() && mouseY < card.y() + card.h()
						&& mouseY >= top && mouseY < cb) {
					g.fill(cl, card.y(), cr, card.y() + card.h(), 0x10FFFFFF);
					rowTip = new ArrayList<>();
					rowTip.add(Component.literal(title).withStyle(ChatFormatting.GOLD).getVisualOrderText());
					rowTip.addAll(font.split(Component.translatable(card.descKey()), 240));
				}
				continue;
			}
			Component title = Component.translatable(card.titleKey());
			// Lange Titel umbrechen (höchstens zwei Zeilen), damit nichts in die Beschreibung ragt
			List<FormattedCharSequence> titleLines = font.split(title, labelW - 6);
			if (titleLines.size() <= 1) {
				g.drawString(font, title, cl + 8 + (labelW - font.width(title)) / 2, card.y() + 6, TEXT, false);
			} else {
				for (int li = 0; li < Math.min(2, titleLines.size()); li++) {
					FormattedCharSequence line = titleLines.get(li);
					g.drawString(font, line, cl + 8 + (labelW - font.width(line)) / 2, card.y() + 2 + li * 9, TEXT, false);
				}
			}
			if (card.toggle() != null) {
				drawToggle(g, card.toggle(), mouseX, mouseY, true);
			}
			if (isNew(card.titleKey())) {
				newBadge(g, cl + 10, card.y() + card.h() - 12);
			}
			star(g, card, mouseX, mouseY);

			int descX = cl + labelW + 12;
			int y = card.y() + 6;
			for (FormattedCharSequence line : font.split(Component.translatable(card.descKey()), cr - 20 - descX)) { // Platz für ☆
				g.drawString(font, line, descX, y, de.loothub.client.Palette.c(MUTED), false);
				y += 10;
			}
		}

		// Zeilen des Job-Widgets
		if (tab == Tab.JOBS) {
			Component rowsTitle = Component.translatable("loothub.settings.job_widget.rows");
			g.drawString(font, rowsTitle, cl + 8 + (labelW - font.width(rowsTitle)) / 2, rowsLabelY + 7, TEXT, false);
		}
		for (Check ch : checks) {
			boolean on = ch.get().getAsBoolean();
			boolean hover = ch.contains(mouseX, mouseY) && mouseY >= top && mouseY < cb;
			g.fill(ch.x(), ch.y(), ch.x() + 9, ch.y() + 9, hover ? 0xFFFFFFFF : 0xFF000000);
			g.fill(ch.x() + 1, ch.y() + 1, ch.x() + 8, ch.y() + 8, on ? de.loothub.client.Palette.c(RED) : de.loothub.client.Theme.bg(TRACK_OFF));
			if (on) {
				g.fill(ch.x() + 3, ch.y() + 3, ch.x() + 6, ch.y() + 6, 0xFFE8E0E0);
			}
			g.drawString(font, ch.label(), ch.x() + 12, ch.y() + 1, on ? TEXT : de.loothub.client.Palette.c(FAINT), false);
		}
		// Farbfelder auf den Farbknöpfen
		int[] cols = {Theme.inner(), Theme.outer(), Theme.pulse()};
		for (int i = 0; i < 3; i++) {
			if (colorSwatches[i] != null) {
				int sx = colorSwatches[i][0];
				int sy = colorSwatches[i][1];
				g.fill(sx - 1, sy - 1, sx + 9, sy + 9, 0xFF000000);
				g.fill(sx, sy, sx + 8, sy + 8, 0xFF000000 | cols[i]);
			}
		}

		if (invHudSwatch != null) {
			g.fill(invHudSwatch[0] - 1, invHudSwatch[1] - 1, invHudSwatch[0] + 9, invHudSwatch[1] + 9, 0xFF000000);
			g.fill(invHudSwatch[0], invHudSwatch[1], invHudSwatch[0] + 8, invHudSwatch[1] + 8, 0xFF000000 | WidgetConfig.get().invHudColor);
		}

		if (tab == Tab.EXTRAS) {
		// YouTube Music: Status unter dem Schalter
		Component musicStatus;
		if (de.loothub.client.music.YtMusic.song() != null || de.loothub.client.music.YtMusic.status() == de.loothub.client.music.YtMusic.Status.OFF) {
			musicStatus = Component.translatable("loothub.settings.music.status."
					+ de.loothub.client.music.YtMusic.status().name().toLowerCase(java.util.Locale.ROOT));
		} else if (de.loothub.client.music.WindowsMedia.song() != null) {
			musicStatus = Component.translatable("loothub.settings.music.status.windows");
		} else if (de.loothub.client.music.WindowsMedia.active()) {
			musicStatus = Component.translatable("loothub.settings.music.status.windows_idle");
		} else {
			musicStatus = Component.translatable("loothub.settings.music.status."
					+ de.loothub.client.music.YtMusic.status().name().toLowerCase(java.util.Locale.ROOT));
		}
		g.drawString(font, musicStatus, cl + 8 + (labelW - font.width(musicStatus)) / 2, musicCardY + 35, de.loothub.client.Palette.c(FAINT), false);

		}
		g.disableScissor();

		renderTiles(g, mouseX, mouseY);
		renderChips(g, mouseX, mouseY);
		renderPicker(g, mouseX, mouseY);
		if (rowTip != null && pickButton == null) {
			g.setTooltipForNextFrame(font, rowTip, mouseX, mouseY);
		}

		// Scrollleiste
		int max = maxScroll();
		if (max > 0) {
			int trackH = cb - top;
			int barH = Math.max(16, trackH * trackH / (trackH + max));
			int barY = top + (trackH - barH) * scroll / max;
			g.fill(cr - 3, top, cr - 1, cb, 0x40FFFFFF);
			g.fill(cr - 3, barY, cr - 1, barY + barH, de.loothub.client.Palette.c(RED));
		}
	}

	private void renderVersion(GuiGraphics g) {
		Component name = Component.literal("Loothub+ ").withStyle(ChatFormatting.BOLD)
				.append(Component.literal(Updater.currentVersion()).withStyle(ChatFormatting.BOLD))
				.withStyle(s -> s.withColor(de.loothub.client.Palette.c(RED) & 0xFFFFFF));
		g.drawString(font, name, cl + 10, versionY + 8, TEXT, true);
		g.drawString(font, Component.translatable("loothub.settings.version.sub"), cl + 10, versionY + 22, de.loothub.client.Palette.c(FAINT), false);

		// Status-Kästchen oben rechts
		Component status;
		int color;
		switch (Updater.state()) {
			case CHECKING -> {
				status = Component.translatable("loothub.settings.status.checking");
				color = de.loothub.client.Palette.c(MUTED);
			}
			case UP_TO_DATE -> {
				status = Component.translatable("loothub.settings.status.up_to_date");
				color = GREEN;
			}
			case AVAILABLE, DOWNLOADING -> {
				status = Component.translatable("loothub.settings.status.available", Updater.latestVersion());
				color = GOLD;
			}
			case INSTALLED -> {
				status = Component.translatable("loothub.update.restart.tooltip");
				color = GREEN;
			}
			case ERROR -> {
				status = Updater.errorReason();
				color = de.loothub.client.Palette.c(RED);
			}
			default -> {
				status = Component.translatable("loothub.settings.status.idle");
				color = de.loothub.client.Palette.c(MUTED);
			}
		}
		int sw = font.width(status) + 10;
		int sx = cr - 8 - Math.max(sw, 100);
		int sy = versionY + 5;
		int w = Math.max(sw, 100);
		g.fill(sx, sy, sx + w, sy + 15, color);
		g.fill(sx + 1, sy + 1, sx + w - 1, sy + 14, de.loothub.client.Palette.c(0xFF0F0A0B));
		g.drawString(font, status, sx + (w - font.width(status)) / 2, sy + 4, color, false);
	}

	private String ellipsize(String s, int maxWidth) {
		if (maxWidth <= 0) {
			return "";
		}
		if (font.width(s) <= maxWidth) {
			return s;
		}
		int end = s.length();
		while (end > 0 && font.width(s.substring(0, end)) + font.width("…") > maxWidth) {
			end--;
		}
		return s.substring(0, end).stripTrailing() + "…";
	}

	private void drawToggle(GuiGraphics g, Toggle t, int mx, int my, boolean stateText) {
		boolean on = t.get().getAsBoolean();
		boolean hover = t.contains(mx, my);
		int track = on ? de.loothub.client.Palette.c(RED) : TRACK_OFF;
		if (MenuSkin.modern()) {
			// Modern: Schalter-Pille mit rundem Knopf
			MenuSkin.round(g, t.x(), t.y(), Toggle.W, Toggle.H, on ? MenuSkin.M_ACCENT : hover ? 0xFF4A505C : 0xFF3A3F4A);
			int kx = on ? t.x() + Toggle.W - 10 : t.x() + 2;
			MenuSkin.round(g, kx, t.y() + 2, 8, Toggle.H - 4, on ? 0xFFFFFFFF : MenuSkin.M_MUTED);
			if (stateText) {
				Component state = Component.translatable(on ? "loothub.settings.on" : "loothub.settings.off");
				g.drawString(font, state, t.x() + Toggle.W + 5, t.y() + 2, on ? MenuSkin.M_TEXT : MenuSkin.M_MUTED, false);
			}
			return;
		}
		g.fill(t.x(), t.y(), t.x() + Toggle.W, t.y() + Toggle.H, hover ? 0xFFFFFFFF : 0xFF000000);
		g.fill(t.x() + 1, t.y() + 1, t.x() + Toggle.W - 1, t.y() + Toggle.H - 1, track);
		int knobX = on ? t.x() + Toggle.W - 11 : t.x() + 1;
		g.fill(knobX, t.y() + 1, knobX + 10, t.y() + Toggle.H - 1, 0xFFE8E0E0);
		if (stateText) {
			Component state = Component.translatable(on ? "loothub.settings.on" : "loothub.settings.off");
			g.drawString(font, state, t.x() + Toggle.W + 5, t.y() + 2, on ? TEXT : de.loothub.client.Palette.c(FAINT), false);
		}
	}

	private static void box(GuiGraphics g, int x, int y, int w, int h) {
		if (MenuSkin.modern()) {
			MenuSkin.round(g, x, y, w, h, 0xFF1E2128);
			return;
		}
		MenuSkin.roundBorder(g, x, y, w, h, de.loothub.client.Theme.bg(CARD), de.loothub.client.Theme.bg(CARD_EDGE));
	}

	// ------------------------------------------------------------------ Eingabe

	/** Stern einer Karte: kompakt links neben dem Schalter, sonst oben rechts. */
	private int[] starPos(Card card) {
		return card.compact() ? new int[]{card.toggle().x() - 16, card.y() + 7} : new int[]{cr - 14, card.y() + 4};
	}

	private void star(GuiGraphics g, Card card, int mx, int my) {
		int[] p = starPos(card);
		boolean on = fav(card.titleKey());
		boolean hover = mx >= p[0] - 2 && mx < p[0] + 10 && my >= p[1] - 2 && my < p[1] + 10;
		if (on || hover) {
			g.drawString(font, on ? "★" : "☆", p[0], p[1], on ? 0xFFF2C14E : de.loothub.client.Palette.c(0xFFB9A9AB), false);
		} else {
			g.drawString(font, "☆", p[0], p[1], 0x40FFFFFF, false);
		}
	}

	private void newBadge(GuiGraphics g, int x, int y) {
		Component t = Component.translatable("loothub.settings.new");
		int w = font.width(t) + 4;
		g.fill(x, y, x + w, y + 10, de.loothub.client.Palette.c(0xFFE23B3B));
		g.drawString(font, t, x + 2, y + 1, 0xFFFFFFFF, false);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (clickPicker(event.x(), event.y())) {
			return true;
		}
		if (event.button() == 0 && event.y() >= top && event.y() < cb) {
			for (Card card : cards) {
				int[] p = starPos(card);
				if (event.x() >= p[0] - 2 && event.x() < p[0] + 10 && event.y() >= p[1] - 2 && event.y() < p[1] + 10) {
					java.util.List<String> f = WidgetConfig.get().settingsFavs;
					if (!f.remove(card.titleKey())) {
						f.add(card.titleKey());
					}
					WidgetConfig.get().save();
					if (favOnly) {
						needsRebuild = true;
					}
					return true;
				}
			}
		}
		searchFocused = searchBox != null && searchBox.isMouseOver(event.x(), event.y());
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (event.button() == 0 && event.y() >= top && event.y() < cb) {
			for (Group gr : groups) {
				if (event.x() >= cl && event.x() < cr && event.y() >= gr.y() && event.y() < gr.y() + HEADER_H) {
					if (!FLIPPED.remove(gr.key())) {
						FLIPPED.add(gr.key());
					}
					minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
							net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
					rebuildWidgets();
					return true;
				}
			}
			for (Check ch : checks) {
				if (ch.contains(event.x(), event.y())) {
					ch.set().accept(!ch.get().getAsBoolean());
					WidgetConfig.get().save();
					return true;
				}
			}
			for (Card card : cards) {
				Toggle t = card.toggle();
				// kompakte Zeile: Klick irgendwo auf die Zeile schaltet um
				boolean onRow = card.compact() && event.x() >= cl && event.x() < cr && event.y() >= card.y()
						&& event.y() < card.y() + card.h();
				if (t != null && (onRow || t.contains(event.x(), event.y()))) {
					t.set().accept(!t.get().getAsBoolean());
					WidgetConfig.get().save();
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (maxScroll() > 0 && mx >= cl && mx < cr && my >= top && my < cb) {
			int next = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(vertical * 20)));
			if (next != scroll) {
				scroll = next;
				rebuildWidgets();
			}
			return true;
		}
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public void onClose() {
		if (!home || favOnly) {
			goHome(); // Esc in einer Kategorie: zurück zur Übersicht
			return;
		}
		WidgetConfig.get().save();
		WidgetConfig c = WidgetConfig.get();
		de.loothub.client.pcg.TwitchChat.ensure(c.pcgEnabled, c.pcgChannel, c.pcgUser);
		super.onClose();
	}

	private static Component lookLabel(String part, boolean on) {
		return Component.translatable("loothub.settings.look_info." + part,
				Component.translatable(on ? "loothub.settings.on" : "loothub.settings.off")
						.withStyle(on ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY));
	}
}
