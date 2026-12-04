package com.nova3.client.mixin.mapas;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nova3.client.admin.MapasCliente;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Para un minimapa, quien está en vanish es invisible y está agachado: los radares no pintan ni lo uno ni lo otro.
 * Al juego (que lo dibuja en el mundo) y a los demás mods se les responde la verdad. Ver {@link MapasCliente}.
 */
@Mixin(Entity.class)
public abstract class MapaEntidadMixin {

    @ModifyReturnValue(method = "isInvisibleTo", at = @At("RETURN"))
    private boolean nova3$invisibleParaElMapa(boolean invisible) {
        return invisible || MapasCliente.ocultaParaQuienPregunta((Entity) (Object) this);
    }

    @ModifyReturnValue(method = "isInvisible", at = @At("RETURN"))
    private boolean nova3$invisibleDelTodoParaElMapa(boolean invisible) {
        return invisible || MapasCliente.ocultaParaQuienPregunta((Entity) (Object) this);
    }

    @ModifyReturnValue(method = "isShiftKeyDown", at = @At("RETURN"))
    private boolean nova3$agachadoParaElMapa(boolean agachado) {
        return agachado || MapasCliente.ocultaParaQuienPregunta((Entity) (Object) this);
    }

    @ModifyReturnValue(method = "isCrouching", at = @At("RETURN"))
    private boolean nova3$enCuclillasParaElMapa(boolean agachado) {
        return agachado || MapasCliente.ocultaParaQuienPregunta((Entity) (Object) this);
    }
}
