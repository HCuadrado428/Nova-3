package com.nova3.client.movil.chats;

import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Contacto;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.chats.Resumen;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * La agenda y los chats en el cliente: lo que el servidor ha ido contando (la lista de chats, los mensajes de los
 * chats que se han abierto, la agenda) y el registro de las dos apps. El cliente no decide nada: pide y enseña.
 */
public final class ChatsCliente {

    private ChatsCliente() {}

    /** Los mensajes que se tienen de un chat (los que se han ido pidiendo por páginas y los que han llegado después). */
    public static final class Conversacion {
        public final TreeMap<Long, Mensaje> mensajes = new TreeMap<>();
        /** Si en el servidor quedan mensajes anteriores al primero que se tiene. */
        public boolean hayMas;
        /** Si ya ha llegado alguna página. */
        public boolean recibida;
    }

    /** Mis chats, por su número. */
    public static final Map<Integer, Resumen> CHATS = new HashMap<>();
    private static final Map<Integer, Conversacion> CONVERSACIONES = new HashMap<>();

    /** La última agenda que ha mandado el servidor. */
    public static List<Contacto> agenda = List.of();
    public static boolean agendaRecibida;

    /** La gente del último grupo por el que se ha preguntado. */
    public static int miembrosDe = -1;
    public static UUID creador;
    public static List<Contacto> miembros = List.of();

    /** Los límites del servidor (llegan al entrar). */
    public static int maxLargo = 256, maxGente = 16;

    /** El chat que el servidor acaba de decir que se abra (al tocar un contacto o crear un grupo), o -1. */
    public static int porAbrir = -1;

    public static Conversacion conversacion(int chat) {
        return CONVERSACIONES.computeIfAbsent(chat, c -> new Conversacion());
    }

    /** Mensajes sin leer entre todos los chats: el número que sale sobre el icono. */
    public static int sinLeer() {
        int n = 0;
        for (Resumen r : CHATS.values()) n += r.sinLeer();
        return n;
    }

    public static UUID yo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? new UUID(0L, 0L) : mc.player.getUUID();
    }

    public static boolean chatsActivos() {
        return MovilCliente.APPS_ACTIVAS.contains(Chats.APP.id());
    }

    /** Pide la agenda al servidor (por la app que esté activa). */
    public static void pedirAgenda() {
        if (MovilCliente.APPS_ACTIVAS.contains(Agenda.APP.id())) MovilCliente.accion(Agenda.APP.id(), "pedir", b -> {});
        else if (chatsActivos()) MovilCliente.accion(Chats.APP.id(), "agenda", b -> {});
    }

    public static void pedir(String accion, int chat) {
        MovilCliente.accion(Chats.APP.id(), accion, b -> b.writeVarInt(chat));
    }

    public static void pedir(String accion, int chat, UUID quien) {
        MovilCliente.accion(Chats.APP.id(), accion, b -> {
            b.writeVarInt(chat);
            b.writeUUID(quien);
        });
    }

    public static void pedirPagina(int chat, long antesDe) {
        MovilCliente.accion(Chats.APP.id(), "pagina", b -> {
            b.writeVarInt(chat);
            b.writeLong(antesDe);
        });
    }

    /** Si ahora mismo se está viendo ese chat en la pantalla del móvil. */
    private static boolean viendo(int chat) {
        return Minecraft.getInstance().screen instanceof MovilScreen m && m.vista() instanceof VistaChat v && v.chat == chat;
    }

    private static void limpiar() {
        CHATS.clear();
        CONVERSACIONES.clear();
        agenda = List.of();
        agendaRecibida = false;
        miembrosDe = -1;
        miembros = List.of();
        porAbrir = -1;
    }

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Chats.APP, Ui.APP_CHATS, VistaChats::new, ChatsCliente::sinLeer));
        AppsCliente.registrar(new AppCliente(Agenda.APP, Ui.APP_AGENDA, () -> new VistaAgenda(VistaAgenda.Modo.AGENDA, -1)));
        AvisoChat.registrar();
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(ChatsCliente::limpiar));

        String app = Chats.APP.id();
        MovilCliente.alRecibir(Agenda.APP.id(), "lista", b -> {
            agenda = b.readList(Contacto::leer);
            agendaRecibida = true;
        });
        MovilCliente.alRecibir(app, "lista", b -> {
            if (b.readBoolean()) {
                CHATS.clear();
                CONVERSACIONES.clear();
            }
            maxLargo = b.readVarInt();
            maxGente = b.readVarInt();
            for (Resumen r : b.readList(Resumen::leer)) CHATS.put(r.id(), r);
        });
        MovilCliente.alRecibir(app, "chat", b -> {
            Resumen r = Resumen.leer(b);
            CHATS.put(r.id(), r);
        });
        MovilCliente.alRecibir(app, "abierto", b -> {
            Resumen r = Resumen.leer(b);
            CHATS.put(r.id(), r);
            porAbrir = r.id();
        });
        MovilCliente.alRecibir(app, "fuera", b -> {
            int chat = b.readVarInt();
            CHATS.remove(chat);
            CONVERSACIONES.remove(chat);
        });
        MovilCliente.alRecibir(app, "mensajes", b -> {
            int chat = b.readVarInt();
            boolean hayMas = b.readBoolean();
            List<Mensaje> pagina = b.readList(Mensaje::leer);
            Conversacion c = conversacion(chat);
            for (Mensaje m : pagina) c.mensajes.put(m.n(), m);
            c.recibida = true;
            // lo de "quedan más" solo vale si esta página es la más vieja que se tiene
            if (pagina.isEmpty() || c.mensajes.firstKey() >= pagina.get(0).n()) c.hayMas = hayMas;
        });
        MovilCliente.alRecibir(app, "mensaje", b -> {
            int chat = b.readVarInt();
            Mensaje m = Mensaje.leer(b);
            boolean avisar = b.readBoolean();
            Conversacion c = CONVERSACIONES.get(chat);
            if (c != null && c.recibida) c.mensajes.put(m.n(), m);
            if (!avisar || viendo(chat)) return;
            Resumen r = CHATS.get(chat);
            boolean grupo = r != null && r.grupo();
            String texto = m.texto().isEmpty() && m.tipoAdjunto().equals(com.nova3.movil.fotos.Fotos.TIPO)
                    ? net.minecraft.client.resources.language.I18n.get(m.adjunto().getInt("duracion") > 0 ? "movil.nova3.fotos.video" : "movil.nova3.fotos.foto")
                    : m.texto();
            AvisoChat.mostrar(grupo ? r.nombre() : m.nombre(), grupo ? m.nombre() + ": " + texto : texto);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_MENSAJE, 1.0F));
        });
        // un admin ha borrado la foto (o el vídeo) que llevaba ese mensaje: se va del chat abierto
        MovilCliente.alRecibir(app, "quitado", b -> {
            int chat = b.readVarInt();
            long n = b.readLong();
            Conversacion c = CONVERSACIONES.get(chat);
            if (c != null) c.mensajes.remove(n);
        });
        MovilCliente.alRecibir(app, "miembros", b -> {
            miembrosDe = b.readVarInt();
            creador = b.readUUID();
            miembros = new ArrayList<>(b.readList(Contacto::leer));
        });
    }
}
