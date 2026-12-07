package com.nova3.mixin;

import io.netty.channel.Channel;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** El canal de red de una conexión (privado): si no se puede escribir en él, va atascado y no se le manda vídeo. */
@Mixin(Connection.class)
public interface CanalAccessor {

    @Accessor("channel")
    Channel getNova3Canal();
}
