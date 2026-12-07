package com.nova3.mixin;

import net.minecraft.network.Connection;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** La conexión de un jugador (en 1.20.1 es privada): para mirar si su canal va lleno antes de mandarle vídeo. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface ConexionJuegoAccessor {

    @Accessor("connection")
    Connection getNova3Conexion();
}
