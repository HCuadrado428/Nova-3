package com.nova3.movil.red;

import com.nova3.Nova3;
import com.nova3.movil.Apps;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * La red del móvil. Todo pasa por dos canales:
 * <ul>
 *   <li>{@link #ACCION}, del cliente al servidor: «en la app X, haz Y con estos datos»;</li>
 *   <li>{@link #ESTADO}, del servidor al cliente: «de la app X, toma esto».</li>
 * </ul>
 * Lo que llega del cliente no es de fiar: antes de entregarlo a una app se comprueba que la app exista y esté
 * activa, que el jugador lleve un móvil y que el paquete no sea enorme. Cada app valida después sus propios datos.
 * Un manejador que falla no tira al jugador: se ignora la acción y se apunta en el registro.
 */
public final class MovilRed {

    private MovilRed() {}

    public static final ResourceLocation ACCION = Nova3.id("movil_accion");
    public static final ResourceLocation ESTADO = Nova3.id("movil_estado");

    /** Lo máximo que puede ocupar lo que manda un cliente en una acción. */
    public static final int MAX_BYTES = 32768;
    /** Lo máximo que mide el nombre de una app o de una acción. */
    public static final int MAX_NOMBRE = 32;

    /** Cuántas acciones por segundo se le atienden a un jugador; las que pasen de ahí se tiran sin mirarlas. */
    public static final int MAX_POR_SEGUNDO = 40;

    /** Por dónde sale lo que se manda a un cliente. Solo se cambia en las pruebas, para ver qué se envía. */
    public static BiConsumer<ServerPlayer, FriendlyByteBuf> salida = (j, buf) -> ServerPlayNetworking.send(j, ESTADO, buf);

    /** Acciones recibidas de cada jugador en este segundo (se cuenta en el hilo de red). */
    private static final Map<UUID, AtomicInteger> CUENTA = new ConcurrentHashMap<>();
    /** A quién se le ha apuntado ya un fallo en el registro en este segundo, para no llenarlo. */
    private static final Set<UUID> AVISADOS = new HashSet<>();

    /** Quién lleva un móvil encima. Lo rellena el registro del móvil; por defecto, nadie. */
    public static Predicate<ServerPlayer> llevaMovil = j -> false;

    /**
     * A quién no se le atiende ninguna acción del móvil aunque lo lleve (un admin se lo ha quitado como castigo). Por
     * defecto, a nadie. Quien lo cambie debe encadenar con el que hubiera: {@code MovilRed.bloqueado = MovilRed.bloqueado.or(...)}.
     */
    public static Predicate<ServerPlayer> bloqueado = j -> false;

    /**
     * Si ese jugador tiene ahora el móvil retenido por un admin, solo la pregunta (sin avisarle de nada): lo miran las
     * apps que funcionan solas, sin que el jugador pida nada (la linterna, el selfie, los avisos de mensajes nuevos), para
     * no encenderse ni avisar mientras dure. Por defecto, a nadie. Quien lo cambie debe encadenar con el que hubiera.
     */
    public static Predicate<ServerPlayer> retenido = j -> false;

    private static final Map<String, BiConsumer<ServerPlayer, FriendlyByteBuf>> MANEJADORES = new HashMap<>();

    /** Lo que hace el servidor cuando un jugador pide esa acción de esa app. Se ejecuta en el hilo del servidor. */
    public static void alRecibir(String app, String accion, BiConsumer<ServerPlayer, FriendlyByteBuf> manejador) {
        MANEJADORES.put(app + "/" + accion, manejador);
    }

    public static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % 20 == 0) nuevoSegundo();
        });
        ServerPlayNetworking.registerGlobalReceiver(ACCION, (servidor, jugador, conexion, buf, respuesta) -> {
            // esto corre en el hilo de red: se copia lo que llega y se atiende en el hilo del servidor
            if (!dentroDelTope(jugador.getUUID())) return;
            if (buf.readableBytes() > MAX_BYTES + 2 * (MAX_NOMBRE * 4 + 5)) return;
            String app, accion;
            byte[] datos;
            try {
                app = buf.readUtf(MAX_NOMBRE);
                accion = buf.readUtf(MAX_NOMBRE);
                datos = new byte[buf.readableBytes()];
                buf.readBytes(datos);
            } catch (RuntimeException e) {
                return;
            }
            servidor.execute(() -> despachar(jugador, app, accion, new FriendlyByteBuf(Unpooled.wrappedBuffer(datos))));
        });
    }

    /** Cuenta una acción más de ese jugador y dice si todavía está dentro del tope de este segundo. */
    public static boolean dentroDelTope(UUID jugador) {
        return CUENTA.computeIfAbsent(jugador, u -> new AtomicInteger()).incrementAndGet() <= MAX_POR_SEGUNDO;
    }

    /** Empieza un segundo nuevo: los topes vuelven a cero. */
    public static void nuevoSegundo() {
        CUENTA.clear();
        AVISADOS.clear();
    }

    /**
     * Entrega una acción a su app si todo está en orden.
     *
     * @return si se ha entregado y la app la ha atendido sin fallar
     */
    public static boolean despachar(ServerPlayer jugador, String app, String accion, FriendlyByteBuf datos) {
        if (datos.readableBytes() > MAX_BYTES || jugador.hasDisconnected()) return false;
        if (!Apps.activa(app)) return false;
        BiConsumer<ServerPlayer, FriendlyByteBuf> manejador = MANEJADORES.get(app + "/" + accion);
        if (manejador == null) return false;
        if (!llevaMovil.test(jugador)) return false;
        // un único punto para todas las apps: sin móvil por castigo, no le funciona ninguna
        if (bloqueado.test(jugador)) return false;
        try {
            manejador.accept(jugador, datos);
            return true;
        } catch (RuntimeException e) {
            // como mucho un aviso por jugador y segundo: un cliente trucado no puede llenar el registro
            if (AVISADOS.add(jugador.getUUID()))
                Nova3.LOG.warn("Móvil: {} ha mandado una acción {}/{} que no se ha podido atender: {}",
                        jugador.getGameProfile().getName(), app, accion, e.toString());
            return false;
        }
    }

    /** Manda al cliente de ese jugador algo de una app. */
    public static void enviar(ServerPlayer jugador, String app, String tipo, Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(app, MAX_NOMBRE);
        buf.writeUtf(tipo, MAX_NOMBRE);
        escribir.accept(buf);
        salida.accept(jugador, buf);
    }
}
