package com.nova3.client.movil.llamadas;

import com.mojang.blaze3d.platform.InputConstants;
import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.VistaChat;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.llamadas.Cara;
import com.nova3.movil.llamadas.EstadoLlamada;
import com.nova3.movil.llamadas.Llamada;
import com.nova3.movil.llamadas.Llamadas;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.lwjgl.glfw.GLFW;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Las llamadas en el cliente: lo que ha contado el servidor de mi llamada (el {@link #estado}), las caras de los demás,
 * la tecla para coger y colgar sin abrir el móvil, los tonos y el registro de la app Teléfono. El cliente no decide
 * nada: pide y enseña.
 */
public final class LlamadasCliente {

    private LlamadasCliente() {}

    /** Mi llamada como la ha contado el servidor, o null si no estoy en ninguna. */
    public static EstadoLlamada estado;
    /** Cuándo llegó ese estado (para que el contador avance solo). */
    private static long estadoEn;
    /** El último fin: por qué, con quién y cuándo (para enseñarlo un momento). */
    public static int finMotivo = -1;
    public static String finNombre = "";
    public static long finEn;
    /** Lo último que se sabe de la cara de cada uno de mi llamada. */
    public static final Map<UUID, Cara> CARAS = new HashMap<>();
    /** He pedido llamar y aún no ha contestado el servidor (la pantalla dice «Llamando…»). */
    public static long pedidaEn;
    public static String pedidaNombre = "";
    /** Cuántos estados y fines han llegado (para la prueba en el juego). */
    public static int estados, fines;

    /** Los glifos de la hoja que usan las llamadas. */
    public static final int G_TELEFONO = 3, G_VIDEO = 4, G_COLGAR = 5, G_MICRO = 27, G_MICRO_NO = 42, G_CAMBIAR = 33,
            G_AMPLIAR = 12, G_REDUCIR = 13, G_SALIENTE = 12, G_ENTRANTE = 13, G_PERDIDA = 14;

    public static KeyMapping TECLA;
    private static int ticsEspera;

    public static boolean activa() {
        return MovilCliente.APPS_ACTIVAS.contains(Llamadas.APP.id());
    }

    public static UUID yo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? new UUID(0L, 0L) : mc.player.getUUID();
    }

    /** Cómo estoy yo en mi llamada, o null. */
    public static EstadoLlamada.Persona mio() {
        return estado == null ? null : estado.persona(yo());
    }

    /** Si me está sonando una llamada. */
    public static boolean entrante() {
        EstadoLlamada.Persona p = mio();
        return p != null && p.estado() == Llamada.SONANDO;
    }

    /** Si estoy dentro de una llamada (hablando, o llamando y esperando a que la cojan). */
    public static boolean dentro() {
        EstadoLlamada.Persona p = mio();
        return p != null && p.estado() == Llamada.DENTRO;
    }

    /** Si alguien la ha cogido ya (está en curso). */
    public static boolean enCurso() {
        return estado != null && estado.msEnCurso() >= 0;
    }

    /** Lo que lleva la llamada (ms), contando lo que ha pasado desde el último estado. */
    public static long duracion() {
        if (!enCurso()) return 0;
        return estado.msEnCurso() + (Util.getMillis() - estadoEn);
    }

    /** Mi cámara ({@link Llamada#CAM_NO}...). */
    public static int miCamara() {
        EstadoLlamada.Persona p = mio();
        return p == null ? Llamada.CAM_NO : p.camara();
    }

    /** Las perdidas sin ver: el número sobre el icono. */
    public static int sinVer() {
        return MovilCliente.datos(Llamadas.APP.id()).getInt("sin_ver");
    }

    /** El historial, la más nueva primero. */
    public static ListTag historial() {
        CompoundTag d = MovilCliente.datos(Llamadas.APP.id());
        return d.getList("h", Tag.TAG_COMPOUND);
    }

    // ------------------------------------------------------------------ lo que se pide

    public static void accion(String accion) {
        MovilCliente.accion(Llamadas.APP.id(), accion, b -> {});
    }

    /** Llama a alguien y abre la pantalla de la llamada. */
    public static void llamar(MovilScreen movil, UUID quien, String nombre, boolean video) {
        if (estado != null) {
            movil.abrir(new VistaLlamada());
            return;
        }
        MovilCliente.accion(Llamadas.APP.id(), "llamar", b -> {
            b.writeUUID(quien);
            b.writeBoolean(video);
        });
        esperar(nombre);
        movil.abrir(new VistaLlamada());
    }

    /** Llama a un grupo y abre la pantalla de la llamada. */
    public static void llamarGrupo(MovilScreen movil, int chat, String nombre, boolean video) {
        if (estado != null) {
            movil.abrir(new VistaLlamada());
            return;
        }
        MovilCliente.accion(Llamadas.APP.id(), "llamar_grupo", b -> {
            b.writeVarInt(chat);
            b.writeBoolean(video);
        });
        esperar(nombre);
        movil.abrir(new VistaLlamada());
    }

    private static void esperar(String nombre) {
        pedidaEn = Util.getMillis();
        pedidaNombre = nombre;
        finMotivo = -1;
    }

    /** Si se acaba de pedir una llamada y el servidor aún no ha dicho nada. */
    public static boolean esperando() {
        return estado == null && pedidaEn > 0 && Util.getMillis() - pedidaEn < 5000L;
    }

    public static void coger() {
        accion("coger");
    }

    public static void colgar() {
        accion("colgar");
    }

    public static void micro(boolean silenciado) {
        MovilCliente.accion(Llamadas.APP.id(), "micro", b -> b.writeBoolean(silenciado));
    }

    public static void camara(int camara) {
        MovilCliente.accion(Llamadas.APP.id(), "camara", b -> b.writeVarInt(camara));
    }

    /** La tecla de coger y colgar: si me suena, la coge (con Mayús, la rechaza); si estoy en una, cuelgo. @return si ha hecho algo */
    public static boolean pulsarTecla() {
        if (estado == null) return false;
        if (entrante() && !Screen.hasShiftDown()) coger();
        else colgar();
        return true;
    }

    // ------------------------------------------------------------------ el registro

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Llamadas.APP, Ui.APP_LLAMAR, () -> estado != null ? new VistaLlamada() : new VistaTelefono(),
                LlamadasCliente::sinVer));
        // llamar desde un chat: el teléfono en la cabecera (entre dos, si se le puede escribir; en un grupo, siempre)
        VistaChat.registrarBotonPrivado(new VistaChat.BotonCabecera(G_TELEFONO, r -> activa() && r.activo(),
                (movil, r) -> llamar(movil, r.quien(), r.nombre(), false)));
        VistaChat.registrarBotonGrupo(new VistaChat.BotonCabecera(G_TELEFONO, r -> activa(),
                (movil, r) -> llamarGrupo(movil, r.id(), r.nombre(), false)));
        AvisoLlamada.registrar();
        VideoLlamadaCliente.registrar();

        TECLA = KeyBindingHelper.registerKeyBinding(
                new KeyMapping("key.nova3.llamada", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.nova3"));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (TECLA.consumeClick()) {
                if (mc.player != null && mc.screen == null) pulsarTecla();
            }
            tic(mc);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(LlamadasCliente::limpiar));

        String app = Llamadas.APP.id();
        MovilCliente.alRecibir(app, "estado", b -> {
            EstadoLlamada e = EstadoLlamada.leer(b);
            if (estado != null && estado.id() != e.id()) CARAS.clear();
            estado = e;
            estadoEn = Util.getMillis();
            pedidaEn = 0;
            finMotivo = -1;
            estados++;
        });
        MovilCliente.alRecibir(app, "fin", b -> {
            int motivo = b.readVarInt();
            String nombre = b.readUtf();
            boolean estaba = dentro();
            finMotivo = motivo;
            finNombre = nombre;
            finEn = Util.getMillis();
            fines++;
            estado = null;
            pedidaEn = 0;
            CARAS.clear();
            VideoLlamadaCliente.limpiar();
            if (estaba || motivo == Llamadas.FIN_OCUPADO || motivo == Llamadas.FIN_NO_DISPONIBLE || motivo == Llamadas.FIN_NO_PUEDES)

                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_COLGAR, 1.0F));
        });
        MovilCliente.alRecibir(app, "caras", b -> {
            for (Cara c : b.readList(Cara::leer)) CARAS.put(c.id(), c);
        });
        MovilCliente.alRecibir(app, "fotograma", b -> {
            UUID de = b.readUUID();
            byte[] jpeg = b.readByteArray(Llamadas.MAX_FOTOGRAMA);
            VideoLlamadaCliente.recibido(de, jpeg);
        });
    }

    /** La llamada para la que ya se ha abierto sola la pantalla (si se sale de ella, no se vuelve a abrir). */
    private static int abiertaPara = -1;

    /**
     * Cada tic: si me está sonando y tengo el móvil abierto, sale la pantalla de la llamada (como en un móvil de
     * verdad); y el tono de espera mientras llamo y nadie la ha cogido.
     */
    private static void tic(Minecraft mc) {
        if (entrante() && estado.id() != abiertaPara && mc.screen instanceof MovilScreen m && !(m.vista() instanceof VistaLlamada)) {
            abiertaPara = estado.id();
            m.abrir(new VistaLlamada());
        }
        if (estado != null && dentro() && !enCurso()) {
            if (ticsEspera-- <= 0) {
                ticsEspera = 70;
                mc.getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_ESPERA, 1.0F));
            }
        } else ticsEspera = 0;
    }

    /** Si la vista que se ve en el móvil es la de la llamada. */
    public static boolean viendoLlamada() {
        return Minecraft.getInstance().screen instanceof MovilScreen m && m.vista() instanceof VistaLlamada;
    }

    static Vista vistaActual() {
        return Minecraft.getInstance().screen instanceof MovilScreen m ? m.vista() : null;
    }

    private static void limpiar() {
        estado = null;
        finMotivo = -1;
        pedidaEn = 0;
        CARAS.clear();
        VideoLlamadaCliente.limpiar();
    }
}
