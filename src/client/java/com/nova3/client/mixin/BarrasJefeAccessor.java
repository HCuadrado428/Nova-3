package com.nova3.client.mixin;

import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

/** Las barras de jefe que hay en pantalla: el GPS se pone debajo para no taparlas. */
@Mixin(BossHealthOverlay.class)
public interface BarrasJefeAccessor {

    @Accessor("events")
    Map<UUID, LerpingBossEvent> nova3$barras();
}
