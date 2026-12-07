package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.Creativo;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.LimiteCreativo;
import com.nova3.config.Config;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.Rarezas;
import com.nova3.pociones.TicPociones;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Las pociones de la tanda 3 (rarezas, rol y pantalla): lo que decide el servidor de cada una, sus recetas, que las de
 * admin no se consigan jugando ni con el creativo de un rango, los topes de PvP, el vanish, la leche y la muerte. Lo que
 * solo se dibuja (pantalla, alucinaciones, fantasma, camaleón, huellas) se mira en la prueba en el juego; aquí, que el
 * servidor reparte la marca a quien tiene que verla y a nadie más. Los jugadores de mentira no hacen tic: el tic de las
 * pociones se llama a mano.
 */
public class PocionesRarezasPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre, double x, double y, double z) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("rarezas_" + nombre).getBytes()), nombre));
        preparar(h, j, x, y, z);
        return j;
    }

    private static void preparar(GameTestHelper h, ServerPlayer j, double x, double y, double z) {
        j.removeAllEffects();
        TicPociones.tic(j);
        j.setPose(Pose.STANDING);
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

    private static ServerPlayer vulnerable(GameTestHelper h, String nombre, double x, double y, double z) {
        ServerPlayer j = new Vulnerable(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("rarezas_v_" + nombre).getBytes()), nombre));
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
        p.setNoAi(true);
        return p;
    }

    private static void dar(LivingEntity e, PocionNova p, int nivel) {
        comprobar(e.addEffect(new MobEffectInstance(p.efecto, 2000, nivel)), "no se le puede poner " + p + " a " + e);
    }

    /** Hace la prueba buscando alrededor solo entre esas criaturas, y lo deja todo como estaba. */
    private static void entre(List<? extends LivingEntity> todos, Runnable que) {
        TicPociones.Cercanos.Buscar antes = TicPociones.Cercanos.buscar;
        List<LivingEntity> l = new ArrayList<>(todos);
        TicPociones.Cercanos.buscar = (e, r) -> l.stream().filter(o -> o.distanceTo(e) <= r + 2.0D).toList();
        try {
            que.run();
        } finally {
            TicPociones.Cercanos.buscar = antes;
        }
    }

    private static final List<PocionNova> DE_ADMIN = List.of(Pociones.FANTASMA, Pociones.MIEDO, Pociones.ESTATICA, Pociones.SEDANTE,
            Pociones.CAMALEON, Pociones.VISION_TERMICA);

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
    public void recetasDeLaTanda3(GameTestHelper h) {
        Object[][] tabla = {{Pociones.MAREO, Items.POISONOUS_POTATO}, {Pociones.HUELLAS, Items.MUD}, {Pociones.IMAN, Items.RAW_IRON},
                {Pociones.SEPIA, Items.BROWN_DYE}, {Pociones.CIEGO_AL_COLOR, Items.LIGHT_GRAY_DYE}};
        for (Object[] f : tabla) {
            PocionNova p = (PocionNova) f[0];
            Item ing = (Item) f[1];
            comprobar(destilar(Potions.AWKWARD, ing, Items.POTION) == p.normal(), "rara + " + ing + " no da " + p);
            comprobar(destilar(Potions.AWKWARD, ing, Items.SPLASH_POTION) == p.normal(), "en arrojadiza, rara + " + ing + " no da " + p);
            comprobar(destilar(p.normal(), Items.REDSTONE, Items.POTION) == p.larga(), p + " + redstone no da la larga");
            if (p.fuerte() != null) comprobar(destilar(p.normal(), Items.GLOWSTONE_DUST, Items.POTION) == p.fuerte(), p + " + piedra luminosa no da la fuerte");
            comprobar(!PotionBrewing.hasMix(botella(Items.POTION, Potions.WATER), new ItemStack(ing)), "agua + " + ing + " hace algo");
        }
        // controles cambiados: mareo corrompido, sobre todo en arrojadiza
        comprobar(destilar(Pociones.MAREO.normal(), Items.FERMENTED_SPIDER_EYE, Items.SPLASH_POTION) == Pociones.CONTROLES_CAMBIADOS.normal(),
                "mareo corrompido no da controles cambiados");
        comprobar(destilar(Pociones.MAREO.larga(), Items.FERMENTED_SPIDER_EYE, Items.POTION) == Pociones.CONTROLES_CAMBIADOS.larga(),
                "mareo largo corrompido no da controles cambiados largos");
        comprobar(Pociones.SEPIA.fuerte() != null, "la sepia no tiene la fuerte (blanco y negro)");
        for (PocionNova p : DE_ADMIN) {
            comprobar(p.esSoloAdmin(), p + " no es de admin");
            for (Potion b : List.of(p.normal(), p.larga()))
                comprobar(!PotionBrewing.isBrewablePotion(b), p + " se puede destilar");
            if (p.fuerte() != null) comprobar(!PotionBrewing.isBrewablePotion(p.fuerte()), p + " fuerte se puede destilar");
        }
        for (PocionNova p : Pociones.todas())
            comprobar(PotionUtils.getColor(botella(Items.POTION, p.normal())) == p.efecto.getColor(), p + " no tiene el color de su efecto");
        h.succeed();
    }

    private static ItemStack estofado(MobEffect efecto) {
        ItemStack st = new ItemStack(Items.SUSPICIOUS_STEW);
        CompoundTag e = new CompoundTag();
        e.putInt("EffectId", MobEffect.getId(efecto));
        e.putInt("EffectDuration", 160);
        ListTag l = new ListTag();
        l.add(e);
        st.getOrCreateTag().put("Effects", l);
        return st;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void lasDeAdminNoSeCuelanEnElCreativoDeRango(GameTestHelper h) {
        LimiteCreativo l = new LimiteCreativo(Set.of(), Set.of("minecraft:potion", "minecraft:splash_potion", "minecraft:lingering_potion",
                "minecraft:tipped_arrow", "minecraft:suspicious_stew"));
        comprobar(Creativo.permitido(l, botella(Items.POTION, Pociones.MAREO.normal())), "no deja coger una poción con receta");
        for (PocionNova p : DE_ADMIN) {
            List<Potion> botellas = new ArrayList<>(List.of(p.normal(), p.larga()));
            if (p.fuerte() != null) botellas.add(p.fuerte());
            for (Item tipo : List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW))
                for (Potion b : botellas)
                    comprobar(!Creativo.permitido(l, botella(tipo, b)), "deja coger " + b + " en " + tipo + " con el creativo de un rango");
            comprobar(!Creativo.permitido(l, estofado(p.efecto)), "el estofado cuela " + p + " en el creativo de rango");
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ quién ve qué

    @GameTest(template = EMPTY_STRUCTURE)
    public void soloSeRepartenLasQueVenLosDemas(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "marcas_ana", 1.5D, 2.0D, 1.5D);
        // las de pantalla, las alucinaciones y las que no se ven: no van en el estado de nadie
        for (PocionNova p : List.of(Pociones.MIEDO, Pociones.ESTATICA, Pociones.MAREO, Pociones.CONTROLES_CAMBIADOS, Pociones.IMAN,
                Pociones.SEPIA, Pociones.VISION_TERMICA, Pociones.CIEGO_AL_COLOR))
            dar(ana, p, 0);
        dar(ana, Pociones.SEDANTE, 0);
        TicPociones.tic(ana);
        comprobar(EstadoPociones.marcas(EstadoPociones.de(ana)) == 0, "se reparte una poción que solo ve quien la toma: " + EstadoPociones.de(ana));
        // las que ven los demás, sí
        for (PocionNova p : List.of(Pociones.FANTASMA, Pociones.CAMALEON, Pociones.HUELLAS)) {
            dar(ana, p, 0);
            TicPociones.tic(ana);
            comprobar(EstadoPociones.tiene(ana, p), "no se reparte " + p);
        }
        ana.removeAllEffects();
        TicPociones.tic(ana);
        comprobar(EstadoPociones.de(ana) == 0, "acabadas, se siguen viendo");
        h.succeed();
    }

    // ------------------------------------------------------------------ fantasma

    @GameTest(template = EMPTY_STRUCTURE)
    public void fantasmaNoEsObjetivoDeLosMonstruos(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "fantasma_leo", 1.5D, 2.0D, 1.5D);
        Zombie z = h.spawn(EntityType.ZOMBIE, new Vec3(3.5D, 2.0D, 1.5D));
        z.setNoAi(true);
        z.setTarget(leo);
        comprobar(z.getTarget() == leo, "sin fantasma el zombi no le fija");
        z.setTarget(null);
        dar(leo, Pociones.FANTASMA, 0);
        TicPociones.tic(leo);
        z.setTarget(leo);
        comprobar(z.getTarget() == null, "el zombi fija al fantasma");
        // si le ha pegado, sí
        z.setLastHurtByMob(leo);
        z.setTarget(leo);
        comprobar(z.getTarget() == leo, "el zombi no se defiende del fantasma que le pega");
        h.succeed();
    }

    // ------------------------------------------------------------------ topes de térmica y camaleón

    @GameTest(template = EMPTY_STRUCTURE)
    public void termicaYCamaleonConTopeDeDuracion(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "tope_ana", 1.5D, 2.0D, 1.5D);
        ana.addEffect(new MobEffectInstance(Pociones.VISION_TERMICA.efecto, -1, 0));
        ana.addEffect(new MobEffectInstance(Pociones.CAMALEON.efecto, 100000, 0));
        TicPociones.tic(ana);
        MobEffectInstance t = ana.getEffect(Pociones.VISION_TERMICA.efecto), c = ana.getEffect(Pociones.CAMALEON.efecto);
        comprobar(t != null && !t.isInfiniteDuration() && t.getDuration() <= Config.SERVIDOR.entero(Pociones.MAX_TERMICA) * 20,
                "la térmica no tiene tope: " + t);
        comprobar(c != null && c.getDuration() <= Config.SERVIDOR.entero(Pociones.MAX_CAMALEON) * 20, "el camaleón no tiene tope: " + c);
        comprobar(Rarezas.RADIO_TERMICA <= 32.0D, "la térmica ve demasiado lejos");
        h.succeed();
    }

    // ------------------------------------------------------------------ estática

    @GameTest(template = EMPTY_STRUCTURE)
    public void estaticaDaCalambreAQuienToca(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "estatica_leo", 2.5D, 2.0D, 2.5D);
        Pig pegado = cerdo(h, 2.9D, 2.0D, 2.5D), lejos = cerdo(h, 6.5D, 2.0D, 2.5D);
        float vidaPegado = pegado.getHealth(), vidaLejos = lejos.getHealth();
        entre(List.of(leo, pegado, lejos), () -> {
            TicPociones.tic(leo);
            comprobar(pegado.getHealth() == vidaPegado, "sin estática da calambre");
            dar(leo, Pociones.ESTATICA, 0);
            TicPociones.tic(leo);
            comprobar(pegado.getHealth() < vidaPegado, "no da calambre a quien toca");
            comprobar(lejos.getHealth() == vidaLejos, "da calambre de lejos");
            float tras = pegado.getHealth();
            pegado.invulnerableTime = 0;
            TicPociones.tic(leo);
            comprobar(pegado.getHealth() == tras, "no hay espera entre calambres");
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void estaticaContraJugadoresConTopePvpYVanish(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "estatica2_leo", 2.5D, 2.0D, 2.5D);
        ServerPlayer mia = vulnerable(h, "estatica2_mia", 2.9D, 2.0D, 2.5D);
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        boolean pvp = h.getLevel().getServer().isPvpAllowed();
        dar(leo, Pociones.ESTATICA, 0);
        try {
            entre(List.of(leo, mia), () -> {
                h.getLevel().getServer().setPvpAllowed(false);
                TicPociones.tic(leo);
                comprobar(mia.getHealth() == 20.0F, "sin PvP da calambre a otro jugador");
                h.getLevel().getServer().setPvpAllowed(true);
                // en vanish no se le toca
                d.vanish(mia.getUUID(), true);
                TicPociones.tic(leo);
                comprobar(mia.getHealth() == 20.0F, "da calambre a un admin en vanish");
                d.vanish(mia.getUUID(), false);
                Config.SERVIDOR.fijar(Pociones.TOPE_ESTATICA, "1");
                TicPociones.tic(leo);
                comprobar(mia.getHealth() >= 19.0F && mia.getHealth() < 20.0F, "el calambre a un jugador no respeta el tope: " + mia.getHealth());
            });
        } finally {
            d.vanish(mia.getUUID(), false);
            h.getLevel().getServer().setPvpAllowed(pvp);
            Config.SERVIDOR.fijar(Pociones.TOPE_ESTATICA, "2");
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ sedante

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteFlojoFrena(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "sedante_ana", 1.5D, 2.0D, 1.5D);
        double antes = ana.getAttributeValue(Attributes.MOVEMENT_SPEED);
        dar(ana, Pociones.SEDANTE, 0);
        TicPociones.tic(ana);
        comprobar(ana.getAttributeValue(Attributes.MOVEMENT_SPEED) < antes * 0.8D, "el sedante no frena");
        comprobar(!Rarezas.dormido(ana) && ana.getPose() != Pose.SLEEPING, "el sedante flojo duerme");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteFuerteDuermeSinSaltarseLaNoche(GameTestHelper h) {
        ServerPlayer mia = vulnerable(h, "sedante_mia", 1.5D, 2.0D, 1.5D);
        dar(mia, Pociones.SEDANTE, 1);
        TicPociones.tic(mia);
        comprobar(Rarezas.dormido(mia) && mia.getPose() == Pose.SLEEPING, "el sedante fuerte no duerme");
        comprobar(!Rarezas.dejaAtacar(mia), "dormido puede pegar");
        // no es el sueño de la cama: no cuenta para saltarse la noche
        comprobar(!mia.isSleeping() && !mia.isSleepingLongEnough(), "dormido por el sedante cuenta como dormido en la cama");
        // un golpe flojo no despierta; uno fuerte, sí (y queda el sedante flojo)
        mia.hurt(h.getLevel().damageSources().generic(), 1.0F);
        TicPociones.tic(mia);
        comprobar(Rarezas.dormido(mia), "un golpe flojo despierta");
        mia.invulnerableTime = 0;
        mia.hurt(h.getLevel().damageSources().generic(), 5.0F);
        TicPociones.tic(mia);
        MobEffectInstance s = mia.getEffect(Pociones.SEDANTE.efecto);
        comprobar(!Rarezas.dormido(mia) && mia.getPose() == Pose.STANDING, "un golpe fuerte no despierta: " + mia.getPose());
        comprobar(s != null && s.getAmplifier() == 0, "al despertar no le queda el sedante flojo: " + s);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sedanteFuerteDuermeAUnCerdo(GameTestHelper h) {
        Pig p = cerdo(h, 2.5D, 2.0D, 2.5D);
        p.setNoAi(false);
        dar(p, Pociones.SEDANTE, 1);
        TicPociones.tic(p);
        comprobar(p.getPose() == Pose.SLEEPING && p.getNavigation().isDone(), "el cerdo no se duerme");
        p.removeAllEffects();
        TicPociones.tic(p);
        TicPociones.tic(p);
        comprobar(p.getPose() == Pose.STANDING, "el cerdo no se levanta al acabar");
        h.succeed();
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

    /** Si ese objeto va hacia el jugador. */
    private static boolean haciaEl(ItemEntity o, ServerPlayer j) {
        return o.getDeltaMovement().dot(j.position().subtract(o.position())) > 0.01D;
    }

    private static void dosTics(LivingEntity e) {
        TicPociones.tic(e);
        e.tickCount++;
        TicPociones.tic(e);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void imanAtraeLoQueVeCerca(GameTestHelper h) {
        ServerPlayer leo = jugador(h, "iman_leo", 1.5D, 2.0D, 1.5D);
        ItemEntity cerca = objeto(h, 5.0D, 2.5D, 1.5D), lejos = objeto(h, 9.0D, 2.5D, 1.5D), trasMuro = objeto(h, 1.5D, 2.5D, 5.5D);
        for (int x = 0; x <= 3; x++)
            for (int y = 1; y <= 4; y++) h.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
        dar(leo, Pociones.IMAN, 0);
        leo.setShiftKeyDown(true);
        dosTics(leo);
        comprobar(!haciaEl(cerca, leo), "agachado atrae");
        leo.setShiftKeyDown(false);
        dosTics(leo);
        comprobar(haciaEl(cerca, leo), "no atrae lo que tiene cerca");
        comprobar(!haciaEl(lejos, leo), "atrae lo que está lejos");
        comprobar(!haciaEl(trasMuro, leo), "atrae a través de una pared");
        comprobar(cerca.getDeltaMovement().length() <= 0.51D, "lo atrae demasiado deprisa");
        // la fuerte llega más lejos
        leo.removeAllEffects();
        dar(leo, Pociones.IMAN, 1);
        dosTics(leo);
        comprobar(haciaEl(lejos, leo), "la fuerte no llega más lejos");
        for (ItemEntity o : List.of(cerca, lejos, trasMuro)) o.discard();
        h.succeed();
    }

    // ------------------------------------------------------------------ controles cambiados en arrojadiza

    @GameTest(template = EMPTY_STRUCTURE, batch = "pociones_arrojadiza_3")
    public void controlesCambiadosArrojadiza(GameTestHelper h) {
        Pig p = cerdo(h, 3.5D, 2.0D, 3.5D);
        Vec3 arriba = h.absoluteVec(new Vec3(3.5D, 5.0D, 3.5D));
        ThrownPotion t = new ThrownPotion(h.getLevel(), arriba.x, arriba.y, arriba.z);
        t.setItem(PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Pociones.CONTROLES_CAMBIADOS.normal()));
        t.setDeltaMovement(0.0D, -0.5D, 0.0D);
        h.getLevel().addFreshEntity(t);
        h.runAfterDelay(30, () -> {
            comprobar(p.hasEffect(Pociones.CONTROLES_CAMBIADOS.efecto), "la arrojadiza de controles cambiados no llega");
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ leche, muerte, interruptores

    @GameTest(template = EMPTY_STRUCTURE)
    public void lecheYMuerteLoQuitanTodo(GameTestHelper h) {
        ServerPlayer mia = jugador(h, "leche3_mia", 1.5D, 2.0D, 1.5D);
        for (PocionNova p : List.of(Pociones.FANTASMA, Pociones.CAMALEON, Pociones.HUELLAS, Pociones.MIEDO, Pociones.SEPIA))
            dar(mia, p, 0);
        dar(mia, Pociones.SEDANTE, 1);
        TicPociones.tic(mia);
        comprobar(Rarezas.dormido(mia) && EstadoPociones.tiene(mia, Pociones.FANTASMA), "no se aplican");
        // lo que hace la leche al beberla
        mia.removeAllEffects();
        TicPociones.tic(mia);
        comprobar(EstadoPociones.de(mia) == 0 && mia.getPose() == Pose.STANDING, "tras la leche sigue igual: " + mia.getPose());
        Pig p = cerdo(h, 3.5D, 2.0D, 3.5D);
        dar(p, Pociones.CAMALEON, 0);
        dar(p, Pociones.HUELLAS, 0);
        TicPociones.tic(p);
        comprobar(EstadoPociones.tiene(p, Pociones.CAMALEON), "el cerdo no es camaleón");
        p.kill();
        comprobar(p.getActiveEffects().isEmpty() && EstadoPociones.de(p) == 0, "al morir no se quita todo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void interruptoresDeLaTanda3(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "interruptor3_ana", 1.5D, 2.0D, 1.5D);
        dar(ana, Pociones.FANTASMA, 0);
        TicPociones.tic(ana);
        try {
            Config.SERVIDOR.fijar(Pociones.FANTASMA.clave(), "false");
            comprobar(!ana.addEffect(new MobEffectInstance(Pociones.FANTASMA.efecto, 200)) || !ana.hasEffect(Pociones.FANTASMA.efecto),
                    "con el interruptor apagado se pone el fantasma");
            TicPociones.tic(ana);
            comprobar(!ana.hasEffect(Pociones.FANTASMA.efecto) && !EstadoPociones.tiene(ana, Pociones.FANTASMA), "apagado, sigue siendo fantasma");
        } finally {
            Config.SERVIDOR.fijar(Pociones.FANTASMA.clave(), "true");
        }
        h.succeed();
    }
}
