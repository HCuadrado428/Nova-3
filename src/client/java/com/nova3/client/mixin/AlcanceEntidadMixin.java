package com.nova3.client.mixin;

import com.nova3.client.pociones.TamanoCliente;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Gigante y enano: el alcance para golpear (en supervivencia, 3 bloques: el juego compara el cuadrado, 9), a escala y
 * como mucho lo que acepta el servidor. Sin esto un gigante no llegaría a nada de lo que tiene a los pies.
 */
@Mixin(GameRenderer.class)
public abstract class AlcanceEntidadMixin {

    @ModifyConstant(method = "pick", constant = @Constant(doubleValue = 9.0D))
    private double nova3$alcance(double alcance2) {
        return TamanoCliente.alcanceEntidades2(alcance2);
    }
}
