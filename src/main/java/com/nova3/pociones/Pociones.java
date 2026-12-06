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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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

    static {
        // sed de sangre: a puño limpio, golpes muy fuertes y más rápidos (lo demás, en Golpes)
        SED_DE_SANGRE.efecto.addAttributeModifier(Attributes.ATTACK_DAMAGE, "5d0e3c1a-7a52-4f1e-9b4c-2a6d8e0f1b37", 15.0D,
                AttributeModifier.Operation.ADDITION);
        SED_DE_SANGRE.efecto.addAttributeModifier(Attributes.ATTACK_SPEED, "6e1f4d2b-8b63-4a2f-8c5d-3b7e9f1a2c48", 1.0D,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    // ------------------------------------------------------------------ sonidos y daño
    public static final SoundEvent PALMADA = sonido("pociones_palmada");
    public static final SoundEvent POMPA = sonido("pociones_pompa");
    public static final SoundEvent PISOTON = sonido("pociones_pisoton");
    /** El daño de «enemigo» (con su mensaje de muerte): {@code data/nova3/damage_type/enemigo.json}. */
    public static final ResourceKey<DamageType> DANO_ENEMIGO = ResourceKey.create(Registries.DAMAGE_TYPE, Nova3.id("enemigo"));

    // ------------------------------------------------------------------ topes contra jugadores
    public static final String TOPE_SED = "pociones.sed_de_sangre.tope_jugadores", TOPE_ENEMIGO = "pociones.enemigo.tope_jugadores",
            TOPE_PISOTON = "pociones.pisoton.tope_jugadores";

    /**
     * Apunta una poción: su efecto, sus botellas (normal, larga y fuerte si la tiene), su interruptor y, si la ven los
     * demás, su marca en el estado que se reparte.
     */
    public static PocionNova registrar(PocionNova p) {
        Registry.register(BuiltInRegistries.MOB_EFFECT, Nova3.id(p.id), p.efecto);
        p.normal = botella(p.id, p.id, new MobEffectInstance(p.efecto, p.corta), p.soloAdmin);
        p.pocionLarga = botella(p.id + "_larga", p.id, new MobEffectInstance(p.efecto, p.larga), p.soloAdmin);
        if (p.fuerte > 0) p.pocionFuerte = botella(p.id + "_fuerte", p.id, new MobEffectInstance(p.efecto, p.fuerte, 1), p.soloAdmin);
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
        recetas();
        // las de admin no se cogen con el creativo limitado de un rango
        Creativo.pocionVetada = DE_ADMIN::contains;
        ServerLivingEntityEvents.AFTER_DEATH.register(Golpes::alMorir);
        CommandRegistrationCallback.EVENT.register((despachador, contexto, entorno) -> ComandoPociones.registrar(despachador));
        PocionesRed.registrar();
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

    /** Si esa botella ({@code nova3:espejismo_larga}) es solo para admins. */
    public static boolean deAdmin(String idBotella) {
        return DE_ADMIN.contains(idBotella);
    }
}
