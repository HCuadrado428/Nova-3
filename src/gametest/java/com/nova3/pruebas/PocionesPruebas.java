package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.Creativo;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.LimiteCreativo;
import com.nova3.config.Config;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Espejismos;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.PocionesRed;
import com.nova3.pociones.Tamanos;
import com.nova3.pociones.TicPociones;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Las pociones de la tanda 1: cada una hace lo que dice, decidido en el servidor; el tamaño nunca deja a nadie
 * atascado; leche y muerte lo quitan todo; las recetas dan lo que dicen y las de admin no se fabrican ni se cuelan en el
 * creativo de un rango; el vanish; y los interruptores. Los jugadores de mentira no hacen tic: el tic de las pociones se
 * llama a mano ({@link TicPociones#tic}).
 */
public class PocionesPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static boolean casi(double a, double b) {
        return Math.abs(a - b) < 0.02D;
    }

    /** Un jugador de mentira distinto para cada prueba, en ese sitio (relativo a la prueba). */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, double x, double y, double z) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("pociones_" + nombre).getBytes()), nombre));
        preparar(h, j, x, y, z);
        return j;
    }

    private static void preparar(GameTestHelper h, ServerPlayer j, double x, double y, double z) {
        j.removeAllEffects();
        TicPociones.tic(j);
        j.getInventory().clearContent();
        j.setShiftKeyDown(false);
        Vec3 c = h.absoluteVec(new Vec3(x, y, z));
        j.setPos(c.x, c.y, c.z);
        j.setDeltaMovement(Vec3.ZERO);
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

    /** Un jugador de mentira que sí recibe daño. */
    private static ServerPlayer vulnerable(GameTestHelper h, String nombre, double x, double y, double z) {
        ServerPlayer j = new Vulnerable(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("pociones_v_" + nombre).getBytes()), nombre));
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

    private static Pig cerdo(GameTestHelper h, double x, double y, double z) {
        Pig p = h.spawn(EntityType.PIG, new Vec3(x, y, z));
        p.setDeltaMovement(Vec3.ZERO);
        return p;
    }

    private static void dar(LivingEntity e, PocionNova p, int nivel) {
        comprobar(e.addEffect(new MobEffectInstance(p.efecto, 2000, nivel)), "no se le puede poner " + p + " a " + e);
    }

    /** Hace la prueba buscando alrededor solo entre esas criaturas, y lo deja todo como estaba. */
    private static void entre(List<? extends LivingEntity> todos, Runnable que) {
        TicPociones.Cercanos.Buscar antes = TicPociones.Cercanos.buscar;
        Function<LivingEntity, List<ServerPlayer>> jugadores = TicPociones.Cercanos.jugadores;
        List<LivingEntity> l = new ArrayList<>(todos);
        List<ServerPlayer> js = new ArrayList<>();
        for (LivingEntity e : todos) if (e instanceof ServerPlayer j) js.add(j);
        TicPociones.Cercanos.buscar = (e, r) -> l.stream().filter(o -> o.distanceTo(e) <= r + 2.0D).toList();
        TicPociones.Cercanos.jugadores = e -> js;
        try {
            que.run();
        } finally {
            TicPociones.Cercanos.buscar = antes;
            TicPociones.Cercanos.jugadores = jugadores;
        }
    }

    // ------------------------------------------------------------------ gigante y enano

    @GameTest(template = EMPTY_STRUCTURE)
    public void giganteCreceYVuelve(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "gigante_ana", 1.5D, 2.0D, 1.5D);
        float ojos = ana.getEyeHeight(), paso = ana.maxUpStep();
        dar(ana, Pociones.GIGANTE, 0);
        comprobar(casi(ana.getBbHeight(), 1.8D), "crece antes de que lo decida el servidor");
        TicPociones.tic(ana);
        comprobar(casi(ana.getBbHeight(), 3.6D) && casi(ana.getBbWidth(), 1.2D), "gigante no mide el doble: " + ana.getBbWidth() + "×" + ana.getBbHeight());
        comprobar(casi(ana.getEyeHeight(), ojos * 2), "los ojos del gigante no están al doble: " + ana.getEyeHeight());
        comprobar(casi(ana.maxUpStep(), paso * 2), "el paso del gigante no es el doble: " + ana.maxUpStep());
        comprobar(EstadoPociones.pasos(EstadoPociones.de(ana)) == 1, "el estado que ven los demás no dice gigante");

        ana.removeEffect(Pociones.GIGANTE.efecto);
        ana.addEffect(new MobEffectInstance(Pociones.GIGANTE.efecto, 200, 1));
        TicPociones.tic(ana);
        comprobar(casi(ana.getBbHeight(), 5.4D), "gigante fuerte no mide el triple: " + ana.getBbHeight());

        ana.removeAllEffects();
        TicPociones.tic(ana);
        comprobar(casi(ana.getBbHeight(), 1.8D) && casi(ana.getEyeHeight(), ojos), "al acabar no vuelve a su tamaño: " + ana.getBbHeight());
        comprobar(EstadoPociones.de(ana) == 0, "al acabar el estado no queda limpio");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void enanoEsPequenoYRecibeMasDano(GameTestHelper h) {
        ServerPlayer bea = vulnerable(h, "enano_bea", 1.5D, 2.0D, 1.5D);
        dar(bea, Pociones.ENANO, 0);
        TicPociones.tic(bea);
        comprobar(casi(bea.getBbHeight(), 0.9D), "enano no mide la mitad: " + bea.getBbHeight());
        comprobar(bea.hurt(h.getLevel().damageSources().generic(), 4.0F) && casi(bea.getHealth(), 14.0D),
                "enano no recibe ×1,5 de daño: le queda " + bea.getHealth());
        h.succeed();
    }

    /** El enano que acaba bajo un techo bajo no crece dentro del bloque: espera a caber, y crece al salir. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void alAcabarBajoTechoEsperaACaber(GameTestHelper h) {
        BlockPos celda = new BlockPos(2, 2, 2);
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D);
        p.setNoAi(true);
        dar(p, Pociones.ENANO, 0);
        TicPociones.tic(p);
        comprobar(casi(p.getBbHeight(), 0.45D), "el cerdo enano no encoge: " + p.getBbHeight());
        // medio bloque de hueco (losa arriba) y nada libre alrededor a lo que llevarle
        h.setBlock(celda, Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
        h.setBlock(celda.below(), Blocks.STONE);
        for (int dy = 1; dy <= 4; dy++) h.setBlock(celda.above(dy), Blocks.STONE);
        int radio = Tamanos.radioSitio;
        Tamanos.radioSitio = 0;
        try {
            p.removeAllEffects();
            TicPociones.tic(p);
            comprobar(casi(p.getBbHeight(), 0.45D), "crece dentro del techo: " + p.getBbHeight());
            comprobar(h.getLevel().noCollision(p, p.getBoundingBox().deflate(1.0E-7D)), "se queda dentro de un bloque");
            // dentro del bloque justo tras cambiar no se asfixia
            comprobar(!p.hurt(h.getLevel().damageSources().inWall(), 1.0F) || p.getHealth() >= p.getMaxHealth(), "se asfixia esperando a caber");
            // quitado el techo, crece
            h.setBlock(celda, Blocks.AIR);
            TicPociones.tic(p);
            comprobar(casi(p.getBbHeight(), 0.9D), "con sitio no vuelve a su tamaño: " + p.getBbHeight());
        } finally {
            Tamanos.radioSitio = radio;
        }
        h.succeed();
    }

    /** Si al crecer no cabe ahí, se le lleva a un sitio libre cercano. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void giganteSinSitioSeMueve(GameTestHelper h) {
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D);
        p.setNoAi(true);
        h.setBlock(new BlockPos(2, 3, 2), Blocks.STONE);
        Vec3 antes = p.position();
        dar(p, Pociones.GIGANTE, 0);
        TicPociones.tic(p);
        comprobar(casi(p.getBbHeight(), 1.8D), "el cerdo gigante no crece: " + p.getBbHeight());
        comprobar(!p.position().equals(antes), "crece dentro del bloque sin moverse");
        comprobar(h.getLevel().noCollision(p, p.getBoundingBox().deflate(1.0E-7D)), "le lleva a un sitio donde no cabe");
        h.succeed();
    }

    /** El tamaño se guarda con la criatura: quien sale siendo enano en un túnel vuelve siendo enano. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elTamanoSeGuarda(GameTestHelper h) {
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D);
        dar(p, Pociones.ENANO, 0);
        TicPociones.tic(p);
        CompoundTag datos = p.saveWithoutId(new CompoundTag());
        Pig otro = EntityType.PIG.create(h.getLevel());
        otro.load(datos);
        comprobar(casi(otro.getBbHeight(), 0.45D), "al cargarse no sigue siendo enano: " + otro.getBbHeight());
        h.succeed();
    }

    // ------------------------------------------------------------------ movimiento

    @GameTest(template = EMPTY_STRUCTURE)
    public void lunaPocaGravedad(GameTestHelper h) {
        Pig con = cerdo(h, 1.5D, 5.0D, 1.5D), sin = cerdo(h, 3.5D, 5.0D, 3.5D);
        dar(con, Pociones.LUNA, 0);
        for (Pig p : List.of(con, sin)) {
            p.setDeltaMovement(Vec3.ZERO);
            p.setOnGround(false);
            p.travel(Vec3.ZERO);
        }
        comprobar(sin.getDeltaMovement().y < -0.07D, "sin luna no cae como siempre: " + sin.getDeltaMovement().y);
        comprobar(con.getDeltaMovement().y > -0.03D && con.getDeltaMovement().y < 0.0D, "con luna la gravedad no es poca: " + con.getDeltaMovement().y);
        // y la caída cuenta un cuarto
        comprobar(!con.causeFallDamage(6.0F, 1.0F, h.getLevel().damageSources().fall()) || con.getHealth() >= con.getMaxHealth(),
                "con luna una caída de 6 bloques hace daño");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void reboteSinDano(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        Pig p = cerdo(h, 1.5D, 2.4D, 1.5D);
        dar(p, Pociones.REBOTE, 0);
        p.setDeltaMovement(0.0D, -0.8D, 0.0D);
        p.move(MoverType.SELF, p.getDeltaMovement());
        comprobar(p.getDeltaMovement().y > 0.3D, "no rebota al caer: " + p.getDeltaMovement().y);
        comprobar(!p.causeFallDamage(20.0F, 1.0F, h.getLevel().damageSources().fall()) && p.getHealth() >= p.getMaxHealth(), "la caída le hace daño");

        // agachado no rebota y la caída sí duele
        ServerPlayer cris = vulnerable(h, "rebote_cris", 3.5D, 2.0D, 3.5D);
        dar(cris, Pociones.REBOTE, 0);
        comprobar(!cris.causeFallDamage(10.0F, 1.0F, h.getLevel().damageSources().fall()) && cris.getHealth() >= 20.0F, "de pie, la caída le hace daño");
        cris.setShiftKeyDown(true);
        cris.causeFallDamage(10.0F, 1.0F, h.getLevel().damageSources().fall());
        comprobar(cris.getHealth() < 20.0F, "agachado, la caída no hace daño");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void burbujaFlotaYRevientaSinDano(GameTestHelper h) {
        h.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        Pig p = cerdo(h, 1.5D, 3.0D, 1.5D);
        dar(p, Pociones.BURBUJA, 0);
        TicPociones.tic(p);
        comprobar(EstadoPociones.tiene(p, Pociones.BURBUJA), "los demás no saben que lleva burbuja");
        p.setOnGround(false);
        p.travel(Vec3.ZERO);
        comprobar(p.getDeltaMovement().y > 0.0D, "la burbuja no sube: " + p.getDeltaMovement().y);
        ServerPlayer pegon = jugador(h, "burbuja_pegon", 3.5D, 2.0D, 3.5D);
        comprobar(!p.hurt(h.getLevel().damageSources().playerAttack(pegon), 3.0F) && p.getHealth() >= p.getMaxHealth(), "el golpe que revienta la burbuja hace daño");
        comprobar(!p.hasEffect(Pociones.BURBUJA.efecto), "el golpe no revienta la burbuja");
        comprobar(!p.causeFallDamage(15.0F, 1.0F, h.getLevel().damageSources().fall()) && p.getHealth() >= p.getMaxHealth(), "tras reventar, la caída hace daño");
        TicPociones.tic(p);
        comprobar(!EstadoPociones.tiene(p, Pociones.BURBUJA), "reventada, los demás la siguen viendo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void piesDeHieloHielanElAgua(GameTestHelper h) {
        for (int x = 1; x <= 5; x++)
            for (int z = 1; z <= 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
        ServerPlayer dani = jugador(h, "hielo_dani", 3.5D, 2.0D, 3.5D);
        dar(dani, Pociones.PIES_DE_HIELO, 0);
        dani.setOnGround(true);
        TicPociones.tic(dani);
        comprobar(h.getBlockState(new BlockPos(3, 1, 3)).is(Blocks.FROSTED_ICE) && h.getBlockState(new BlockPos(4, 1, 3)).is(Blocks.FROSTED_ICE),
                "con pies de hielo el agua no se hiela");
        h.succeed();
    }

    // ------------------------------------------------------------------ niebla, cupido, enemigo, sed de sangre

    @GameTest(template = EMPTY_STRUCTURE)
    public void nieblaNoTeVenDeLejos(GameTestHelper h) {
        ServerPlayer eva = jugador(h, "niebla_eva", 1.5D, 2.0D, 1.5D);
        dar(eva, Pociones.NIEBLA_VIVIENTE, 0);
        Pig lejos = cerdo(h, 9.5D, 2.0D, 1.5D), cerca = cerdo(h, 3.0D, 2.0D, 1.5D);
        lejos.setTarget(eva);
        cerca.setTarget(eva);
        comprobar(lejos.getTarget() == null, "un monstruo lejano la fija como objetivo");
        comprobar(cerca.getTarget() == eva, "uno a menos de 3 bloques no la puede fijar");
        eva.removeAllEffects();
        lejos.setTarget(eva);
        comprobar(lejos.getTarget() == eva, "sin niebla no la puede fijar");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cupidoAtrae(GameTestHelper h) {
        Pig a = cerdo(h, 1.5D, 2.0D, 1.5D), b = cerdo(h, 9.5D, 2.0D, 1.5D);
        a.setNoAi(true);
        b.setNoAi(true);
        dar(a, Pociones.CUPIDO, 0);
        dar(b, Pociones.CUPIDO, 0);
        entre(List.of(a, b), () -> {
            TicPociones.tic(a);
            TicPociones.tic(b);
        });
        comprobar(a.getDeltaMovement().x > 0.01D && b.getDeltaMovement().x < -0.01D, "con cupido no se atraen: " + a.getDeltaMovement() + " " + b.getDeltaMovement());
        h.succeed();
    }

    /** Un admin en vanish no se ve afectado por el cupido ni el enemigo de otros, ni ellos por el suyo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishNoCuentaParaCupidoNiEnemigo(GameTestHelper h) {
        ServerPlayer admin = vulnerable(h, "vanish_admin", 1.5D, 2.0D, 1.5D), otro = vulnerable(h, "vanish_otro", 2.5D, 2.0D, 1.5D);
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        boolean pvp = s.isPvpAllowed();
        try {
            s.setPvpAllowed(true);
            d.vanish(admin.getUUID(), true);
            dar(admin, Pociones.CUPIDO, 0);
            dar(otro, Pociones.CUPIDO, 0);
            dar(admin, Pociones.ENEMIGO, 0);
            dar(otro, Pociones.ENEMIGO, 0);
            entre(List.of(admin, otro), () -> {
                TicPociones.tic(admin);
                TicPociones.tic(otro);
            });
            comprobar(admin.getDeltaMovement().lengthSqr() < 1.0E-6D && otro.getDeltaMovement().lengthSqr() < 1.0E-6D, "el vanish cuenta para cupido");
            comprobar(admin.getHealth() >= 20.0F && otro.getHealth() >= 20.0F, "el vanish cuenta para enemigo: " + admin.getHealth() + " " + otro.getHealth());
        } finally {
            d.vanish(admin.getUUID(), false);
            s.setPvpAllowed(pvp);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void enemigoHaceDanoConTope(GameTestHelper h) {
        ServerPlayer ana = vulnerable(h, "enemigo_ana", 1.5D, 2.0D, 1.5D), beto = vulnerable(h, "enemigo_beto", 2.5D, 2.0D, 1.5D);
        Pig c1 = cerdo(h, 1.5D, 2.0D, 4.5D), c2 = cerdo(h, 2.5D, 2.0D, 4.5D);
        MinecraftServer s = h.getLevel().getServer();
        boolean pvp = s.isPvpAllowed();
        try {
            s.setPvpAllowed(true);
            Config.SERVIDOR.fijar(Pociones.TOPE_ENEMIGO, "1");
            ana.addEffect(new MobEffectInstance(Pociones.ENEMIGO.efecto, 400, 1));
            beto.addEffect(new MobEffectInstance(Pociones.ENEMIGO.efecto, 400, 1));
            c1.addEffect(new MobEffectInstance(Pociones.ENEMIGO.efecto, 400, 1));
            c2.addEffect(new MobEffectInstance(Pociones.ENEMIGO.efecto, 400, 1));
            entre(List.of(ana, beto), () -> TicPociones.tic(ana));
            comprobar(casi(ana.getHealth(), 19.0D), "entre jugadores el enemigo no respeta el tope: le queda " + ana.getHealth());
            entre(List.of(c1, c2), () -> TicPociones.tic(c1));
            comprobar(casi(c1.getHealth(), c1.getMaxHealth() - 6.0F), "pegados, el enemigo fuerte no hace 6 de daño: " + c1.getHealth());
            // y no vuelve a hacer daño hasta el segundo siguiente
            float vida = c1.getHealth();
            c1.invulnerableTime = 0;
            entre(List.of(c1, c2), () -> TicPociones.tic(c1));
            comprobar(c1.getHealth() == vida, "el enemigo hace daño en cada tic");
        } finally {
            Config.SERVIDOR.fijar(Pociones.TOPE_ENEMIGO, "2");
            s.setPvpAllowed(pvp);
        }
        h.succeed();
    }

    /** Pone a punto el ataque de un jugador de mentira (como si llevara un rato sin pegar). */
    private static void listoParaPegar(ServerPlayer j) {
        try {
            java.lang.reflect.Field f = LivingEntity.class.getDeclaredField("attackStrengthTicker");
            f.setAccessible(true);
            f.setInt(j, 100);
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("no se puede preparar el golpe: " + e);
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedDeSangreSoloAPunoLimpio(GameTestHelper h) {
        ServerPlayer berserk = jugador(h, "sed_berserk", 1.5D, 2.0D, 1.5D);
        ServerPlayer victima = vulnerable(h, "sed_victima", 2.5D, 2.0D, 1.5D);
        Pig puno = cerdo(h, 1.5D, 2.0D, 2.5D), espada = cerdo(h, 2.5D, 2.0D, 2.5D);
        MinecraftServer s = h.getLevel().getServer();
        boolean pvp = s.isPvpAllowed();
        try {
            s.setPvpAllowed(true);
            dar(berserk, Pociones.SED_DE_SANGRE, 0);
            listoParaPegar(berserk);
            berserk.attack(puno);
            comprobar(!puno.isAlive() || puno.getHealth() <= 0.0F, "a puño limpio no pega muy fuerte: le queda " + puno.getHealth());

            berserk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            listoParaPegar(berserk);
            berserk.attack(espada);
            comprobar(espada.getHealth() >= espada.getMaxHealth(), "con algo en la mano pega");

            // contra un jugador, con tope
            berserk.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            listoParaPegar(berserk);
            berserk.attack(victima);
            int tope = Config.SERVIDOR.entero(Pociones.TOPE_SED);
            comprobar(victima.getHealth() < 20.0F && victima.getHealth() >= 20.0F - tope - 0.01F, "contra jugadores no respeta el tope: le queda " + victima.getHealth());
        } finally {
            s.setPvpAllowed(pvp);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pisotonDelGigante(GameTestHelper h) {
        ServerPlayer gigante = jugador(h, "pisoton_gigante", 2.5D, 2.0D, 2.5D);
        ServerPlayer cerca = vulnerable(h, "pisoton_cerca", 4.0D, 2.0D, 2.5D);
        Pig p = cerdo(h, 2.5D, 2.0D, 4.0D);
        p.setNoAi(true);
        MinecraftServer s = h.getLevel().getServer();
        boolean pvp = s.isPvpAllowed();
        try {
            s.setPvpAllowed(true);
            dar(gigante, Pociones.GIGANTE, 0);
            TicPociones.tic(gigante);
            entre(List.of(gigante, cerca, p), () -> gigante.causeFallDamage(5.0F, 1.0F, h.getLevel().damageSources().fall()));
            comprobar(casi(p.getHealth(), p.getMaxHealth() - 6.0F), "el pisotón no hace daño alrededor: " + p.getHealth());
            int tope = Config.SERVIDOR.entero(Pociones.TOPE_PISOTON);
            comprobar(casi(cerca.getHealth(), 20.0F - tope), "el pisotón no respeta el tope contra jugadores: " + cerca.getHealth());
        } finally {
            s.setPvpAllowed(pvp);
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ espejismo y ecolocalización

    @GameTest(template = EMPTY_STRUCTURE)
    public void espejismoImitaAOtroConectado(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "espejo_ana", 1.5D, 2.0D, 1.5D), admin = jugador(h, "espejo_admin", 2.5D, 2.0D, 1.5D),
                cris = jugador(h, "espejo_cris", 3.5D, 2.0D, 1.5D);
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        Function<MinecraftServer, Collection<ServerPlayer>> antes = Espejismos.conectados;
        List<ServerPlayer> conectados = new ArrayList<>(List.of(ana, admin));
        Espejismos.conectados = x -> conectados;
        try {
            d.vanish(admin.getUUID(), true);
            dar(ana, Pociones.ESPEJISMO, 0);
            TicPociones.tic(ana);
            comprobar(EstadoPociones.espejo(ana) == null, "se disfraza de un admin en vanish");
            conectados.add(cris);
            TicPociones.tic(ana);
            comprobar(cris.getUUID().equals(EstadoPociones.espejo(ana)) && EstadoPociones.tiene(ana, Pociones.ESPEJISMO), "no imita al otro conectado");
            // el admin en vanish no se disfraza
            dar(admin, Pociones.ESPEJISMO, 0);
            TicPociones.tic(admin);
            comprobar(EstadoPociones.espejo(admin) == null, "un admin en vanish se disfraza");
            ana.removeAllEffects();
            TicPociones.tic(ana);
            comprobar(EstadoPociones.espejo(ana) == null && !EstadoPociones.tiene(ana, Pociones.ESPEJISMO), "acabado, sigue disfrazada");
        } finally {
            d.vanish(admin.getUUID(), false);
            Espejismos.conectados = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ecolocalizacionPalmadaAlAgacharse(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "eco_leo", 1.5D, 2.0D, 1.5D);
        dar(leo, Pociones.ECOLOCALIZACION, 0);
        List<UUID> ondas = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = PocionesRed.salida;
        PocionesRed.salida = (j, b) -> ondas.add(j.getUUID());
        try {
            entre(List.of(leo), () -> {
                TicPociones.tic(leo);
                comprobar(ondas.isEmpty(), "sin agacharse da palmadas");
                leo.setShiftKeyDown(true);
                TicPociones.tic(leo);
                comprobar(ondas.size() == 1 && ondas.get(0).equals(leo.getUUID()), "al agacharse no da la palmada: " + ondas);
                TicPociones.tic(leo);
                comprobar(ondas.size() == 1, "agachado da palmadas sin parar");
                // otra enseguida, no
                leo.setShiftKeyDown(false);
                TicPociones.tic(leo);
                leo.setShiftKeyDown(true);
                TicPociones.tic(leo);
                comprobar(ondas.size() == 1, "no hay espera entre palmadas");
            });
        } finally {
            PocionesRed.salida = antes;
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ leche, muerte, interruptores

    @GameTest(template = EMPTY_STRUCTURE)
    public void lecheLoQuitaTodo(GameTestHelper h) {
        ServerPlayer mia = jugador(h, "leche_mia", 1.5D, 2.0D, 1.5D);
        dar(mia, Pociones.GIGANTE, 0);
        dar(mia, Pociones.BURBUJA, 0);
        dar(mia, Pociones.LUNA, 0);
        TicPociones.tic(mia);
        comprobar(casi(mia.getBbHeight(), 3.6D), "no crece");
        // lo que hace la leche al beberla
        mia.removeAllEffects();
        TicPociones.tic(mia);
        comprobar(mia.getActiveEffects().isEmpty() && casi(mia.getBbHeight(), 1.8D), "la leche no lo quita todo");
        comprobar(EstadoPociones.pasos(EstadoPociones.de(mia)) == 0 && !EstadoPociones.tiene(mia, Pociones.BURBUJA), "tras la leche los demás la siguen viendo igual");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void morirLoQuitaTodo(GameTestHelper h) {
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D);
        dar(p, Pociones.GIGANTE, 0);
        dar(p, Pociones.BURBUJA, 0);
        TicPociones.tic(p);
        comprobar(casi(p.getBbHeight(), 1.8D), "no crece");
        p.kill();
        comprobar(p.getActiveEffects().isEmpty() && EstadoPociones.de(p) == 0 && casi(p.getBbHeight(), 0.9D), "al morir no se quita todo: " + p.getBbHeight());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void interruptorApagado(GameTestHelper h) {
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D), q = cerdo(h, 4.5D, 2.0D, 2.5D);
        dar(q, Pociones.GIGANTE, 0);
        TicPociones.tic(q);
        try {
            Config.SERVIDOR.fijar(Pociones.GIGANTE.clave(), "false");
            comprobar(!p.addEffect(new MobEffectInstance(Pociones.GIGANTE.efecto, 200)), "con el interruptor apagado se pone el efecto");
            TicPociones.tic(q);
            comprobar(!q.hasEffect(Pociones.GIGANTE.efecto) && casi(q.getBbHeight(), 0.9D), "con el interruptor apagado sigue siendo gigante");
        } finally {
            Config.SERVIDOR.fijar(Pociones.GIGANTE.clave(), "true");
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ recetas y creativo

    private static ItemStack botella(Item tipo, Potion p) {
        return PotionUtils.setPotion(new ItemStack(tipo), p);
    }

    private static Potion destilar(Potion de, Item ingrediente, Item tipo) {
        ItemStack r = PotionBrewing.mix(new ItemStack(ingrediente), botella(tipo, de));
        comprobar(r.is(tipo), "al destilar cambia el tipo de botella: " + r);
        return PotionUtils.getPotion(r);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void recetasDanLoQueDicen(GameTestHelper h) {
        Object[][] tabla = {
                {Pociones.GIGANTE, Items.RED_MUSHROOM}, {Pociones.ENANO, Items.BROWN_MUSHROOM}, {Pociones.ECOLOCALIZACION, Items.ECHO_SHARD},
                {Pociones.NIEBLA_VIVIENTE, Items.INK_SAC}, {Pociones.CUPIDO, Items.PINK_PETALS}, {Pociones.REBOTE, Items.SLIME_BALL},
                {Pociones.LUNA, Items.CALCITE}, {Pociones.PIES_DE_HIELO, Items.PACKED_ICE}, {Pociones.BURBUJA, Items.SEA_PICKLE}};
        for (Object[] f : tabla) {
            PocionNova p = (PocionNova) f[0];
            Item ing = (Item) f[1];
            comprobar(destilar(Potions.AWKWARD, ing, Items.POTION) == p.normal(), "rara + " + ing + " no da " + p);
            comprobar(destilar(Potions.AWKWARD, ing, Items.SPLASH_POTION) == p.normal(), "en arrojadiza, rara + " + ing + " no da " + p);
            comprobar(destilar(p.normal(), Items.REDSTONE, Items.POTION) == p.larga(), p + " + redstone no da la larga");
            if (p.fuerte() != null) comprobar(destilar(p.normal(), Items.GLOWSTONE_DUST, Items.POTION) == p.fuerte(), p + " + piedra luminosa no da la fuerte");
            // con agua no hace nada: no se pisa con vanilla
            comprobar(!PotionBrewing.hasMix(botella(Items.POTION, Potions.WATER), new ItemStack(ing)), "agua + " + ing + " hace algo");
        }
        comprobar(destilar(Pociones.GIGANTE.normal(), Items.FERMENTED_SPIDER_EYE, Items.POTION) == Pociones.ENANO.normal(), "gigante corrompida no da enano");
        comprobar(destilar(Pociones.CUPIDO.normal(), Items.FERMENTED_SPIDER_EYE, Items.POTION) == Pociones.ENEMIGO.normal(), "cupido corrompida no da enemigo");
        comprobar(destilar(Pociones.CUPIDO.fuerte(), Items.FERMENTED_SPIDER_EYE, Items.POTION) == Pociones.ENEMIGO.fuerte(), "cupido fuerte corrompida no da enemigo fuerte");
        // cada botella lleva el color de su efecto (no sale negra ni del color del agua)
        for (PocionNova p : Pociones.todas())
            for (Potion b : List.of(p.normal(), p.larga()))
                comprobar(PotionUtils.getColor(botella(Items.POTION, b)) == p.efecto.getColor(), b + " no tiene el color de su efecto");
        // las de admin no se destilan por ningún camino
        for (PocionNova p : List.of(Pociones.ESPEJISMO, Pociones.SED_DE_SANGRE))
            for (Potion b : List.of(p.normal(), p.larga()))
                comprobar(!PotionBrewing.isBrewablePotion(b), p + " se puede destilar");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void lasDeAdminNoSeCuelanEnElCreativoDeRango(GameTestHelper h) {
        LimiteCreativo l = new LimiteCreativo(Set.of(), Set.of("minecraft:potion", "minecraft:splash_potion", "minecraft:tipped_arrow"));
        comprobar(Creativo.permitido(l, botella(Items.POTION, Potions.SWIFTNESS)), "con la poción en la lista no deja coger las del juego");
        comprobar(Creativo.permitido(l, botella(Items.POTION, Pociones.GIGANTE.normal())), "no deja coger una poción con receta");
        for (PocionNova p : List.of(Pociones.ESPEJISMO, Pociones.SED_DE_SANGRE))
            for (Item tipo : List.of(Items.POTION, Items.SPLASH_POTION, Items.TIPPED_ARROW))
                for (Potion b : List.of(p.normal(), p.larga()))
                    comprobar(!Creativo.permitido(l, botella(tipo, b)), "deja coger " + b + " en " + tipo + " con el creativo de un rango");
        h.succeed();
    }
}
