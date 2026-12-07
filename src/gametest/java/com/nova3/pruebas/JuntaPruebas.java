package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.moderar.DatosModeracion;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.admin.moderar.Moviles;
import com.nova3.admin.reportes.DatosReportes;
import com.nova3.admin.reportes.Reporte;
import com.nova3.admin.reportes.Reportes;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.nova3.movil.fotos.Videos;
import com.nova3.movil.llamadas.Llamada;
import com.nova3.movil.llamadas.Llamadas;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.red.Subidas;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Junta 5: lo que conecta los sistemas. Las llamadas con la moderación (silenciado y móvil retenido: ni llaman, ni cogen,
 * y se les corta; congelado: sigue y coge, pero no empieza ninguna; cada llamada al registro de moderación; el historial
 * de llamadas en la sección Móvil, apuntado como lectura) y los reportes con un vídeo adjunto (se reproduce por
 * {@code ver_video} de la sección Reportes, apuntado con el número del reporte).
 */
public class JuntaPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (condicion) return;
        com.nova3.Nova3.LOG.error("Prueba de la junta: {}", mensaje);
        throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto por prueba, con móvil y «conectado» para el servidor. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("junta5_" + nombre).getBytes()), nombre));
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        j.setGameMode(GameType.SURVIVAL);
        Agenda.revisar(j);
        return j;
    }

    private record Envio(UUID para, String donde, String tipo, FriendlyByteBuf datos) {
        boolean es(ServerPlayer j, String queDonde, String queTipo) {
            return para.equals(j.getUUID()) && donde.equals(queDonde) && tipo.equals(queTipo);
        }

        FriendlyByteBuf leer() {
            return new FriendlyByteBuf(datos.copy());
        }
    }

    /** Lo que se manda durante una prueba, las líneas del registro del servidor y los relojes. */
    private static final class Mundillo {
        final List<Envio> panel = new ArrayList<>();
        final List<Envio> movil = new ArrayList<>();
        final List<String> lineas = new ArrayList<>();
        long reloj = 2_000_000_000L;

        /** Lo último de ese tipo que le ha llegado a ese jugador por ese sitio, o null. */
        FriendlyByteBuf ultimo(List<Envio> l, ServerPlayer j, String donde, String tipo) {
            for (int i = l.size() - 1; i >= 0; i--)
                if (l.get(i).es(j, donde, tipo)) return l.get(i).leer();
            return null;
        }

        /** El motivo del último «fin» de llamada que le ha llegado a ese jugador, o -1. */
        int fin(ServerPlayer j) {
            FriendlyByteBuf b = ultimo(movil, j, Llamadas.APP.id(), "fin");
            return b == null ? -1 : b.readVarInt();
        }
    }

    /** Hace la prueba con esos op, el trabajo de fondo en este hilo, y lo deja todo como estaba. */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> todos, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida, salidaMovil = MovilRed.salida;
        BiConsumer<ServerPlayer, Component> avisoSalida = Reportes.avisoSalida;
        Function<MinecraftServer, Collection<ServerPlayer>> conectados = Reportes.conectados;
        Consumer<String> registro = Moderacion.registro, registroReportes = Reportes.registro;
        LongSupplier ahora = Moderacion.ahora, relojLlamadas = Llamadas.reloj;
        Consumer<ServerPlayer> tono = Llamadas.tono;
        Executor fondo = Fotos.fondo, disco = Fotos.disco, videos = Videos.fondo, bajadas = Bajadas.disco;
        DatosAdmin datos = DatosAdmin.de(s);
        Set<String> habia = new HashSet<>();
        datos.rangos().forEach(r -> habia.add(r.id()));
        Mundillo m = new Mundillo();
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> m.panel.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b));
        MovilRed.salida = (j, b) -> m.movil.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b));
        Reportes.avisoSalida = (j, c) -> {};
        Reportes.conectados = srv -> todos;
        Moderacion.registro = m.lineas::add;
        Reportes.registro = m.lineas::add;
        Moderacion.ahora = () -> m.reloj;
        Llamadas.reloj = () -> m.reloj;
        Llamadas.tono = j -> {};
        Fotos.fondo = Runnable::run;
        Fotos.disco = Runnable::run;
        Videos.fondo = Runnable::run;
        Bajadas.disco = Runnable::run;
        Reportes.reiniciarAvisos();
        Subidas.reiniciarTopes();
        PanelRed.nuevoSegundo();
        MovilRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            for (ServerPlayer j : todos) Llamadas.alDesconectar(s, j.getUUID());
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            MovilRed.salida = salidaMovil;
            Reportes.avisoSalida = avisoSalida;
            Reportes.conectados = conectados;
            Moderacion.registro = registro;
            Reportes.registro = registroReportes;
            Reportes.reiniciarAvisos();
            Moderacion.ahora = ahora;
            Llamadas.reloj = relojLlamadas;
            Llamadas.tono = tono;
            Fotos.fondo = fondo;
            Fotos.disco = disco;
            Videos.fondo = videos;
            Bajadas.disco = bajadas;
            DatosReportes dr = DatosReportes.de(s);
            DatosModeracion dm = DatosModeracion.de(s);
            for (ServerPlayer j : todos) {
                dr.borrarDe(j.getUUID());
                DatosModeracion.Castigo c = dm.castigo(j.getUUID());
                if (c != null) {
                    c.congelado = false;
                    c.silencioHasta = 0;
                    c.sinMovilHasta = 0;
                }
                datos.asignar(j.getUUID(), "");
                Bajadas.olvidar(j.getUUID());
                Videos.olvidar(j.getUUID());
                Fotos.borrarTodasDe(s, j.getUUID());
            }
            for (Rango r : new ArrayList<>(datos.rangos()))
                if (!habia.contains(r.id())) datos.borrar(r.id());
        }
    }

    private static Rango rango(GameTestHelper h, String nombre, String... secciones) {
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        Rango r = d.crear(nombre);
        comprobar(r != null && d.editar(r.id(), nombre, "", 12, List.of(secciones)), "no se puede preparar el rango " + nombre);
        return d.rango(r.id());
    }

    private static boolean panel(ServerPlayer j, String seccion, String accion, Consumer<FriendlyByteBuf> escribir) {
        PanelRed.nuevoSegundo();
        return PanelRed.despachar(j, seccion, accion, buf(escribir));
    }

    private static List<DatosModeracion.Entrada> apuntadas(GameTestHelper h, ServerPlayer autor, String tipo) {
        return DatosModeracion.de(h.getLevel().getServer()).pagina(e -> autor.getUUID().equals(e.autor()) && e.tipo().equals(tipo), Long.MAX_VALUE, 1000);
    }

    /** a llama a b y b la coge. */
    private static Llamada enLlamada(ServerPlayer a, ServerPlayer b) {
        Llamada l = Llamadas.llamar(a, b.getUUID(), false);
        comprobar(l != null, "no empieza la llamada de " + a.getGameProfile().getName());
        comprobar(Llamadas.coger(b), "no se puede coger la llamada de " + a.getGameProfile().getName());
        return l;
    }

    // ---- vídeos de prueba ----

    private static byte[] fotograma(int w, int h, int k) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) px[y * w + x] = (((x + k * 7) * 255 / (w + 70)) << 16) | ((y * 255 / h) << 8) | ((k * 20) & 0xFF);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.85F);
    }

    /** Guarda un vídeo de 12 fotogramas de ese jugador (como si lo hubiera grabado). */
    private static DatosFotos.Foto video(GameTestHelper h, ServerPlayer dueno) {
        List<byte[]> f = new ArrayList<>();
        int[] t = new int[12];
        for (int i = 0; i < 12; i++) {
            f.add(fotograma(90, 120, i));
            t[i] = i * 100;
        }
        try {
            return Videos.guardarYa(h.getLevel().getServer(), dueno.getUUID(), VideoArchivo.escribir(90, 120, 1200, t, f));
        } catch (Exception e) {
            throw new GameTestAssertException("no se puede guardar el vídeo de prueba: " + e);
        }
    }

    /** Lo que le ha llegado entero a ese jugador con esa clave por la app fotos, o null. */
    private static byte[] bajado(List<Envio> enviado, ServerPlayer j, String clave) {
        byte[] todo = null;
        int llegados = 0;
        for (Envio e : enviado) {
            if (!e.es(j, "fotos", "bajada")) continue;
            FriendlyByteBuf b = e.leer();
            if (!b.readUtf().equals(clave)) continue;
            int total = b.readVarInt(), i = b.readVarInt();
            byte[] trozo = b.readByteArray();
            if (todo == null) todo = new byte[total];
            System.arraycopy(trozo, 0, todo, i * Subidas.TROZO, trozo.length);
            llegados += trozo.length;
        }
        return todo != null && llegados == todo.length ? todo : null;
    }

    // ------------------------------------------------------------------ llamadas y moderación

    /**
     * Silenciado: se le corta la llamada al momento (también la que le está sonando), no puede llamar (y se le dice por
     * qué) y quien le llama recibe «no disponible». Al quitarle el silencio, vuelve a poder.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void silenciadoNiLlamaNiCogeYSeLeCorta(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_sil"), ana = jugador(h, "ana_sil"), beto = jugador(h, "beto_sil"), carla = jugador(h, "carla_sil");
        montar(h, Set.of(op), List.of(op, ana, beto, carla), m -> {
            enLlamada(ana, beto);
            comprobar(Moderar.silenciar(op, beto.getUUID(), 0), "no se puede silenciar");
            comprobar(!Llamadas.ocupado(beto.getUUID()), "al silenciarle sigue en la llamada");
            comprobar(m.fin(ana) == Llamadas.FIN_CORTADA, "a la otra persona no le llega que se ha cortado");
            // le está sonando una y le silencian: se le corta también
            m.reloj += 600_000L;
            comprobar(Moderar.silenciar(op, beto.getUUID(), -1), "no se puede quitar el silencio");
            comprobar(Llamadas.llamar(ana, beto.getUUID(), true) != null, "sin silencio no se le puede llamar");

            comprobar(Moderar.silenciar(op, beto.getUUID(), 1), "no se puede volver a silenciar");
            comprobar(!Llamadas.ocupado(beto.getUUID()) && !Llamadas.ocupado(ana.getUUID()), "la llamada que le sonaba sigue al silenciarle");

            // ni llama (y se le dice) ni se le puede llamar
            m.reloj += 600_000L;
            m.movil.clear();
            comprobar(Llamadas.llamar(beto, carla.getUUID(), false) == null, "un silenciado puede llamar");
            comprobar(m.fin(beto) == Llamadas.FIN_NO_PUEDES, "al silenciado no se le dice que no puede llamar");
            comprobar(!Llamadas.ocupado(carla.getUUID()), "a quien llama el silenciado le suena");
            comprobar(Llamadas.llamar(carla, beto.getUUID(), false) == null && m.fin(carla) == Llamadas.FIN_NO_DISPONIBLE,
                    "al silenciado se le puede llamar");
            comprobar(!Llamadas.coger(beto), "el silenciado coge una llamada");

            // sin silencio, vuelve a poder
            m.reloj += 600_000L;
            comprobar(Moderar.silenciar(op, beto.getUUID(), -1), "no se puede quitar el silencio");
            comprobar(Llamadas.llamar(beto, carla.getUUID(), false) != null, "sin silencio no puede llamar");
        });
        h.succeed();
    }

    /** Con el móvil retenido: se le corta la llamada al momento, su móvil no atiende «llamar» y no se le puede llamar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void movilRetenidoCortaLaLlamada(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_ret"), ana = jugador(h, "ana_ret"), beto = jugador(h, "beto_ret");
        montar(h, Set.of(op), List.of(op, ana, beto), m -> {
            enLlamada(ana, beto);
            comprobar(Moviles.quitarMovil(op, beto.getUUID(), 3), "no se puede quitar el móvil");
            comprobar(!Llamadas.ocupado(beto.getUUID()) && !Llamadas.ocupado(ana.getUUID()), "con el móvil retenido sigue en la llamada");
            m.reloj += 600_000L;
            MovilRed.nuevoSegundo();
            MovilRed.despachar(beto, Llamadas.APP.id(), "llamar", buf(b -> {
                b.writeUUID(ana.getUUID());
                b.writeBoolean(false);
            }));
            comprobar(!Llamadas.ocupado(ana.getUUID()), "con el móvil retenido se puede llamar");
            comprobar(Llamadas.llamar(ana, beto.getUUID(), false) == null && m.fin(ana) == Llamadas.FIN_NO_DISPONIBLE,
                    "al que tiene el móvil retenido se le puede llamar");
            comprobar(Moviles.quitarMovil(op, beto.getUUID(), -1), "no se puede devolver el móvil");
            m.reloj += 600_000L;
            comprobar(Llamadas.llamar(ana, beto.getUUID(), false) != null, "con el móvil devuelto no se le puede llamar");
        });
        h.succeed();
    }

    /**
     * Congelado: sigue en la llamada que tenía y coge las que le lleguen (un admin puede llamarle), pero no empieza
     * ninguna, y se le dice.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void congeladoSigueYCogePeroNoEmpieza(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_con"), ana = jugador(h, "ana_con"), beto = jugador(h, "beto_con");
        montar(h, Set.of(op), List.of(op, ana, beto), m -> {
            enLlamada(ana, beto);
            comprobar(Moderar.congelar(op, beto.getUUID(), true), "no se puede congelar");
            comprobar(!Llamadas.revisar(beto) && Llamadas.ocupado(beto.getUUID()), "al congelado se le corta la llamada");
            Llamadas.colgar(ana);
            m.reloj += 600_000L;
            m.movil.clear();
            comprobar(Llamadas.llamar(beto, ana.getUUID(), false) == null, "el congelado empieza una llamada");
            comprobar(m.fin(beto) == Llamadas.FIN_NO_PUEDES, "al congelado no se le dice que no puede llamar");
            comprobar(Llamadas.llamar(op, beto.getUUID(), false) != null, "no se puede llamar al congelado");
            comprobar(Llamadas.coger(beto), "el congelado no puede coger");
            comprobar(Llamadas.de(beto.getUUID()) != null && Llamadas.de(beto.getUUID()).miembro(beto.getUUID()).estado == Llamada.DENTRO,
                    "el congelado no está en la llamada que ha cogido");
            Llamadas.colgar(op);
        });
        h.succeed();
    }

    /**
     * Cada llamada que acaba va al registro de moderación: la línea {@code [Moderación]} y el archivo, en su propia cola
     * (quién, a quién, si era vídeo y cuánto duró). No echa ninguna acción ni sale en el historial de nadie.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cadaLlamadaAlRegistroDeModeracion(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_reg"), beto = jugador(h, "beto_reg");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(), List.of(ana, beto), m -> {
            DatosModeracion d = DatosModeracion.de(s);
            int antes = d.tamano();
            Llamadas.llamar(ana, beto.getUUID(), true);
            comprobar(Llamadas.coger(beto), "no se coge");
            m.reloj += 65_000L;
            Llamadas.colgar(beto);
            comprobar(m.lineas.stream().anyMatch(l -> l.startsWith("[Moderación] ana_reg: llamada → beto_reg") && l.contains("videollamada, 1:05")),
                    "la llamada no sale en el registro del servidor: " + m.lineas);
            comprobar(d.tamano() == antes + 1, "la llamada no se guarda en el registro de moderación");
            DatosModeracion.Entrada e = d.llamadas(1).get(0);
            comprobar(e.tipo().equals(Moderacion.LLAMADA) && e.autor() == null && e.autorNombre().equals("ana_reg")
                    && e.objetivoNombre().equals("beto_reg") && e.detalle().equals("videollamada, 1:05"), "lo guardado no es quién, a quién y cuánto: " + e);
            comprobar(d.pagina(x -> x.tipo().equals(Moderacion.LLAMADA), Long.MAX_VALUE, 10).isEmpty(), "las llamadas salen en el historial");
            // y una que nadie coge
            m.reloj += 600_000L;
            Llamadas.llamar(ana, beto.getUUID(), false);
            Llamadas.colgar(ana);
            comprobar(d.llamadas(1).get(0).detalle().equals("sin respuesta"), "la que nadie coge no dice «sin respuesta»");
        });
        h.succeed();
    }

    /**
     * Desde la sección Móvil, el op ve el historial de llamadas de un jugador (con quién, cuándo y cuánto duró), por
     * páginas, y cada página queda apuntada como lectura. Quien no puede usar la sección, nada.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void historialDeLlamadasEnElPanel(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_his"), ana = jugador(h, "ana_his"), beto = jugador(h, "beto_his"), mod = jugador(h, "mod_his");
        montar(h, Set.of(op), List.of(op, ana, beto, mod), m -> {
            long cuando = m.reloj;
            Llamadas.llamar(ana, beto.getUUID(), false);
            Llamadas.coger(beto);
            m.reloj += 42_000L;
            Llamadas.colgar(ana);
            DatosAdmin.de(h.getLevel().getServer()).asignar(mod.getUUID(), rango(h, "Moderadores", Moderacion.MODERAR).id());

            // sin la sección (solo es de op), nada
            comprobar(!panel(mod, Moderacion.MOVILES, "pedir_llamadas", b -> {
                b.writeUUID(ana.getUUID());
                b.writeVarInt(0);
            }), "sin la sección Móvil se ven las llamadas");
            comprobar(m.ultimo(m.panel, mod, Moderacion.MOVILES, "llamadas") == null && apuntadas(h, mod, "ver_llamadas").isEmpty(),
                    "sin permiso le llega algo o se apunta");
            comprobar(!panel(op, Moderacion.MOVILES, "pedir_llamadas", b -> {
                b.writeUUID(ana.getUUID());
                b.writeVarInt(-1);
            }), "se acepta una página que no vale");

            comprobar(panel(op, Moderacion.MOVILES, "pedir_llamadas", b -> {
                b.writeUUID(ana.getUUID());
                b.writeVarInt(0);
            }), "el op no puede pedir las llamadas");
            FriendlyByteBuf b = m.ultimo(m.panel, op, Moderacion.MOVILES, "llamadas");
            comprobar(b != null && b.readUUID().equals(ana.getUUID()) && b.readVarInt() == 0, "no le llega el historial de llamadas");
            int total = b.readVarInt(), n = b.readVarInt();
            comprobar(total == 1 && n == 1, "el historial no tiene la llamada: " + total + "/" + n);
            String nombre = b.readUtf();
            boolean grupo = b.readBoolean();
            int tipo = b.readByte();
            boolean video = b.readBoolean();
            long c = b.readLong(), ms = b.readLong();
            comprobar(nombre.equals("beto_his") && !grupo && tipo == Llamadas.HECHA && !video && c == cuando + 42_000L && ms == 42_000L,
                    "la llamada no dice con quién, cuándo y cuánto duró");
            comprobar(b.readableBytes() == 0, "del historial se manda algo más que quién, cuándo y cuánto");
            List<DatosModeracion.Entrada> l = apuntadas(h, op, "ver_llamadas");
            comprobar(l.size() == 1 && ana.getUUID().equals(l.get(0).objetivo()), "ver las llamadas no queda apuntado a su nombre");
            comprobar(Moderacion.LECTURAS.contains("ver_llamadas"), "ver las llamadas no es una lectura");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ reportes con vídeo

    /**
     * El adjunto de un reporte puede ser un vídeo suyo (no el de otro). El admin que puede ver el reporte lo reproduce
     * por {@code ver_video} de la sección Reportes: le llega entero y queda apuntado con «(reporte #n)». Por el móvil no le
     * llega, y quien no puede ver el reporte no recibe nada. Si el autor lo borra de su galería, se conserva hasta cerrar.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void reporteConVideo(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_rv"), otro = jugador(h, "otro_rv"), mod = jugador(h, "mod_rv"), curioso = jugador(h, "curioso_rv");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(), List.of(ana, otro, mod, curioso), m -> {
            DatosFotos.Foto suyo = video(h, ana), ajeno = video(h, otro);
            String clave = Videos.CLAVE + suyo.id;
            byte[] guardado;
            try {
                guardado = Files.readAllBytes(Fotos.archivoVideo(s, suyo.id));
            } catch (java.io.IOException e) {
                throw new GameTestAssertException("no se puede leer el vídeo: " + e);
            }
            comprobar(Reportes.crear(ana, Reporte.JUGADOR, "", "mira lo que hace", ajeno.id).reporte() == null, "se adjunta el vídeo de otro");
            Reportes.Resultado res = Reportes.crear(ana, Reporte.JUGADOR, "", "mira lo que hace", suyo.id);
            Reporte r = res.reporte();
            comprobar(r != null && r.conVideo() && r.videoMs == suyo.duracion && r.videoBytes == guardado.length, "no se adjunta su vídeo: " + res.error());
            comprobar(m.lineas.stream().anyMatch(x -> x.contains("#" + r.n) && x.contains("[vídeo " + suyo.id + "]")), "el registro no dice que lleva un vídeo");

            DatosAdmin.de(s).asignar(mod.getUUID(), rango(h, "Ayudantes", Reportes.REPORTES).id());
            // al abrirlo, sabe que es un vídeo y cuánto dura
            comprobar(panel(mod, Reportes.REPORTES, "pedir_reporte", b -> b.writeVarLong(r.n)), "no se abre el reporte");
            FriendlyByteBuf det = m.ultimo(m.panel, mod, Reportes.REPORTES, "reporte");
            comprobar(det != null, "no llega el reporte");
            det.readVarLong(); det.readVarInt(); det.readVarInt(); det.readLong(); det.readUUID(); det.readUtf(); det.readBoolean();
            if (det.readBoolean()) det.readUUID();
            det.readUtf(); det.readBoolean(); det.readUtf(); det.readUtf(); det.readUtf(); det.readInt(); det.readInt(); det.readInt();
            det.readUtf(); det.readUtf(); det.readBoolean(); det.readLong(); det.readUtf(); det.readBoolean();
            comprobar(det.readVarInt() == suyo.duracion, "el panel no sabe que lo adjunto es un vídeo");

            // por el móvil, no (ni siquiera con la sección): solo por ver_video, que lo apunta
            MovilRed.despachar(mod, "fotos", "video", buf(b -> b.writeUtf(suyo.id)));
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, mod, clave) == null && apuntadas(h, mod, "ver_video").isEmpty(), "el vídeo del reporte llega por el móvil");
            comprobar(!panel(curioso, Reportes.REPORTES, "ver_video", b -> b.writeUtf(suyo.id)), "sin la sección se reproduce el vídeo");
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, curioso, clave) == null, "sin la sección le llega el vídeo");
            panel(mod, Reportes.REPORTES, "ver_video", b -> b.writeUtf(ajeno.id));
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, mod, Videos.CLAVE + ajeno.id) == null, "por Reportes se ve un vídeo que no es de ningún reporte");

            comprobar(panel(mod, Reportes.REPORTES, "ver_video", b -> b.writeUtf(suyo.id)), "el admin no puede reproducir el vídeo del reporte");
            Bajadas.vaciar(s);
            comprobar(Arrays.equals(bajado(m.movil, mod, clave), guardado), "al admin no le llega el vídeo como está guardado");
            List<DatosModeracion.Entrada> l = apuntadas(h, mod, "ver_video");
            comprobar(l.size() == 1 && ana.getUUID().equals(l.get(0).objetivo()) && l.get(0).detalle().equals(suyo.id + " (reporte #" + r.n + ")"),
                    "reproducirlo no queda apuntado con el número del reporte: " + l.stream().map(DatosModeracion.Entrada::detalle).toList());

            // el autor lo borra de su galería: se conserva y se sigue viendo; al cerrar el reporte, se va
            comprobar(Fotos.borrar(ana, suyo.id), "el autor no puede borrar su vídeo");
            comprobar(r.fotoBorrada && Files.exists(Fotos.archivoVideo(s, suyo.id)), "con el reporte abierto se borra el vídeo");
            m.panel.clear();
            m.movil.clear();
            m.reloj += Reportes.FOTO_CADA_MS;
            comprobar(panel(mod, Reportes.REPORTES, "ver_video", b -> b.writeUtf(suyo.id)), "el vídeo borrado por su autor ya no se puede pedir");
            Bajadas.vaciar(s);
            comprobar(Arrays.equals(bajado(m.movil, mod, clave), guardado), "el vídeo conservado no le llega entero");
            comprobar(apuntadas(h, mod, "ver_video").size() == 2, "verlo otra vez pasados 10 minutos no se apunta");
            comprobar(Reportes.cerrar(mod, r.n, "Visto, gracias"), "no se cierra el reporte");
            comprobar(!Files.exists(Fotos.archivoVideo(s, suyo.id)), "al cerrar no se borra el vídeo que el autor había borrado");
        });
        h.succeed();
    }
}
