package com.nova3.admin.eventos;

import com.nova3.Nova3;
import com.nova3.admin.Vanish;
import com.nova3.config.Config;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * La piñata: un jugador conectado se convierte en piñata durante un rato. Mientras lo es:
 * <ul>
 *   <li>cada golpe de <b>otro</b> jugador le hace soltar una chuche (de la lista de la configuración), hacia quien le pega;</li>
 *   <li><b>no recibe daño de nada ni le empujan los golpes</b> (solo el vacío y {@code /kill} pueden con él): la piñata no
 *       sirve para matar a nadie;</li>
 *   <li>se nota: brilla, suelta confeti y arriba hay una barra con su nombre y la cuenta atrás.</li>
 * </ul>
 * Las chuches salen de la nada, así que tienen tope: tantas por segundo y tantas en total (configurable). Al llegar
 * al total, la piñata «se vacía» y se acaba. También se acaba sola al pasar el tiempo, si el jugador sale, muere, cambia
 * de dimensión o entra en vanish, y se puede parar desde el panel. Solo hay una piñata a la vez. Quien está en vanish
 * no puede serlo.
 */
public final class Pinata implements Evento {

    public static final String ID = "pinata";
    public static final Pinata EVENTO = new Pinata();

    private static final String SEGUNDOS = "eventos.pinata.segundos", POR_SEGUNDO = "eventos.pinata.chuches_por_segundo",
            TOTAL = "eventos.pinata.chuches_total", CHUCHES = "eventos.pinata.chuches";
    /** Las chuches si no se dice otra cosa: comida dulce del juego, y una manzana dorada muy de vez en cuando. */
    public static final String CHUCHES_BASE = "minecraft:cookie*10, minecraft:sweet_berries*6, minecraft:pumpkin_pie*4, "
            + "minecraft:glow_berries*4, minecraft:honey_bottle*2, minecraft:cake*1, minecraft:golden_apple*1";
    /** Cuántas clases de chuche caben en la lista y cuánto puede pesar cada una. */
    private static final int MAX_CHUCHES = 32, MAX_PESO = 100;
    /** Los colores del confeti. */
    private static final int[] CONFETI = {0xFF4D6D, 0xFFD23F, 0x3BCEAC, 0x4EA4F6, 0xB96BFF, 0xFF8C42};

    /** Una chuche de la lista y lo que pesa en el sorteo. */
    public record Chuche(Item objeto, int peso) {}

    private UUID objetivo;
    private String nombre = "", lanzador = "";
    private ResourceKey<Level> dimension;
    private int quedan, total, soltadas, esteSegundo, tics;
    private List<Chuche> chuches = List.of();
    private ServerBossEvent barra;

    private Pinata() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int orden() {
        return 10;
    }

    void alRegistrar() {
        Config.SERVIDOR.definirEntero(SEGUNDOS, 60, 10, 600, "Piñata: cuántos segundos dura");
        Config.SERVIDOR.definirEntero(POR_SEGUNDO, 4, 1, 20, "Piñata: cuántas chuches suelta como mucho cada segundo");
        Config.SERVIDOR.definirEntero(TOTAL, 80, 1, 2000, "Piñata: cuántas chuches suelta como mucho en total; al llegar, se acaba");
        Config.SERVIDOR.definirTexto(CHUCHES, CHUCHES_BASE, "Piñata: las chuches que suelta, separadas por comas. Cada una es el id del objeto y,"
                + " si se quiere, *cuánto pesa en el sorteo (minecraft:cookie*10 sale diez veces más que minecraft:cake*1)");
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entidad, fuente, cantidad) -> permitirDano(entidad, fuente));
    }

    // ------------------------------------------------------------------ lo que se puede preguntar

    /** Quién es la piñata ahora mismo, o null. */
    public UUID objetivo() {
        return objetivo;
    }

    public boolean enMarcha() {
        return objetivo != null;
    }

    /** Cuántas chuches lleva soltadas esta piñata. */
    public int soltadas() {
        return soltadas;
    }

    /** Los tics que faltan para poder lanzar otra piñata (0: ya se puede). */
    public int espera() {
        return 0;
    }

    /** Los tics que le quedan. */
    public int quedan() {
        return quedan;
    }

    /**
     * Lee una lista de chuches como la de la configuración. Lo que no vale (un objeto que no existe, un peso raro) se
     * salta; si no queda nada, se usa la lista de siempre.
     */
    public static List<Chuche> leerChuches(String texto) {
        List<Chuche> l = leer(texto);
        return l.isEmpty() ? leer(CHUCHES_BASE) : l;
    }

    private static List<Chuche> leer(String texto) {
        List<Chuche> l = new ArrayList<>();
        for (String trozo : texto.split(",")) {
            String t = trozo.strip();
            if (t.isEmpty() || l.size() >= MAX_CHUCHES) continue;
            int peso = 1, estrella = t.indexOf('*');
            if (estrella >= 0) {
                try {
                    peso = Integer.parseInt(t.substring(estrella + 1).strip());
                } catch (NumberFormatException e) {
                    peso = 0;
                }
                t = t.substring(0, estrella).strip();
            }
            ResourceLocation id = ResourceLocation.tryParse(t);
            Item objeto = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
            if (objeto == Items.AIR || peso < 1 || peso > MAX_PESO) {
                Nova3.LOG.warn("Piñata: la chuche «{}» de la configuración no vale y se salta", trozo.strip());
                continue;
            }
            l.add(new Chuche(objeto, peso));
        }
        return l;
    }

    // ------------------------------------------------------------------ lanzar y parar

    @Override
    public String lanzar(ServerPlayer quien, FriendlyByteBuf datos) {
        return lanzar(quien, datos.readUUID());
    }

    /** Convierte a ese jugador en piñata. @return null si se ha hecho, o la clave del motivo */
    public String lanzar(ServerPlayer quien, UUID aQuien) {
        MinecraftServer s = quien.server;
        if (objetivo != null) return "evento.nova3.pinata.ya_hay";
        ServerPlayer p = Eventos.buscar.apply(s, aQuien);
        // de quien está en vanish no se dice nada distinto: para quien pregunta, es como si no estuviera
        if (p == null || p.hasDisconnected() || Vanish.esta(p)) return "evento.nova3.pinata.no_esta";
        if (!p.isAlive() || p.isSpectator()) return "evento.nova3.pinata.no_puede";

        objetivo = p.getUUID();
        nombre = p.getGameProfile().getName();
        lanzador = quien.getGameProfile().getName();
        dimension = p.level().dimension();
        total = quedan = Config.SERVIDOR.entero(SEGUNDOS) * 20;
        soltadas = esteSegundo = tics = 0;
        chuches = leerChuches(Config.SERVIDOR.texto(CHUCHES));
        barra = new ServerBossEvent(textoBarra(), BossEvent.BossBarColor.PINK, BossEvent.BossBarOverlay.PROGRESS);
        for (ServerPlayer j : Eventos.conectados.apply(s)) barra.addPlayer(j);
        brillar(p);
        Nova3.LOG.info("Evento: {} ha convertido en piñata a {} durante {} s", lanzador, nombre, total / 20);
        s.getPlayerList().broadcastSystemMessage(Component.translatable("evento.nova3.pinata.empieza", p.getDisplayName(), total / 20)
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        return null;
    }

    @Override
    public boolean parar(ServerPlayer quien) {
        if (objetivo == null) return false;
        terminar(quien.server, "parada");
        return true;
    }

    @Override
    public void alCerrar(MinecraftServer s) {
        if (objetivo != null) terminar(s, "cierre");
    }

    private Component textoBarra() {
        return Component.translatable("evento.nova3.pinata.barra", nombre, (quedan + 19) / 20);
    }

    private void brillar(ServerPlayer p) {
        // un efecto y no la marca de «brilla»: si el servidor se cae a medias, se le pasa solo
        if (!p.hasEffect(MobEffects.GLOWING))
            p.addEffect(new MobEffectInstance(MobEffects.GLOWING, quedan + 20, 0, true, false, false));
    }

    /** Se acaba la piñata. El motivo es para el registro y para el mensaje a los jugadores. */
    private void terminar(MinecraftServer s, String motivo) {
        ServerPlayer p = Eventos.buscar.apply(s, objetivo);
        if (p != null) p.removeEffect(MobEffects.GLOWING);
        if (barra != null) barra.removeAllPlayers();
        barra = null;
        Nova3.LOG.info("Evento: la piñata de {} (lanzada por {}) se acaba ({}); ha soltado {} chuches", nombre, lanzador, motivo, soltadas);
        // si ha entrado en vanish no se dice nada de él
        if (!motivo.equals("vanish") && !motivo.equals("cierre"))
            s.getPlayerList().broadcastSystemMessage(Component.translatable(
                    motivo.equals("vacia") ? "evento.nova3.pinata.vacia" : "evento.nova3.pinata.acaba", nombre, soltadas)
                    .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        objetivo = null;
        dimension = null;
        quedan = 0;
    }

    // ------------------------------------------------------------------ mientras dura

    @Override
    public void tic(MinecraftServer s) {
        if (objetivo == null) return;
        ServerPlayer p = Eventos.buscar.apply(s, objetivo);
        String fin = p == null || p.hasDisconnected() ? "se_fue" : !p.isAlive() ? "murio" : p.level().dimension() != dimension ? "dimension"
                : Vanish.esta(p) ? "vanish" : p.isSpectator() ? "espectador" : --quedan <= 0 ? "tiempo" : null;
        if (fin != null) {
            terminar(s, fin);
            return;
        }
        tics++;
        if (tics % 20 == 0) {
            esteSegundo = 0;
            brillar(p);
            barra.setName(textoBarra());
            barra.setProgress(Math.max(0F, Math.min(1F, quedan / (float) total)));
            for (ServerPlayer j : Eventos.conectados.apply(s)) barra.addPlayer(j);
        }
        if (tics % 4 == 0) confeti(p, 2, 0.35D);
    }

    private static void confeti(ServerPlayer p, int cuanto, double radio) {
        if (!(p.level() instanceof ServerLevel l)) return;
        RandomSource azar = p.getRandom();
        for (int i = 0; i < cuanto; i++) {
            int c = CONFETI[azar.nextInt(CONFETI.length)];
            l.sendParticles(new DustParticleOptions(new Vector3f(((c >> 16) & 0xFF) / 255F, ((c >> 8) & 0xFF) / 255F, (c & 0xFF) / 255F), 1.2F),
                    p.getX(), p.getY() + 1.1D, p.getZ(), 1, radio, 0.5D, radio, 0.0D);
        }
    }

    /**
     * Algo va a hacerle daño a alguien. Si es la piñata, no se lo hace (solo el vacío y {@code /kill}); y si quien
     * pega es otro jugador, cae una chuche.
     *
     * @return si el daño sigue adelante
     */
    public boolean permitirDano(LivingEntity entidad, DamageSource fuente) {
        if (objetivo == null || !(entidad instanceof ServerPlayer p) || !p.getUUID().equals(objetivo)) return true;
        if (fuente.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        if (fuente.getEntity() instanceof ServerPlayer atacante && !atacante.getUUID().equals(objetivo)) golpe(p, atacante);
        return false;
    }

    private void golpe(ServerPlayer p, ServerPlayer atacante) {
        confeti(p, 8, 0.5D);
        if (!(p.level() instanceof ServerLevel l) || chuches.isEmpty()) return;
        // los topes: tantas por segundo y tantas en total
        if (esteSegundo >= Config.SERVIDOR.entero(POR_SEGUNDO) || soltadas >= Config.SERVIDOR.entero(TOTAL)) return;
        esteSegundo++;
        soltadas++;
        RandomSource azar = p.getRandom();
        ItemEntity chuche = new ItemEntity(l, p.getX(), p.getY() + 1.0D, p.getZ(), new ItemStack(sortear(azar)));
        // sale hacia quien pega, con un poco de desorden
        Vec3 hacia = new Vec3(atacante.getX() - p.getX(), 0.0D, atacante.getZ() - p.getZ());
        hacia = hacia.lengthSqr() < 1.0E-4D ? new Vec3(azar.nextDouble() - 0.5D, 0.0D, azar.nextDouble() - 0.5D) : hacia;
        hacia = hacia.normalize().scale(0.22D).add((azar.nextDouble() - 0.5D) * 0.12D, 0.32D, (azar.nextDouble() - 0.5D) * 0.12D);
        chuche.setDeltaMovement(hacia);
        chuche.setPickUpDelay(15);
        l.addFreshEntity(chuche);
        l.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIREWORK_ROCKET_BLAST, SoundSource.PLAYERS, 0.6F, 1.2F + azar.nextFloat() * 0.4F);
        if (soltadas >= Config.SERVIDOR.entero(TOTAL)) terminar(l.getServer(), "vacia");
    }

    private Item sortear(RandomSource azar) {
        int suma = 0;
        for (Chuche c : chuches) suma += c.peso();
        int tirada = azar.nextInt(Math.max(1, suma));
        for (Chuche c : chuches) {
            tirada -= c.peso();
            if (tirada < 0) return c.objeto();
        }
        return chuches.get(0).objeto();
    }

    // ------------------------------------------------------------------ lo que ve el panel

    @Override
    public void estado(FriendlyByteBuf b) {
        b.writeBoolean(objetivo != null);
        b.writeVarInt(Config.SERVIDOR.entero(SEGUNDOS));
        b.writeVarInt(Config.SERVIDOR.entero(TOTAL));
        if (objetivo == null) return;
        b.writeUUID(objetivo);
        b.writeUtf(nombre);
        b.writeVarInt(quedan);
        b.writeVarInt(soltadas);
    }

    @Override
    public int firma() {
        return objetivo == null ? 0 : Objects.hash(objetivo, (quedan + 19) / 20, soltadas);
    }
}
