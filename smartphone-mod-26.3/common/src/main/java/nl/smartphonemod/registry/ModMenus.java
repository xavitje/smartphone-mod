package nl.smartphonemod.registry;

import nl.smartphonemod.SmartphoneMod;
import nl.smartphonemod.screen.AtmMenu;
import nl.smartphonemod.screen.CurrencyEntry;
import nl.smartphonemod.storage.StorageMenu;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

import java.util.List;

/**
 * Menus that need extra data from the server get it in a packet of our own, sent right before the menu opens
 * (S2C.AtmOpening and S2C.StorageOpening). Both loaders have something for this, but they differ and NeoForge renames it.
 */
public final class ModMenus {
    /** Client side: what the server sent for the menu that is about to open. */
    public static List<CurrencyEntry> atmOpening = List.of();
    public static StorageMenu.OpenData storageOpening;

    public static final MenuType<AtmMenu> ATM = Registry.register(BuiltInRegistries.MENU, SmartphoneMod.id("atm"),
            new MenuType<>((id, inventory) -> new AtmMenu(id, inventory, atmOpening), FeatureFlags.DEFAULT_FLAGS));

    public static final MenuType<StorageMenu> STORAGE = Registry.register(BuiltInRegistries.MENU, SmartphoneMod.id("storage"),
            new MenuType<>((id, inventory) -> new StorageMenu(id, inventory, storageOpening), FeatureFlags.DEFAULT_FLAGS));

    private ModMenus() {}

    public static void register() {}
}
