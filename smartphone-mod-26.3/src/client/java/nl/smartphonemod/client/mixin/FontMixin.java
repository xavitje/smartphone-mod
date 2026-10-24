package nl.smartphonemod.client.mixin;

import nl.smartphonemod.client.ui.PhoneFont;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.FontDescription;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Swaps the default font for the phone font while the phone is on screen (widths and drawing alike). */
@Mixin(Font.class)
public abstract class FontMixin {
    @Shadow @Final private Font.Provider provider;

    @Inject(method = "getGlyphSource", at = @At("HEAD"), cancellable = true)
    private void smartphone$phoneFont(FontDescription font, CallbackInfoReturnable<GlyphSource> cir) {
        if (FontDescription.DEFAULT.equals(font) && PhoneFont.active()) cir.setReturnValue(provider.glyphs(PhoneFont.REGULAR));
    }
}
