package de.loothub.client.progress;

import de.loothub.client.Fmt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Verschenken: Spielername eingeben (oder einen Freund anklicken). Drei Arten: einen Artikel kaufen und verschenken
 * (der Schenkende zahlt), einen eigenen Artikel weitergeben (man verliert ihn) oder Taler verschenken.
 */
final class GiftScreen extends Screen {
	enum Mode {
		BUY, GIVE, TALER
	}

	private final Screen parent;
	private final Mode mode;
	private final String id;
	private final int cost;
	private EditBox name, amount;
	private String message = "";
	private boolean busy;

	/** Artikel kaufen und verschenken. */
	GiftScreen(Screen parent, String id, int cost) {
		this(parent, Mode.BUY, id, cost);
	}

	GiftScreen(Screen parent, Mode mode, String id, int cost) {
		super(Component.translatable("loothub.lh.gift.title"));
		this.parent = parent;
		this.mode = mode;
		this.id = id;
		this.cost = cost;
	}

	@Override
	protected void init() {
		int cx = width / 2, cy = height / 2;
		String keep = name == null ? "" : name.getValue();
		name = addRenderableWidget(new EditBox(font, cx - 90, cy - 6, 180, 18, Component.translatable("loothub.lh.gift.name")));
		name.setMaxLength(16);
		name.setHint(Component.translatable("loothub.lh.gift.name"));
		name.setValue(keep);
		setInitialFocus(name);
		if (mode == Mode.TALER) {
			String keepA = amount == null ? "" : amount.getValue();
			amount = addRenderableWidget(new EditBox(font, cx - 90, cy - 28, 180, 18, Component.translatable("loothub.lh.taler.amount")));
			amount.setMaxLength(5);
			amount.setHint(Component.translatable("loothub.lh.taler.amount"));
			amount.setFilter(v -> v.matches("\\d*"));
			amount.setValue(keepA);
			setInitialFocus(amount);
		}
		Component label = switch (mode) {
			case BUY -> Component.translatable("loothub.lh.gift.send", Fmt.whole(cost));
			case GIVE -> Component.translatable("loothub.lh.give.send");
			case TALER -> Component.translatable("loothub.lh.taler.send");
		};
		addRenderableWidget(Button.builder(label, b -> send()).bounds(cx - 90, cy + 20, 118, 18).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(cx + 32, cy + 20, 58, 18).build());
		// Freunde (online zuerst): ein Klick setzt den Namen ein
		if (de.loothub.client.jobs.WidgetConfig.get().friendsOn && !de.loothub.client.friends.Friends.loaded()) {
			de.loothub.client.friends.Friends.refresh(e -> {
				if (minecraft.screen == this) {
					rebuildWidgets();
				}
			});
		}
		var friends = de.loothub.client.friends.Friends.friends();
		int n = Math.min(friends.size(), 8), bw = 88;
		for (int i = 0; i < n; i++) {
			var f = friends.get(i);
			int col = i % 4, row = i / 4;
			int rowCount = Math.min(4, n - row * 4);
			int x0 = cx - (rowCount * (bw + 4) - 4) / 2;
			Component fl = Component.literal((f.online() ? "● " : "") + f.name())
					.withStyle(f.online() ? net.minecraft.ChatFormatting.GREEN : net.minecraft.ChatFormatting.GRAY);
			addRenderableWidget(Button.builder(fl, b -> name.setValue(f.name())).bounds(x0 + col * (bw + 4), cy + 62 + row * 22, bw, 18).build());
		}
	}

	private void send() {
		String target = name.getValue().strip();
		if (busy || !target.matches("[A-Za-z0-9_]{3,16}")) {
			message = Component.translatable("loothub.lh.error.no player").getString();
			return;
		}
		int taler = 0;
		if (mode == Mode.TALER) {
			try {
				taler = Integer.parseInt(amount.getValue().strip());
			} catch (NumberFormatException e) {
				taler = 0;
			}
			if (taler <= 0) {
				message = Component.translatable("loothub.lh.error.amount").getString();
				return;
			}
		}
		busy = true;
		message = Component.translatable("loothub.lh.loading").getString();
		java.util.function.Consumer<String> done = err -> {
			busy = false;
			if (err == null) {
				minecraft.execute(this::onClose);
			} else {
				message = Component.translatable("loothub.lh.error." + err).getString();
			}
		};
		switch (mode) {
			case BUY -> Progress.gift(id, target, done);
			case GIVE -> Progress.give(id, target, done);
			case TALER -> Progress.sendTaler(taler, target, done);
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
		de.loothub.client.MenuSkin.roundButtons(g, font, this);
		int cx = width / 2, cy = height / 2;
		int top = mode == Mode.TALER ? cy - 72 : cy - 50;
		g.drawCenteredString(font, Component.translatable(mode == Mode.TALER ? "loothub.lh.taler.title" : "loothub.lh.gift.title"), cx, top,
				0xFFF2C14E);
		Component what = switch (mode) {
			case BUY -> Component.translatable("loothub.lh.gift.what", Shop.name(id), Fmt.whole(cost));
			case GIVE -> Component.translatable("loothub.lh.give.what", Shop.name(id));
			case TALER -> Component.translatable("loothub.lh.taler.what", Fmt.whole(cost));
		};
		g.drawCenteredString(font, what, cx, top + 16, de.loothub.client.Palette.c(0xFFE8D8DA));
		if (!message.isEmpty()) {
			g.drawCenteredString(font, message, cx, cy + 44, de.loothub.client.Palette.c(0xFFE23B3B));
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
