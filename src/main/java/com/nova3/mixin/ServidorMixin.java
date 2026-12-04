package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** En la lista de servidores (cuántos hay conectados y sus nombres) no salen los que están en vanish. */
@Mixin(MinecraftServer.class)
public abstract class ServidorMixin {

    @Inject(method = "buildPlayerStatus", at = @At("RETURN"), cancellable = true)
    private void nova3$sinVanishEnLaLista(CallbackInfoReturnable<ServerStatus.Players> cir) {
        ServerStatus.Players antes = cir.getReturnValue();
        ServerStatus.Players ahora = Vanish.paraLaListaDeServidores((MinecraftServer) (Object) this, antes);
        if (ahora != antes) cir.setReturnValue(ahora);
    }
}
