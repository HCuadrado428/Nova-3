package com.nova3.client.mixin;

import com.nova3.client.admin.CreativoCliente;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * La pantalla del creativo de quien tiene un rango con límite solo enseña lo que puede coger: cada vez que el juego
 * llena la lista de objetos (al cambiar de pestaña, al buscar, al recalcular las pestañas) se le quitan los demás.
 * Es una ayuda para no confundir; lo que de verdad lo impide está en el servidor.
 */
@Mixin(CreativeModeInventoryScreen.class)
public abstract class CreativoPantallaMixin {

    @Shadow
    private float scrollOffs;

    @Inject(method = "selectTab", at = @At("TAIL"))
    private void nova3$alCambiarDePestana(CallbackInfo ci) {
        nova3$soloLoPermitido();
    }

    @Inject(method = "refreshSearchResults", at = @At("TAIL"))
    private void nova3$alBuscar(CallbackInfo ci) {
        nova3$soloLoPermitido();
    }

    @Inject(method = "refreshCurrentTabContents", at = @At("TAIL"))
    private void nova3$alRecalcular(CallbackInfo ci) {
        nova3$soloLoPermitido();
    }

    @Unique
    private void nova3$soloLoPermitido() {
        if (!CreativoCliente.limitado()) return;
        @SuppressWarnings("unchecked")
        CreativeModeInventoryScreen.ItemPickerMenu menu = ((AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu>) (Object) this).getMenu();
        if (menu.items.removeIf(pila -> !CreativoCliente.permitido(pila))) menu.scrollTo(scrollOffs);
    }
}
