package de.loothub.client.quick;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import de.loothub.client.Fmt;
import de.loothub.client.Theme;
import de.loothub.client.jobs.WidgetConfig;
import de.loothub.client.mixin.AbstractContainerScreenAccessor;

/**
 * Marktwert des Inhalts neben echten Kisten, Fässern und Shulkerkisten (nicht in Server-Menüs): Verkaufspreis am
 * Marktplatz und OPShards beim Wertstoffhändler. Nur Anzeige.
 */
public final class ContainerValue {
	private static final int PAD = 5;
	/** Wert nur alle 250 ms neu berechnen statt in jedem Bild. */
	private static double[] cache = {0, 0, 0};
	private static Object cacheScreen;
	private static long cacheAt;

	private ContainerValue() {
	}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof ContainerScreen || screen instanceof ShulkerBoxScreen) || !isRealContainer(screen)) {
				return;
			}
			ScreenEvents.afterRender(screen).register((s, g, mx, my, delta) -> render((AbstractContainerScreen<?>) s, g));
		});
	}

	/** Echte Kiste/Fass/Shulker: Titel ist der Minecraft-Standardname („Kiste“, „Fass“ …), kein Server-Menü. */
	private static boolean isRealContainer(Screen screen) {
		if (screen instanceof ShulkerBoxScreen) {
			return true; // Shulker-Kisten sind immer echt – auch umbenannte („Looterkings Bag“)
		}
		return screen instanceof AbstractContainerScreen<?> acs && InvTools.realContainer(acs); // auch umbenannte Kisten
	}

	private static void render(AbstractContainerScreen<?> screen, GuiGraphics g) {
		if (!WidgetConfig.get().containerValue) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (cacheScreen != screen || now - cacheAt > 250) {
			List<ItemStack> items = new ArrayList<>();
			for (Slot slot : screen.getMenu().slots) {
				if (slot.container != mc.player.getInventory()) {
					items.add(slot.getItem());
				}
			}
			cache = InventoryValue.valueOf(items);
			cacheScreen = screen;
			cacheAt = now;
		}
		double[] v = cache;
		Font font = mc.font;
		// Erst der Kaufpreis (was es am Markt kosten würde), darunter der Verkaufswert
		String buyTitle = net.minecraft.network.chat.Component.translatable("loothub.containervalue.buy").getString();
		String buy = Fmt.exact(v[2]) + " $";
		String title = net.minecraft.network.chat.Component.translatable("loothub.containervalue.sell").getString();
		String market = Fmt.exact(v[0]) + " $";
		boolean hasShards = v[1] > 0; // z. B. Gemische oder Bündel für den Wertstoffhändler
		String shardTitle = "OPShards";
		String shards = Fmt.exact(v[1]);
		int w = Math.max(Math.max(font.width(title), font.width(market)), Math.max(font.width(buyTitle), font.width(buy)));
		if (hasShards) {
			w = Math.max(w, Math.max(font.width(shardTitle), font.width(shards)));
		}
		w += 2 * PAD;
		int h = PAD + 45 + (hasShards ? 25 : 0) + PAD - 2;
		AbstractContainerScreenAccessor acc = (AbstractContainerScreenAccessor) screen;
		int x = acc.loothub$leftPos() - w - 6;
		int y = acc.loothub$topPos();
		if (x < 2) {
			return; // kein Platz links
		}
		g.fill(x, y, x + w, y + h, Theme.bg(0xE0140B0D));
		Pulse.outline(g, x, y, w, h);
		g.drawString(font, buyTitle, x + PAD, y + PAD, de.loothub.client.Palette.c(0xFFB9A9AB), false);
		g.drawString(font, buy, x + PAD, y + PAD + 10, 0xFFF2C14E, false);
		int ly = y + PAD + 25;
		g.fill(x + PAD, ly - 3, x + w - PAD, ly - 2, 0x40FFFFFF);
		g.drawString(font, title, x + PAD, ly, de.loothub.client.Palette.c(0xFFB9A9AB), false);
		g.drawString(font, market, x + PAD, ly + 10, 0xFF55E06A, false);
		if (hasShards) {
			int sy = ly + 23;
			g.fill(x + PAD, sy - 3, x + w - PAD, sy - 2, 0x40FFFFFF);
			g.drawString(font, shardTitle, x + PAD, sy, de.loothub.client.Palette.c(0xFFB9A9AB), false);
			g.drawString(font, shards, x + PAD, sy + 10, 0xFF55D5E0, false);
		}
	}
}
