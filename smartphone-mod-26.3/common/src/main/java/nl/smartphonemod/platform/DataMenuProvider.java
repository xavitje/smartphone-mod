package nl.smartphonemod.platform;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;

/** A menu that sends extra data along when it opens. Open it with {@link Platform#openMenu}. */
public interface DataMenuProvider<D> extends MenuProvider {
    D getScreenOpeningData(ServerPlayer player);
}
