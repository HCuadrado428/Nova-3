package com.nova3.admin;

import com.nova3.Nova3;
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

/**
 * La red del panel de admins. Es aparte de la del móvil (para el panel no hace falta llevar un móvil), con el mismo
 * patrón de dos canales:
 * <ul>
 *   <li>{@link #ACCION}, del cliente al servidor: «en la sección X, haz Y con estos datos»;</li>
 *   <li>{@link #ESTADO}, del servidor al cliente: «de la sección X, toma esto».</li>
 * </ul>
 * Lo que llega del cliente no es de fiar: antes de entregarlo se comprueba que la sección exista y esté activa, que
 * el jugador <b>pueda usarla</b> (es op, o su rango la da) y que el paquete no sea enorme. Cada sección valida después
 * sus propios datos. Lo que no pasa se ignora sin más: no se expulsa a nadie y un manejador que falla no tumba nada.
 */
public final class PanelRed {

    private PanelRed() {}

    public static final ResourceLocation ACCION = Nova3.id("panel_accion");
    public static final ResourceLocation ESTADO = Nova3.id("panel_estado");

    /** Lo máximo que puede ocupar lo que manda un cliente en una acción. */
    public static final int MAX_BYTES = 4096;
    /** Lo máximo que mide el nombre de una sección o de una acción. */
    public static final int MAX_NOMBRE = 32;
    /** Cuántas acciones por segundo se le atienden a un jugador; las que pasen de ahí se tiran sin mirarlas. */
    public static final int MAX_POR_SEGUNDO = 20;

    /** Por dónde sale lo que se manda a un cliente. Solo se cambia en las pruebas, para ver qué se envía. */
    public static BiConsumer<ServerPlayer, FriendlyByteBuf> salida = (j, buf) -> ServerPlayNetworking.send(j, ESTADO, buf);

    /** Acciones recibidas de cada jugador en este segundo (se cuenta en el hilo de red). */
    private static final Map<UUID, AtomicInteger> CUENTA = new ConcurrentHashMap<>();
    /** A quién se le ha apuntado ya un fallo en el registro en este segundo, para no llenarlo. */
    private static final Set<UUID> AVISADOS = new HashSet<>();

    /**
     * A quién no se le atiende ninguna acción del panel que haga algo (sí las de pedir, que solo leen): un admin
     * congelado no se escapa con «Ir a su lado» ni modera mientras tanto. Por defecto, a nadie. Quien lo cambie debe
     * encadenar con el que hubiera: {@code PanelRed.bloqueado = PanelRed.bloqueado.or(...)}.
     */
    public static java.util.function.Predicate<ServerPlayer> bloqueado = j -> false;

    private static final Map<String, BiConsumer<ServerPlayer, FriendlyByteBuf>> MANEJADORES = new HashMap<>();
    private static final Map<String, Consumer<ServerPlayer>> DEMASIADO_GRANDES = new HashMap<>();

    /** Lo que hace el servidor cuando un jugador pide esa acción de esa sección. Se ejecuta en el hilo del servidor. */
    public static void alRecibir(String seccion, String accion, BiConsumer<ServerPlayer, FriendlyByteBuf> manejador) {
        MANEJADORES.put(seccion + "/" + accion, manejador);
    }

    /**
     * Lo que hace el servidor cuando esa acción llega tan grande que ni se mira: avisar a quien la mandó (si puede usar
     * la sección), para que su panel no se quede esperando. Sin esto, se tira sin más.
     */
    public static void alNoCaber(String seccion, String accion, Consumer<ServerPlayer> aviso) {
        DEMASIADO_GRANDES.put(seccion + "/" + accion, aviso);
    }

    public static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % 20 == 0) nuevoSegundo();
        });
        ServerPlayNetworking.registerGlobalReceiver(ACCION, (servidor, jugador, conexion, buf, respuesta) -> {
            // esto corre en el hilo de red: se copia lo que llega y se atiende en el hilo del servidor
            if (!dentroDelTope(jugador.getUUID())) return;
            boolean enorme = buf.readableBytes() > MAX_BYTES + 2 * (MAX_NOMBRE * 4 + 5);
            String seccion, accion;
            byte[] datos;
            try {
                seccion = buf.readUtf(MAX_NOMBRE);
                accion = buf.readUtf(MAX_NOMBRE);
                // lo enorme no se copia: se entrega solo su tamaño, para que despachar lo rechace (y avise, si toca)
                datos = new byte[enorme ? MAX_BYTES + 1 : buf.readableBytes()];
                if (!enorme) buf.readBytes(datos);
            } catch (RuntimeException e) {
                return;
            }
            servidor.execute(() -> despachar(jugador, seccion, accion, new FriendlyByteBuf(Unpooled.wrappedBuffer(datos))));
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
     * Entrega una acción a su sección si todo está en orden y el jugador puede usarla.
     *
     * @return si se ha entregado y la sección la ha atendido sin fallar
     */
    public static boolean despachar(ServerPlayer jugador, String seccion, String accion, FriendlyByteBuf datos) {
        if (jugador.hasDisconnected()) return false;
        if (datos.readableBytes() > MAX_BYTES) {
            Consumer<ServerPlayer> aviso = DEMASIADO_GRANDES.get(seccion + "/" + accion);
            if (aviso != null && Panel.puede(jugador, seccion)) aviso.accept(jugador);
            return false;
        }
        BiConsumer<ServerPlayer, FriendlyByteBuf> manejador = MANEJADORES.get(seccion + "/" + accion);
        if (manejador == null) return false;
        // aquí está el permiso: op, o un rango que dé esta sección (y la sección activa en la configuración)
        if (!Panel.puede(jugador, seccion)) return false;
        if (!accion.startsWith("pedir") && bloqueado.test(jugador)) return false;
        try {
            manejador.accept(jugador, datos);
            // queda constancia de quién hace qué desde el panel (pedir listas no cuenta)
            if (!accion.startsWith("pedir"))
                Nova3.LOG.info("Panel: {} ha usado {}/{}", jugador.getGameProfile().getName(), seccion, accion);
            return true;
        } catch (RuntimeException e) {
            // como mucho un aviso por jugador y segundo: un cliente trucado no puede llenar el registro
            if (AVISADOS.add(jugador.getUUID()))
                Nova3.LOG.warn("Panel: {} ha mandado una acción {}/{} que no se ha podido atender: {}",
                        jugador.getGameProfile().getName(), seccion, accion, e.toString());
            return false;
        }
    }

    /** Lo que se mandaría a un cliente con eso: sección, tipo y los datos. */
    public static FriendlyByteBuf paquete(String seccion, String tipo, Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(seccion, MAX_NOMBRE);
        buf.writeUtf(tipo, MAX_NOMBRE);
        escribir.accept(buf);
        return buf;
    }

    /** Manda al cliente de ese jugador algo de una sección. */
    public static void enviar(ServerPlayer jugador, String seccion, String tipo, Consumer<FriendlyByteBuf> escribir) {
        salida.accept(jugador, paquete(seccion, tipo, escribir));
    }
}
