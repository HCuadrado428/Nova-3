package com.nova3.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.nova3.pociones.DatosPociones;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Golpes;
import com.nova3.pociones.Movimiento;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.Rarezas;
import com.nova3.pociones.Tamanos;
import com.nova3.pociones.TicPociones;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Las pociones en {@link LivingEntity}: el estado sincronizado (se define con la clase, antes que las subclases), el tic
 * del servidor, el tamaño de la caja, el daño, las caídas, el salto, la física de luna y burbuja, los interruptores, el
 * PvP de los efectos que se echan a otros y
 * que el tamaño se guarde con la criatura (quien sale siendo enano en un túnel vuelve siendo enano).
 */
@Mixin(LivingEntity.class)
public abstract class EntidadVivaPocionesMixin implements DatosPociones.Con {

    @Unique
    private DatosPociones nova3$datos;

    @Override
    public DatosPociones nova3$datosPociones() {
        if (nova3$datos == null) nova3$datos = new DatosPociones();
        return nova3$datos;
    }

    @Override
    public DatosPociones nova3$datosPocionesSiHay() {
        return nova3$datos;
    }

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void nova3$definirEstado(CallbackInfo ci) {
        EstadoPociones.definir();
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void nova3$iniciarEstado(CallbackInfo ci) {
        EstadoPociones.iniciar(((LivingEntity) (Object) this).getEntityData());
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void nova3$ticPociones(CallbackInfo ci) {
        TicPociones.tic((LivingEntity) (Object) this);
    }

    @ModifyReturnValue(method = "getDimensions", at = @At("RETURN"))
    private EntityDimensions nova3$tamano(EntityDimensions d) {
        Tamanos.tocarCaja();
        float s = Tamanos.escala((LivingEntity) (Object) this);
        return s == 1.0F ? d : d.scale(s);
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void nova3$anularDano(DamageSource fuente, float cantidad, CallbackInfoReturnable<Boolean> cir) {
        if (Golpes.anula((LivingEntity) (Object) this, fuente)) cir.setReturnValue(false);
    }

    @ModifyVariable(method = "hurt", at = @At("HEAD"), argsOnly = true)
    private float nova3$dano(float cantidad, @Local(argsOnly = true) DamageSource fuente) {
        return Golpes.dano((LivingEntity) (Object) this, fuente, cantidad);
    }

    @Inject(method = "hurt", at = @At("RETURN"))
    private void nova3$trasGolpe(DamageSource fuente, float cantidad, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            Golpes.trasGolpe((LivingEntity) (Object) this, fuente);
            Rarezas.trasGolpe((LivingEntity) (Object) this, fuente, cantidad);
        }
    }

    @Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
    private void nova3$caida(float distancia, float multiplicador, DamageSource fuente, CallbackInfoReturnable<Boolean> cir) {
        if (Golpes.sinDanoDeCaida((LivingEntity) (Object) this, distancia)) cir.setReturnValue(false);
    }

    @ModifyVariable(method = "causeFallDamage", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float nova3$distanciaCaida(float distancia) {
        return Golpes.distanciaCaida((LivingEntity) (Object) this, distancia);
    }

    @ModifyReturnValue(method = "getJumpPower", at = @At("RETURN"))
    private float nova3$salto(float fuerza) {
        return Movimiento.salto((LivingEntity) (Object) this, fuerza);
    }

    @Inject(method = "travel", at = @At("TAIL"))
    private void nova3$trasViajar(Vec3 hacia, CallbackInfo ci) {
        Movimiento.trasViajar((LivingEntity) (Object) this);
    }

    /** Una poción de Nova 3 con el interruptor apagado no se puede poner. */
    @Inject(method = "canBeAffected", at = @At("HEAD"), cancellable = true)
    private void nova3$interruptor(MobEffectInstance efecto, CallbackInfoReturnable<Boolean> cir) {
        PocionNova p = Pociones.de(efecto.getEffect());
        if (p != null && !((LivingEntity) (Object) this).level().isClientSide && !p.activa()) cir.setReturnValue(false);
    }

    /** PvP: un efecto molesto de Nova 3 que otro jugador le echa a un jugador, solo con el PvP del servidor encendido. */
    @Inject(method = "addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z", at = @At("HEAD"),
            cancellable = true)
    private void nova3$pvp(MobEffectInstance efecto, Entity fuente, CallbackInfoReturnable<Boolean> cir) {
        if (Pociones.vetadaPorPvp((LivingEntity) (Object) this, efecto, fuente)) cir.setReturnValue(false);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void nova3$guardarTamano(CompoundTag datos, CallbackInfo ci) {
        int pasos = EstadoPociones.pasos(EstadoPociones.de((LivingEntity) (Object) this));
        if (pasos != 0) datos.putInt("nova3_tamano", pasos);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void nova3$leerTamano(CompoundTag datos, CallbackInfo ci) {
        int pasos = Math.max(-Tamanos.MAX_PASOS, Math.min(Tamanos.MAX_PASOS, datos.getInt("nova3_tamano")));
        if (pasos != 0) {
            LivingEntity yo = (LivingEntity) (Object) this;
            yo.getEntityData().set(EstadoPociones.ESTADO, EstadoPociones.juntar(0, pasos));
        }
    }
}
