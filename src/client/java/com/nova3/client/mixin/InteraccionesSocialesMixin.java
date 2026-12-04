package com.nova3.client.mixin;

import com.nova3.client.admin.PanelCliente;
import net.minecraft.client.gui.screens.social.SocialInteractionsPlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Collection;
import java.util.UUID;

/**
 * La pantalla de interacciones sociales (tecla P) saca a todos los jugadores que el cliente conoce, estén o no en el
 * tabulador. Aquí se quitan de esa lista los que están en vanish, para quien no puede verlos.
 */
@Mixin(SocialInteractionsPlayerList.class)
public abstract class InteraccionesSocialesMixin {

    @ModifyVariable(method = "updatePlayerList", at = @At("HEAD"), argsOnly = true)
    private Collection<UUID> nova3$sinVanishEnLaLista(Collection<UUID> jugadores) {
        return PanelCliente.idsSinVanish(jugadores);
    }
}
