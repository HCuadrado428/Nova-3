package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.config.Config;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.Rarezas;
import com.nova3.pociones.TicPociones;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Lo que encontró la revisión de la tanda 3 de pociones: el imán que roba y lo que cuesta, el sedante (tope, qué lo
 * despierta, quieto de verdad y sin usar objetos), el PvP de los efectos que se echan a otros, la estática con su
 * montura, pasajeros y mascotas, y los topes que no pierden el efecto escondido. Los jugadores de mentira no hacen tic ni
 * están en el mundo: el tic de las pociones se llama a mano y se les dice a mano quién está alrededor.
 */
public class PocionesRarezasRevisionPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static final class Vulnerable extends FakePlayer {
        Vulnerable(ServerLevel mundo, GameProfile perfil) {
            super(mundo, perfil);
        }

        @Override
        public boolean isInvulnerableTo(DamageSource fuente) {
            return false;
        }
    }

    private static void preparar(GameTestHelper h, ServerPlayer j, double x, double y, double z) {
        j.removeAllEffects();
        TicPociones.tic(j);
        j.getInventory().clearContent();
        j.setPose(Pose.STANDING);
        j.setShiftKeyDown(false);
        Vec3 c = h.absoluteVec(new Vec3(x, y, z));
        j.setPos(c.x, c.y, c.z);
        j.setDeltaMovement(Vec3.ZERO);
    }

    /** Un jugador de mentira nuevo (no el de la caché de Fabric), que recibe daño. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, double x, double y, double z) {
        ServerPlayer j = new Vulnerable(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("rarezas_rev_" + nombre).getBytes()), nombre));
        preparar(h, j, x, y, z);
        try {
            java.lang.reflect.Field f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(j, 0);
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("no se puede preparar a un jugador que reciba daño: " + e);
        }
        j.setHealth(20.0F);
        j.invulnerableTime = 0;
        return j;
    }

    private static void dar(LivingEntity e, PocionNova p, int nivel) {
        comprobar(e.addEffect(new MobEffectInstance(p.efecto, 2000, nivel)), "no se le puede poner " + p + " a " + e);
    }

    /** Hace la prueba con esos jugadores alrededor (y esas criaturas para la estática), y lo deja todo como estaba. */
    private static void entre(List<ServerPlayer> jugadores, List<? extends LivingEntity> todos, Runnable que) {
        TicPociones.Cercanos.Buscar antes = TicPociones.Cercanos.buscar;
        Function<LivingEntity, List<ServerPlayer>> antesJ = TicPociones.Cercanos.jugadores;
        List<LivingEntity> l = new ArrayList<>(todos);
        TicPociones.Cercanos.buscar = (e, r) -> l.stream().filter(o -> o.distanceTo(e) <= r + 2.0D).toList();
        TicPociones.Cercanos.jugadores = e -> jugadores;
        try {
            que.run();
        } finally {
            TicPociones.Cercanos.buscar = antes;
            TicPociones.Cercanos.jugadores = antesJ;
        }
    }

    // ------------------------------------------------------------------ imán

    private static ItemEntity objeto(GameTestHelper h, double x, double y, double z) {
        Vec3 c = h.absoluteVec(new Vec3(x, y, z));
        ItemEntity o = new ItemEntity(h.getLevel(), c.x, c.y, c.z, new ItemStack(Items.DIAMOND));
        o.setNoPickUpDelay();
        o.setNoGravity(true);
        o.setDeltaMovement(Vec3.ZERO);
        h.getLevel().addFreshEntity(o);
        return o;
    }

    /** Lo deja quieto donde se diga (y sin espera para cogerlo). */
    private static void dejar(GameTestHelper h, ItemEntity o, double x, double y, double z) {
        Vec3 c = h.absoluteVec(new Vec3(x, y, z));
        o.setPos(c.x, c.y, c.z);
        o.setNoPickUpDelay();
        o.setNoGravity(true);
        o.setDeltaMovement(Vec3.ZERO);
    }

    private static boolean haciaEl(ItemEntity o, ServerPlayer j) {
        return o.getDeltaMovement().dot(j.position().subtract(o.position())) > 0.01D;
    }

    private static void dosTics(LivingEntity e) {
        TicPociones.tic(e);
        e.tickCount++;
        TicPociones.tic(e);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void imanNoRobaLoDeOtros(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "iman_leo", 1.5D, 2.0D, 1.5D);
        ServerPlayer mia = jugador(h, "iman_mia", 4.5D, 2.0D, 4.5D);
        ServerPlayer ana = jugador(h, "iman_ana", 6.5D, 2.0D, 1.5D);
        // lo que no es de nadie, sí
        ItemEntity libre = objeto(h, 1.5D, 2.5D, 4.5D);
        // lo que tira otro (aunque esté más cerca de quien lleva el imán)
        ItemEntity tirado = objeto(h, -1.5D, 2.5D, 1.5D);
        tirado.setThrower(mia.getUUID());
        // lo que es para otro (como lo que da /give si no cabe)
        ItemEntity paraOtro = objeto(h, 1.5D, 2.5D, -1.5D);
        paraOtro.setTarget(mia.getUUID());
        // lo que está más cerca de otro jugador que de quien lleva el imán
        ItemEntity deAna = objeto(h, 5.5D, 2.5D, 1.5D);
        // lo que suelta otro al morir (sin dueño en el juego), aunque luego se aleje de él
        mia.getInventory().add(new ItemStack(Items.GOLD_INGOT, 3));
        mia.getInventory().dropAll();
        List<ItemEntity> soltados = h.getLevel().getEntitiesOfClass(ItemEntity.class, mia.getBoundingBox().inflate(4.0D),
                o -> o.getItem().is(Items.GOLD_INGOT));
        comprobar(soltados.size() == 1, "al morir no suelta lo que lleva: " + soltados.size());
        ItemEntity deMuerto = soltados.get(0);
        dejar(h, deMuerto, -0.5D, 2.5D, 3.5D);
        // y ella ya no está cerca (ha reaparecido lejos)
        Vec3 lejos = h.absoluteVec(new Vec3(1.5D, 2.0D, 14.5D));
        mia.setPos(lejos.x, lejos.y, lejos.z);
        dar(leo, Pociones.IMAN, 0);
        entre(List.of(leo, mia, ana), List.of(leo), () -> dosTics(leo));
        comprobar(haciaEl(libre, leo), "no atrae lo que no es de nadie");
        comprobar(!haciaEl(tirado, leo), "atrae lo que ha tirado otro jugador");
        comprobar(!haciaEl(paraOtro, leo), "atrae lo que es para otro jugador");
        comprobar(!haciaEl(deAna, leo), "atrae lo que está más cerca de otro jugador");
        comprobar(!haciaEl(deMuerto, leo), "atrae lo que ha soltado otro al morir");
        // lo que tira él mismo, sí
        ItemEntity suyo = objeto(h, 1.5D, 2.5D, 3.5D);
        suyo.setThrower(leo.getUUID());
        leo.tickCount++;
        entre(List.of(leo, mia, ana), List.of(leo), () -> dosTics(leo));
        comprobar(haciaEl(suyo, leo), "no atrae lo que ha tirado él mismo");
        for (ItemEntity o : List.of(libre, tirado, paraOtro, deAna, deMuerto, suyo)) o.discard();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void imanConTopesYSinPaquetesDeMas(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "iman2_leo", 1.5D, 2.0D, 1.5D);
        List<ItemEntity> muchos = new ArrayList<>();
        for (int i = 0; i < 150; i++) muchos.add(objeto(h, 2.5D + (i % 6) * 0.4D, 2.5D + (i / 36) * 0.3D, 2.5D + ((i / 6) % 6) * 0.3D));
        dar(leo, Pociones.IMAN, 0);
        entre(List.of(leo), List.of(leo), () -> dosTics(leo));
        comprobar(Rarezas.imanMirados > 0 && Rarezas.imanMirados <= Rarezas.MAX_CANDIDATOS_IMAN,
                "el imán mira demasiados objetos: " + Rarezas.imanMirados);
        int movidos = 0;
        for (ItemEntity o : muchos) if (haciaEl(o, leo)) movidos++;
        comprobar(movidos > 0 && movidos <= Rarezas.MAX_IMAN, "el imán mueve demasiados objetos: " + movidos);
        for (ItemEntity o : muchos) o.discard();
        // uno que ya va deprisa hacia él no se vuelve a mandar; uno quieto, sí
        ItemEntity va = objeto(h, 5.5D, 2.9D, 1.5D), quieto = objeto(h, 1.5D, 2.9D, 4.5D);
        va.setDeltaMovement(-0.5D, 0.0D, 0.0D);
        va.hurtMarked = false;
        quieto.hurtMarked = false;
        leo.tickCount++;
        entre(List.of(leo), List.of(leo), () -> dosTics(leo));
        comprobar(haciaEl(quieto, leo) && quieto.hurtMarked, "no se manda el objeto que empieza a moverse");
        comprobar(haciaEl(va, leo) && !va.hurtMarked, "se vuelve a mandar un objeto que ya va hacia él");
        va.discard();
        quieto.discard();
        h.succeed();
    }

    // ------------------------------------------------------------------ sedante

    private static void dormir(ServerPlayer j) {
        j.removeAllEffects();
        TicPociones.tic(j);
        dar(j, Pociones.SEDANTE, 1);
        TicPociones.tic(j);
        comprobar(Rarezas.dormido(j), "el sedante fuerte no duerme");
        j.invulnerableTime = 0;
    }

    private static boolean despierto(ServerPlayer j) {
        TicPociones.tic(j);
        MobEffectInstance s = j.getEffect(Pociones.SEDANTE.efecto);
        return !Rarezas.dormido(j) && s != null && s.getAmplifier() == 0;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteDespiertaConLoQuePuedeMatar(GameTestHelper h) {
        ServerPlayer mia = jugador(h, "despierta_mia", 1.5D, 2.0D, 1.5D);
        Zombie z = h.spawn(EntityType.ZOMBIE, new Vec3(3.5D, 2.0D, 1.5D));
        z.setNoAi(true);
        var fuentes = h.getLevel().damageSources();
        // un golpe flojo de un monstruo ya despierta
        dormir(mia);
        mia.hurt(fuentes.mobAttack(z), 1.0F);
        comprobar(despierto(mia), "un golpe flojo de un monstruo no despierta");
        // fuego, veneno y ahogo, también
        for (DamageSource f : List.of(fuentes.onFire(), fuentes.inFire(), fuentes.magic(), fuentes.wither(), fuentes.drown())) {
            dormir(mia);
            mia.setHealth(20.0F);
            mia.hurt(f, 1.0F);
            comprobar(despierto(mia), "no despierta con " + f.getMsgId());
        }
        // un daño sin nadie detrás despierta al acumular un poco
        dormir(mia);
        mia.setHealth(20.0F);
        for (int i = 0; i < 2; i++) {
            mia.invulnerableTime = 0;
            mia.hurt(fuentes.generic(), 1.0F);
        }
        TicPociones.tic(mia);
        comprobar(Rarezas.dormido(mia), "un poco de daño suelto despierta");
        for (int i = 0; i < 3; i++) {
            mia.invulnerableTime = 0;
            mia.hurt(fuentes.generic(), 1.0F);
        }
        comprobar(despierto(mia), "al acumular daño no despierta");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteConTopeDeDuracionSinPerderElEscondido(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "tope_sedante_ana", 1.5D, 2.0D, 1.5D);
        int max = Config.SERVIDOR.entero(Pociones.MAX_SEDANTE) * 20;
        comprobar(max > 0, "no hay tope de duración del sedante");
        // como lo pondría /effect: flojo infinito y, encima, fuerte larguísimo (el flojo queda escondido debajo)
        ana.addEffect(new MobEffectInstance(Pociones.SEDANTE.efecto, -1, 0));
        ana.addEffect(new MobEffectInstance(Pociones.SEDANTE.efecto, 1000000, 1));
        comprobar(ana.getEffect(Pociones.SEDANTE.efecto).save(new CompoundTag()).contains("HiddenEffect"), "el juego no esconde el flojo (la prueba no vale)");
        TicPociones.tic(ana);
        MobEffectInstance s = ana.getEffect(Pociones.SEDANTE.efecto);
        comprobar(s != null && !s.isInfiniteDuration() && s.getDuration() <= max && s.getAmplifier() == 1, "el sedante no tiene tope: " + s);
        comprobar(s.save(new CompoundTag()).contains("HiddenEffect"), "al recortarlo se pierde el sedante flojo de debajo");
        ana.removeAllEffects();
        ana.addEffect(new MobEffectInstance(Pociones.SEDANTE.efecto, -1, 1));
        TicPociones.tic(ana);
        MobEffectInstance inf = ana.getEffect(Pociones.SEDANTE.efecto);
        comprobar(inf != null && !inf.isInfiniteDuration() && inf.getDuration() <= max, "el sedante infinito no tiene tope: " + inf);
        ana.removeAllEffects();
        // lo mismo con la térmica
        ana.addEffect(new MobEffectInstance(Pociones.VISION_TERMICA.efecto, -1, 0));
        ana.addEffect(new MobEffectInstance(Pociones.VISION_TERMICA.efecto, 1000000, 1));
        TicPociones.tic(ana);
        MobEffectInstance t = ana.getEffect(Pociones.VISION_TERMICA.efecto);
        comprobar(t != null && t.getDuration() <= Config.SERVIDOR.entero(Pociones.MAX_TERMICA) * 20, "la térmica no tiene tope: " + t);
        comprobar(t.save(new CompoundTag()).contains("HiddenEffect"), "al recortar la térmica se pierde la de debajo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteQuietoDeVerdad(GameTestHelper h) {
        ServerPlayer mia = jugador(h, "quieto_mia", 1.5D, 2.0D, 1.5D);
        dormir(mia);
        Vec3 antes = mia.position();
        // un cliente trucado que se mueve igualmente
        mia.setPos(antes.x + 1.5D, antes.y, antes.z + 0.5D);
        mia.setDeltaMovement(0.4D, 0.0D, 0.4D);
        TicPociones.tic(mia);
        double dx = mia.getX() - antes.x, dz = mia.getZ() - antes.z;
        comprobar(dx * dx + dz * dz < 0.01D, "dormido se puede mover: " + dx + ", " + dz);
        Vec3 v = mia.getDeltaMovement();
        comprobar(v.x == 0.0D && v.z == 0.0D, "dormido conserva su velocidad: " + v);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteSinUsarObjetos(GameTestHelper h) {
        ServerPlayer mia = jugador(h, "objetos_mia", 1.5D, 2.0D, 1.5D);
        mia.setGameMode(GameType.SURVIVAL);
        mia.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 8));
        dormir(mia);
        mia.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 0));
        comprobar(mia.getMainHandItem().getCount() == 8, "dormido puede usar un objeto");
        // colocar un bloque
        BlockPos suelo = h.absolutePos(new BlockPos(2, 1, 2));
        h.getLevel().setBlockAndUpdate(suelo, Blocks.STONE.defaultBlockState());
        mia.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIRT, 8));
        BlockHitResult sobre = new BlockHitResult(Vec3.atCenterOf(suelo).add(0.0D, 0.5D, 0.0D), Direction.UP, suelo, false);
        mia.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, sobre, 1));
        comprobar(h.getLevel().getBlockState(suelo.above()).isAir(), "dormido puede poner un bloque");
        // despierto, sí
        mia.removeAllEffects();
        TicPociones.tic(mia);
        mia.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, sobre, 2));
        comprobar(h.getLevel().getBlockState(suelo.above()).is(Blocks.DIRT), "despierto no puede poner un bloque (la prueba no vale)");
        mia.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SNOWBALL, 8));
        mia.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 3));
        comprobar(mia.getMainHandItem().getCount() == 7, "despierto no puede usar un objeto (la prueba no vale)");
        h.succeed();
    }

    // ------------------------------------------------------------------ PvP de los efectos que se echan

    @GameTest(template = EMPTY_STRUCTURE)
    public void efectosMolestosRespetanElPvp(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "pvp_leo", 1.5D, 2.0D, 1.5D), ana = jugador(h, "pvp_ana", 3.5D, 2.0D, 1.5D);
        ThrownPotion deLeo = new ThrownPotion(h.getLevel(), leo), deAna = new ThrownPotion(h.getLevel(), ana);
        Vec3 c = h.absoluteVec(new Vec3(3.5D, 2.0D, 1.5D));
        AreaEffectCloud nube = new AreaEffectCloud(h.getLevel(), c.x, c.y, c.z);
        nube.setOwner(leo);
        boolean pvp = h.getLevel().getServer().isPvpAllowed();
        try {
            h.getLevel().getServer().setPvpAllowed(false);
            for (PocionNova p : List.of(Pociones.MAREO, Pociones.CONTROLES_CAMBIADOS, Pociones.SEDANTE, Pociones.ESTATICA, Pociones.MIEDO,
                    Pociones.ENEMIGO)) {
                ana.addEffect(new MobEffectInstance(p.efecto, 200), deLeo.getEffectSource());
                comprobar(!ana.hasEffect(p.efecto), "sin PvP, la arrojadiza de " + p + " de otro le afecta");
                ana.addEffect(new MobEffectInstance(p.efecto, 200), nube);
                comprobar(!ana.hasEffect(p.efecto), "sin PvP, la nube de " + p + " de otro le afecta");
            }
            // la de uno mismo, siempre
            ana.addEffect(new MobEffectInstance(Pociones.MAREO.efecto, 200), deAna.getEffectSource());
            comprobar(ana.hasEffect(Pociones.MAREO.efecto), "sin PvP, su propia arrojadiza de mareo no le afecta");
            ana.removeAllEffects();
            // una buena, sí
            ana.addEffect(new MobEffectInstance(Pociones.IMAN.efecto, 200), deLeo.getEffectSource());
            comprobar(ana.hasEffect(Pociones.IMAN.efecto), "sin PvP, la arrojadiza de imán de otro no le afecta");
            ana.removeAllEffects();
            // y a un cerdo, también
            Pig p = h.spawn(EntityType.PIG, new Vec3(5.5D, 2.0D, 5.5D));
            p.addEffect(new MobEffectInstance(Pociones.MAREO.efecto, 200), deLeo.getEffectSource());
            comprobar(p.hasEffect(Pociones.MAREO.efecto), "sin PvP, la arrojadiza no marea a un cerdo");
            // con PvP, sí
            h.getLevel().getServer().setPvpAllowed(true);
            ana.addEffect(new MobEffectInstance(Pociones.MAREO.efecto, 200), deLeo.getEffectSource());
            comprobar(ana.hasEffect(Pociones.MAREO.efecto), "con PvP, la arrojadiza de mareo de otro no le afecta");
        } finally {
            h.getLevel().getServer().setPvpAllowed(pvp);
            nube.discard();
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ estática

    @GameTest(template = EMPTY_STRUCTURE)
    public void estaticaNoDaCalambreALosSuyos(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "suyos_leo", 2.5D, 2.0D, 2.5D);
        Wolf perro = h.spawn(EntityType.WOLF, new Vec3(2.9D, 2.0D, 2.5D));
        perro.setNoAi(true);
        perro.setOwnerUUID(leo.getUUID());
        perro.setTame(true);
        Pig control = h.spawn(EntityType.PIG, new Vec3(2.5D, 2.0D, 2.9D));
        control.setNoAi(true);
        float vidaPerro = perro.getHealth(), vidaControl = control.getHealth();
        dar(leo, Pociones.ESTATICA, 0);
        entre(List.of(leo), List.of(leo, perro, control), () -> TicPociones.tic(leo));
        comprobar(control.getHealth() < vidaControl, "no da calambre a quien toca (la prueba no vale)");
        comprobar(perro.getHealth() == vidaPerro, "da calambre a su mascota");
        // montura y jinete
        Pig montura = h.spawn(EntityType.PIG, new Vec3(6.5D, 2.0D, 6.5D));
        montura.setNoAi(true);
        Zombie jinete = h.spawn(EntityType.ZOMBIE, new Vec3(6.5D, 2.0D, 6.5D));
        jinete.setNoAi(true);
        comprobar(jinete.startRiding(montura, true), "el zombi no se sube al cerdo");
        jinete.setPos(montura.getX(), montura.getY() + 0.4D, montura.getZ());
        float vidaMontura = montura.getHealth(), vidaJinete = jinete.getHealth();
        dar(montura, Pociones.ESTATICA, 0);
        dar(jinete, Pociones.ESTATICA, 0);
        entre(List.of(), List.of(montura, jinete), () -> {
            TicPociones.tic(montura);
            TicPociones.tic(jinete);
        });
        comprobar(jinete.getHealth() == vidaJinete, "da calambre a su pasajero");
        comprobar(montura.getHealth() == vidaMontura, "da calambre a su montura");
        // el tope contra jugadores no pasa de lo que quita el calambre
        comprobar(!Config.SERVIDOR.fijar(Pociones.TOPE_ESTATICA, "3"), "el tope de la estática acepta más de lo que puede quitar");
        h.succeed();
    }
}
