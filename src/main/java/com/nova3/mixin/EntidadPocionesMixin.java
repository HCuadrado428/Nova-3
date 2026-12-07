package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Movimiento;
import com.nova3.pociones.Tamanos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Las pociones en {@link Entity}: cuando cambia el tamaño sincronizado se rehace la caja (en los dos lados), la altura
 * de los ojos va a escala, el paso también, el enganche de los jinetes y el rebote al caer.
 */
@Mixin(Entity.class)
public abstract class EntidadPocionesMixin implements Tamanos.ConDimensiones {

    @Shadow
    private EntityDimensions dimensions;

    @Override
    public EntityDimensions nova3$dimensiones() {
        return dimensions;
    }

    @Override
    public void nova3$fijarDimensiones(EntityDimensions d) {
        dimensions = d;
    }

    /**
     * Monturas: el enganche del jinete (en la montura) y el suyo propio (en el jinete), a escala. Unos lo sacan de la
     * caja (que ya está a escala) y otros son números fijos: para que todos queden igual se calcula con la caja sin
     * escalar y se escala el resultado.
     */
    @WrapOperation(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getPassengersRidingOffset()D"))
    private double nova3$engancheMontura(Entity montura, Operation<Double> original) {
        return Tamanos.aEscala(montura, () -> original.call(montura));
    }

    @WrapOperation(method = "positionRider(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity$MoveFunction;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getMyRidingOffset()D"))
    private double nova3$engancheJinete(Entity jinete, Operation<Double> original) {
        return Tamanos.aEscala(jinete, () -> original.call(jinete));
    }

    @Inject(method = "onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V", at = @At("HEAD"))
    private void nova3$cambiaTamano(EntityDataAccessor<?> dato, CallbackInfo ci) {
        if ((Object) this instanceof LivingEntity && EstadoPociones.ESTADO != null && EstadoPociones.ESTADO.equals(dato))
            ((Entity) (Object) this).refreshDimensions();
    }

    /** Los ojos, a escala: se calculan con el tamaño sin escalar (unos los sacan de la caja y otros son fijos) y se escalan. */
    @WrapOperation(method = "refreshDimensions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyeHeight(Lnet/minecraft/world/entity/Pose;Lnet/minecraft/world/entity/EntityDimensions;)F"))
    private float nova3$ojos(Entity yo, Pose postura, EntityDimensions tamano, Operation<Float> original) {
        if (!(yo instanceof LivingEntity v)) return original.call(yo, postura, tamano);
        float s = Tamanos.escala(v);
        if (s == 1.0F) return original.call(yo, postura, tamano);
        return original.call(yo, postura, tamano.scale(1.0F / s)) * s;
    }

    @ModifyReturnValue(method = "maxUpStep", at = @At("RETURN"))
    private float nova3$paso(float paso) {
        return Movimiento.paso((Entity) (Object) this, paso);
    }

    @WrapOperation(method = "move", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;updateEntityAfterFallOn(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;)V"))
    private void nova3$rebote(Block bloque, BlockGetter nivel, Entity entidad, Operation<Void> original) {
        if (!Movimiento.rebota(entidad)) original.call(bloque, nivel, entidad);
    }
}
