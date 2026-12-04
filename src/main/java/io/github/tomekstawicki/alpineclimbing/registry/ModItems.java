package io.github.tomekstawicki.alpineclimbing.registry;

import java.util.function.Function;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;

import io.github.tomekstawicki.alpineclimbing.AlpineClimbing;
import io.github.tomekstawicki.alpineclimbing.config.ModConfig;
import io.github.tomekstawicki.alpineclimbing.item.CramponsItem;

public final class ModItems {
	public static final ResourceKey<Item> ICE_AXE_KEY = key("ice_axe");
	public static final ResourceKey<Item> CRAMPONS_KEY = key("crampons");

	public static final ResourceKey<Item> ROPE_KEY = key("rope");
	public static final ResourceKey<Item> PITON_KEY = key("piton");

	private static Item rope;
	private static Item piton;
	private static Item iceAxe;
	private static Item crampons;

	private ModItems() {
	}

	public static Item iceAxe() {
		return iceAxe;
	}

	public static Item rope() {
		return rope;
	}

	public static Item piton() {
		return piton;
	}

	public static Item crampons() {
		return crampons;
	}

	public static void register(ModConfig config) {
		iceAxe = register(ICE_AXE_KEY, Item::new, new Item.Properties()
				.durability(config.iceAxeDurability)
				.repairable(ItemTags.IRON_TOOL_MATERIALS)
				.enchantable(14));
		crampons = register(CRAMPONS_KEY, CramponsItem::new, new Item.Properties()
				.durability(config.cramponsDurability)
				.repairable(ItemTags.IRON_TOOL_MATERIALS)
				.enchantable(14));

		rope = register(ROPE_KEY, Item::new, new Item.Properties()
				.durability(config.ropeDurability)
				.repairable(Items.STRING));
		piton = register(PITON_KEY, properties -> new BlockItem(ModBlocks.piton(), properties),
				new Item.Properties().useBlockDescriptionPrefix());

		CreativeModeTab tab = FabricCreativeModeTab.builder()
				.icon(() -> new ItemStack(iceAxe))
				.title(Component.translatable("itemGroup." + AlpineClimbing.MOD_ID))
				.displayItems((parameters, output) -> {
					output.accept(iceAxe);
					output.accept(crampons);
					output.accept(rope);
					output.accept(piton);
				})
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, AlpineClimbing.id("equipment"), tab);
	}

	private static ResourceKey<Item> key(String name) {
		return ResourceKey.create(Registries.ITEM, AlpineClimbing.id(name));
	}

	private static Item register(ResourceKey<Item> key, Function<Item.Properties, Item> factory, Item.Properties properties) {
		Item item = factory.apply(properties.setId(key));
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}
}
