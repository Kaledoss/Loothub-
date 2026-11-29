package de.loothub.client.quick;

import java.util.ArrayDeque;
import java.util.Deque;

import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.mixin.AbstractContainerScreenAccessor;
import de.loothub.client.mixin.MerchantScreenAccessor;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Dorfbewohner halb automatisch – Knöpfe im Handelsfenster:
 * <ul>
 * <li>„★“ markiert das gewählte Angebot als Lieblings-Angebot (Stern in der Liste, gilt bei allen Dorfbewohnern mit
 * genau diesem Tausch);</li>
 * <li>„Max handeln“ wiederholt das gewählte Angebot so oft wie möglich;</li>
 * <li>„★ handeln“ handelt alle Lieblings-Angebote dieses Dorfbewohners komplett;</li>
 * <li>„Alles handeln“ handelt jedes Angebot, für das die Bezahlung reicht.</li>
 * </ul>
 * Wie von Hand: Handel wählen (füllt die Bezahl-Felder), Ergebnis mit Shift-Klick nehmen, nächster Durchgang. Ein
 * Durchgang alle paar Ticks; stoppt bei vollem Inventar.
 */
public final class VillagerTrade {
	private static final int MAX_TRADES = 256, EVERY_TICKS = 3;
	private static final Deque<Integer> QUEUE = new ArrayDeque<>();
	private static int trade = -1, done, wait, stuck, offers;

	private VillagerTrade() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof MerchantScreen ms) || !WidgetConfig.get().villagerTrade) {
				return;
			}
			stopAll();
			var acc = (AbstractContainerScreenAccessor) ms;
			int right = acc.loothub$leftPos() + acc.loothub$imageWidth(), y = acc.loothub$topPos() - 18;
			int x = right;
			Button all = button(Component.translatable("loothub.villager.all"), "loothub.villager.all.tooltip", 78, b -> startAll(ms, false));
			Button favs = button(Component.translatable("loothub.villager.favs"), "loothub.villager.favs.tooltip", 72, b -> startAll(ms, true));
			Button max = button(Component.translatable("loothub.villager.max"), "loothub.villager.max.tooltip", 74, b -> start(ms));
			Button star = button(Component.literal("★"), "loothub.villager.star.tooltip", 18, b -> toggleFav(ms));
			for (Button b : new Button[]{all, favs, max, star}) {
				x -= b.getWidth();
				b.setX(x);
				b.setY(y);
				x -= 2;
				Screens.getButtons(screen).add(b);
			}
			// Sterne an den Lieblings-Angeboten in der Liste
			ScreenEvents.afterRender(screen).register((s, g, mx, my, d) -> drawStars((MerchantScreen) s, g));
		});
		de.loothub.client.util.Guard.tick("VillagerTrade", VillagerTrade::tick);
	}

	private static Button button(Component label, String tip, int w, Button.OnPress press) {
		Button b = Button.builder(label, press).bounds(0, 0, w, 16).build();
		b.setTooltip(Tooltip.create(Component.translatable(tip)));
		return b;
	}

	// ---------------------------------------------------------------- Lieblings-Angebote

	/** Schlüssel eines Angebots: Ergebnis (mit Verzauberungen) + Bezahlung, ohne Mengen (Preise schwanken). */
	static String key(MerchantOffer o) {
		return id(o.getResult()) + "|" + id(o.getCostA()) + "|" + id(o.getCostB());
	}

	private static String id(ItemStack s) {
		if (s == null || s.isEmpty()) {
			return "";
		}
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		var ench = s.get(DataComponents.STORED_ENCHANTMENTS);
		if (ench == null || ench.isEmpty()) {
			ench = s.get(DataComponents.ENCHANTMENTS);
		}
		return ench == null || ench.isEmpty() ? id : id + ench;
	}

	private static boolean isFav(MerchantOffer o) {
		return WidgetConfig.get().villagerFavs.contains(key(o));
	}

	private static void toggleFav(MerchantScreen ms) {
		int i = ((MerchantScreenAccessor) ms).loothub$shopItem();
		var list = ms.getMenu().getOffers();
		if (i < 0 || i >= list.size()) {
			return;
		}
		String k = key(list.get(i));
		WidgetConfig c = WidgetConfig.get();
		if (!c.villagerFavs.remove(k)) {
			c.villagerFavs.add(k);
		}
		c.save();
	}

	private static void drawStars(MerchantScreen ms, net.minecraft.client.gui.GuiGraphics g) {
		if (WidgetConfig.get().villagerFavs.isEmpty()) {
			return;
		}
		var acc = (AbstractContainerScreenAccessor) ms;
		int scroll = ((MerchantScreenAccessor) ms).loothub$scrollOff();
		var list = ms.getMenu().getOffers();
		var font = Minecraft.getInstance().font;
		for (int row = 0; row < 7 && scroll + row < list.size(); row++) {
			if (isFav(list.get(scroll + row))) {
				// Angebots-Knöpfe: 5 px vom Rand, 88 breit, ab 18 px unter dem Fensterrand, 20 hoch
				g.drawString(font, "★", acc.loothub$leftPos() + 5 + 88 - 8, acc.loothub$topPos() + 18 + row * 20 + 1, 0xFFF2C14E, true);
			}
		}
	}

	// ---------------------------------------------------------------- Handels-Statistik

	/** Ein Handel: Ergebnis als „bekommen“, Bezahlung als „bezahlt“ (je Item), dazu die Anzahl der Handel. */
	public static void recordTrade(MerchantOffer offer, ItemStack got) {
		de.loothub.client.stats.StatsStore.add("general.trades", 1);
		de.loothub.client.stats.StatsStore.add("trade_got." + BuiltInRegistries.ITEM.getKey(got.getItem()).getPath(), got.getCount());
		for (ItemStack cost : new ItemStack[]{offer.getCostA(), offer.getCostB()}) {
			if (cost != null && !cost.isEmpty()) {
				de.loothub.client.stats.StatsStore.add("trade_paid." + BuiltInRegistries.ITEM.getKey(cost.getItem()).getPath(), cost.getCount());
			}
		}
	}

	// ---------------------------------------------------------------- Handeln

	private static void start(MerchantScreen ms) {
		stopAll();
		QUEUE.add(((MerchantScreenAccessor) ms).loothub$shopItem());
		next();
	}

	/** Alle (oder nur Lieblings-)Angebote nacheinander komplett handeln; ausverkaufte werden übersprungen. */
	private static void startAll(MerchantScreen ms, boolean favsOnly) {
		stopAll();
		var list = ms.getMenu().getOffers();
		for (int i = 0; i < list.size(); i++) {
			MerchantOffer o = list.get(i);
			if (!o.isOutOfStock() && (!favsOnly || isFav(o))) {
				QUEUE.add(i);
			}
		}
		if (QUEUE.isEmpty()) {
			Minecraft.getInstance().gui.setOverlayMessage(Component.translatable(favsOnly ? "loothub.villager.no_favs" : "loothub.villager.nothing"), false);
			return;
		}
		next();
	}

	private static void next() {
		Integer n = QUEUE.poll();
		trade = n == null ? -1 : n;
		stuck = 0;
		wait = 0;
		if (trade < 0) {
			finish();
		}
	}

	private static void stopAll() {
		QUEUE.clear();
		trade = -1;
		done = 0;
		offers = 0;
	}

	private static void tick(Minecraft mc) {
		if (trade < 0) {
			return;
		}
		if (!(mc.screen instanceof MerchantScreen ms) || mc.player == null || mc.gameMode == null || mc.getConnection() == null) {
			stopAll();
			return;
		}
		if (++wait < EVERY_TICKS) {
			return;
		}
		wait = 0;
		MerchantMenu menu = ms.getMenu();
		if (trade >= menu.getOffers().size() || done >= MAX_TRADES) {
			next();
			return;
		}
		MerchantOffer offer = menu.getOffers().get(trade);
		if (offer.isOutOfStock()) {
			offers++;
			next(); // dieses Angebot ist leer gehandelt → nächstes
			return;
		}
		if (menu.getSlot(2).getItem().isEmpty()) {
			// Bezahlung in die Felder legen (wie ein Klick auf den Handel)
			if (++stuck > 3) {
				next(); // keine Bezahlung mehr im Inventar → nächstes Angebot
				return;
			}
			menu.setSelectionHint(trade);
			menu.tryMoveItems(trade);
			mc.getConnection().send(new ServerboundSelectTradePacket(trade));
			return;
		}
		int before = menu.getSlot(2).getItem().getCount();
		mc.gameMode.handleInventoryMouseClick(menu.containerId, 2, 0, ClickType.QUICK_MOVE, mc.player);
		if (!menu.getSlot(2).getItem().isEmpty() && menu.getSlot(2).getItem().getCount() == before && ++stuck > 3) {
			QUEUE.clear(); // Inventar voll → ganz aufhören
			mc.gui.setOverlayMessage(Component.translatable("loothub.villager.full", done), false);
			trade = -1;
			return;
		}
		stuck = 0;
		done++;
	}

	private static void finish() {
		Minecraft mc = Minecraft.getInstance();
		if (done > 0 && mc.player != null) {
			mc.gui.setOverlayMessage(Component.translatable("loothub.villager.done", done), false);
		}
		done = 0;
		offers = 0;
	}
}
