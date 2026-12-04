package com.nova3.movil.red;

import com.nova3.Nova3;
import com.nova3.movil.Apps;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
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

    /** Quién lleva un móvil encima. Lo rellena el registro del móvil; por defecto, nadie. */
    public static Predicate<ServerPlayer> llevaMovil = j -> false;

    private static final Map<String, BiConsumer<ServerPlayer, FriendlyByteBuf>> MANEJADORES = new HashMap<>();

    /** Lo que hace el servidor cuando un jugador pide esa acción de esa app. Se ejecuta en el hilo del servidor. */
    public static void alRecibir(String app, String accion, BiConsumer<ServerPlayer, FriendlyByteBuf> manejador) {
        MANEJADORES.put(app + "/" + accion, manejador);
    }

    public static void registrar() {
        ServerPlayNetworking.registerGlobalReceiver(ACCION, (servidor, jugador, conexion, buf, respuesta) -> {
            // esto corre en el hilo de red: se copia lo que llega y se atiende en el hilo del servidor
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

    /**
     * Entrega una acción a su app si todo está en orden.
     *
     * @return si se ha entregado y la app la ha atendido sin fallar
     */
    public static boolean despachar(ServerPlayer jugador, String app, String accion, FriendlyByteBuf datos) {
        if (datos.readableBytes() > MAX_BYTES) return false;
        if (!Apps.activa(app)) return false;
        BiConsumer<ServerPlayer, FriendlyByteBuf> manejador = MANEJADORES.get(app + "/" + accion);
        if (manejador == null) return false;
        if (!llevaMovil.test(jugador)) return false;
        try {
            manejador.accept(jugador, datos);
            return true;
        } catch (RuntimeException e) {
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
        ServerPlayNetworking.send(jugador, ESTADO, buf);
    }
}
