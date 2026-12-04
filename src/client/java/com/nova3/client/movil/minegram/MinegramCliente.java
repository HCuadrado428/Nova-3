package com.nova3.client.movil.minegram;

import com.nova3.client.movil.AppCliente;
import com.nova3.client.movil.AppsCliente;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.chats.AvisoChat;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.minegram.Info;
import com.nova3.movil.minegram.Minegram;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Comparator;

/**
 * Minegram en el cliente: lo que el servidor ha ido contando (las páginas del inicio, perfiles, comentarios, avisos,
 * la búsqueda) y el registro de la app. Las publicaciones se guardan una vez por su número ({@link #PUBS}) y las
 * listas solo guardan números: así un me gusta se ve igual en el inicio, en el perfil y en la publicación abierta.
 */
public final class MinegramCliente {

    private MinegramCliente() {}

    /** Una lista por páginas (del más nuevo al más viejo): los números que se tienen y si quedan más. */
    public static final class Paginas {
        public final TreeMap<Long, Long> numeros = new TreeMap<>(Comparator.reverseOrder());
        public boolean hayMas, recibida, pidiendo;
        long pedidaEn;

        void poner(boolean primera, boolean mas, List<Long> ns) {
            if (primera) numeros.clear();
            for (long n : ns) numeros.put(n, n);
            if (primera || ns.isEmpty() || numeros.lastKey() >= ns.get(ns.size() - 1)) hayMas = mas;
            recibida = true;
            pidiendo = false;
        }

        /** El número más viejo que se tiene (para pedir la página siguiente). */
        public long ultimo() {
            return numeros.isEmpty() ? Long.MAX_VALUE : numeros.lastKey();
        }

        /** Si puede pedir otra página (no hay una en camino, o la que había se perdió). */
        boolean puedePedir() {
            return !pidiendo || net.minecraft.Util.getMillis() - pedidaEn > 4000;
        }

        void pedida() {
            pidiendo = true;
            pedidaEn = net.minecraft.Util.getMillis();
        }
    }

    /** Los comentarios de una publicación que se tienen. */
    public static final class Comentarios {
        public final TreeMap<Long, Info.Comentario> lista = new TreeMap<>(Comparator.reverseOrder());
        public boolean hayMas, recibida, pidiendo;
    }

    public static final Map<Long, Info.Publicacion> PUBS = new HashMap<>();
    /** Las publicaciones que el servidor ha dicho que ya no están. */
    public static final java.util.Set<Long> BORRADAS = new java.util.HashSet<>();
    public static final Paginas[] INICIO = {new Paginas(), new Paginas()};
    public static final Map<UUID, Info.Perfil> PERFILES = new HashMap<>();
    public static final java.util.Set<UUID> SIN_PERFIL = new java.util.HashSet<>();
    public static final Map<UUID, Paginas> CUADRICULAS = new HashMap<>();
    public static final Map<Long, Comentarios> COMENTARIOS = new HashMap<>();
    public static final Paginas AVISOS_PAGINAS = new Paginas();
    public static final Map<Long, Info.Aviso> AVISOS = new HashMap<>();

    /** Avisos sin ver: el número sobre el icono. */
    public static int sinVer;
    public static int maxPie = Minegram.MAX_PIE, maxComentario = Minegram.MAX_COMENTARIO, maxBio = Minegram.MAX_BIO;

    /** La última búsqueda que ha contestado el servidor. */
    public static String buscado = "";
    public static final List<Info.Persona> ENCONTRADOS = new ArrayList<>();
    public static boolean hayMasBusqueda, buscando;

    /** Cómo acabó la última publicación: el motivo («» si bien), su número, y cuántas respuestas van. */
    public static String publicadaMotivo = "";
    public static long publicadaN;
    public static int publicadas;

    public static UUID yo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? new UUID(0L, 0L) : mc.player.getUUID();
    }

    /** Mi nombre de jugador. */
    public static String miNombre() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? "?" : mc.player.getGameProfile().getName();
    }

    public static Info.Publicacion pub(long n) {
        return PUBS.get(n);
    }

    public static Paginas cuadricula(UUID quien) {
        return CUADRICULAS.computeIfAbsent(quien, u -> new Paginas());
    }

    public static Comentarios comentarios(long n) {
        return COMENTARIOS.computeIfAbsent(n, x -> new Comentarios());
    }

    private static void guardar(Info.Publicacion p) {
        PUBS.put(p.n(), p);
        BORRADAS.remove(p.n());
    }

    private static List<Long> guardar(List<Info.Publicacion> l) {
        List<Long> ns = new ArrayList<>();
        for (Info.Publicacion p : l) {
            guardar(p);
            ns.add(p.n());
        }
        return ns;
    }

    private static void olvidar(long n) {
        PUBS.remove(n);
        BORRADAS.add(n);
        for (Paginas p : INICIO) p.numeros.remove(n);
        for (Paginas p : CUADRICULAS.values()) p.numeros.remove(n);
        COMENTARIOS.remove(n);
    }

    private static void vaciar() {
        PUBS.clear();
        BORRADAS.clear();
        for (int i = 0; i < INICIO.length; i++) INICIO[i] = new Paginas();
        PERFILES.clear();
        SIN_PERFIL.clear();
        CUADRICULAS.clear();
        COMENTARIOS.clear();
        AVISOS.clear();
        AVISOS_PAGINAS.numeros.clear();
        AVISOS_PAGINAS.recibida = false;
        AVISOS_PAGINAS.hayMas = false;
        ENCONTRADOS.clear();
        buscado = "";
        sinVer = 0;
    }

    // ------------------------------------------------------------------ pedir

    private static String app() {
        return Minegram.APP.id();
    }

    public static void hola() {
        MovilCliente.accion(app(), "hola", b -> {});
    }

    public static void pedirInicio(int pestana, boolean desdeArriba) {
        Paginas p = INICIO[pestana];
        if (!desdeArriba && (!p.hayMas || !p.puedePedir())) return;
        long antes = desdeArriba ? Long.MAX_VALUE : p.ultimo();
        p.pedida();
        MovilCliente.accion(app(), "inicio", b -> {
            b.writeVarInt(pestana);
            b.writeLong(antes);
        });
    }

    public static void pedirPerfil(UUID quien) {
        MovilCliente.accion(app(), "perfil", b -> b.writeUUID(quien));
    }

    public static void pedirCuadricula(UUID quien, boolean desdeArriba) {
        Paginas p = cuadricula(quien);
        if (!desdeArriba && (!p.hayMas || !p.puedePedir())) return;
        long antes = desdeArriba ? Long.MAX_VALUE : p.ultimo();
        p.pedida();
        MovilCliente.accion(app(), "perfil_pagina", b -> {
            b.writeUUID(quien);
            b.writeLong(antes);
        });
    }

    public static void pedirComentarios(long n, boolean desdeArriba) {
        Comentarios c = comentarios(n);
        if (!desdeArriba && (!c.hayMas || c.pidiendo || c.lista.isEmpty())) return;
        long antes = desdeArriba ? Long.MAX_VALUE : c.lista.lastKey();
        c.pidiendo = true;
        MovilCliente.accion(app(), "comentarios", b -> {
            b.writeVarLong(n);
            b.writeLong(antes);
        });
    }

    public static void pedirPublicacion(long n) {
        MovilCliente.accion(app(), "ver", b -> b.writeVarLong(n));
    }

    /** Da o quita el me gusta: se ve al momento y el servidor lo confirma (o lo deshace). */
    public static void meGusta(long n, boolean dar) {
        Info.Publicacion p = PUBS.get(n);
        if (p != null) PUBS.put(n, p.conMeGusta(dar));
        MovilCliente.accion(app(), "megusta", b -> {
            b.writeVarLong(n);
            b.writeBoolean(dar);
        });
    }

    public static void comentar(long n, String texto) {
        MovilCliente.accion(app(), "comentar", b -> {
            b.writeVarLong(n);
            b.writeUtf(texto);
        });
    }

    public static void borrarComentario(long n, long cn) {
        MovilCliente.accion(app(), "borrar_comentario", b -> {
            b.writeVarLong(n);
            b.writeVarLong(cn);
        });
    }

    public static void borrar(long n) {
        MovilCliente.accion(app(), "borrar", b -> b.writeVarLong(n));
    }

    public static void publicar(String foto, String pie) {
        MovilCliente.accion(app(), "publicar", b -> {
            b.writeUtf(foto);
            b.writeUtf(pie);
        });
    }

    public static void seguir(UUID quien, boolean si) {
        MovilCliente.accion(app(), "seguir", b -> {
            b.writeUUID(quien);
            b.writeBoolean(si);
        });
    }

    public static void ponerBio(String texto) {
        MovilCliente.accion(app(), "bio", b -> b.writeUtf(texto));
    }

    public static void buscar(String texto, int desde) {
        buscando = true;
        MovilCliente.accion(app(), "buscar", b -> {
            b.writeUtf(texto);
            b.writeVarInt(desde);
        });
    }

    public static void pedirAvisos(boolean desdeArriba) {
        if (!desdeArriba && (!AVISOS_PAGINAS.hayMas || !AVISOS_PAGINAS.puedePedir())) return;
        long antes = desdeArriba ? Long.MAX_VALUE : AVISOS_PAGINAS.ultimo();
        AVISOS_PAGINAS.pedida();
        MovilCliente.accion(app(), "avisos", b -> b.writeLong(antes));
    }

    public static void vistos() {
        MovilCliente.accion(app(), "vistos", b -> {});
    }

    // ------------------------------------------------------------------ textos de los avisos

    /** «Ana», «Ana y Beto» o «Ana y 3 más». */
    public static String quienes(String nombre, String otro, int total) {
        if (total <= 1 || otro.isEmpty()) return total <= 1 ? nombre : I18n.get("movil.nova3.minegram.y_mas", nombre, total - 1);
        if (total == 2) return I18n.get("movil.nova3.minegram.y", nombre, otro);
        return I18n.get("movil.nova3.minegram.y_mas", nombre, total - 1);
    }

    /** Lo que ha pasado: «le gusta tu foto», «les gusta tu foto», «ha comentado», «te sigue»... */
    public static String que(int tipo, int total) {
        String plural = total > 1 ? "_varios" : "";
        return switch (tipo) {
            case Minegram.AVISO_MEGUSTA -> I18n.get("movil.nova3.minegram.aviso.megusta" + plural);
            case Minegram.AVISO_COMENTARIO -> I18n.get("movil.nova3.minegram.aviso.comentario" + plural);
            default -> I18n.get("movil.nova3.minegram.aviso.seguir" + plural);
        };
    }

    private static boolean viendoAvisos() {
        return Minecraft.getInstance().screen instanceof MovilScreen m && m.vista() instanceof VistaMinegram v && v.enAvisos();
    }

    // ------------------------------------------------------------------ registro

    public static void registrar() {
        AppsCliente.registrar(new AppCliente(Minegram.APP, Ui.APP_MINEGRAM, VistaMinegram::new, () -> sinVer));
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(MinegramCliente::vaciar));
        String app = app();
        MovilCliente.alRecibir(app, "hola", b -> {
            sinVer = b.readVarInt();
            maxPie = b.readVarInt();
            maxComentario = b.readVarInt();
            maxBio = b.readVarInt();
        });
        MovilCliente.alRecibir(app, "sin_ver", b -> {
            sinVer = b.readVarInt();
            if (!b.readBoolean()) return;
            int tipo = b.readVarInt();
            String nombre = b.readUtf(Info.MAX_NOMBRE);
            int total = b.readVarInt();
            String texto = b.readUtf(Minegram.TEXTO_AVISO + 1);
            if (viendoAvisos()) {
                pedirAvisos(true);
                return;
            }
            String quien = total > 1 ? I18n.get("movil.nova3.minegram.y_mas", nombre, total - 1) : nombre;
            String linea = tipo == Minegram.AVISO_COMENTARIO && !texto.isEmpty() ? texto : que(tipo, total);
            AvisoChat.mostrar(Ui.APP_MINEGRAM, quien, linea);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_MENSAJE, 1.0F));
        });
        MovilCliente.alRecibir(app, "inicio", b -> {
            int pestana = b.readVarInt();
            boolean primera = b.readBoolean(), mas = b.readBoolean();
            List<Long> ns = guardar(b.readList(Info.Publicacion::leer));
            if (pestana == Minegram.SIGUIENDO || pestana == Minegram.TODO) INICIO[pestana].poner(primera, mas, ns);
        });
        MovilCliente.alRecibir(app, "publicacion", b -> guardar(Info.Publicacion.leer(b)));
        MovilCliente.alRecibir(app, "no_hay", b -> olvidar(b.readVarLong()));
        MovilCliente.alRecibir(app, "borrada", b -> olvidar(b.readVarLong()));
        MovilCliente.alRecibir(app, "publicada", b -> {
            publicadaMotivo = b.readUtf();
            publicadaN = b.readVarLong();
            publicadas++;
        });
        MovilCliente.alRecibir(app, "comentarios", b -> {
            long n = b.readVarLong();
            boolean primera = b.readBoolean(), mas = b.readBoolean();
            List<Info.Comentario> l = b.readList(Info.Comentario::leer);
            Comentarios c = comentarios(n);
            if (primera) c.lista.clear();
            for (Info.Comentario x : l) c.lista.put(x.n(), x);
            if (primera || l.isEmpty() || c.lista.lastKey() >= l.get(l.size() - 1).n()) c.hayMas = mas;
            c.recibida = true;
            c.pidiendo = false;
        });
        MovilCliente.alRecibir(app, "comentado", b -> {
            long n = b.readVarLong();
            Info.Comentario x = Info.Comentario.leer(b);
            Comentarios c = COMENTARIOS.get(n);
            if (c != null) c.lista.put(x.n(), x);
        });
        MovilCliente.alRecibir(app, "comentario_borrado", b -> {
            long n = b.readVarLong(), cn = b.readVarLong();
            Comentarios c = COMENTARIOS.get(n);
            if (c != null) c.lista.remove(cn);
        });
        MovilCliente.alRecibir(app, "perfil", b -> {
            Info.Perfil p = Info.Perfil.leer(b);
            PERFILES.put(p.id(), p);
            SIN_PERFIL.remove(p.id());
        });
        MovilCliente.alRecibir(app, "sin_perfil", b -> SIN_PERFIL.add(b.readUUID()));
        MovilCliente.alRecibir(app, "perfil_pagina", b -> {
            UUID quien = b.readUUID();
            boolean primera = b.readBoolean(), mas = b.readBoolean();
            cuadricula(quien).poner(primera, mas, guardar(b.readList(Info.Publicacion::leer)));
        });
        MovilCliente.alRecibir(app, "busqueda", b -> {
            String q = b.readUtf(Minegram.MAX_BUSCAR);
            int desde = b.readVarInt();
            boolean mas = b.readBoolean();
            List<Info.Persona> l = b.readList(Info.Persona::leer);
            if (desde == 0) {
                ENCONTRADOS.clear();
                buscado = q;
            } else if (!q.equals(buscado) || desde != ENCONTRADOS.size()) return;
            ENCONTRADOS.addAll(l);
            hayMasBusqueda = mas;
            buscando = false;
        });
        MovilCliente.alRecibir(app, "avisos", b -> {
            boolean primera = b.readBoolean(), mas = b.readBoolean();
            List<Info.Aviso> l = b.readList(Info.Aviso::leer);
            if (primera) AVISOS.clear();
            List<Long> ns = new ArrayList<>();
            for (Info.Aviso a : l) {
                AVISOS.put(a.n(), a);
                ns.add(a.n());
            }
            AVISOS_PAGINAS.poner(primera, mas, ns);
        });
    }
}
