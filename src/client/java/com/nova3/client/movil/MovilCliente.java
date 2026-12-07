package com.nova3.client.movil;

import com.mojang.blaze3d.platform.InputConstants;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * El móvil en el cliente: lo que el servidor le ha contado (apps activas y datos guardados), la tecla para abrirlo y
 * la mensajería con el servidor. Lo que se ve está en {@link MovilScreen} y en las vistas de cada app.
 */
public final class MovilCliente {

    private MovilCliente() {}

    /** Las apps que el servidor tiene activas. */
    public static final Set<String> APPS_ACTIVAS = new HashSet<>();
    /** Los datos guardados de este jugador, por app, tal como los tiene el servidor. */
    private static final Map<String, CompoundTag> DATOS = new HashMap<>();
    private static final Map<String, Consumer<FriendlyByteBuf>> MANEJADORES = new HashMap<>();

    public static KeyMapping TECLA;

    /**
     * Hasta cuándo (hora de este cliente, {@link net.minecraft.Util#getMillis}) tiene el móvil quitado por un admin: 0 si
     * no lo tiene, {@link Long#MAX_VALUE} si es hasta que se lo devuelvan. Mientras, el móvil solo enseña un aviso.
     */
    public static long castigoHasta;
    /** Lo que se hace al quitarle el móvil un admin (antes de cerrarlo): lo apuntan las apps que tienen algo en marcha. */
    private static final java.util.List<Runnable> AL_QUITAR = new java.util.ArrayList<>();

    /** Una app quiere enterarse de cuándo un admin le quita el móvil a este jugador (para cortar lo que tenga en marcha). */
    public static void alQuitarMovil(Runnable que) {
        AL_QUITAR.add(que);
    }

    /** Si un admin le ha quitado el móvil y todavía no se lo ha devuelto. */
    public static boolean castigado() {
        return castigoHasta != 0 && (castigoHasta == Long.MAX_VALUE || net.minecraft.Util.getMillis() < castigoHasta);
    }

    /** Los datos guardados de esa app (vacíos si el servidor aún no ha mandado nada). Son de solo lectura. */
    public static CompoundTag datos(String app) {
        return DATOS.computeIfAbsent(app, a -> new CompoundTag());
    }

    /** Pide al servidor una acción de una app. */
    public static void accion(String app, String accion, Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(app, MovilRed.MAX_NOMBRE);
        buf.writeUtf(accion, MovilRed.MAX_NOMBRE);
        escribir.accept(buf);
        ClientPlayNetworking.send(MovilRed.ACCION, buf);
    }

    /** Lo que hace el cliente cuando el servidor le manda eso de esa app. Se ejecuta en el hilo del juego. */
    public static void alRecibir(String app, String tipo, Consumer<FriendlyByteBuf> manejador) {
        MANEJADORES.put(app + "/" + tipo, manejador);
    }

    /** Abre la pantalla del móvil con ese color de carcasa. */
    public static void abrir(int color) {
        Minecraft.getInstance().setScreen(new MovilScreen(color));
    }

    /** El móvil que lleva encima (primero el de la mano), o vacío. */
    private static ItemStack elMovil(Player j) {
        if (j.getMainHandItem().is(Movil.MOVIL)) return j.getMainHandItem();
        if (j.getOffhandItem().is(Movil.MOVIL)) return j.getOffhandItem();
        for (ItemStack s : j.getInventory().items)
            if (s.is(Movil.MOVIL)) return s;
        return ItemStack.EMPTY;
    }

    public static void registrar() {
        MovilItem.abrirEnCliente = MovilCliente::abrir;
        // la carcasa (la capa 0 del modelo) se pinta del color del objeto
        ColorProviderRegistry.ITEM.register((pila, capa) -> capa == 0 ? MovilItem.color(pila) : -1, Movil.MOVIL);

        TECLA = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.nova3.movil", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.nova3"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (TECLA.consumeClick()) {
                if (mc.player == null || mc.screen != null) continue;
                ItemStack movil = elMovil(mc.player);
                if (!movil.isEmpty()) abrir(MovilItem.color(movil));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(MovilRed.ESTADO, (mc, conexion, buf, respuesta) -> {
            // hilo de red: se copia y se atiende en el hilo del juego
            String app = buf.readUtf(MovilRed.MAX_NOMBRE), tipo = buf.readUtf(MovilRed.MAX_NOMBRE);
            byte[] datos = new byte[buf.readableBytes()];
            buf.readBytes(datos);
            mc.execute(() -> {
                Consumer<FriendlyByteBuf> manejador = MANEJADORES.get(app + "/" + tipo);
                if (manejador != null) manejador.accept(new FriendlyByteBuf(Unpooled.wrappedBuffer(datos)));
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(() -> {
            APPS_ACTIVAS.clear();
            DATOS.clear();
            castigoHasta = 0;
        }));
        alRecibir(Movil.BASE, "castigo", b -> {
            long queda = b.readLong();
            boolean antes = castigado();
            castigoHasta = queda < 0 ? Long.MAX_VALUE : queda == 0 ? 0 : net.minecraft.Util.getMillis() + queda;
            // se lo acaban de quitar: lo que tuviera en marcha se corta antes de cerrar (si no, al cerrar se guardaría)
            if (!antes && castigado()) for (Runnable r : AL_QUITAR) r.run();
            // si estaba mirando el móvil cuando se lo quitan (o se lo devuelven), se vuelve a abrir como toca
            Minecraft mc = Minecraft.getInstance();
            if (antes != castigado() && mc.screen instanceof MovilScreen) mc.setScreen(null);
        });

        alRecibir(Movil.BASE, "apps", b -> {
            APPS_ACTIVAS.clear();
            APPS_ACTIVAS.addAll(b.readList(FriendlyByteBuf::readUtf));
        });
        alRecibir(Movil.BASE, "datos", b -> {
            String app = b.readUtf();
            CompoundTag tag = b.readNbt();
            DATOS.put(app, tag == null ? new CompoundTag() : tag);
        });
    }
}
