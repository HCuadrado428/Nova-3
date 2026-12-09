package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.brigadier.context.CommandContext;
import com.nova3.pociones.VocesPociones;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.MessageArgument;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Consumer;

/**
 * Las pociones de voz solo cambian el chat público y {@code /me}: mientras un comando lee su mensaje (y lo pasa por el
 * decorador del chat del servidor), {@link VocesPociones} sabe qué argumento es. El de {@code /me} se llama «action»;
 * el de {@code /msg}, {@code /tell}, {@code /w}, {@code /teammsg} y {@code /say}, «message». Se deja como estaba
 * aunque el comando falle.
 */
@Mixin(MessageArgument.class)
public abstract class MensajeComandoMixin {

    @WrapMethod(method = "resolveChatMessage(Lcom/mojang/brigadier/context/CommandContext;Ljava/lang/String;Ljava/util/function/Consumer;)V")
    private static void nova3$argumentoDeVoz(CommandContext<CommandSourceStack> contexto, String argumento,
                                             Consumer<PlayerChatMessage> alAcabar, Operation<Void> original) {
        String antes = VocesPociones.entrarComando(argumento);
        try {
            original.call(contexto, argumento, alAcabar);
        } finally {
            VocesPociones.salirComando(antes);
        }
    }
}
