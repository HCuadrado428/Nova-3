package com.nova3.client.admin;

import com.mojang.blaze3d.platform.InputConstants;
import com.nova3.admin.Creativo;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.Item;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * El panel de admins en el cliente: lo que el servidor le ha contado (qué secciones puede usar, los rangos, quién
 * está conectado), la tecla para abrirlo y la mensajería con el servidor. Lo que se ve está en {@link PanelScreen} y en
 * la vista de cada sección.
 *
 * <p>Aquí no se decide ningún permiso: si el servidor no ha mandado secciones, la tecla no hace nada; y aunque un
 * cliente trucado abriera el panel, el servidor no le atendería ninguna acción.
 */
public final class PanelCliente {

    private PanelCliente() {}

    /** Un jugador conectado, para la sección Jugadores: quién es y el id de su rango ("" si no tiene). */
    public record Conectado(UUID id, String nombre, String rango) {}

    /** Las secciones que el servidor deja usar a este jugador. */
    public static final List<String> SECCIONES = new ArrayList<>();
    /** Los rangos que hay y quién está conectado (solo le llegan a quien gestiona rangos). */
    public static final List<Rango> RANGOS = new ArrayList<>();
    public static final List<Conectado> JUGADORES = new ArrayList<>();
    /** Sube cada vez que el servidor manda rangos o jugadores: las vistas lo miran para saber si algo ha cambiado. */
    public static int version;
    /** Sube cada vez que llega algo que se pidió de un rango en concreto (su creativo, quién lo tiene). */
    public static int versionDetalle;

    /**
     * Lo que se sabe de cada rango sin pedirlo: cuántos lo tienen y un resumen de su límite del creativo. La {@code
     * firma} cambia cuando cambia el límite: sirve para saber si la lista que se pidió sigue al día.
     */
    public record Resumen(int miembros, boolean limitado, int pestanas, int objetos, int firma) {}

    public static final Map<String, Resumen> RESUMEN = new HashMap<>();
    private static final Resumen SIN_RESUMEN = new Resumen(0, false, 0, 0, 0);

    /** El límite del creativo de un rango, tal como lo ha mandado el servidor al pedirlo ({@link #pedirCreativo}). */
    public record CreativoDeRango(String rango, boolean limitado, int firma, Set<String> pestanas, Set<Item> objetos) {}

    /** El último que ha llegado, o null. */
    public static CreativoDeRango creativo;

    /** Lo que contestó el servidor al guardar el creativo de un rango: el motivo por el que no ("" si se guardó). */
    public record CreativoGuardado(String rango, String motivo) {}

    /** Lo último que contestó el servidor al guardar un límite del creativo, o null si no ha contestado desde que se pidió. */
    public static CreativoGuardado creativoGuardado;

    /** Alguien que tiene un rango, esté conectado o no. */
    public record Miembro(UUID id, String nombre, boolean conectado) {}

    /** De qué rango son los miembros que hay en {@link #MIEMBROS}, cuántos tiene en total y cuántas páginas han llegado. */
    public static String miembrosDe = "";
    public static int miembrosTotal, miembrosPaginas;
    public static final List<Miembro> MIEMBROS = new ArrayList<>();

    private static final Map<String, Consumer<FriendlyByteBuf>> MANEJADORES = new HashMap<>();

    public static KeyMapping TECLA;

    /** Pide al servidor una acción de una sección. */
    public static void accion(String seccion, String accion, Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf buf = PacketByteBufs.create();
        buf.writeUtf(seccion, PanelRed.MAX_NOMBRE);
        buf.writeUtf(accion, PanelRed.MAX_NOMBRE);
        escribir.accept(buf);
        ClientPlayNetworking.send(PanelRed.ACCION, buf);
    }

    /** Lo que hace el cliente cuando el servidor le manda eso de esa sección. Se ejecuta en el hilo del juego. */
    public static void alRecibir(String seccion, String tipo, Consumer<FriendlyByteBuf> manejador) {
        MANEJADORES.put(seccion + "/" + tipo, manejador);
    }

    /** El resumen de ese rango (si no ha llegado, uno vacío). */
    public static Resumen resumen(String rango) {
        return RESUMEN.getOrDefault(rango, SIN_RESUMEN);
    }

    /** Pide al servidor la lista entera de lo que ese rango puede coger en creativo. */
    public static void pedirCreativo(String rango) {
        accion(Panel.RANGOS, "pedir_creativo", b -> b.writeUtf(rango));
    }

    /** Pide al servidor una página de quién tiene ese rango (la 0 empieza la lista de nuevo). */
    public static void pedirMiembros(String rango, int pagina) {
        accion(Panel.RANGOS, "pedir_miembros", b -> {
            b.writeUtf(rango);
            b.writeVarInt(pagina);
        });
    }

    /** El rango con ese id, o null. */
    public static Rango rango(String id) {
        for (Rango r : RANGOS)
            if (r.id().equals(id)) return r;
        return null;
    }

    /** Abre el panel, si este jugador tiene alguna sección. @return si se ha abierto */
    public static boolean abrir() {
        if (SeccionesCliente.disponibles().isEmpty()) return false;
        Minecraft.getInstance().setScreen(new PanelScreen());
        return true;
    }

    /** Abre el panel directamente en esa sección. */
    public static boolean abrir(String seccion) {
        if (!abrir()) return false;
        return ((PanelScreen) Minecraft.getInstance().screen).ir(seccion);
    }

    /** El nombre de ese jugador conectado, o null si este cliente no lo tiene en su lista. */
    public static String nombreDe(UUID id) {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        PlayerInfo info = c == null ? null : c.getPlayerInfo(id);
        return info == null ? null : info.getProfile().getName();
    }

    /** Esos nombres de jugadores sin los de quienes están en vanish, si este jugador no puede verlos. */
    public static Collection<String> nombresSinVanish(Collection<String> nombres) {
        if (Etiquetas.clienteVeVanish || Etiquetas.CLIENTE_VANISH.isEmpty()) return nombres;
        Set<String> ocultos = new HashSet<>();
        for (UUID id : Etiquetas.CLIENTE_VANISH) {
            String nombre = nombreDe(id);
            if (nombre != null) ocultos.add(nombre);
        }
        if (ocultos.isEmpty()) return nombres;
        List<String> l = new ArrayList<>(nombres);
        l.removeAll(ocultos);
        return l;
    }

    /** Esos jugadores sin los que están en vanish, si este jugador no puede verlos. */
    public static Collection<UUID> idsSinVanish(Collection<UUID> ids) {
        if (Etiquetas.clienteVeVanish || Etiquetas.CLIENTE_VANISH.isEmpty()) return ids;
        List<UUID> l = new ArrayList<>(ids);
        l.removeAll(Etiquetas.CLIENTE_VANISH);
        return l;
    }

    private static void olvidarTodo() {
        SECCIONES.clear();
        RANGOS.clear();
        JUGADORES.clear();
        RESUMEN.clear();
        creativo = null;
        miembrosDe = "";
        miembrosTotal = miembrosPaginas = 0;
        MIEMBROS.clear();
        CreativoCliente.poner(null);
        version++;
        Etiquetas.CLIENTE.clear();
        Etiquetas.CLIENTE_VANISH.clear();
        Etiquetas.clienteVeVanish = false;
    }

    public static void registrar() {
        TECLA = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.nova3.panel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.nova3"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (TECLA.consumeClick()) {
                // sin secciones no hay panel: la tecla no hace nada
                if (mc.player != null && mc.screen == null) abrir();
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(PanelRed.ESTADO, (mc, conexion, buf, respuesta) -> {
            // hilo de red: se copia y se atiende en el hilo del juego
            String seccion = buf.readUtf(PanelRed.MAX_NOMBRE), tipo = buf.readUtf(PanelRed.MAX_NOMBRE);
            byte[] datos = new byte[buf.readableBytes()];
            buf.readBytes(datos);
            mc.execute(() -> {
                Consumer<FriendlyByteBuf> manejador = MANEJADORES.get(seccion + "/" + tipo);
                if (manejador != null) manejador.accept(new FriendlyByteBuf(Unpooled.wrappedBuffer(datos)));
            });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(PanelCliente::olvidarTodo));

        registrarRangos();
        MapasCliente.registrar();
        alRecibir(Panel.BASE, "secciones", b -> {
            SECCIONES.clear();
            SECCIONES.addAll(b.readList(FriendlyByteBuf::readUtf));
        });
        alRecibir(Panel.BASE, "etiquetas", b -> {
            Map<UUID, Etiquetas.Etiqueta> nuevas = new HashMap<>();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                UUID id = b.readUUID();
                String texto = b.readUtf();
                nuevas.put(id, new Etiquetas.Etiqueta(texto, b.readByte()));
            }
            Etiquetas.CLIENTE.keySet().retainAll(nuevas.keySet());
            Etiquetas.CLIENTE.putAll(nuevas);
        });
        alRecibir(Panel.BASE, "vanish", b -> {
            Etiquetas.clienteVeVanish = b.readBoolean();
            List<UUID> quienes = b.readList(FriendlyByteBuf::readUUID);
            Etiquetas.CLIENTE_VANISH.retainAll(quienes);
            Etiquetas.CLIENTE_VANISH.addAll(quienes);
        });
        alRecibir(Panel.BASE, "datos", b -> {
            RANGOS.clear();
            RESUMEN.clear();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                String id = b.readUtf(), nombre = b.readUtf(), etiqueta = b.readUtf();
                int color = b.readByte();
                RANGOS.add(new Rango(id, nombre, etiqueta, color, Set.copyOf(b.readList(FriendlyByteBuf::readUtf))));
                int miembros = b.readVarInt();
                boolean limitado = b.readBoolean();
                int pestanas = b.readVarInt(), objetos = b.readVarInt();
                RESUMEN.put(id, new Resumen(miembros, limitado, pestanas, objetos, b.readInt()));
            }
            JUGADORES.clear();
            n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                UUID id = b.readUUID();
                String nombre = b.readUtf();
                JUGADORES.add(new Conectado(id, nombre, b.readUtf()));
            }
            version++;
        });
    }

    private static void registrarRangos() {
        // lo que este jugador puede coger en creativo (para que su pantalla del creativo no le enseñe lo demás)
        alRecibir(Panel.BASE, "creativo", b -> CreativoCliente.poner(b.readBoolean() ? Creativo.objetos(b.readLongArray()) : null));
        alRecibir(Panel.RANGOS, "creativo", b -> {
            String rango = b.readUtf();
            if (!b.readBoolean()) creativo = new CreativoDeRango(rango, false, 0, Set.of(), Set.of());
            else {
                int firma = b.readInt();
                Set<String> pestanas = new LinkedHashSet<>(b.readList(FriendlyByteBuf::readUtf));
                creativo = new CreativoDeRango(rango, true, firma, pestanas, Creativo.objetos(b.readLongArray()));
            }
            versionDetalle++;
        });
        alRecibir(Panel.RANGOS, "creativo_guardado", b -> {
            creativoGuardado = new CreativoGuardado(b.readUtf(), b.readUtf());
            versionDetalle++;
        });
        alRecibir(Panel.RANGOS, "miembros", b -> {
            String rango = b.readUtf();
            int pagina = b.readVarInt(), total = b.readVarInt();
            if (pagina == 0 || !rango.equals(miembrosDe)) MIEMBROS.clear();
            miembrosDe = rango;
            miembrosTotal = total;
            miembrosPaginas = pagina + 1;
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                UUID id = b.readUUID();
                String nombre = b.readUtf();
                MIEMBROS.add(new Miembro(id, nombre, b.readBoolean()));
            }
            versionDetalle++;
        });
    }

    /** Si este jugador está en vanish (lo sabe porque, pudiendo usarlo, el servidor le manda la lista entera). */
    public static boolean yoEnVanish() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && Etiquetas.clienteVeVanish && Etiquetas.CLIENTE_VANISH.contains(mc.player.getUUID());
    }
}
