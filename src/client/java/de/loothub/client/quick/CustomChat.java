package de.loothub.client.quick;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;

import de.loothub.client.jobs.WidgetConfig;

/**
 * Eigener Chat: frei verschiebbare und skalierbare Fenster mit Tabs (eigene Regeln je Tab), Farben, Textgröße und
 * Ausblendzeit. Gezeichnet wird über Minecrafts eigene Chat-Schnittstelle – Links, Hover-Texte, Klicks und Shift-Klick
 * funktionieren dadurch wie im normalen Chat. Senden bleibt unverändert (normale Eingabezeile).
 */
public final class CustomChat {
	/** Ein Chat-Fenster (gespeichert). Position: Abstand links und unten in GUI-Pixeln. */
	public static final class Window {
		public int left = 2;
		public int bottom = 40;
		public int w = 320;
		public int h = 160;
		public int bg = 0x000000;
		public int opacity = 50;
		public int accent = 0xE23B3B;
		public int textScale = 100;
		public int fadeSec = 10;
		/** Dunkle Schrift (Uhrzeit, graue Ränge, »") mindestens so hell machen, in Prozent (0 = aus). */
		public int minBright = 65;
		public List<Tab> tabs = new ArrayList<>();
		public int active = 0;

		Tab tab() {
			if (tabs.isEmpty()) {
				tabs.add(new Tab());
			}
			active = Mth.clamp(active, 0, tabs.size() - 1);
			return tabs.get(active);
		}
	}

	/** Ein Tab mit Regeln: enthält eines der Wörter (leer = alles), enthält keines der Ausschluss-Wörter, nur Privat. */
	public static final class Tab {
		public String name = "Alle";
		public String include = "";
		public String exclude = "";
		public boolean privateOnly = false;
		/** Quellen (z. B. „Spieler-Chat“, „OPSUCHT“, „Privat“), mit Komma getrennt; leer = alle. */
		public String sources = "";
		/** Eigener Tab: was hier landet, erscheint in den anderen Tabs des Fensters nicht mehr. */
		public boolean exclusive = false;
		/** Ton abspielen, wenn eine neue Nachricht in diesem Tab landet (eigene Nachrichten nicht). */
		public boolean sound = false;

		public boolean hasSource(String src) {
			for (String x : sources == null ? new String[0] : sources.split(",")) {
				if (x.strip().equalsIgnoreCase(src)) {
					return true;
				}
			}
			return false;
		}

		/**
		 * Passt die Quelle? Feinere Quellen gehören zu einer größeren: „Handel“ und „Clan“ zum „Spieler-Chat“,
		 * „Freunde online“ zu „FREUNDE“. Ein Tab mit „Spieler-Chat“ zeigt sie also weiter – wer sie getrennt haben
		 * will, macht einen eigenen Tab („nur hier anzeigen“).
		 */
		public boolean accepts(String src) {
			if (hasSource(src)) {
				return true;
			}
			String parent = parentSource(src);
			return parent != null && hasSource(parent);
		}

		public void toggleSource(String src) {
			List<String> list = new ArrayList<>();
			boolean had = false;
			for (String x : sources == null ? new String[0] : sources.split(",")) {
				if (x.isBlank()) {
					continue;
				}
				if (x.strip().equalsIgnoreCase(src)) {
					had = true;
				} else {
					list.add(x.strip());
				}
			}
			if (!had) {
				list.add(src);
			}
			sources = String.join(",", list);
		}

		boolean matches(Msg m) {
			if (privateOnly && !m.pm) {
				return false;
			}
			if (sources != null && !sources.isBlank() && !accepts(m.source)) {
				return false;
			}
			if (any(exclude, m.low)) {
				return false;
			}
			return include == null || include.isBlank() || any(include, m.low);
		}

		static String first(String words, String low) {
			if (words == null || words.isBlank()) {
				return null;
			}
			for (String w : splitWords(words)) {
				String t = ChatLog.norm(w);
				if (!t.isEmpty() && low.contains(t)) {
					return w.strip();
				}
			}
			return null;
		}

		private static boolean any(String words, String low) {
			if (words == null || words.isBlank()) {
				return false;
			}
			for (String w : splitWords(words)) {
				String t = ChatLog.norm(w);
				if (!t.isEmpty() && low.contains(t)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * Filter-Einträge: neue Listen sind zeilenweise getrennt (damit ein Eintrag auch Kommas enthalten darf),
	 * ältere Einstellungen mit Komma werden weiter gelesen.
	 */
	public static String[] splitWords(String words) {
		if (words == null || words.isBlank()) {
			return new String[0];
		}
		return words.contains("\n") ? words.split("\n") : words.split(",");
	}

	public static String joinWords(java.util.List<String> list) {
		String joined = String.join("\n", list);
		// ein einzelner Eintrag ohne Zeilenumbruch: Zeilenumbruch anhängen, damit Kommas darin kein Trenner sind
		return list.size() == 1 ? joined + "\n" : joined;
	}

		public record Msg(long time, Component text, String low, boolean pm, String source, boolean own, String blockedBy) {
	}

	private record Line(FormattedCharSequence seq, long time, Msg msg) {
	}

	/** Zuletzt gezeichnete Zeilen im offenen Chat (für Rechtsklick). */
	private record Row(Window win, int x0, int y0, int x1, int y1, Msg msg, FormattedCharSequence seq, float scale) {
	}

	private static final List<Row> ROWS = new ArrayList<>();

	public static final String SRC_PLAYER = "Spieler-Chat", SRC_TRADE = "Handel", SRC_CLAN = "Clan", SRC_PM = "Privat",
			SRC_FRIENDS_ONLINE = "Freunde online";

	/** Herkunft einer (Server-)Nachricht von außen abfragen – z. B. um Spieler-Chat von Server-Meldungen zu trennen. */
	public static String sourceOf(String plain) {
		return source(plain, ChatLog.isPrivate(plain));
	}

	/** Größere Quelle, zu der eine feinere gehört (oder null). */
	static String parentSource(String src) {
		return switch (src) {
			case SRC_TRADE, SRC_CLAN -> SRC_PLAYER;
			case SRC_FRIENDS_ONLINE -> "FREUNDE";
			default -> null;
		};
	}

	/** Handel im Spieler-Chat: „vk“, „verkaufe“, „kaufe“, „tausche“, „suche“, „wer hat“ … */
	private static final java.util.regex.Pattern TRADE = java.util.regex.Pattern.compile(
			"(^|[^\\p{L}])(vk|verkauf\\p{L}*|kaufe|ankauf|tausch\\p{L}*|suche|wer hat|zu verkaufen|biete|zahle)([^\\p{L}]|$)");

	/**
	 * Herkunft einer Nachricht: Privat, Clan („@CLAN | …“), Handel (Spieler-Chat mit vk/kaufe/tausche …), Spieler-Chat
	 * („Rang | Name »“), Freunde online („FREUNDE » X ist nun online!“), oder das Wort vor „»“ (OPSUCHT, TWITCH …).
	 */
	static String source(String plain, boolean pm) {
		if (pm) {
			return SRC_PM;
		}
		// Rahmen/Zeilen vorne weg (z. B. „▍“ oder hervorgehobene Nachrichten „»⏎ PLATIN | Name » …⏎»“)
		String t = plain.replaceFirst("^[\\s»▍]*", "").replaceFirst("^[^\\p{L}\\[@]*", "")
				.replaceFirst("^\\[\\d{1,2}:\\d{2}(:\\d{2})?\\]\\s*", "").strip();
		int arrow = t.indexOf('»');
		if (arrow <= 0) {
			return "Sonstiges";
		}
		String head = t.substring(0, arrow).strip();
		if (head.startsWith("@") || head.equalsIgnoreCase("CLANS")) {
			return SRC_CLAN; // Clan-Chat und Clan-Meldungen (z. B. „CLANS » 545.000$ eingezahlt“)
		}
		if (head.contains("|") || head.contains("┃") || head.contains("❘")) {
			String body = t.substring(arrow + 1).toLowerCase(Locale.ROOT);
			return TRADE.matcher(body).find() ? SRC_TRADE : SRC_PLAYER;
		}
		if (head.equalsIgnoreCase("FREUNDE")) {
			String body = t.substring(arrow + 1).toLowerCase(Locale.ROOT);
			if (body.contains("ist nun online") || body.contains("ist nun offline")) {
				return SRC_FRIENDS_ONLINE;
			}
		}
		head = head.replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
		if (head.isEmpty() || head.length() > 20 || head.contains(" ")) {
			return "Spieler-Chat";
		}
		return head.toUpperCase(Locale.ROOT);
	}

	/** Bisher gesehene Quellen (gespeichert), „Spieler-Chat“ und „Privat“ immer dabei. */
	private static final String[] FIXED_SOURCES = {SRC_FRIENDS_ONLINE, SRC_TRADE, SRC_CLAN, SRC_PM, SRC_PLAYER};
	private static final long SOURCE_KEEP_MS = 14L * 24 * 3600_000L;
	private static final Map<String, Integer> SOURCE_HITS = new java.util.HashMap<>();
	private static boolean sourcesPruned;

	/**
	 * Neue Quelle erst nach 3 Nachrichten als Schalter anbieten (einmalige Wörter wie „MCV-2021-001“ nicht);
	 * zuletzt-gesehen merken, damit Quellen, die 14 Tage nicht mehr kamen, wieder verschwinden.
	 */
	private static void learnSource(String src) {
		WidgetConfig c = WidgetConfig.get();
		if (c.chatSourceSeen == null) {
			c.chatSourceSeen = new java.util.HashMap<>();
		}
		long now = System.currentTimeMillis();
		List<String> known = knownSources();
		if (known.contains(src)) {
			Long last = c.chatSourceSeen.get(src);
			if (last == null || now - last > 3600_000L) {
				c.chatSourceSeen.put(src, now); // höchstens stündlich speichern
				c.save();
			}
			return;
		}
		if (SOURCE_HITS.merge(src, 1, Integer::sum) >= 3 && known.size() < 30) {
			known.add(src);
			c.chatSourceSeen.put(src, now);
			c.save();
		}
	}

	public static List<String> knownSources() {
		WidgetConfig c = WidgetConfig.get();
		if (c.chatSources == null) {
			c.chatSources = new ArrayList<>();
		}
		if (!sourcesPruned) {
			// Aufräumen: Quellen ohne Treffer seit 14 Tagen (oder alte ohne Datum) weg – außer ein Tab nutzt sie
			sourcesPruned = true;
			if (c.chatSourceSeen == null) {
				c.chatSourceSeen = new java.util.HashMap<>();
			}
			long now = System.currentTimeMillis();
			java.util.Set<String> used = new java.util.HashSet<>();
			for (Window w : c.chatWindows == null ? List.<Window>of() : c.chatWindows) {
				for (Tab t : w.tabs) {
					for (String x : t.sources == null ? new String[0] : t.sources.split(",")) {
						used.add(x.strip().toLowerCase(Locale.ROOT));
					}
				}
			}
			java.util.Set<String> fixed = java.util.Set.of(FIXED_SOURCES);
			boolean changed = c.chatSources.removeIf(x -> !fixed.contains(x) && !used.contains(x.toLowerCase(Locale.ROOT))
					&& (x.equals("CLANS") || now - c.chatSourceSeen.getOrDefault(x, 0L) > SOURCE_KEEP_MS));
			if (changed) {
				c.save();
			}
		}
		for (String d : FIXED_SOURCES) {
			if (!c.chatSources.contains(d)) {
				c.chatSources.add(0, d);
			}
		}
		return c.chatSources;
	}

	/** Sichtbar in diesem Tab? Ein „eigener Tab“ nimmt seine Nachrichten den anderen Tabs weg. */
	/** Eigene Nachricht: der eigene Name steht vor dem ersten „»“. */
	public static boolean isOwn(String plain) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return false;
		}
		String me = mc.player.getGameProfile().name().toLowerCase(Locale.ROOT);
		String low = plain.toLowerCase(Locale.ROOT);
		int arrow = low.indexOf('»');
		if (arrow <= 0) {
			return false;
		}
		return java.util.regex.Pattern.compile("(^|[^a-z0-9_])" + java.util.regex.Pattern.quote(me) + "($|[^a-z0-9_])")
				.matcher(low.substring(0, arrow)).find();
	}

	/** Warum ist die Nachricht in diesem Tab nicht zu sehen? null = sie ist zu sehen. */
	static String reason(Window w, Tab tab, Msg m) {
		if (m.blockedBy != null) {
			return Component.translatable("loothub.chat.why.global", m.blockedBy).getString();
		}
		if (shows(w, tab, m)) {
			return null;
		}
		if (tab.privateOnly && !m.pm) {
			return Component.translatable("loothub.chat.why.private").getString();
		}
		if (tab.sources != null && !tab.sources.isBlank() && !tab.accepts(m.source)) {
			return Component.translatable("loothub.chat.why.source", m.source).getString();
		}
		String ex = Tab.first(tab.exclude, m.low);
		if (ex != null) {
			return Component.translatable("loothub.chat.why.exclude", ex).getString();
		}
		if (tab.include != null && !tab.include.isBlank() && Tab.first(tab.include, m.low) == null) {
			return Component.translatable("loothub.chat.why.include").getString();
		}
		for (Tab o : w.tabs) {
			if (o != tab && o.exclusive && o.matches(m)) {
				return Component.translatable("loothub.chat.why.tab", o.name).getString();
			}
		}
		return "?";
	}

	static boolean shows(Window w, Tab tab, Msg m) {
		if (m.blockedBy != null) {
			return false;
		}
		// Eigene Nachrichten bleiben sichtbar – in jedem Tab, der ihre Quelle zeigt, auch wenn „Enthält“ oder andere
		// Tabs sie sonst ausblenden würden. Nur „Enthält nicht“ dieses Tabs gilt auch für sie.
		if (m.own && (tab.sources == null || tab.sources.isBlank() || tab.accepts(m.source))
				&& Tab.first(tab.exclude, m.low) == null) {
			return true;
		}
		if (!tab.matches(m)) {
			return false;
		}
		if (!tab.exclusive) {
			for (Tab o : w.tabs) {
				if (o != tab && o.exclusive && o.matches(m)) {
					return false;
				}
			}
		}
		return true;
	}

	private static final class Cache {
		int version = -1, width = -1;
		boolean debug;
		List<Line> lines = List.of();
	}

	private static final int MAX = 1000;
	private static final int HEADER = 12;
	private static final int BTN = 11;
	private static final List<Msg> MESSAGES = new ArrayList<>();
	private static int version;
	private static final Map<Tab, Cache> CACHE = new IdentityHashMap<>();
	private static final Map<Tab, Integer> UNREAD = new IdentityHashMap<>();
	private static final Map<Window, Integer> SCROLL = new IdentityHashMap<>();

	// Suche im Chat (nur im offenen Chat, ein Fenster zur Zeit)
	private static Window searchWin;
	private static String searchQuery = "";
	private static boolean searchFocused;

	// Ziehen
	private static Window dragWin;
	/** Tab wird gerade mit der Maus verschoben: Fenster, Tab und Startpunkt. */
	private static Window tabDragWin;
	private static Tab tabDrag;
	private static double tabGrabX;
	private static boolean tabMoved;
	/** 0 = verschieben, sonst Ecke: 1 oben links, 2 oben rechts, 3 unten links, 4 unten rechts. */
	private static int corner;
	private static final int GRIP = 6;
	private static double grabX, grabY;
	private static int startW, startH, startLeft, startBottom;

	private CustomChat() {
	}

	/** Zuletzt gesehen: der Chat wurde im offenen Zustand gezeichnet (auch im Chat von LabyMod). */
	private static volatile long focusedAt;
	private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

	public static void noteRender(boolean focused) {
		if (focused) {
			focusedAt = System.currentTimeMillis();
			Screen s = Minecraft.getInstance().screen;
			if (s != null && LOGGED.add(s.getClass().getName())) {
				de.loothub.Loothub.LOGGER.info("Loothub: Chat offen in Bildschirm {}", s.getClass().getName());
			}
		}
	}

	/** Ist dieser Bildschirm der offene Chat (Minecraft, LabyMod oder eine andere Mod)? */
	public static boolean chatOpen(Screen screen) {
		if (screen == null || screen instanceof de.loothub.client.LoothubScreen) {
			return false;
		}
		return screen instanceof net.minecraft.client.gui.screens.ChatScreen
				|| System.currentTimeMillis() - focusedAt < 300 && screen == Minecraft.getInstance().screen
				|| screen.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("chat");
	}

	public static boolean active() {
		return WidgetConfig.get().customChat;
	}

	public static List<Window> windows() {
		WidgetConfig c = WidgetConfig.get();
		if (c.chatWindows == null) {
			c.chatWindows = new ArrayList<>();
		}
		if (c.chatWindows.isEmpty()) {
			Window w = new Window();
			w.tabs.add(new Tab());
			c.chatWindows.add(w);
		}
		return c.chatWindows;
	}

	// ------------------------------------------------------------------ Nachrichten

	/** Vom globalen Filter ausgeblendete Nachricht – nur im Prüfmodus sichtbar. */
	public static synchronized void addBlocked(Component message, String word) {
		String plain = net.minecraft.ChatFormatting.stripFormatting(message.getString());
		boolean pm = ChatLog.isPrivate(plain);
		MESSAGES.add(new Msg(System.currentTimeMillis(), message, ChatLog.norm(plain), pm, source(plain, pm), false, word));
		if (MESSAGES.size() > MAX) {
			MESSAGES.remove(0);
		}
		version++;
	}

	/** Prüfmodus je Fenster: auch ausgeblendete Nachrichten zeigen, mit Grund. */
	private static final java.util.Set<Window> DEBUG = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

	/** Fertige Chat-Nachricht (mit Uhrzeit usw.) übernehmen. */
	public static synchronized void add(Component message) {
		String plain = net.minecraft.ChatFormatting.stripFormatting(message.getString());
		boolean pm = ChatLog.isPrivate(plain);
		Msg m = new Msg(System.currentTimeMillis(), message, ChatLog.norm(plain), pm, source(plain, pm), isOwn(plain), null);
		learnSource(m.source());
		MESSAGES.add(m);
		if (MESSAGES.size() > MAX) {
			MESSAGES.remove(0);
		}
		version++;
		if (!active()) {
			return;
		}
		boolean ping = false;
		for (Window w : windows()) {
			Tab current = w.tab();
			for (Tab t : w.tabs) {
				boolean in = shows(w, t, m);
				if (t != current && in) {
					UNREAD.merge(t, 1, Integer::sum);
				}
				if (in && t.sound && !m.own()) {
					ping = true;
				}
				if (in) {
					LAST_IN.put(w, m.time()); // Fenster bei neuer Nachricht (egal welcher Tab) kurz ganz einblenden
				}
			}
			Integer s = SCROLL.get(w);
			if (s != null && s > 0 && shows(w, current, m)) {
				SCROLL.put(w, s + 1); // beim Zurückscrollen bleibt die Ansicht stehen
			}
		}
		if (ping && m.time() - lastPing > 800L) { // bei vielen Nachrichten auf einmal nur ein Ton
			lastPing = m.time();
			de.loothub.client.Sounds.chat();
		}
	}

	private static long lastPing;
	private static final Map<Window, Long> LAST_IN = new java.util.WeakHashMap<>();

	private static synchronized List<Line> lines(Window w, Tab tab, int width) {
		Cache c = CACHE.computeIfAbsent(tab, k -> new Cache());
		boolean dbg = DEBUG.contains(w);
		int added = version - c.version;
		if (c.version >= 0 && !dbg && c.width == width && c.debug == dbg && added > 0 && added <= MESSAGES.size()) {
			// Nur neue Nachrichten dazu (jede Versions-Erhöhung ist eine neue Nachricht): nicht den ganzen Verlauf neu
			// umbrechen – spart bei vollem Chat und mehreren Tabs viel Zeit
			Font font = Minecraft.getInstance().font;
			long oldest = MESSAGES.isEmpty() ? 0 : MESSAGES.get(0).time();
			List<Line> out = c.lines;
			while (!out.isEmpty() && out.get(0).msg().time() < oldest) {
				out.remove(0); // aus dem Verlauf gefallen
			}
			for (int i = MESSAGES.size() - added; i < MESSAGES.size(); i++) {
				Msg m = MESSAGES.get(i);
				if (shows(w, tab, m)) {
					for (FormattedCharSequence seq : font.split(m.text(), Math.max(20, width))) {
						out.add(new Line(seq, m.time(), m));
					}
				}
			}
			c.version = version;
			return out;
		}
		if (c.version != version || c.width != width || c.debug != dbg) {
			c.debug = dbg;
			Font font = Minecraft.getInstance().font;
			List<Line> out = new ArrayList<>();
			for (Msg m : MESSAGES) {
				Component text = m.text();
				boolean show = shows(w, tab, m);
				if (!show && dbg) {
					text = Component.literal("⛔ " + reason(w, tab, m) + " │ ").withStyle(ChatFormatting.RED).append(
							m.text().copy().withStyle(st -> st.withStrikethrough(true)));
					show = true;
				}
				if (show) {
					for (FormattedCharSequence s : font.split(text, Math.max(20, width))) {
						out.add(new Line(s, m.time(), m));
					}
				}
			}
			c.lines = out;
			c.version = version;
			c.width = width;
		}
		return c.lines;
	}

	/** Nach Regel-Änderungen neu aufbauen. */
	public static synchronized void invalidate() {
		CACHE.clear();
		UNREAD.clear();
	}

	// ------------------------------------------------------------------ Geometrie

	private static int sw() {
		return Minecraft.getInstance().getWindow().getGuiScaledWidth();
	}

	private static int sh() {
		return Minecraft.getInstance().getWindow().getGuiScaledHeight();
	}

	/** {links, oben, breite, höhe} des Nachrichtenbereichs (Kopfzeile liegt darüber). */
	static int[] box(Window w) {
		int sw = sw(), sh = sh();
		w.w = Mth.clamp(w.w, 80, Math.max(80, sw - 4));
		w.h = Mth.clamp(w.h, 30, Math.max(30, sh - HEADER - 20));
		int left = Mth.clamp(w.left, 0, Math.max(0, sw - w.w));
		int bottom = Mth.clamp(w.bottom, 0, Math.max(0, sh - w.h - HEADER));
		return new int[]{left, sh - bottom - w.h, w.w, w.h};
	}

	private static float scale(Window w) {
		return Mth.clamp(w.textScale, 50, 200) / 100F;
	}

	// ------------------------------------------------------------------ Zeichnen

	/** Ersetzt das Zeichnen des normalen Chats (auch für Hover und Klick-Erkennung). */
	public static void render(ChatComponent.ChatGraphicsAccess a, boolean focused) {
		if (Minecraft.getInstance().options.chatVisibility().get() == net.minecraft.world.entity.player.ChatVisiblity.HIDDEN) {
			return;
		}
		long now = System.currentTimeMillis();
		if (focused) {
			ROWS.clear();
		} else if (searchWin != null) {
			closeSearch(); // Chat zu: Suche beenden
		}
		for (Window w : windows()) {
			int[] b = box(w);
			float s = scale(w);
			int lineH = Math.max(1, Math.round(9 * s));
			int bgA = Mth.clamp(w.opacity, 0, 100) * 255 / 100;
			Tab tab = w.tab();
			List<Line> lines = lines(w, tab, (int) ((b[2] - 6) / s));
			if (focused && searchWin == w && !searchQuery.isBlank()) {
				lines = filter(lines);
			}
			int visible = Math.max(1, (b[3] - 2) / lineH);
			int scroll = SCROLL.getOrDefault(w, 0);
			scroll = Mth.clamp(scroll, 0, Math.max(0, lines.size() - visible));
			SCROLL.put(w, scroll);

			// Chat zu: bei einer neuen Nachricht (in irgendeinem Tab) das ganze Fenster mit Tabs so lange zeigen wie
			// die Nachrichten sichtbar bleiben – so sieht man auch, in welchem Tab etwas Neues ist
			long life = Math.max(1, w.fadeSec) * 1000L;
			long sinceNew = now - LAST_IN.getOrDefault(w, 0L);
			boolean shown = !focused && sinceNew < life;
			if (focused || shown) {
				int a0 = shown ? (int) (bgA * Mth.clamp((life - sinceNew) / 1000F, 0F, 1F)) : bgA;
				a.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], (a0 << 24) | (w.bg & 0xFFFFFF));
				header(a, w, b);
				corners(a, w, b);
			}
			if (focused) {
				// Bildlaufleiste
				if (lines.size() > visible) {
					int barH = Math.max(6, b[3] * visible / lines.size());
					int barY = b[1] + b[3] - barH - (b[3] - barH) * scroll / Math.max(1, lines.size() - visible);
					a.fill(b[0] + b[2] - 2, barY, b[0] + b[2], barY + barH, 0xC0000000 | (w.accent & 0xFFFFFF));
				}
			}
			// Nachrichten von unten nach oben
			for (int i = 0; i < visible; i++) {
				int idx = lines.size() - 1 - scroll - i;
				if (idx < 0) {
					break;
				}
				Line l = lines.get(idx);
				float alpha = 1F;
				if (!focused) {
					long age = now - l.time();
					if (age >= life && !shown) {
						break;
					}
					// solange das Fenster eingeblendet ist, bleiben auch ältere Zeilen lesbar
					alpha = shown ? Mth.clamp((life - sinceNew) / 1000F, 0F, 1F) : Mth.clamp((life - age) / 1000F, 0F, 1F);
					if (!shown) {
						int la = (int) (bgA * alpha);
						a.fill(b[0], b[1] + b[3] - (i + 1) * lineH, b[0] + b[2], b[1] + b[3] - i * lineH, (la << 24) | (w.bg & 0xFFFFFF));
					}
				}
				int y = b[1] + b[3] - (i + 1) * lineH;
				if (focused) {
					ROWS.add(new Row(w, b[0], y, b[0] + b[2], y + lineH, l.msg(), l.seq(), s));
				}
				text(a, b[0] + 3, y + Math.max(0, (lineH - Math.round(8 * s)) / 2), s, alpha, brighten(l.seq(), w.minBright));
			}
		}
	}

	/** Zu dunkle Schriftfarben aufhellen (nur Anzeige; Klick- und Hover-Infos bleiben). */
	private static FormattedCharSequence brighten(FormattedCharSequence seq, int minPct) {
		if (minPct <= 0) {
			return seq;
		}
		int min = Mth.clamp(minPct, 0, 100) * 255 / 100;
		return sink -> seq.accept((index, style, cp) -> {
			TextColor tc = style.getColor();
			if (tc != null) {
				int c = tc.getValue();
				int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
				int v = Math.max(r, Math.max(g, b));
				if (v < min) {
					if (v == 0) {
						r = g = b = min;
					} else {
						// Farbton behalten, Helligkeit anheben und etwas Richtung Weiß mischen
						float f = min / (float) v;
						r = Math.min(255, Math.round(r * f + (min - v) * 0.35F));
						g = Math.min(255, Math.round(g * f + (min - v) * 0.35F));
						b = Math.min(255, Math.round(b * f + (min - v) * 0.35F));
					}
					style = style.withColor(TextColor.fromRgb((r << 16) | (g << 8) | b));
				}
			}
			return sink.accept(index, style, cp);
		});
	}

	private static void text(ChatComponent.ChatGraphicsAccess a, float x, float y, float s, float alpha, FormattedCharSequence seq) {
		a.updatePose(m -> {
			m.translate(x, y);
			m.scale(s, s);
		});
		a.handleMessage(0, alpha, seq);
		a.updatePose(m -> {
			m.scale(1 / s, 1 / s);
			m.translate(-x, -y);
		});
	}

	private static FormattedCharSequence label(String s, int rgb) {
		return Component.literal(s).withStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb & 0xFFFFFF))).getVisualOrderText();
	}

	/** Kopfzeile mit Tabs, „+“, Einstellungen, neues Fenster, schließen und Größen-Griff. */
	private static void header(ChatComponent.ChatGraphicsAccess a, Window w, int[] b) {
		int top = b[1] - HEADER;
		int accent = 0xFF000000 | (w.accent & 0xFFFFFF);
		a.fill(b[0], top, b[0] + b[2], b[1], 0xE0100A0C);
		a.fill(b[0], b[1] - 1, b[0] + b[2], b[1], accent);
		List<Hit> headerHits = hits(w, b);
		for (Hit h : headerHits) {
			switch (h.kind) {
				case SEARCH -> text(a, h.x + 2, top + 2, 1F, 1F, label("⌕", searchWin == w ? (w.accent & 0xFFFFFF) : 0xD0D0D0));
				case DEBUG -> text(a, h.x + 2, top + 2, 1F, 1F, label("?", DEBUG.contains(w) ? 0xFF5555 : 0x9A9A9A));
				case SEARCH_FIELD -> {
					a.fill(h.x + 1, top + 1, h.x + h.w, b[1] - 2, searchFocused ? 0xFF000000 : 0xC0000000);
					boolean blink = searchFocused && (System.currentTimeMillis() / 500) % 2 == 0;
					String shown = searchQuery.isEmpty() && !searchFocused ? "" : searchQuery + (blink ? "_" : "");
					Font f = Minecraft.getInstance().font;
					String count = searchQuery.isBlank() ? "" : "  " + searchCount + " ✓";
					int room = h.w - 8 - f.width(count);
					if (f.width(shown) > room) {
						shown = f.plainSubstrByWidth(shown, room, true);
					}
					if (searchQuery.isEmpty() && !searchFocused) {
						text(a, h.x + 4, top + 2, 1F, 1F, label(Component.translatable("loothub.chat.search").getString(), 0x8A8A8A));
					} else {
						text(a, h.x + 4, top + 2, 1F, 1F, label(shown, 0xFFFFFF));
					}
					if (!count.isEmpty()) {
						text(a, h.x + h.w - 4 - f.width(count), top + 2, 1F, 1F, label(count, searchCount > 0 ? 0x55E06A : 0xFF6666));
					}
				}
				case SEARCH_CLOSE -> text(a, h.x + 2, top + 2, 1F, 1F, label("✕", 0xFFAA55));
				case TAB -> {
					Tab t = w.tabs.get(h.index);
					boolean sel = h.index == w.active;
					if (sel) {
						a.fill(h.x, top, h.x + h.w, b[1] - 1, 0x60000000 | (w.accent & 0xFFFFFF));
					}
					text(a, h.x + 4, top + 2, 1F, 1F, label(tabLabel(t), sel ? 0xFFFFFF : 0xB9A9AB));
				}
				case ADD_TAB -> text(a, h.x + 3, top + 2, 1F, 1F, label("+", 0x55E06A));
				case MORE_TABS -> {
					// versteckte Tabs: Anzahl, rot wenn dort Ungelesenes liegt
					boolean unread = false;
					java.util.Set<Integer> vis = new java.util.HashSet<>();
					for (Hit o : headerHits) {
						if (o.kind == Kind.TAB) {
							vis.add(o.index);
						}
					}
					int hiddenUnread = 0;
					for (int i = 0; i < w.tabs.size(); i++) {
						if (!vis.contains(i)) {
							hiddenUnread += UNREAD.getOrDefault(w.tabs.get(i), 0);
						}
					}
					unread = hiddenUnread > 0;
					// rot mit Zahl der ungelesenen Nachrichten in den versteckten Tabs, sonst Anzahl versteckter Tabs
					String n = unread ? (hiddenUnread > 99 ? "99+" : String.valueOf(hiddenUnread)) : String.valueOf(h.index);
					text(a, h.x + 2, top + 2, 1F, 1F, label("▾" + n, unread ? 0xFF5555 : 0xD0D0D0));
				}
				case SETTINGS -> text(a, h.x + 2, top + 2, 1F, 1F, label("⚙", 0xD0D0D0));
				case NEW_WINDOW -> text(a, h.x + 2, top + 2, 1F, 1F, label("❐", 0xD0D0D0));
				case CLOSE -> text(a, h.x + 2, top + 2, 1F, 1F, label("✕", 0xFF6666));
				default -> {
				}
			}
		}
	}

	/** Kleine Winkel an allen vier Ecken: dort lässt sich die Größe ändern. */
	private static void corners(ChatComponent.ChatGraphicsAccess a, Window w, int[] b) {
		int c = 0xFF000000 | (w.accent & 0xFFFFFF);
		int x0 = b[0], x1 = b[0] + b[2], y0 = b[1] - HEADER, y1 = b[1] + b[3], L = 5;
		a.fill(x0, y0, x0 + L, y0 + 1, c);
		a.fill(x0, y0, x0 + 1, y0 + L, c);
		a.fill(x1 - L, y0, x1, y0 + 1, c);
		a.fill(x1 - 1, y0, x1, y0 + L, c);
		a.fill(x0, y1 - 1, x0 + L, y1, c);
		a.fill(x0, y1 - L, x0 + 1, y1, c);
		a.fill(x1 - L, y1 - 1, x1, y1, c);
		a.fill(x1 - 1, y1 - L, x1, y1, c);
	}

	private static String tabLabel(Tab t) {
		int n = UNREAD.getOrDefault(t, 0);
		return n > 0 ? t.name + " (" + (n > 99 ? "99+" : n) + ")" : t.name;
	}

	// ------------------------------------------------------------------ Klickflächen

	private static final int MORE_W = 18;

	private enum Kind {
		TAB, ADD_TAB, MORE_TABS, SETTINGS, NEW_WINDOW, CLOSE, MOVE, SEARCH, SEARCH_FIELD, SEARCH_CLOSE, DEBUG
	}

	private record Hit(Kind kind, int index, int x, int w) {
	}

	private static List<Hit> hits(Window w, int[] b) {
		Font font = Minecraft.getInstance().font;
		List<Hit> out = new ArrayList<>();
		int right = b[0] + b[2];
		right -= 3;
		if (windows().size() > 1) {
			out.add(new Hit(Kind.CLOSE, 0, right - BTN, BTN));
			right -= BTN;
		}
		out.add(new Hit(Kind.NEW_WINDOW, 0, right - BTN, BTN));
		right -= BTN;
		out.add(new Hit(Kind.SETTINGS, 0, right - BTN, BTN));
		right -= BTN;
		out.add(new Hit(Kind.SEARCH, 0, right - BTN, BTN));
		right -= BTN;
		out.add(new Hit(Kind.DEBUG, 0, right - BTN, BTN));
		right -= BTN + 2;
		int x = b[0];
		if (searchWin == w) {
			out.add(new Hit(Kind.SEARCH_CLOSE, 0, right - BTN, BTN));
			out.add(new Hit(Kind.SEARCH_FIELD, 0, x, right - BTN - x));
			return out;
		}
		int[] widths = new int[w.tabs.size()];
		int total = 0;
		for (int i = 0; i < w.tabs.size(); i++) {
			widths[i] = font.width(tabLabel(w.tabs.get(i))) + 8;
			total += widths[i];
		}
		if (x + total <= right - BTN) {
			for (int i = 0; i < w.tabs.size(); i++) {
				out.add(new Hit(Kind.TAB, i, x, widths[i]));
				x += widths[i];
			}
			out.add(new Hit(Kind.ADD_TAB, 0, x, BTN));
			return out;
		}
		// Zu viele Tabs für die Breite: so viele wie passen (der gewählte immer), Rest hinter „▾“
		int limit = right - BTN - MORE_W;
		java.util.List<Integer> shown = new ArrayList<>();
		int used = 0;
		for (int i = 0; i < w.tabs.size(); i++) {
			if (x + used + widths[i] > limit) {
				break;
			}
			shown.add(i);
			used += widths[i];
		}
		int act = Mth.clamp(w.active, 0, w.tabs.size() - 1);
		if (!shown.contains(act)) {
			while (!shown.isEmpty() && x + used + widths[act] > limit) {
				used -= widths[shown.remove(shown.size() - 1)];
			}
			shown.add(act);
		}
		for (int i : shown) {
			int tw = Math.min(widths[i], Math.max(BTN, limit - x));
			out.add(new Hit(Kind.TAB, i, x, tw));
			x += tw;
		}
		out.add(new Hit(Kind.MORE_TABS, w.tabs.size() - shown.size(), x, MORE_W));
		out.add(new Hit(Kind.ADD_TAB, 0, x + MORE_W, BTN));
		return out;
	}

	private static Window windowAt(double mx, double my, boolean headerOnly) {
		List<Window> ws = windows();
		for (int i = ws.size() - 1; i >= 0; i--) {
			int[] b = box(ws.get(i));
			int top = b[1] - HEADER;
			int bottom = headerOnly ? b[1] : b[1] + b[3];
			if (mx >= b[0] && mx < b[0] + b[2] && my >= top && my < bottom) {
				return ws.get(i);
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ Maus im Chat

	public static void register() {
		// Für jeden Bildschirm anmelden und erst beim Klick prüfen, ob es der offene Chat ist
		ScreenEvents.AFTER_INIT.register((client, screen, sw, sh) -> {
			if (screen instanceof de.loothub.client.LoothubScreen) {
				return;
			}
			ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !active() || !chatOpen(s) || !click(s, e));
			ScreenMouseEvents.allowMouseDrag(screen).register((s, e, dx, dy) -> !active() || !drag(e));
			ScreenMouseEvents.allowMouseRelease(screen).register((s, e) -> {
				if (tabDrag != null) {
					boolean moved = tabMoved;
					if (moved) {
						dropTabOutside(e);
					}
					tabDrag = null;
					tabDragWin = null;
					if (moved) {
						WidgetConfig.get().save();
						return false;
					}
					return true;
				}
				if (dragWin != null) {
					dragWin = null;
					WidgetConfig.get().save();
					return false;
				}
				return true;
			});
			ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, h, v) -> !active() || !chatOpen(s) || !scroll(mx, my, v));
		});
	}

	/** Spielername unter dem Mauszeiger in einer Chat-Zeile (nur Spieler, die gerade online sind), sonst null. */
	private static String playerAt(Row r, double mx) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.getConnection() == null) {
			return null;
		}
		StringBuilder sb = new StringBuilder();
		r.seq().accept((i, style, cp) -> {
			sb.appendCodePoint(cp);
			return true;
		});
		String text = sb.toString();
		Font f = mc.font;
		float rel = (float) ((mx - r.x0() - 3) / r.scale());
		if (rel < 0) {
			return null;
		}
		int idx = f.plainSubstrByWidth(text, Math.round(rel)).length();
		if (idx >= text.length()) {
			return null;
		}
		int a = idx, b = idx;
		while (a > 0 && isNameChar(text.charAt(a - 1))) {
			a--;
		}
		while (b < text.length() && isNameChar(text.charAt(b))) {
			b++;
		}
		if (b - a < 3) {
			return null;
		}
		String word = text.substring(a, b);
		for (var info : mc.getConnection().getOnlinePlayers()) {
			if (info.getProfile().name().equalsIgnoreCase(word)) {
				return info.getProfile().name();
			}
		}
		// Nicht in der Tab-Liste (z. B. in der Farmwelt sieht man nur die Spieler dieser Welt, der Chat ist aber
		// serverweit): Name an der typischen Stelle erkennen – vor „»“ („Rang | Name »“) oder in „[Name -> Mir]“
		if (!word.matches("[A-Za-z0-9_]{3,16}")) {
			return null;
		}
		String after = text.substring(b).stripLeading();
		String before = text.substring(0, a).stripTrailing();
		// Kopf einer Spieler- oder Clan-Nachricht: „Rang | Name »“, „@CLAN | (cb3) Rang Name »“
		String headPart = before.contains("»") ? before.substring(before.lastIndexOf('»') + 1) : before;
		boolean head = after.startsWith("»") && (headPart.contains("|") || headPart.contains("┃") || headPart.contains("❘"));
		boolean pm = (after.startsWith("->") && before.endsWith("[")) || (before.endsWith("->") && after.startsWith("]"));
		if (head || pm) {
			return word.equalsIgnoreCase("Mir") ? null : word;
		}
		return null;
	}

	private static void playerMenu(Screen screen, Row r, String player, int x, int y) {
		Minecraft mc = Minecraft.getInstance();
		List<de.loothub.client.MoreMenuScreen.Entry> items = new ArrayList<>();
		items.add(new de.loothub.client.MoreMenuScreen.Entry(Component.translatable("loothub.chat.menu.msg", player),
				() -> mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("/msg " + player + " ", false))));
		items.add(new de.loothub.client.MoreMenuScreen.Entry(Component.translatable("loothub.chat.menu.tab"), () -> {
			openPlayerTab(r.win(), player);
			mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
		}));
		items.add(new de.loothub.client.MoreMenuScreen.Entry(Component.translatable("loothub.chat.menu.friend"), () -> {
			if (mc.player != null) {
				mc.player.connection.sendCommand("friend add " + player);
			}
			mc.setScreen(null);
		}));
		items.add(new de.loothub.client.MoreMenuScreen.Entry(Component.translatable("loothub.chat.menu.assign"),
				() -> mc.setScreen(new ChatAssignScreen(r.win(), r.msg()))));
		mc.setScreen(new de.loothub.client.MoreMenuScreen(screen, x, y, items, true));
	}

	/** Eigener Tab für einen Spieler: alles, was seinen Namen enthält (Chat, Privat, Clan); gibt es ihn schon, wird er gewählt. */
	static void openPlayerTab(Window w, String player) {
		for (int i = 0; i < w.tabs.size(); i++) {
			Tab t = w.tabs.get(i);
			if (t.name.equalsIgnoreCase(player)) {
				w.active = i;
				WidgetConfig.get().save();
				return;
			}
		}
		Tab t = new Tab();
		t.name = player;
		t.include = player;
		w.tabs.add(t);
		w.active = w.tabs.size() - 1;
		WidgetConfig.get().save();
	}

	private static boolean isNameChar(char c) {
		return Character.isLetterOrDigit(c) || c == '_';
	}

	private static boolean click(Screen screen, MouseButtonEvent e) {
		searchFocused = false; // wird unten wieder gesetzt, wenn ins Suchfeld geklickt wurde
		int[] cg = e.button() == 0 ? cornerAt(e.x(), e.y()) : null;
		if (cg != null) {
			startDrag(windows().get(cg[0]), cg[1], e);
			return true;
		}
		Window w = windowAt(e.x(), e.y(), true);
		if (w == null) {
			if (e.button() == 1) {
				for (Row r : new ArrayList<>(ROWS)) {
					if (e.x() >= r.x0() && e.x() < r.x1() && e.y() >= r.y0() && e.y() < r.y1()) {
						// Rechtsklick auf einen Spielernamen: kleines Menü (Nachricht, eigener Tab, Freund, einsortieren)
						String player = playerAt(r, e.x());
						if (player != null) {
							playerMenu(screen, r, player, (int) e.x(), (int) e.y());
							return true;
						}
						Minecraft.getInstance().setScreen(new ChatAssignScreen(r.win(), r.msg()));
						return true;
					}
				}
			}
			return false;
		}
		int[] b = box(w);
		Hit hit = null;
		for (Hit h : hits(w, b)) {
			if (e.x() >= h.x && e.x() < h.x + h.w) {
				hit = h;
			}
		}
		Kind kind = hit == null ? Kind.MOVE : hit.kind;
		Minecraft mc = Minecraft.getInstance();
		List<Window> ws = windows();
		switch (kind) {
			case TAB -> {
				if (e.button() == 1) {
					w.active = hit.index;
					mc.setScreen(new ChatWindowScreen(w));
				} else {
					w.active = hit.index;
					UNREAD.remove(w.tab());
					SCROLL.put(w, 0);
					WidgetConfig.get().save();
					// gedrückt halten und ziehen: Tab an eine andere Stelle schieben
					tabDragWin = w;
					tabDrag = w.tab();
					tabGrabX = e.x();
					tabMoved = false;
				}
			}
			case MORE_TABS -> {
				java.util.Set<Integer> vis = new java.util.HashSet<>();
				for (Hit o : hits(w, box(w))) {
					if (o.kind == Kind.TAB) {
						vis.add(o.index);
					}
				}
				List<de.loothub.client.MoreMenuScreen.Entry> items = new ArrayList<>();
				for (int i = 0; i < w.tabs.size(); i++) {
					if (vis.contains(i)) {
						continue;
					}
					final int idx = i;
					Tab t = w.tabs.get(i);
					items.add(new de.loothub.client.MoreMenuScreen.Entry(Component.literal(tabLabel(t)), () -> {
						w.active = idx;
						UNREAD.remove(t);
						SCROLL.put(w, 0);
						WidgetConfig.get().save();
						mc.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
					}));
				}
				int[] bb = box(w);
				mc.setScreen(new de.loothub.client.MoreMenuScreen(mc.screen, hit.x, bb[1], items, true));
			}
			case ADD_TAB -> {
				Tab t = new Tab();
				t.name = "Tab " + (w.tabs.size() + 1);
				w.tabs.add(t);
				w.active = w.tabs.size() - 1;
				WidgetConfig.get().save();
				mc.setScreen(new ChatWindowScreen(w));
			}
			case SETTINGS -> mc.setScreen(new ChatWindowScreen(w));
			case DEBUG -> {
				if (!DEBUG.remove(w)) {
					DEBUG.add(w);
				}
				SCROLL.put(w, 0);
			}
			case SEARCH -> {
				if (searchWin == w) {
					closeSearch();
				} else {
					searchWin = w;
					searchQuery = "";
					searchFocused = true;
				}
			}
			case SEARCH_FIELD -> searchFocused = true;
			case SEARCH_CLOSE -> closeSearch();
			case NEW_WINDOW -> {
				Window n = new Window();
				n.left = w.left + 20;
				n.bottom = w.bottom + 20;
				n.w = Math.max(160, w.w * 2 / 3);
				n.h = Math.max(60, w.h * 2 / 3);
				n.bg = w.bg;
				n.opacity = w.opacity;
				n.accent = w.accent;
				n.textScale = w.textScale;
				n.fadeSec = w.fadeSec;
				n.minBright = w.minBright;
				Tab t = new Tab();
				t.name = "Privat";
				t.sources = "Privat";
				n.tabs.add(t);
				ws.add(n);
				WidgetConfig.get().save();
			}
			case CLOSE -> {
				ws.remove(w);
				WidgetConfig.get().save();
			}
			case MOVE -> startDrag(w, 0, e);
			default -> {
			}
		}
		return true;
	}

	private static void startDrag(Window w, int c, MouseButtonEvent e) {
		int[] b = box(w);
		dragWin = w;
		corner = c;
		grabX = e.x();
		grabY = e.y();
		startW = w.w;
		startH = w.h;
		startLeft = b[0];
		startBottom = sh() - (b[1] + b[3]);
		// nach vorne holen
		List<Window> ws = windows();
		ws.remove(w);
		ws.add(w);
	}

	/** Ecke unter der Maus (Fenster samt Kopfzeile): {Fenster-Index, Ecke 1–4} oder null. */
	private static int[] cornerAt(double mx, double my) {
		List<Window> ws = windows();
		for (int i = ws.size() - 1; i >= 0; i--) {
			int[] b = box(ws.get(i));
			int x0 = b[0], x1 = b[0] + b[2], y0 = b[1] - HEADER, y1 = b[1] + b[3];
			boolean l = Math.abs(mx - x0) <= GRIP, r = Math.abs(mx - x1) <= GRIP;
			boolean t = Math.abs(my - y0) <= GRIP, bo = Math.abs(my - y1) <= GRIP;
			if (t && l) {
				return new int[]{i, 1};
			}
			if (t && r) {
				return new int[]{i, 2};
			}
			if (bo && l) {
				return new int[]{i, 3};
			}
			if (bo && r) {
				return new int[]{i, 4};
			}
		}
		return null;
	}

	private static boolean drag(MouseButtonEvent e) {
		if (tabDrag != null) {
			return dragTab(e);
		}
		if (dragWin == null) {
			return false;
		}
		int dx = (int) Math.round(e.x() - grabX), dy = (int) Math.round(e.y() - grabY);
		if (corner != 0) {
			boolean left = corner == 1 || corner == 3, top = corner == 1 || corner == 2;
			int nw = Math.max(80, left ? startW - dx : startW + dx);
			int nh = Math.max(30, top ? startH - dy : startH + dy);
			dragWin.w = nw;
			dragWin.h = nh;
			// gegenüberliegende Ecke bleibt stehen
			dragWin.left = left ? startLeft + startW - nw : startLeft;
			dragWin.bottom = top ? startBottom : startBottom - (nh - startH);
		} else {
			dragWin.left = startLeft + dx;
			dragWin.bottom = startBottom - dy;
		}
		box(dragWin); // begrenzen
		return true;
	}

	/** Gezogenen Tab in ein anderes Fenster setzen; ein leeres Fenster verschwindet. */
	private static void moveTabTo(Window from, Window to, int pos) {
		from.tabs.remove(tabDrag);
		from.active = Mth.clamp(from.active, 0, Math.max(0, from.tabs.size() - 1));
		pos = Mth.clamp(pos, 0, to.tabs.size());
		to.tabs.add(pos, tabDrag);
		to.active = pos;
		if (from.tabs.isEmpty()) {
			windows().remove(from);
		}
		tabDragWin = to;
	}

	/** Losgelassen neben allen Fenstern: der Tab bekommt ein eigenes neues Fenster an dieser Stelle. */
	private static void dropTabOutside(MouseButtonEvent e) {
		Window w = tabDragWin;
		if (w == null || w.tabs.size() < 2 || windowAt(e.x(), e.y(), false) != null) {
			return;
		}
		Window n = new Window();
		n.w = Math.max(160, w.w * 2 / 3);
		n.h = Math.max(60, w.h * 2 / 3);
		n.bg = w.bg;
		n.opacity = w.opacity;
		n.accent = w.accent;
		n.textScale = w.textScale;
		n.fadeSec = w.fadeSec;
		n.minBright = w.minBright;
		n.left = (int) e.x() - 20;
		n.bottom = sh() - ((int) e.y() + HEADER / 2) - n.h;
		windows().add(n);
		moveTabTo(w, n, 0);
		box(n);
	}

	/** Tab verschieben: liegt die Maus über einem anderen Tab, rückt der gezogene an dessen Stelle. */
	private static boolean dragTab(MouseButtonEvent e) {
		Window w = tabDragWin;
		if (w == null || !w.tabs.contains(tabDrag)) {
			tabDrag = null;
			return false;
		}
		if (!tabMoved && Math.abs(e.x() - tabGrabX) < 4) {
			return true; // erst ab ein paar Pixeln zählt es als Ziehen
		}
		tabMoved = true;
		// über die Tab-Leiste eines anderen Fensters gezogen: Tab wandert dorthin
		Window over = windowAt(e.x(), e.y(), true);
		if (over != null && over != w) {
			int pos = over.tabs.size();
			for (Hit h : hits(over, box(over))) {
				if (h.kind == Kind.TAB && e.x() >= h.x && e.x() < h.x + h.w) {
					pos = h.index;
				}
			}
			moveTabTo(w, over, pos);
			return true;
		}
		int from = w.tabs.indexOf(tabDrag);
		for (Hit h : hits(w, box(w))) {
			if (h.kind == Kind.TAB && e.x() >= h.x && e.x() < h.x + h.w && h.index != from) {
				w.tabs.remove(from);
				w.tabs.add(h.index, tabDrag);
				w.active = h.index;
				break;
			}
		}
		return true;
	}

	private static boolean scroll(double mx, double my, double v) {
		Window w = windowAt(mx, my, false);
		if (w == null) {
			return false;
		}
		int step = Minecraft.getInstance().hasShiftDown() ? 1 : 3;
		SCROLL.merge(w, (int) Math.signum(v) * step, Integer::sum);
		if (SCROLL.get(w) < 0) {
			SCROLL.put(w, 0);
		}
		return true;
	}

	private static int searchCount;

	/** Nur Zeilen von Nachrichten, die alle Suchwörter enthalten. */
	private static List<Line> filter(List<Line> lines) {
		String[] words = searchQuery.strip().toLowerCase(Locale.ROOT).split("\\s+");
		List<Line> out = new ArrayList<>();
		java.util.Set<Msg> hit = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
		for (Line l : lines) {
			boolean all = true;
			for (String word : words) {
				all &= l.msg().low().contains(word);
			}
			if (all) {
				out.add(l);
				hit.add(l.msg());
			}
		}
		searchCount = hit.size();
		return out;
	}

	private static void closeSearch() {
		searchWin = null;
		searchQuery = "";
		searchFocused = false;
	}

	/** Tastatur im offenen Chat, solange das Suchfeld aktiv ist: Zeichen landen in der Suche, nicht in der Eingabezeile. */
	public static boolean typeChar(int codepoint) {
		if (!searchFocused || searchWin == null || !chatOpen(Minecraft.getInstance().screen)) {
			return false;
		}
		if (codepoint >= 32 && searchQuery.length() < 60) {
			searchQuery += new String(Character.toChars(codepoint));
			SCROLL.put(searchWin, 0);
		}
		return true;
	}

	public static boolean typeKey(int key, boolean ctrl) {
		if (!searchFocused || searchWin == null || !chatOpen(Minecraft.getInstance().screen)) {
			return false;
		}
		switch (key) {
			case org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE -> {
				if (ctrl) {
					searchQuery = "";
				} else if (!searchQuery.isEmpty()) {
					searchQuery = searchQuery.substring(0, searchQuery.offsetByCodePoints(searchQuery.length(), -1));
				}
				SCROLL.put(searchWin, 0);
			}
			case org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE -> closeSearch();
			case org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER, org.lwjgl.glfw.GLFW.GLFW_KEY_TAB ->
					searchFocused = false; // zurück zur Eingabezeile, Treffer bleiben stehen
			default -> {
			}
		}
		return true; // alle anderen Tasten nicht an die Eingabezeile weitergeben
	}

	/** Beim Schließen des Chats wieder ganz nach unten. */
	public static void resetScroll() {
		SCROLL.clear();
	}
}
