package com.nova3.client.admin.moderar;

import com.nova3.admin.moderar.Moderacion;
import com.nova3.banco.Movimiento;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.SeccionCliente;
import com.nova3.client.admin.SeccionesCliente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Videos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que el servidor le cuenta al panel de un admin en las secciones Moderar y Móvil: la búsqueda de jugadores, el
 * estado del elegido y lo que se ha pedido de él (inventario, historial, chats, banco, fotos, Minegram, lecturas). Todo
 * llega por páginas, cuando la vista lo pide. Aquí no se decide nada: el servidor ya ha comprobado los permisos.
 */
public final class ModeracionCliente {

    private ModeracionCliente() {}

    public record Jugador(UUID id, String nombre, boolean conectado, int marcas) {}

    /**
     * Lo que se sabe del elegido. Los castigos, como hora de este cliente ({@link Util#getMillis}) hasta la que duran:
     * 0 si no hay, {@link Long#MAX_VALUE} si es hasta que se quite.
     */
    /** Cómo está el elegido; {@code ...PorOp}: si ese castigo lo puso un op (entonces solo un op lo quita). */
    public record Estado(UUID id, String nombre, boolean conectado, boolean op, boolean congelado, long silencioHasta, long sinMovilHasta,
                         boolean congeladoPorOp, boolean silencioPorOp, boolean sinMovilPorOp) {}

    public record Linea(long n, long cuando, String autor, String tipo, String objetivo, String detalle) {}

    public record Objeto(int zona, int hueco, String id, Item item, int cuantos, String nombre) {}

    public record ChatDe(int id, boolean grupo, String nombre, int miembros, int mensajes, long ultimo) {}

    /** Una publicación de Minegram; {@code duracion}: si es un vídeo, lo que dura (ms), y si no, 0. */
    public record Publicacion(long n, String foto, int duracion, String pie, long cuando, int megusta, int comentarios) {}

    public record Comentario(long publicacion, long n, String texto, long cuando) {}

    /**
     * Una llamada del historial de alguien: con quién (o qué grupo), de qué tipo ({@code Llamadas.PERDIDA}, {@code HECHA}
     * o {@code RECIBIDA}), si era videollamada, cuándo y cuánto duró (ms).
     */
    public record LlamadaDe(String nombre, boolean grupo, int tipo, boolean video, long cuando, long ms) {}

    /** Sube cada vez que llega algo: las vistas lo miran para saber si tienen que rehacerse. */
    public static int version;

    public static String filtro = "";
    public static int jugadoresTotal;
    public static final List<Jugador> JUGADORES = new ArrayList<>();
    public static Estado estado;

    public static UUID inventarioDe;
    public static boolean inventarioPuede;
    public static final List<Objeto> OBJETOS = new ArrayList<>();

    public static UUID historialDe;
    public static boolean historialMas;
    public static final List<Linea> HISTORIAL = new ArrayList<>();

    public static UUID chatsDe;
    public static int chatsTotal;
    public static final List<ChatDe> CHATS = new ArrayList<>();
    public static int mensajesChat = -1;
    /**
     * El último chat (y de quién) que ha pedido la vista: lo que llegue de otro (una respuesta tardía de uno que ya se ha
     * dejado) se tira. Lo pone {@link VistaMoviles#leer}.
     */
    public static int chatPedido = -1;
    public static UUID chatPedidoDe;
    public static boolean mensajesMas;
    /** Los mensajes del chat que se lee, del más viejo al más nuevo. */
    public static final List<Mensaje> MENSAJES = new ArrayList<>();

    public static UUID bancoDe;
    public static boolean bancoCerrado, bancoMas;
    public static long saldo;
    public static final List<Movimiento> MOVIMIENTOS = new ArrayList<>();

    public static UUID fotosDe;
    public static boolean fotosMas;
    public static int fotosTotal;
    public static final List<FotoInfo> FOTOS = new ArrayList<>();

    public static UUID publicacionesDe;
    public static boolean publicacionesMas;
    public static final List<Publicacion> PUBLICACIONES = new ArrayList<>();

    public static UUID comentariosDe;
    public static int comentariosTotal;
    public static final List<Comentario> COMENTARIOS = new ArrayList<>();

    public static UUID llamadasDe;
    public static int llamadasTotal;
    public static final List<LlamadaDe> LLAMADAS = new ArrayList<>();

    public static boolean lecturasMas;
    public static final List<Linea> LECTURAS = new ArrayList<>();

    /** El último aviso del servidor (una clave de idioma) y cuándo llegó. */
    public static String aviso = "";
    public static long avisoCuando;

    /** Las fotos que este panel ha visto nombrar: solo esas se piden por el panel (las demás, por el móvil, como siempre). */
    private static final Set<String> FOTOS_PANEL = new HashSet<>();
    /** De esas, las que son vídeos, con lo que duran (ms). */
    private static final java.util.Map<String, Integer> VIDEOS_PANEL = new java.util.HashMap<>();

    /** Si ese id es de un vídeo que este panel ha visto nombrar (en la galería, un chat o una publicación). */
    public static boolean esVideo(String id) {
        return VIDEOS_PANEL.containsKey(id);
    }

    /** Lo que dura ese vídeo (ms), o 0 si no es un vídeo que se conozca. */
    public static int duracion(String id) {
        return VIDEOS_PANEL.getOrDefault(id, 0);
    }

    /**
     * Pide por el panel algo de una foto que el panel está mirando ({@code m:}, {@code f:} o {@code v:}): es el pedidor
     * que se pone en {@link FotosCliente#pedirAparte}. El vídeo se pide con {@code ver_video} (y queda apuntado).
     */
    static boolean pedirPorElPanel(String id, String tipo) {
        if (!FOTOS_PANEL.contains(id) || !PanelCliente.SECCIONES.contains(Moderacion.MOVILES)) return false;
        if (tipo.equals(Videos.CLAVE)) PanelCliente.accion(Moderacion.MOVILES, "ver_video", b -> b.writeUtf(id, Fotos.LARGO_ID));
        else PanelCliente.accion(Moderacion.MOVILES, "pedir_foto", b -> {
            b.writeUtf(id, Fotos.LARGO_ID);
            b.writeBoolean(tipo.equals("f:"));
        });
        return true;
    }

    public static void registrar() {
        SeccionesCliente.registrar(new SeccionCliente(Moderacion.SECCION_MODERAR, VistaModerar::new));
        SeccionesCliente.registrar(new SeccionCliente(Moderacion.SECCION_MOVILES, VistaMoviles::new));
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(ModeracionCliente::olvidar));

        // las fotos y vídeos que se miran desde el panel se piden por el panel: llegan a la misma caché que las del móvil
        FotosCliente.pedirAparte = ModeracionCliente::pedirPorElPanel;

        for (String s : new String[]{Moderacion.MODERAR, Moderacion.MOVILES}) {
            PanelCliente.alRecibir(s, "jugadores", b -> {
                String f = b.readUtf();
                int pagina = b.readVarInt();
                jugadoresTotal = b.readVarInt();
                if (pagina == 0 || !f.equals(filtro)) JUGADORES.clear();
                filtro = f;
                int n = b.readVarInt();
                for (int i = 0; i < n; i++) JUGADORES.add(new Jugador(b.readUUID(), b.readUtf(), b.readBoolean(), b.readVarInt()));
                version++;
            });
            PanelCliente.alRecibir(s, "estado", b -> {
                UUID id = b.readUUID();
                String nombre = b.readUtf();
                boolean conectado = b.readBoolean(), op = b.readBoolean(), congelado = b.readBoolean();
                long silencio = hasta(b.readLong()), movil = hasta(b.readLong());
                estado = new Estado(id, nombre, conectado, op, congelado, silencio, movil, b.readBoolean(), b.readBoolean(), b.readBoolean());
                version++;
            });
            PanelCliente.alRecibir(s, "aviso", b -> {
                aviso = b.readUtf();
                avisoCuando = Util.getMillis();
                version++;
            });
        }
        String m = Moderacion.MODERAR, v = Moderacion.MOVILES;
        PanelCliente.alRecibir(m, "inventario", b -> {
            inventarioDe = b.readUUID();
            inventarioPuede = b.readBoolean();
            OBJETOS.clear();
            if (inventarioPuede) {
                int n = b.readVarInt();
                for (int i = 0; i < n; i++) {
                    int zona = b.readVarInt(), hueco = b.readVarInt();
                    String id = b.readUtf();
                    int cuantos = b.readVarInt();
                    String nombre = b.readUtf();
                    ResourceLocation rl = ResourceLocation.tryParse(id);
                    OBJETOS.add(new Objeto(zona, hueco, id, rl == null ? null : BuiltInRegistries.ITEM.get(rl), cuantos, nombre));
                }
            }
            version++;
        });
        PanelCliente.alRecibir(m, "historial", b -> {
            historialDe = b.readUUID();
            if (b.readBoolean()) HISTORIAL.clear();
            historialMas = b.readBoolean();
            HISTORIAL.addAll(b.readList(ModeracionCliente::linea));
            version++;
        });
        PanelCliente.alRecibir(v, "chats", b -> {
            chatsDe = b.readUUID();
            if (b.readVarInt() == 0) CHATS.clear();
            chatsTotal = b.readVarInt();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++)
                CHATS.add(new ChatDe(b.readVarInt(), b.readBoolean(), b.readUtf(), b.readVarInt(), b.readVarInt(), b.readLong()));
            version++;
        });
        PanelCliente.alRecibir(v, "mensajes", b -> {
            UUID de = b.readUUID();
            int chat = b.readVarInt();
            // llega tarde, de un chat que ya no se está leyendo
            if (chat != chatPedido || !de.equals(chatPedidoDe)) return;
            boolean primera = b.readBoolean();
            if (primera || chat != mensajesChat) MENSAJES.clear();
            mensajesChat = chat;
            mensajesMas = b.readBoolean();
            List<Mensaje> pagina = b.readList(Mensaje::leer);
            for (Mensaje x : pagina)
                if ("foto".equals(x.tipoAdjunto())) {
                    String id = x.adjunto().getString("id");
                    FOTOS_PANEL.add(id);
                    if (x.adjunto().getInt("duracion") > 0) VIDEOS_PANEL.put(id, x.adjunto().getInt("duracion"));
                }
            MENSAJES.addAll(0, pagina);
            version++;
        });
        PanelCliente.alRecibir(v, "banco", b -> {
            bancoDe = b.readUUID();
            bancoCerrado = b.readBoolean();
            saldo = b.readLong();
            if (b.readBoolean()) MOVIMIENTOS.clear();
            bancoMas = b.readBoolean();
            MOVIMIENTOS.addAll(b.readList(Movimiento::leer));
            version++;
        });
        PanelCliente.alRecibir(v, "fotos", b -> {
            fotosDe = b.readUUID();
            if (b.readBoolean()) FOTOS.clear();
            fotosMas = b.readBoolean();
            fotosTotal = b.readVarInt();
            List<FotoInfo> pagina = b.readList(FotoInfo::leer);
            for (FotoInfo f : pagina) {
                FOTOS_PANEL.add(f.id());
                if (f.video()) VIDEOS_PANEL.put(f.id(), f.duracion());
            }
            FOTOS.addAll(pagina);
            version++;
        });
        PanelCliente.alRecibir(v, "foto_borrada", b -> {
            String id = b.readUtf(Fotos.LARGO_ID);
            FOTOS.removeIf(f -> f.id().equals(id));
            PUBLICACIONES.removeIf(p -> p.foto().equals(id));
            // en el chat que se está leyendo, lo mismo que ha hecho el servidor: el mensaje que solo la llevaba se va y
            // el que además tenía texto se queda con el texto
            for (java.util.ListIterator<Mensaje> it = MENSAJES.listIterator(); it.hasNext(); ) {
                Mensaje x = it.next();
                if (!"foto".equals(x.tipoAdjunto()) || !id.equals(x.adjunto().getString("id"))) continue;
                if (x.texto().isEmpty()) it.remove();
                else it.set(new Mensaje(x.n(), x.autor(), x.nombre(), x.texto(), x.cuando(), null, x.otros()));
            }
            version++;
        });
        PanelCliente.alRecibir(v, "publicaciones", b -> {
            publicacionesDe = b.readUUID();
            if (b.readBoolean()) PUBLICACIONES.clear();
            publicacionesMas = b.readBoolean();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                Publicacion p = new Publicacion(b.readVarLong(), b.readUtf(Fotos.LARGO_ID), b.readVarInt(), b.readUtf(), b.readLong(), b.readVarInt(), b.readVarInt());
                FOTOS_PANEL.add(p.foto());
                if (p.duracion() > 0) VIDEOS_PANEL.put(p.foto(), p.duracion());
                PUBLICACIONES.add(p);
            }
            version++;
        });
        PanelCliente.alRecibir(v, "publicacion_borrada", b -> {
            long n = b.readVarLong();
            PUBLICACIONES.removeIf(p -> p.n() == n);
            COMENTARIOS.removeIf(c -> c.publicacion() == n);
            version++;
        });
        PanelCliente.alRecibir(v, "comentarios", b -> {
            comentariosDe = b.readUUID();
            if (b.readVarInt() == 0) COMENTARIOS.clear();
            comentariosTotal = b.readVarInt();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) COMENTARIOS.add(new Comentario(b.readVarLong(), b.readVarLong(), b.readUtf(), b.readLong()));
            version++;
        });
        PanelCliente.alRecibir(v, "comentario_borrado", b -> {
            long n = b.readVarLong(), cn = b.readVarLong();
            if (COMENTARIOS.removeIf(c -> c.publicacion() == n && c.n() == cn)) comentariosTotal--;
            version++;
        });
        PanelCliente.alRecibir(v, "llamadas", b -> {
            UUID de = b.readUUID();
            int desde = b.readVarInt();
            if (desde == 0 || !de.equals(llamadasDe)) LLAMADAS.clear();
            llamadasDe = de;
            llamadasTotal = b.readVarInt();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++)
                LLAMADAS.add(new LlamadaDe(b.readUtf(), b.readBoolean(), b.readByte(), b.readBoolean(), b.readLong(), b.readLong()));
            version++;
        });
        PanelCliente.alRecibir(v, "lecturas", b -> {
            if (b.readBoolean()) LECTURAS.clear();
            lecturasMas = b.readBoolean();
            LECTURAS.addAll(b.readList(ModeracionCliente::linea));
            version++;
        });
    }

    private static Linea linea(FriendlyByteBuf b) {
        return new Linea(b.readLong(), b.readLong(), b.readUtf(), b.readUtf(), b.readUtf(), b.readUtf());
    }

    /** Lo que queda de un castigo (ms; 0 nada; -1 siempre), como hora de este cliente. */
    private static long hasta(long queda) {
        return queda < 0 ? Long.MAX_VALUE : queda == 0 ? 0 : Util.getMillis() + queda;
    }

    /** Si el aviso del servidor es reciente (se enseña unos segundos). */
    public static boolean hayAviso() {
        return !aviso.isEmpty() && Util.getMillis() - avisoCuando < 4000L;
    }

    // ------------------------------------------------------------------ lo que se pide

    public static void accion(String seccion, String accion, java.util.function.Consumer<FriendlyByteBuf> escribir) {
        PanelCliente.accion(seccion, accion, escribir);
    }

    public static void pedirJugadores(String seccion, String texto, int pagina) {
        String t = texto.length() > Moderacion.MAX_BUSCAR ? texto.substring(0, Moderacion.MAX_BUSCAR) : texto;
        accion(seccion, "pedir_jugadores", b -> {
            b.writeUtf(t);
            b.writeVarInt(pagina);
        });
    }

    public static void pedirEstado(String seccion, UUID id) {
        accion(seccion, "pedir_estado", b -> b.writeUUID(id));
    }

    private static void olvidar() {
        JUGADORES.clear();
        estado = null;
        OBJETOS.clear();
        HISTORIAL.clear();
        CHATS.clear();
        MENSAJES.clear();
        MOVIMIENTOS.clear();
        FOTOS.clear();
        PUBLICACIONES.clear();
        COMENTARIOS.clear();
        LECTURAS.clear();
        LLAMADAS.clear();
        FOTOS_PANEL.clear();
        VIDEOS_PANEL.clear();
        filtro = aviso = "";
        inventarioDe = historialDe = chatsDe = bancoDe = fotosDe = publicacionesDe = comentariosDe = llamadasDe = null;

        mensajesChat = chatPedido = -1;
        chatPedidoDe = null;
        version++;
    }
}
