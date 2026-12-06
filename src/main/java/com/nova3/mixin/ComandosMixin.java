package com.nova3.mixin;

import com.mojang.brigadier.ParseResults;
import com.nova3.admin.moderar.Moderacion;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Los comandos que escribe un jugador congelado o silenciado pasan por {@link Moderacion#permitirComando}: uno
 * congelado solo puede los que no mueven a nadie, y uno silenciado no puede los que escriben a otros. Se mira justo al
 * ir a ejecutarlo (después de que el juego haya leído y comprobado las firmas del chat), así que no se descoloca nada.
 */
@Mixin(Commands.class)
public abstract class ComandosMixin {

    @Inject(method = "performCommand", at = @At("HEAD"), cancellable = true)
    private void nova3$castigos(ParseResults<CommandSourceStack> leido, String comando, CallbackInfoReturnable<Integer> cir) {
        CommandSourceStack fuente = leido.getContext().getSource();
        // solo lo que escribe el propio jugador (no la consola ni un bloque de comandos que lo nombre)
        if (fuente.getEntity() instanceof ServerPlayer j && fuente.getServer().isSameThread() && !Moderacion.permitirComando(j, comando))
            cir.setReturnValue(0);
    }
}
