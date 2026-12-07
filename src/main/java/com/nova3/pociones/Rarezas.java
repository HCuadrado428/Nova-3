package com.nova3.pociones;

import com.nova3.config.Config;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lo que hacen en el servidor las pociones de la tanda 3 (rarezas, rol y pantalla). Lo llama {@link TicPociones} en cada
 * tic de cada criatura. La mayoría solo se dibujan (y solo en el cliente de quien la toma o de quien la ve): aquí se
 * decide lo que cambia el juego.
 * <ul>
 *   <li><b>Fantasma</b>: los monstruos no lo eligen como objetivo (salvo si les ha pegado). Esconderlo es cosa del
 *       cliente de los demás, con la marca que se reparte.</li>
 *   <li><b>Estática</b>: chispas alrededor y un calambre (poco daño, con espera y tope contra jugadores; solo con el
 *       PvP encendido) a quien toca, salvo a los suyos (montura, pasajeros, mascotas y dueño).</li>
 *   <li><b>Sedante</b>: más lento (atributo del efecto); el fuerte duerme: tumbado, quieto (el servidor lo devuelve a
 *       su sitio), sin pegar ni usar objetos. No es el sueño de la cama: no cuenta para saltarse la noche ni cambia el
 *       de los demás. Lo despierta cualquier daño que venga de alguien, el fuego, el veneno, el ahogo y lo que mata sin
 *       que te enteres, o un poco de daño sumado (se queda en el sedante flojo). Duración con tope.</li>
 *   <li><b>Imán</b>: atrae los objetos sueltos cercanos que ve (no la experiencia: el juego ya la atrae sola), pero no
 *       los de otro jugador (los que tiró, los que son para él, los que soltó al morir) ni los que están más cerca de
 *       otro jugador. Agachado no atrae. Coste acotado: mira como mucho {@link #MAX_CANDIDATOS_IMAN} objetos, mueve
 *       {@link #MAX_IMAN}, mira si los ve cada {@link #VISTA_IMAN} tics y solo manda el paquete de movimiento si
 *       cambia.</li>
 *   <li><b>Visión térmica y camaleón</b>: ventajas de PvP con tope de duración (configurable); la de distancia de la
 *       térmica es {@link #RADIO_TERMICA}.</li>
 * </ul>
 */
public final class Rarezas {

    private Rarezas() {}

    /** Visión térmica: hasta dónde se ve a los seres vivos a través de las paredes. */
    public static final double RADIO_TERMICA = 24.0D;
    /** Imán: radio de la normal y de la fuerte, y cuántos objetos como mucho mueve a la vez. */
    public static final double RADIO_IMAN = 6.0D, RADIO_IMAN_FUERTE = 10.0D;
    public static final int MAX_IMAN = 48;
    /** Imán: cuántos objetos sueltos se miran como mucho en cada vuelta. */
    public static final int MAX_CANDIDATOS_IMAN = 64;
    /** Imán: cuántos objetos se miraron en la última vuelta (para las pruebas). */
    public static int imanMirados;
    /** Estática: cada cuánto puede dar un calambre, a cuántos a la vez y cuánto quita a una criatura que no es jugador. */
    public static final int ESPERA_CALAMBRE = 20, MAX_CALAMBRES = 4;
    public static final float CALAMBRE = 2.0F;
    /** Imán: cada cuántos tics se vuelve a mirar si ve un objeto. */
    public static final int VISTA_IMAN = 10;
    /** Sedante fuerte: el daño (sumado desde que se durmió) que despierta, y lo que se puede mover de lado. */
    public static final float DESPIERTA = 4.0F;
    public static final double QUIETO = 0.05D;

    static void tic(LivingEntity e, ServerLevel nivel, DatosPociones datos, boolean conEfectos) {
        if (conEfectos) {
            tope(e, Pociones.VISION_TERMICA, Pociones.MAX_TERMICA);
            tope(e, Pociones.CAMALEON, Pociones.MAX_CAMALEON);
            tope(e, Pociones.SEDANTE, Pociones.MAX_SEDANTE);
            if (TicPociones.tiene(e, Pociones.ESTATICA)) estatica(e, nivel, datos);
            else datos.esperaCalambre = 0;
            if (TicPociones.tiene(e, Pociones.IMAN)) iman(e, nivel);
        }
        sueno(e, datos);
    }

    // ------------------------------------------------------------------ topes de duración

    /**
     * Si dura más de lo que deja la configuración (o es infinita), se recorta a eso. Se cambia solo la duración (se pasa
     * por su NBT): lo demás, también el efecto más flojo que tenga escondido debajo, se queda como estaba.
     */
    private static void tope(LivingEntity e, PocionNova p, String clave) {
        MobEffectInstance i = e.getEffect(p.efecto);
        if (i == null) return;
        int max = Config.SERVIDOR.entero(clave) * Pociones.SEGUNDO;
        if (!i.isInfiniteDuration() && i.getDuration() <= max) return;
        CompoundTag t = i.save(new CompoundTag());
        t.putInt("Duration", max);
        MobEffectInstance recortada = MobEffectInstance.load(t);
        if (recortada != null) e.forceAddEffect(recortada, null);
    }

    // ------------------------------------------------------------------ fantasma

    /** Fantasma: un monstruo no le fija como objetivo, salvo que le haya pegado él. */
    public static boolean fantasmaParaMobs(Mob m, LivingEntity objetivo) {
        return TicPociones.tiene(objetivo, Pociones.FANTASMA) && m.getLastHurtByMob() != objetivo;
    }

    // ------------------------------------------------------------------ estática

    private static void estatica(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        if ((e.tickCount + e.getId()) % 8 == 0)
            nivel.sendParticles(ParticleTypes.ELECTRIC_SPARK, e.getX(), e.getY() + e.getBbHeight() * 0.5D, e.getZ(), 2,
                    e.getBbWidth() * 0.6D, e.getBbHeight() * 0.4D, e.getBbWidth() * 0.6D, 0.05D);
        if (datos.esperaCalambre > 0) {
            datos.esperaCalambre--;
            return;
        }
        if (!TicPociones.cuenta(e)) return;
        AABB caja = e.getBoundingBox().inflate(0.2D);
        int n = 0;
        for (LivingEntity o : TicPociones.Cercanos.buscar.buscar(e, 3.0D)) {
            if (o == e || o instanceof ArmorStand || !TicPociones.cuenta(o) || !o.getBoundingBox().intersects(caja) || losSuyos(e, o)) continue;
            if (o instanceof Player && e instanceof Player && !nivel.getServer().isPvpAllowed()) continue;
            float dano = calambre(o);
            if (dano > 0.0F) {
                DamageSource fuente = new DamageSource(nivel.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(Pociones.DANO_ESTATICA), e);
                o.hurt(fuente, dano);
            }
            nivel.sendParticles(ParticleTypes.ELECTRIC_SPARK, o.getX(), o.getY() + o.getBbHeight() * 0.5D, o.getZ(), 12,
                    o.getBbWidth() * 0.4D, o.getBbHeight() * 0.3D, o.getBbWidth() * 0.4D, 0.2D);
            nivel.playSound(null, o.getX(), o.getY(), o.getZ(), Pociones.CHISPAZO, SoundSource.PLAYERS, 0.8F, 0.9F + nivel.random.nextFloat() * 0.3F);
            if (++n >= MAX_CALAMBRES) break;
        }
        if (n > 0) datos.esperaCalambre = ESPERA_CALAMBRE;
    }

    /** Su montura, sus pasajeros (y los que van en lo mismo), sus mascotas o su dueño: a esos no les da calambre. */
    static boolean losSuyos(LivingEntity e, LivingEntity o) {
        return o.getRootVehicle() == e.getRootVehicle() || suyo(e, o) || suyo(o, e);
    }

    private static boolean suyo(LivingEntity dueno, LivingEntity o) {
        return o instanceof OwnableEntity m && dueno.getUUID().equals(m.getOwnerUUID());
    }

    /** Lo que quita el calambre a esa criatura: a un jugador, con el tope de la configuración. */
    public static float calambre(LivingEntity o) {
        return o instanceof Player ? Math.min(CALAMBRE, Config.SERVIDOR.entero(Pociones.TOPE_ESTATICA)) : CALAMBRE;
    }

    // ------------------------------------------------------------------ imán

    private static void iman(LivingEntity e, ServerLevel nivel) {
        if ((e.tickCount + e.getId()) % 2 != 0 || e.isSpectator() || e.isShiftKeyDown() || !e.isAlive()) return;
        MobEffectInstance i = e.getEffect(Pociones.IMAN.efecto);
        double r = i != null && i.getAmplifier() > 0 ? RADIO_IMAN_FUERTE : RADIO_IMAN;
        Vec3 centro = e.position().add(0.0D, e.getBbHeight() * 0.5D, 0.0D);
        // como mucho MAX_CANDIDATOS_IMAN: con un montón de objetos en el suelo, el coste no crece
        List<ItemEntity> objetos = new ArrayList<>();
        nivel.getEntities(EntityTypeTest.forClass(ItemEntity.class), new AABB(centro, centro).inflate(r),
                o -> o.isAlive() && !o.hasPickUpDelay(), objetos, MAX_CANDIDATOS_IMAN);
        imanMirados = objetos.size();
        if (objetos.isEmpty()) return;
        // los demás jugadores que pueden estar más cerca de algún objeto que él
        List<Player> otros = new ArrayList<>();
        for (ServerPlayer j : TicPociones.Cercanos.jugadores.apply(e))
            if (j != e && j.level() == nivel && TicPociones.cuenta(j) && j.distanceToSqr(centro) <= 4.0D * r * r) otros.add(j);
        long ahora = nivel.getGameTime();
        int n = 0;
        for (ItemEntity o : objetos) {
            if (n >= MAX_IMAN) break;
            Vec3 dif = centro.subtract(o.position());
            double d = dif.length();
            if (d > r || d < 0.6D || deOtro(e, o, nivel) || masCercaDeOtro(e, o, otros) || !loVe(e, o, ahora)) continue;
            n++;
            // hacia el centro, más deprisa cuanto más cerca, y como mucho medio bloque por tic
            Vec3 antes = o.getDeltaMovement();
            Vec3 v = antes.scale(0.6D).add(dif.scale((0.18D + 0.6D / (d + 1.0D)) / d));
            if (v.lengthSqr() > 0.25D) v = v.normalize().scale(0.5D);
            o.setDeltaMovement(v);
            // el paquete de movimiento, solo si no iba ya hacia él (los clientes lo siguen moviendo solos)
            if (!yaVa(antes, v, dif.scale(1.0D / d))) o.hurtMarked = true;
        }
    }

    /** Si es de otro: lo tiró otro jugador, es para otro o lo soltó otro al morir. */
    static boolean deOtro(LivingEntity e, ItemEntity o, ServerLevel nivel) {
        ObjetoSuelto s = (ObjetoSuelto) o;
        return ajeno(e, s.nova3$lanzador(), nivel) || ajeno(e, s.nova3$para(), nivel) || ajeno(e, s.nova3$deMuerto(), nivel);
    }

    /**
     * Si ese id es de otro que cuenta como dueño: un jugador (esté o no conectado). Lo que tira un aldeano, un zorro o un
     * delfín (que el juego también apunta) no es de nadie.
     */
    private static boolean ajeno(LivingEntity e, UUID id, ServerLevel nivel) {
        if (id == null || id.equals(e.getUUID())) return false;
        Entity quien = nivel.getEntity(id);
        return quien == null || quien instanceof Player;
    }

    private static boolean masCercaDeOtro(LivingEntity e, ItemEntity o, List<Player> otros) {
        if (otros.isEmpty()) return false;
        double suya = e.distanceToSqr(o);
        for (Player j : otros) if (j.distanceToSqr(o) < suya) return true;
        return false;
    }

    /** Si lo ve: se mira cada {@link #VISTA_IMAN} tics (o si lo mira otro) y se guarda en el objeto. */
    private static boolean loVe(LivingEntity e, ItemEntity o, long ahora) {
        ObjetoSuelto s = (ObjetoSuelto) o;
        if (s.nova3$vistoPor() != e.getId() || ahora - s.nova3$vistoEn() >= VISTA_IMAN) s.nova3$visto(ahora, e.getId(), e.hasLineOfSight(o));
        return s.nova3$visto();
    }

    /** Si ya iba casi igual de deprisa hacia él y sin irse de lado. */
    private static boolean yaVa(Vec3 antes, Vec3 ahora, Vec3 hacia) {
        double vAntes = antes.dot(hacia), vAhora = ahora.dot(hacia);
        return vAntes > 0.0D && vAntes >= 0.8D * vAhora && antes.subtract(hacia.scale(vAntes)).lengthSqr() < 0.01D;
    }

    // ------------------------------------------------------------------ sedante

    /** Si duerme por el sedante fuerte (según el estado que se reparte: sirve en los dos lados). */
    public static boolean dormido(LivingEntity e) {
        return EstadoPociones.tiene(e, Pociones.SEDANTE);
    }

    /**
     * El sedante fuerte: tumbado y quieto (el servidor lo devuelve a donde se durmió si se mueve de lado, y le quita la
     * velocidad). Al acabar, de pie otra vez (si no está en una cama de verdad).
     */
    private static void sueno(LivingEntity e, DatosPociones datos) {
        MobEffectInstance i = e.getEffect(Pociones.SEDANTE.efecto);
        boolean duerme = i != null && i.getAmplifier() >= 1 && Pociones.SEDANTE.activa() && e.isAlive() && !e.isSleeping();
        if (duerme) {
            if (!datos.dormido || datos.anclaSueno == null) {
                datos.dormido = true;
                datos.anclaSueno = e.position();
                datos.danoDormido = 0.0F;
            }
            if (e.getPose() != Pose.SLEEPING) e.setPose(Pose.SLEEPING);
            if (e instanceof Mob m) {
                m.getNavigation().stop();
                m.setTarget(null);
            }
            Vec3 v = e.getDeltaMovement();
            if (v.x != 0.0D || v.z != 0.0D) e.setDeltaMovement(0.0D, v.y, 0.0D);
            Vec3 a = datos.anclaSueno;
            double dx = e.getX() - a.x, dz = e.getZ() - a.z;
            if (dx * dx + dz * dz > QUIETO * QUIETO) {
                if (e instanceof ServerPlayer j && j.connection != null) j.connection.teleport(a.x, e.getY(), a.z, j.getYRot(), j.getXRot());
                else e.setPos(a.x, e.getY(), a.z);
            }
        } else if (datos.dormido) {
            datos.dormido = false;
            datos.anclaSueno = null;
            if (e.getPose() == Pose.SLEEPING && !e.isSleeping()) e.setPose(Pose.STANDING);
        }
    }

    /**
     * Tras un golpe que ha hecho daño: despierta (le queda el sedante flojo el tiempo que le faltaba) si viene de alguien,
     * si es de los que matan sin que te enteres (fuego, veneno, ahogo, asfixia, frío, explosión) o si ya lleva
     * {@link #DESPIERTA} de daño desde que se durmió.
     */
    public static void trasGolpe(LivingEntity e, DamageSource fuente, float cantidad) {
        if (e.level().isClientSide) return;
        MobEffectInstance i = e.getEffect(Pociones.SEDANTE.efecto);
        if (i == null || i.getAmplifier() < 1) return;
        DatosPociones datos = DatosPociones.de(e);
        datos.danoDormido += cantidad;
        if (!despierta(fuente) && datos.danoDormido < DESPIERTA) return;
        datos.danoDormido = 0.0F;
        CompoundTag t = i.save(new CompoundTag());
        t.putByte("Amplifier", (byte) 0);
        MobEffectInstance flojo = MobEffectInstance.load(t);
        if (flojo != null) e.forceAddEffect(flojo, null);
    }

    /** Si ese daño despierta aunque sea poco. */
    public static boolean despierta(DamageSource f) {
        return f.getEntity() != null || f.getDirectEntity() != null || f.is(DamageTypeTags.IS_FIRE) || f.is(DamageTypeTags.IS_DROWNING)
                || f.is(DamageTypeTags.IS_FREEZING) || f.is(DamageTypeTags.IS_EXPLOSION) || f.is(DamageTypeTags.IS_LIGHTNING)
                || f.is(DamageTypes.MAGIC) || f.is(DamageTypes.INDIRECT_MAGIC) || f.is(DamageTypes.WITHER) || f.is(DamageTypes.IN_WALL)
                || f.is(DamageTypes.STARVE);
    }

    /** Dormido no se pega. */
    public static boolean dejaAtacar(Player p) {
        return !dormido(p);
    }
}
