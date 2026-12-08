package com.nova3.pociones;

import com.nova3.Nova3;
import com.nova3.admin.Creativo;
import com.nova3.config.Config;
import com.nova3.mixin.AlquimiaInvoker;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Las pociones de Nova 3: el registro común de todas (esta tanda y las que vengan), sus recetas del soporte, su
 * configuración y lo que se engancha al juego.
 *
 * <p><b>Para añadir una poción</b> (tandas 2 y 3): una línea {@code registrar(new PocionNova(...))} aquí, lo que hace en
 * {@link TicPociones} (servidor) y, si los demás tienen que verla, {@code .seVe()} y su dibujo en el cliente
 * ({@code client.pociones}) leyendo {@link EstadoPociones#tiene}. Con eso ya tiene botellas, interruptor, comando
 * ({@code /nova3 pocion}) y, si lleva {@code .receta(...)}, receta.
 *
 * <p><b>Las «solo admins»</b> no tienen receta (así no salen en los tratos de los aldeanos, que solo ofrecen pociones que
 * se pueden destilar) y {@link Creativo} no las deja coger con el creativo limitado de un rango.
 */
public final class Pociones {

    private Pociones() {}

    private static final List<PocionNova> TODAS = new ArrayList<>();
    private static final Map<MobEffect, PocionNova> POR_EFECTO = new IdentityHashMap<>();
    /** Los ids ({@code nova3:espejismo}) de las botellas solo para admins. */
    private static final Set<String> DE_ADMIN = new HashSet<>();
    /** Las marcas que caben en el estado que se reparte (los 8 bits bajos son el tamaño). */
    public static final int MAX_MARCAS = 23;
    private static int marcas;

    public static final int SEGUNDO = 20, MINUTO = 60 * SEGUNDO;

    // ------------------------------------------------------------------ del cuerpo
    public static final PocionNova GIGANTE = registrar(new PocionNova("gigante", MobEffectCategory.BENEFICIAL, 0xE0892E)
            .fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.RED_MUSHROOM));
    public static final PocionNova ENANO = registrar(new PocionNova("enano", MobEffectCategory.NEUTRAL, 0x6FBF5A)
            .fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.BROWN_MUSHROOM));
    public static final PocionNova ESPEJISMO = registrar(new PocionNova("espejismo", MobEffectCategory.NEUTRAL, 0x9C6BFF)
            .seVe().soloAdmin());
    public static final PocionNova ECOLOCALIZACION = registrar(new PocionNova("ecolocalizacion", MobEffectCategory.NEUTRAL, 0x3FA9E0)
            .dura(90 * SEGUNDO, 4 * MINUTO).receta(Potions.AWKWARD, Items.ECHO_SHARD));
    public static final PocionNova SED_DE_SANGRE = registrar(new PocionNova("sed_de_sangre", MobEffectCategory.BENEFICIAL, 0xB0121B)
            .dura(30 * SEGUNDO, 90 * SEGUNDO).soloAdmin());
    public static final PocionNova NIEBLA_VIVIENTE = registrar(new PocionNova("niebla_viviente", MobEffectCategory.BENEFICIAL, 0x9E9A93)
            .receta(Potions.AWKWARD, Items.INK_SAC));
    // ------------------------------------------------------------------ amor
    public static final PocionNova CUPIDO = registrar(new PocionNova("cupido", MobEffectCategory.NEUTRAL, 0xFF6FA8)
            .fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.PINK_PETALS));
    public static final PocionNova ENEMIGO = registrar(new PocionNova("enemigo", MobEffectCategory.HARMFUL, 0x6E1A2A)
            .dura(MINUTO, 2 * MINUTO).fuerte(30 * SEGUNDO));
    // ------------------------------------------------------------------ movimiento
    public static final PocionNova REBOTE = registrar(new PocionNova("rebote", MobEffectCategory.BENEFICIAL, 0x8BE05A)
            .receta(Potions.AWKWARD, Items.SLIME_BALL));
    public static final PocionNova LUNA = registrar(new PocionNova("luna", MobEffectCategory.BENEFICIAL, 0xE6E1C0)
            .receta(Potions.AWKWARD, Items.CALCITE));
    public static final PocionNova PIES_DE_HIELO = registrar(new PocionNova("pies_de_hielo", MobEffectCategory.BENEFICIAL, 0x9FE3FF)
            .fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.PACKED_ICE));
    public static final PocionNova BURBUJA = registrar(new PocionNova("burbuja", MobEffectCategory.NEUTRAL, 0x7FD8F0)
            .dura(45 * SEGUNDO, 90 * SEGUNDO).seVe().receta(Potions.AWKWARD, Items.SEA_PICKLE));
    // ------------------------------------------------------------------ voz (tanda 2; lo que hacen, en VocesPociones)
    public static final PocionNova HELIO = registrar(new PocionNova("helio", MobEffectCategory.NEUTRAL, 0xF29BD0)
            .dura(2 * MINUTO, 5 * MINUTO).fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.WHITE_WOOL));
    public static final PocionNova ARDILLA = registrar(new PocionNova("ardilla", MobEffectCategory.NEUTRAL, 0xC9783A)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.SWEET_BERRIES));
    public static final PocionNova TARTAMUDEO = registrar(new PocionNova("tartamudeo", MobEffectCategory.NEUTRAL, 0x8E96D6)
            .dura(2 * MINUTO, 5 * MINUTO).fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.REPEATER));
    public static final PocionNova VENTILADOR = registrar(new PocionNova("ventilador", MobEffectCategory.NEUTRAL, 0xA9DCEB)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.IRON_BARS));
    public static final PocionNova BORRACHERA = registrar(new PocionNova("borrachera", MobEffectCategory.HARMFUL, 0xD6A53A)
            .dura(2 * MINUTO, 5 * MINUTO).fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.WHEAT));
    public static final PocionNova ROBOT = registrar(new PocionNova("robot", MobEffectCategory.NEUTRAL, 0x8FA3AD)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.COPPER_INGOT));
    public static final PocionNova ECO = registrar(new PocionNova("eco", MobEffectCategory.NEUTRAL, 0x7B5FD9)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.AMETHYST_SHARD));
    public static final PocionNova RISA = registrar(new PocionNova("risa", MobEffectCategory.NEUTRAL, 0xFFD447)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.FEATHER));
    // ------------------------------------------------------------------ rarezas (tanda 3; lo que hacen, en Rarezas)
    public static final PocionNova FANTASMA = registrar(new PocionNova("fantasma", MobEffectCategory.BENEFICIAL, 0xBFE8FF)
            .dura(MINUTO, 3 * MINUTO).seVe().soloAdmin());
    public static final PocionNova MIEDO = registrar(new PocionNova("miedo", MobEffectCategory.HARMFUL, 0x4E6B2E)
            .dura(45 * SEGUNDO, 2 * MINUTO).fuerte(45 * SEGUNDO).soloAdmin());
    public static final PocionNova ESTATICA = registrar(new PocionNova("estatica", MobEffectCategory.NEUTRAL, 0xE6E25A)
            .dura(MINUTO, 3 * MINUTO).soloAdmin());
    public static final PocionNova SEDANTE = registrar(new PocionNova("sedante", MobEffectCategory.HARMFUL, 0x7A86C8)
            .dura(30 * SEGUNDO, 90 * SEGUNDO).fuerte(20 * SEGUNDO).seVeDesde(1).soloAdmin());
    public static final PocionNova MAREO = registrar(new PocionNova("mareo", MobEffectCategory.HARMFUL, 0xB7D35A)
            .dura(30 * SEGUNDO, 90 * SEGUNDO).fuerte(30 * SEGUNDO).receta(Potions.AWKWARD, Items.POISONOUS_POTATO));
    /** Sobre todo arrojadiza, para bromas: se hace corrompiendo el mareo. */
    public static final PocionNova CONTROLES_CAMBIADOS = registrar(new PocionNova("controles_cambiados", MobEffectCategory.HARMFUL, 0x8FE22B)
            .dura(20 * SEGUNDO, MINUTO));
    // ------------------------------------------------------------------ rol y escondite
    public static final PocionNova CAMALEON = registrar(new PocionNova("camaleon", MobEffectCategory.BENEFICIAL, 0x5FAF6A)
            .dura(45 * SEGUNDO, 2 * MINUTO).seVe().soloAdmin());
    public static final PocionNova HUELLAS = registrar(new PocionNova("huellas", MobEffectCategory.NEUTRAL, 0x8B6A4A)
            .dura(3 * MINUTO, 8 * MINUTO).seVe().receta(Potions.AWKWARD, Items.MUD));
    public static final PocionNova IMAN = registrar(new PocionNova("iman", MobEffectCategory.BENEFICIAL, 0xC8383A)
            .fuerte(90 * SEGUNDO).receta(Potions.AWKWARD, Items.RAW_IRON));
    // ------------------------------------------------------------------ de pantalla (solo las dibuja el cliente de quien la toma)
    /** Sepia; la fuerte, en blanco y negro. */
    public static final PocionNova SEPIA = registrar(new PocionNova("sepia", MobEffectCategory.NEUTRAL, 0xA67C52)
            .dura(3 * MINUTO, 8 * MINUTO).fuerte(3 * MINUTO).receta(Potions.AWKWARD, Items.BROWN_DYE));
    public static final PocionNova VISION_TERMICA = registrar(new PocionNova("vision_termica", MobEffectCategory.BENEFICIAL, 0xFF7A1A)
            .dura(30 * SEGUNDO, MINUTO).soloAdmin());
    public static final PocionNova CIEGO_AL_COLOR = registrar(new PocionNova("ciego_al_color", MobEffectCategory.NEUTRAL, 0x8E9AAF)
            .dura(2 * MINUTO, 5 * MINUTO).receta(Potions.AWKWARD, Items.LIGHT_GRAY_DYE));

    static {
        // sed de sangre: a puño limpio, golpes muy fuertes y más rápidos (lo demás, en Golpes)
        SED_DE_SANGRE.efecto.addAttributeModifier(Attributes.ATTACK_DAMAGE, "5d0e3c1a-7a52-4f1e-9b4c-2a6d8e0f1b37", 15.0D,
                AttributeModifier.Operation.ADDITION);
        SED_DE_SANGRE.efecto.addAttributeModifier(Attributes.ATTACK_SPEED, "6e1f4d2b-8b63-4a2f-8c5d-3b7e9f1a2c48", 1.0D,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        // sedante: más lento (-30 % por nivel); con el fuerte, además, dormido (Rarezas)
        SEDANTE.efecto.addAttributeModifier(Attributes.MOVEMENT_SPEED, "7f2a5e3c-9c74-4b3a-9d6e-4c8fa02b3d59", -0.3D,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    // ------------------------------------------------------------------ sonidos y daño
    public static final SoundEvent PALMADA = sonido("pociones_palmada");
    public static final SoundEvent POMPA = sonido("pociones_pompa");
    public static final SoundEvent PISOTON = sonido("pociones_pisoton");
    public static final SoundEvent CHISPAZO = sonido("pociones_chispazo");
    public static final SoundEvent INTERFERENCIA = sonido("pociones_interferencia");
    public static final SoundEvent HIPO = sonido("pociones_hipo");
    /** El daño de «enemigo» (con su mensaje de muerte): {@code data/nova3/damage_type/enemigo.json}. */
    public static final ResourceKey<DamageType> DANO_ENEMIGO = ResourceKey.create(Registries.DAMAGE_TYPE, Nova3.id("enemigo"));
    /** El calambre de la estática: {@code data/nova3/damage_type/estatica.json}. */
    public static final ResourceKey<DamageType> DANO_ESTATICA = ResourceKey.create(Registries.DAMAGE_TYPE, Nova3.id("estatica"));

    // ------------------------------------------------------------------ topes contra jugadores
    public static final String TOPE_SED = "pociones.sed_de_sangre.tope_jugadores", TOPE_ENEMIGO = "pociones.enemigo.tope_jugadores",
            TOPE_PISOTON = "pociones.pisoton.tope_jugadores";
    /** Estática: tope del calambre a jugadores. Térmica y camaleón (ventajas de PvP) y sedante: lo más que pueden durar. */
    public static final String TOPE_ESTATICA = "pociones.estatica.tope_jugadores", MAX_TERMICA = "pociones.vision_termica.segundos_max",
            MAX_CAMALEON = "pociones.camaleon.segundos_max", MAX_SEDANTE = "pociones.sedante.segundos_max";

    /**
     * Apunta una poción: su efecto, sus botellas (normal, larga y fuerte si la tiene), su interruptor y, si la ven los
     * demás, su marca en el estado que se reparte.
     */
    public static PocionNova registrar(PocionNova p) {
        Registry.register(BuiltInRegistries.MOB_EFFECT, Nova3.id(p.id), p.efecto);
        p.normal = botella(p.id, p.id, p.instancia(p.corta, 0), p.soloAdmin);
        p.pocionLarga = botella(p.id + "_larga", p.id, p.instancia(p.larga, 0), p.soloAdmin);
        if (p.fuerte > 0) p.pocionFuerte = botella(p.id + "_fuerte", p.id, p.instancia(p.fuerte, 1), p.soloAdmin);
        if (p.seVe) {
            if (marcas >= MAX_MARCAS) throw new IllegalStateException("no caben más pociones que se vean: " + p.id);
            p.bit = marcas++;
        }
        Config.SERVIDOR.definirBool(p.clave(), true, "Poción de " + p.id.replace('_', ' ')
                + ": si está apagada nadie puede tener su efecto (se le quita a quien lo tenga).");
        TODAS.add(p);
        POR_EFECTO.put(p.efecto, p);
        return p;
    }

    /** Registra una botella. El nombre (para los idiomas) es el de la poción: la larga y la fuerte se llaman igual. */
    private static Potion botella(String id, String nombre, MobEffectInstance efecto, boolean deAdmin) {
        ResourceLocation rl = Nova3.id(id);
        if (deAdmin) DE_ADMIN.add(rl.toString());
        return Registry.register(BuiltInRegistries.POTION, rl, new Potion(nombre, efecto));
    }

    private static SoundEvent sonido(String nombre) {
        ResourceLocation id = Nova3.id(nombre);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void registrar() {
        Config.SERVIDOR.definirEntero(TOPE_SED, 10, 0, 1000,
                "Sed de sangre: daño máximo de cada puñetazo a otro jugador (medios corazones; 0 = no hace daño a jugadores).");
        Config.SERVIDOR.definirEntero(TOPE_ENEMIGO, 2, 0, 100,
                "Enemigo: daño máximo por segundo que se hacen dos jugadores con enemigo (medios corazones).");
        Config.SERVIDOR.definirEntero(TOPE_PISOTON, 4, 0, 100,
                "Gigante: daño máximo del pisotón a cada jugador (medios corazones).");
        Config.SERVIDOR.definirEntero(TOPE_ESTATICA, 2, 0, 2,
                "Estática: daño máximo de cada calambre a otro jugador (medios corazones; 0 = solo el chispazo; el calambre nunca quita más de 2).");
        Config.SERVIDOR.definirEntero(MAX_TERMICA, 60, 1, 3600,
                "Visión térmica: lo más que puede durar, en segundos (una más larga se recorta).");
        Config.SERVIDOR.definirEntero(MAX_CAMALEON, 120, 1, 3600,
                "Camaleón: lo más que puede durar, en segundos (una más larga se recorta).");
        Config.SERVIDOR.definirEntero(MAX_SEDANTE, 90, 1, 3600,
                "Sedante: lo más que puede durar, en segundos (una más larga se recorta; también la de /effect).");
        recetas();
        // las de admin no se cogen con el creativo limitado de un rango
        Creativo.pocionVetada = DE_ADMIN::contains;
        ServerLivingEntityEvents.AFTER_DEATH.register(Golpes::alMorir);
        CommandRegistrationCallback.EVENT.register((despachador, contexto, entorno) -> ComandoPociones.registrar(despachador));
        PocionesRed.registrar();
        VocesPociones.registrar();
    }

    /** Las recetas del soporte de pociones (tabla en el README). Redstone alarga y piedra luminosa potencia. */
    private static void recetas() {
        for (PocionNova p : TODAS) {
            if (p.soloAdmin) continue;
            if (p.base != null) mezcla(p.base, p.ingrediente, p.normal);
            mezcla(p.normal, Items.REDSTONE, p.pocionLarga);
            if (p.pocionFuerte != null) mezcla(p.normal, Items.GLOWSTONE_DUST, p.pocionFuerte);
        }
        // corromper con ojo de araña fermentado, como en vanilla: gigante → enano, cupido → enemigo
        corromper(GIGANTE, ENANO);
        corromper(CUPIDO, ENEMIGO);
        corromper(MAREO, CONTROLES_CAMBIADOS);
    }

    private static void corromper(PocionNova de, PocionNova a) {
        mezcla(de.normal, Items.FERMENTED_SPIDER_EYE, a.normal);
        mezcla(de.pocionLarga, Items.FERMENTED_SPIDER_EYE, a.pocionLarga);
        if (de.pocionFuerte != null && a.pocionFuerte != null) mezcla(de.pocionFuerte, Items.FERMENTED_SPIDER_EYE, a.pocionFuerte);
    }

    private static void mezcla(Potion de, Item ingrediente, Potion a) {
        AlquimiaInvoker.nova3$mezcla(de, ingrediente, a);
    }

    // ------------------------------------------------------------------ consultas

    /** Todas las pociones de Nova 3, en el orden en que se apuntaron. */
    public static List<PocionNova> todas() {
        return Collections.unmodifiableList(TODAS);
    }

    /** La poción de Nova 3 de ese efecto, o null si no es nuestro. */
    public static PocionNova de(MobEffect efecto) {
        return POR_EFECTO.get(efecto);
    }

    /** La poción con ese id ({@code gigante}), o null. */
    public static PocionNova porId(String id) {
        for (PocionNova p : TODAS)
            if (p.id.equals(id)) return p;
        return null;
    }

    /**
     * PvP: si no se le puede poner ese efecto a ese jugador porque se lo echa otro jugador (con una arrojadiza, una nube,
     * una flecha o lo que sea suyo) y el servidor no tiene PvP. Solo los de Nova 3 que no son buenos (los molestos y los
     * dañinos: mareo, controles cambiados, sedante, estática, enemigo, miedo, enano, ecolocalización...). Lo de uno
     * mismo vale siempre.
     */
    public static boolean vetadaPorPvp(LivingEntity objetivo, MobEffectInstance efecto, Entity fuente) {
        if (!(objetivo instanceof Player) || fuente == null || objetivo.level().isClientSide) return false;
        PocionNova p = de(efecto.getEffect());
        if (p == null || p.efecto.getCategory() == MobEffectCategory.BENEFICIAL) return false;
        Entity quien = fuente;
        for (int i = 0; i < 4 && quien instanceof TraceableEntity t; i++) {
            Entity dueno = t.getOwner();
            if (dueno == null || dueno == quien) break;
            quien = dueno;
        }
        if (!(quien instanceof Player) || quien == objetivo) return false;
        MinecraftServer servidor = objetivo.getServer();
        return servidor != null && !servidor.isPvpAllowed();
    }

    /** Si esa botella ({@code nova3:espejismo_larga}) es solo para admins. */
    public static boolean deAdmin(String idBotella) {
        return DE_ADMIN.contains(idBotella);
    }
}
