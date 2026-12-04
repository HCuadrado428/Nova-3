package com.nova3.mixin;

import com.nova3.admin.Vanish;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.ListPlayersCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Function;

/** {@code /list} no cuenta ni nombra a los que están en vanish, salvo para quien puede verlos. */
@Mixin(ListPlayersCommand.class)
public abstract class ComandoListaMixin {

    @WrapOperation(method = "format", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/players/PlayerList;getPlayers()Ljava/util/List;"))
    private static List<ServerPlayer> nova3$sinVanishEnLaLista(PlayerList lista, Operation<List<ServerPlayer>> original, CommandSourceStack fuente, Function<ServerPlayer, Component> formato) {
        return Vanish.sinVanish(fuente, original.call(lista));
    }
}
