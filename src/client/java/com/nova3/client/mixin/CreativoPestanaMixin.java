package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.admin.CreativoCliente;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collection;

/** Una pestaña del creativo en la que este jugador no puede coger nada (por su rango) no se le enseña. */
@Mixin(CreativeModeTab.class)
public abstract class CreativoPestanaMixin {

    @Shadow
    private Collection<ItemStack> displayItems;

    @ModifyReturnValue(method = "shouldDisplay", at = @At("RETURN"))
    private boolean nova3$sinPestanasVacias(boolean seVe) {
        return seVe && !CreativoCliente.escondida((CreativeModeTab) (Object) this, displayItems);
    }
}
