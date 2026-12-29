package nl.smartphonemod.registry;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.item.SmartphoneItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

import java.util.List;

public final class ModItems {
    public static final ResourceKey<Item> SMARTPHONE_KEY = ResourceKey.create(Registries.ITEM, SmartphoneMod.id("smartphone"));

    public static final Item SMARTPHONE = Registry.register(BuiltInRegistries.ITEM, SMARTPHONE_KEY,
            new SmartphoneItem(new Item.Properties().setId(SMARTPHONE_KEY).stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final ResourceKey<Item> LINKER_KEY = ResourceKey.create(Registries.ITEM, SmartphoneMod.id("linker"));

    public static final Item LINKER = Registry.register(BuiltInRegistries.ITEM, LINKER_KEY,
            new nl.smartphonemod.storage.LinkerItem(new Item.Properties().setId(LINKER_KEY).stacksTo(1)));

    private ModItems() {}

    public static void register() {}

    /** What goes in the "Tools & Utilities" creative tab. */
    public static List<Item> toolsTab() {
        return List.of(SMARTPHONE, LINKER);
    }
}
