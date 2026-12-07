package com.nova3.mixin;

import com.nova3.pociones.ObjetoSuelto;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.UUID;

/** Imán: de quién es cada objeto suelto y si lo ve quien lo atrae ({@link ObjetoSuelto}). */
@Mixin(ItemEntity.class)
public abstract class ObjetoSueltoMixin implements ObjetoSuelto {

    @Shadow
    private UUID thrower;
    @Shadow
    private UUID target;

    @Unique
    private UUID nova3$deMuerto;
    @Unique
    private long nova3$vistoEn = Long.MIN_VALUE / 2;
    @Unique
    private int nova3$vistoPor = Integer.MIN_VALUE;
    @Unique
    private boolean nova3$visto;

    @Override
    public UUID nova3$lanzador() {
        return thrower;
    }

    @Override
    public UUID nova3$para() {
        return target;
    }

    @Override
    public UUID nova3$deMuerto() {
        return nova3$deMuerto;
    }

    @Override
    public void nova3$deMuerto(UUID quien) {
        nova3$deMuerto = quien;
    }

    @Override
    public long nova3$vistoEn() {
        return nova3$vistoEn;
    }

    @Override
    public int nova3$vistoPor() {
        return nova3$vistoPor;
    }

    @Override
    public boolean nova3$visto() {
        return nova3$visto;
    }

    @Override
    public void nova3$visto(long en, int por, boolean ve) {
        nova3$vistoEn = en;
        nova3$vistoPor = por;
        nova3$visto = ve;
    }
}
