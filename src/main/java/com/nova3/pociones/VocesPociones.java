package com.nova3.pociones;

import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.pociones.voz.ChatVoz;
import com.nova3.pociones.voz.Hablantes;
import com.nova3.pociones.voz.TipoVoz;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.contents.LiteralContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Las pociones de voz (tanda 2) en el juego: quién lleva qué voz, el chat escrito, el audio del chat de voz y el hipo de
 * la borrachera. Lo que le pasa al sonido y al texto está en {@code pociones.voz} (Java puro, probado sin el juego).
 *
 * <ul>
 *   <li><b>Chat</b>: se cambia en el servidor con el decorador del chat ({@link ServerMessageDecoratorEvent}), que es
 *       el camino que el juego tiene para eso desde 1.19: el mensaje firmado por el jugador no se toca (ni su texto, ni
 *       su firma); lo cambiado va aparte, como «contenido sin firmar», y el cliente lo enseña con la marca gris de
 *       «modificado por el servidor». Nadie se desconecta y la cadena de firmas sigue valiendo. Quien tenga «solo chat
 *       seguro» en sus opciones verá el mensaje original. Solo el chat público y {@code /me}: los privados
 *       ({@code /msg}, {@code /tell}, {@code /w}, {@code /teammsg}) y {@code /say} no se tocan (un mixin en
 *       {@code MessageArgument} dice qué argumento de qué comando se está decorando). Se cambian solo los trozos de
 *       texto literal: estilos, colores, clics y textos traducibles se quedan como estaban. En el registro del servidor
 *       queda además el original firmado: {@code [Voz] <jugador>: <original>}.</li>
 *   <li><b>Audio</b>: si está Simple Voice Chat, su plugin ({@code PluginVoz}) pasa por {@link #alHablar} cada paquete
 *       del micro antes de repartirlo, así que lo oyen cambiado todos (de cerca, en grupos y en las llamadas del
 *       móvil). Se procesa en el servidor, con topes ({@link Hablantes}). Quién lleva qué se publica desde el hilo del
 *       servidor cada {@link #CADA} tics en un mapa que no cambia (se sustituye entero), y el hilo del chat de voz solo
 *       lo lee. Un paquete que otro plugin ha cancelado (alguien silenciado) no se toca ni se reparte.</li>
 *   <li><b>Borrachera</b>: hipo de vez en cuando (un «hic» que oyen todos y un saltito, que da el cliente de quien lo
 *       lleva por {@link PocionesRed#HIPO}). Nada en espectador ni durmiendo; los mobs dan el saltito sin sonido. La
 *       cámara se tambalea en el cliente.</li>
 * </ul>
 */
public final class VocesPociones {

    private VocesPociones() {}

    public static final String AUDIO = "pociones.voz.audio", CHAT = "pociones.voz.chat", MAX_HABLANTES = "pociones.voz.max_hablantes",
            MS_POR_SEGUNDO = "pociones.voz.ms_por_segundo";
    /** Cada cuántos tics se mira quién lleva qué voz. */
    public static final int CADA = 5;
    /** Hipo: cada cuánto (tics, entre el mínimo y el máximo; la fuerte, más a menudo). */
    public static final int HIPO_MIN = 60, HIPO_MAX = 180, HIPO_MIN_FUERTE = 40, HIPO_MAX_FUERTE = 110;
    /** Hipo: cuánto sube el saltito (velocidad vertical, bloques por tic). */
    public static final double HIPO_SALTO = 0.22D;
    /** Para las pruebas: cuántos hipos ha habido. */
    public static int hipos;
    /** Por dónde sale la línea del registro con el original de un mensaje cambiado. Solo se cambia en las pruebas. */
    public static Consumer<String> registro = linea -> Nova3.LOG.info(linea);
    /** El Opus de verdad del chat de voz (lo pone su plugin al cargarse; null sin él). Para la prueba de ida y vuelta. */
    public static volatile Supplier<Hablantes.Codec> fabricaOpus;
    /** El argumento de comando que se está decorando ahora (null: el chat público). Lo pone {@code MensajeComandoMixin}. */
    private static final ThreadLocal<String> ARGUMENTO = new ThreadLocal<>();
    /** El argumento de {@code /me} en el juego («action»): el único comando que se cambia. */
    public static final String ARGUMENTO_ME = "action";
    /** Los que acaban de tener un mensaje cambiado, hasta que se reparte (para apuntar el original). */
    private static final Map<UUID, Boolean> PENDIENTES = new ConcurrentHashMap<>();

    private static final Random AZAR = new Random();
    private static volatile Map<UUID, Integer> voces = Map.of();
    private static volatile Hablantes audio;

    static void registrar() {
        Config.SERVIDOR.definirBool(AUDIO, true,
                "Pociones de voz: cambiar la voz en Simple Voice Chat (si está instalado). Apagado, solo cambia el chat escrito.");
        Config.SERVIDOR.definirBool(CHAT, true, "Pociones de voz: cambiar también lo que se escribe en el chat.");
        Config.SERVIDOR.definirEntero(MAX_HABLANTES, 8, 0, 100,
                "Pociones de voz: cuántos jugadores con voz cambiada se procesan a la vez como mucho (los demás se oyen sin efecto).");
        Config.SERVIDOR.definirEntero(MS_POR_SEGUNDO, 250, 1, 1000,
                "Pociones de voz: milisegundos de trabajo por segundo, entre todos, para cambiar voces (lo que pase se oye sin efecto).");
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            if (s.getTickCount() % CADA == 0) publicar(s);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            voces = Map.of();
            PENDIENTES.clear();
        });
        ServerMessageDecoratorEvent.EVENT.register(ServerMessageDecoratorEvent.CONTENT_PHASE,
                (quien, mensaje) -> CompletableFuture.completedFuture(decorar(quien, mensaje)));
        ServerMessageEvents.CHAT_MESSAGE.register((mensaje, quien, tipo) -> apuntar(mensaje, quien));
        ServerMessageEvents.COMMAND_MESSAGE.register((mensaje, fuente, tipo) -> {
            if (fuente.getEntity() instanceof ServerPlayer j) apuntar(mensaje, j);
        });
    }

    /** La poción de cada voz. */
    public static PocionNova pocion(TipoVoz t) {
        return switch (t) {
            case HELIO -> Pociones.HELIO;
            case ARDILLA -> Pociones.ARDILLA;
            case ROBOT -> Pociones.ROBOT;
            case ECO -> Pociones.ECO;
            case VENTILADOR -> Pociones.VENTILADOR;
            case TARTAMUDEO -> Pociones.TARTAMUDEO;
            case BORRACHERA -> Pociones.BORRACHERA;
            case RISA -> Pociones.RISA;
        };
    }

    /** Las voces que lleva ahora (las de poción con su interruptor encendido). */
    public static int clave(LivingEntity e) {
        if (e.getActiveEffects().isEmpty()) return 0;
        int c = 0;
        for (TipoVoz t : TipoVoz.values()) {
            PocionNova p = pocion(t);
            if (!TicPociones.tiene(e, p)) continue;
            MobEffectInstance i = e.getEffect(p.efecto);
            c = t.poner(c, i != null && i.getAmplifier() > 0);
        }
        return c;
    }

    // ------------------------------------------------------------------ chat

    /**
     * Lo que se escribe, como lo diría con sus voces (el mismo componente si no lleva ninguna, o si es un comando que no
     * se cambia). Solo cambian los trozos de texto literal; el resto del componente se queda igual.
     */
    public static Component decorar(ServerPlayer quien, Component mensaje) {
        if (quien == null || mensaje == null) return mensaje;
        PENDIENTES.remove(quien.getUUID());
        if (!Config.SERVIDOR.bool(CHAT)) return mensaje;
        String argumento = ARGUMENTO.get();
        if (argumento != null && !argumento.equals(ARGUMENTO_ME)) return mensaje;
        int c = clave(quien);
        if (c == 0) return mensaje;
        List<String> antes = new ArrayList<>();
        literales(mensaje, antes);
        if (antes.isEmpty()) return mensaje;
        List<String> despues = ChatVoz.transformar(antes, c, AZAR);
        if (despues.equals(antes)) return mensaje;
        PENDIENTES.put(quien.getUUID(), Boolean.TRUE);
        return rehacer(mensaje, despues.iterator());
    }

    /** Los textos literales del componente, en orden (él y luego sus hijos). */
    private static void literales(Component c, List<String> sale) {
        if (c.getContents() instanceof LiteralContents l) sale.add(l.text());
        for (Component hijo : c.getSiblings()) literales(hijo, sale);
    }

    /** El mismo componente con los textos literales cambiados por los de {@code nuevos} (en el mismo orden). */
    private static MutableComponent rehacer(Component c, Iterator<String> nuevos) {
        MutableComponent m = c.getContents() instanceof LiteralContents ? Component.literal(nuevos.next()) : MutableComponent.create(c.getContents());
        m.setStyle(c.getStyle());
        for (Component hijo : c.getSiblings()) m.append(rehacer(hijo, nuevos));
        return m;
    }

    /** Si el mensaje que se acaba de repartir lo cambió una voz, el original firmado queda en el registro del servidor. */
    static void apuntar(PlayerChatMessage mensaje, ServerPlayer quien) {
        if (quien == null || PENDIENTES.remove(quien.getUUID()) == null) return;
        registro.accept("[Voz] " + quien.getGameProfile().getName() + ": " + mensaje.signedContent());
    }

    /** Lo llama {@code MensajeComandoMixin} al leer el mensaje de un comando: devuelve lo que había, para dejarlo luego. */
    public static String entrarComando(String argumento) {
        String antes = ARGUMENTO.get();
        ARGUMENTO.set(argumento == null ? "" : argumento);
        return antes;
    }

    public static void salirComando(String antes) {
        if (antes == null) ARGUMENTO.remove();
        else ARGUMENTO.set(antes);
    }

    // ------------------------------------------------------------------ audio

    /** Quién lleva qué voz: se mira en el hilo del servidor y se deja para el del chat de voz. */
    static void publicar(MinecraftServer s) {
        Hablantes h = audio;
        if (h != null) {
            h.maxHablantes = Config.SERVIDOR.entero(MAX_HABLANTES);
            h.nsPorSegundo = Config.SERVIDOR.entero(MS_POR_SEGUNDO) * 1_000_000L;
        }
        if (!Config.SERVIDOR.bool(AUDIO)) {
            voces = Map.of();
            return;
        }
        Map<UUID, Integer> nuevo = null;
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            int c = clave(j);
            if (c == 0) continue;
            if (nuevo == null) nuevo = new HashMap<>();
            nuevo.put(j.getUUID(), c);
        }
        Map<UUID, Integer> fijo = nuevo == null ? Map.of() : Map.copyOf(nuevo);
        if (!fijo.equals(voces)) voces = fijo;
    }

    /** Las voces de ese jugador según lo último publicado (0: ninguna). */
    public static int publicada(UUID quien) {
        Integer c = voces.get(quien);
        return c == null ? 0 : c;
    }

    /** Lo llama el plugin del chat de voz al arrancar: con qué se decodifica y codifica. */
    public static void conectar(Supplier<Hablantes.Codec> fabrica) {
        Hablantes viejo = audio;
        audio = new Hablantes(fabrica);
        if (viejo != null) viejo.cerrarTodo();
    }

    /** Lo llama el plugin del chat de voz al pararse. */
    public static void desconectar() {
        Hablantes viejo = audio;
        audio = null;
        if (viejo != null) viejo.cerrarTodo();
    }

    /**
     * Un paquete del micro, como llega al plugin del chat de voz: si otro plugin lo ha cancelado (alguien silenciado) no
     * se lee ni se toca; si no, se cambia en su sitio si lleva voz. Devuelve si se ha cambiado.
     */
    public static boolean alMicro(UUID quien, boolean cancelado, Supplier<byte[]> leer, Consumer<byte[]> poner) {
        if (cancelado || quien == null || audio == null) return false;
        byte[] cambiado = alHablar(quien, leer.get());
        if (cambiado == null) return false;
        poner.accept(cambiado);
        return true;
    }

    /**
     * Un paquete del micro de ese jugador (desde el hilo del chat de voz). Devuelve el audio cambiado, o null si se deja
     * como está (no lleva voz, no hay chat de voz o no cabe en los topes).
     */
    public static byte[] alHablar(UUID quien, byte[] opus) {
        Hablantes h = audio;
        if (h == null) return null;
        return h.procesar(quien, publicada(quien), opus, System.nanoTime());
    }

    /** Las cuentas del audio ({@link Hablantes#cuentas}), o null si no hay chat de voz. */
    public static long[] cuentas() {
        Hablantes h = audio;
        return h == null ? null : h.cuentas();
    }

    /** Cuántos tienen ahora su voz cambiada en el chat de voz (con sus códecs abiertos). */
    public static int hablantes() {
        Hablantes h = audio;
        return h == null ? 0 : h.cuantos();
    }

    /** Solo para las pruebas: pone a mano quién lleva qué (como lo publicaría el servidor). */
    public static void fijarPublicadas(Map<UUID, Integer> m) {
        voces = Map.copyOf(m);
    }

    // ------------------------------------------------------------------ borrachera

    /** Hipo de vez en cuando (desde {@link TicPociones}, con efectos). */
    static void tic(LivingEntity e, ServerLevel nivel, DatosPociones datos) {
        MobEffectInstance b = TicPociones.tiene(e, Pociones.BORRACHERA) ? e.getEffect(Pociones.BORRACHERA.efecto) : null;
        if (b == null) {
            datos.esperaHipo = 0;
            return;
        }
        boolean fuerte = b.getAmplifier() > 0;
        if (datos.esperaHipo <= 0) {
            datos.esperaHipo = espera(e, fuerte) / 2 + 20;
            return;
        }
        if (--datos.esperaHipo > 0) return;
        datos.esperaHipo = espera(e, fuerte);
        // ni en espectador ni durmiendo (en una cama o por el sedante)
        if (!e.isAlive() || e.isSpectator() || e.isSleeping() || Rarezas.dormido(e)) return;
        hipos++;
        if (e instanceof ServerPlayer j) {
            nivel.playSound(null, e.getX(), e.getEyeY(), e.getZ(), Pociones.HIPO, SoundSource.PLAYERS, 0.9F,
                    0.9F + e.getRandom().nextFloat() * 0.25F);
            // el saltito lo da su cliente, que es quien le mueve: el servidor no pisa la velocidad que lleve
            if (e.onGround()) PocionesRed.hipo(j);
        } else if (e.onGround()) {
            // los mobs: el saltito sin sonido (a ellos los mueve el servidor)
            Vec3 v = e.getDeltaMovement();
            e.setDeltaMovement(v.x, Math.max(v.y, HIPO_SALTO), v.z);
        }
    }

    private static int espera(LivingEntity e, boolean fuerte) {
        int min = fuerte ? HIPO_MIN_FUERTE : HIPO_MIN, max = fuerte ? HIPO_MAX_FUERTE : HIPO_MAX;
        return min + e.getRandom().nextInt(max - min + 1);
    }
}
