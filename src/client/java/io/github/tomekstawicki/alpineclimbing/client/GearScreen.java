package io.github.tomekstawicki.alpineclimbing.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import io.github.tomekstawicki.alpineclimbing.gear.GearManager;
import io.github.tomekstawicki.alpineclimbing.gear.GearSlot;
import io.github.tomekstawicki.alpineclimbing.network.GearActionPayload;
import io.github.tomekstawicki.alpineclimbing.oxygen.OxygenManager;

/** What is worn besides armour, with buttons to put it on and take it off, and the oxygen flow. */
public class GearScreen extends Screen {
	private static final int ROW = 28;
	private static final int PANEL = 260;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GREY = 0xFFB0B0B0;

	/** What the buttons were built for, so that they are rebuilt when the server changes something. */
	private String built = "";

	public GearScreen() {
		super(Component.translatable("screen.alpineclimbing.gear"));
	}

	@Override
	protected void init() {
		LocalPlayer player = minecraft.player;

		if (player == null) {
			return;
		}

		built = state(player);
		int left = (width - PANEL) / 2;
		int top = height / 2 - 74;

		for (GearSlot slot : GearSlot.values()) {
			int y = top + slot.ordinal() * ROW;
			boolean worn = !GearManager.worn(player, slot).isEmpty();
			boolean carried = GearManager.bestInInventory(player, slot) >= 0;

			if (worn) {
				button("take_off", left + PANEL - 60, y, 60, GearActionPayload.TAKE_OFF, slot.ordinal(), true);

				if (carried) {
					button("swap", left + PANEL - 124, y, 60, GearActionPayload.PUT_ON, slot.ordinal(), true);
				}
			} else {
				button("put_on", left + PANEL - 60, y, 60, GearActionPayload.PUT_ON, slot.ordinal(), carried);
			}
		}

		addRenderableWidget(Button.builder(
				Component.translatable("screen.alpineclimbing.flow_" + OxygenManager.flow(player)),
				button -> ClientPlayNetworking.send(new GearActionPayload(GearActionPayload.CYCLE_FLOW, 0)))
				.bounds(left, top + GearSlot.values().length * ROW + 4, PANEL, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
				.bounds(left + PANEL / 4, top + (GearSlot.values().length + 1) * ROW + 2, PANEL / 2, 20).build());
	}

	private void button(String key, int x, int y, int buttonWidth, int action, int slot, boolean active) {
		Button button = addRenderableWidget(Button.builder(Component.translatable("screen.alpineclimbing." + key),
				pressed -> ClientPlayNetworking.send(new GearActionPayload(action, slot)))
				.bounds(x, y, buttonWidth, 20).build());
		button.active = active;
	}

	private static String state(LocalPlayer player) {
		StringBuilder state = new StringBuilder().append(OxygenManager.flow(player));

		for (GearSlot slot : GearSlot.values()) {
			state.append(GearManager.worn(player, slot).isEmpty() ? '-' : '+')
					.append(GearManager.bestInInventory(player, slot) >= 0 ? '+' : '-');
		}

		return state.toString();
	}

	@Override
	public void tick() {
		if (minecraft.player != null && !state(minecraft.player).equals(built)) {
			rebuildWidgets();
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		LocalPlayer player = minecraft.player;

		if (player == null) {
			return;
		}

		int left = (width - PANEL) / 2;
		int top = height / 2 - 74;
		graphics.centeredText(font, title, width / 2, top - 20, WHITE);

		for (GearSlot slot : GearSlot.values()) {
			int y = top + slot.ordinal() * ROW;
			ItemStack worn = GearManager.worn(player, slot);
			graphics.fill(left, y, left + 20, y + 20, 0x80000000);

			if (!worn.isEmpty()) {
				graphics.item(worn, left + 2, y + 2);
				graphics.itemDecorations(font, worn, left + 2, y + 2);
			}

			graphics.text(font, Component.translatable("screen.alpineclimbing.slot_" + slot.id()), left + 26, y + 2,
					worn.isEmpty() ? GREY : WHITE, true);

			if (slot == GearSlot.TANK && !worn.isEmpty()) {
				graphics.text(font, Component.literal(Math.round(OxygenManager.share(worn) * 100) + "%"), left + 26,
						y + 12, WHITE, true);
			}
		}
	}

	/** The server has to keep running for the buttons to do anything. */
	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
