package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.moderar.DatosModeracion;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.admin.moderar.Moviles;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.nova3.movil.fotos.Videos;
import com.nova3.movil.minegram.DatosMinegram;
import com.nova3.movil.minegram.Minegram;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.red.Subidas;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Lo que la moderación hace con los vídeos: el op los reproduce desde la sección Móvil (y queda apuntado, una vez cada
 * 10 minutos por vídeo), al borrarlos se van del disco, de los chats y de Minegram, quitar el móvil corta sus subidas,
 * bajadas y lo que espera validarse, y el silencio no deja mandarlos a un chat ni publicarlos con pie. Todo el trabajo
 * de fondo se hace en el mismo hilo para poder mirarlo al momento.
 */
public class ModeracionVideosPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (condicion) return;
        com.nova3.Nova3.LOG.error("Prueba de moderación de vídeos: {}", mensaje);
        throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto por prueba, con móvil y «conectado» para el servidor. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("modvideo_" + nombre).getBytes()), nombre));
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

    /** Lo que se manda durante una prueba, por el panel y por el móvil, y el reloj de la moderación. */
    private static final class Mundillo {
        final List<Envio> panel = new ArrayList<>();
        final List<Envio> movil = new ArrayList<>();
        long reloj = 2_000_000_000L;
    }

    /** Hace la prueba con esos ops, el trabajo de fondo en este hilo, y lo deja todo como estaba. */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> todos, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida, salidaMovil = MovilRed.salida;
        Consumer<String> registro = Moderacion.registro;
        LongSupplier ahora = Moderacion.ahora;
        Executor fondo = Fotos.fondo, disco = Fotos.disco, videos = Videos.fondo, bajadas = Bajadas.disco;
        Mundillo m = new Mundillo();
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> m.panel.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b));
        MovilRed.salida = (j, b) -> m.movil.add(new Envio(j.getUUID(), b.readUtf(), b.readUtf(), b));
        Moderacion.registro = l -> {};
        Moderacion.ahora = () -> m.reloj;
        Fotos.fondo = Runnable::run;
        Fotos.disco = Runnable::run;
        Videos.fondo = Runnable::run;
        Bajadas.disco = Runnable::run;
        Chats.reiniciarTopes();
        Minegram.reiniciarTopes();
        Subidas.reiniciarTopes();
        PanelRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            MovilRed.salida = salidaMovil;
            Moderacion.registro = registro;
            Moderacion.ahora = ahora;
            Fotos.fondo = fondo;
            Fotos.disco = disco;
            Videos.fondo = videos;
            Bajadas.disco = bajadas;
            Fotos.reiniciar();
            DatosModeracion dm = DatosModeracion.de(s);
            for (ServerPlayer j : todos) {
                DatosModeracion.Castigo c = dm.castigo(j.getUUID());
                if (c != null) {
                    c.congelado = false;
                    c.silencioHasta = 0;
                    c.sinMovilHasta = 0;
                }
                Bajadas.olvidar(j.getUUID());
                Subidas.olvidar(j.getUUID());
                Videos.olvidar(j.getUUID());
                Fotos.borrarTodasDe(s, j.getUUID());
            }
        }
    }

    private static boolean panel(ServerPlayer j, String accion, Consumer<FriendlyByteBuf> escribir) {
        PanelRed.nuevoSegundo();
        return PanelRed.despachar(j, Moderacion.MOVILES, accion, buf(escribir));
    }

    private static boolean movil(ServerPlayer j, String app, String accion, Consumer<FriendlyByteBuf> escribir) {
        return MovilRed.despachar(j, app, accion, buf(escribir));
    }

    private static List<DatosModeracion.Entrada> apuntadas(GameTestHelper h, ServerPlayer autor, String tipo) {
        return DatosModeracion.de(h.getLevel().getServer()).pagina(e -> autor.getUUID().equals(e.autor()) && e.tipo().equals(tipo), Long.MAX_VALUE, 1000);
    }

    // ---- vídeos de prueba ----

    private static byte[] fotograma(int w, int h, int k) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) px[y * w + x] = (((x + k * 7) * 255 / (w + 70)) << 16) | ((y * 255 / h) << 8) | ((k * 20) & 0xFF);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.85F);
    }

    /** Un vídeo de {@code n} fotogramas de 90×120 a 10 por segundo. */
    private static byte[] video(int n) {
        List<byte[]> f = new ArrayList<>();
        int[] t = new int[n];
        for (int i = 0; i < n; i++) {
            f.add(fotograma(90, 120, i));
            t[i] = i * 100;
        }
        return VideoArchivo.escribir(90, 120, n * 100, t, f);
    }

    /** Guarda un vídeo de ese jugador (como si lo hubiera grabado). */
    private static DatosFotos.Foto guardar(GameTestHelper h, ServerPlayer dueno) {
        try {
            return Videos.guardarYa(h.getLevel().getServer(), dueno.getUUID(), video(12));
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
            byte[] t = b.readByteArray();
            if (todo == null) todo = new byte[total];
            System.arraycopy(t, 0, todo, i * Subidas.TROZO, t.length);
            llegados += t.length;
        }
        return todo != null && llegados == todo.length ? todo : null;
    }

    private static int trozosDe(List<Envio> enviado, ServerPlayer j, String clave) {
        int n = 0;
        for (Envio e : enviado)
            if (e.es(j, "fotos", "bajada") && e.leer().readUtf().equals(clave)) n++;
        return n;
    }

    /** Los archivos que hay ahora en la carpeta de fotos. */
    private static Set<String> archivos(MinecraftServer s) {
        Path carpeta = DatosFotos.carpeta(s);
        if (!Files.isDirectory(carpeta)) return Set.of();
        try (java.util.stream.Stream<Path> l = Files.list(carpeta)) {
            return l.map(x -> x.getFileName().toString()).collect(java.util.stream.Collectors.toSet());
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede mirar la carpeta de fotos: " + e);
        }
    }

    /** El número del mensaje de ese chat que lleva esa foto (con ese texto), o -1. */
    private static long mensajeCon(Chat c, String id, String texto) {
        for (Mensaje x : c.mensajes)
            if ("foto".equals(x.tipoAdjunto()) && id.equals(x.adjunto().getString("id")) && x.texto().equals(texto)) return x.n();
        return -1;
    }

    private static boolean noHay(List<Envio> enviado, ServerPlayer j, String id) {
        for (Envio e : enviado)
            if (e.es(j, "fotos", "no_hay") && e.leer().readUtf().equals(id)) return true;
        return false;
    }

    /** En qué acabó la subida {@code ref} de la cámara: {@code hecha}, el motivo del fallo, {@code sigue} o {@code nada}. */
    private static String resultado(List<Envio> enviado, ServerPlayer j, int ref) {
        String r = "nada";
        for (Envio e : enviado) {
            if (!e.es(j, "camara", "subida")) continue;
            FriendlyByteBuf b = e.leer();
            if (b.readVarInt() != ref) continue;
            int estado = b.readVarInt();
            if (estado == Subidas.SIGUE) r = "sigue";
            else return estado == Subidas.HECHA ? "hecha" : b.readUtf();
        }
        return r;
    }

    private static void empezar(ServerPlayer j, int ref, int total) {
        movil(j, "camara", "subir", b -> {
            b.writeUtf(Videos.TIPO);
            b.writeVarInt(ref);
            b.writeVarInt(total);
            b.writeVarInt(Subidas.trozos(total));
        });
    }

    /** Sube un vídeo entero, como lo haría la cámara. */
    private static void subir(ServerPlayer j, int ref, byte[] datos) {
        Subidas.reiniciarTopes();
        empezar(j, ref, datos.length);
        for (int i = 0; i < Subidas.trozos(datos.length); i++) {
            int k = i;
            movil(j, "camara", "trozo", b -> {
                b.writeVarInt(ref);
                b.writeVarInt(k);
                b.writeByteArray(Arrays.copyOfRange(datos, k * Subidas.TROZO, Math.min(datos.length, (k + 1) * Subidas.TROZO)));
            });
        }
    }

    private static void quitarMovil(ServerPlayer op, ServerPlayer a, int duracion) {
        comprobar(panel(op, "quitar_movil", b -> {
            b.writeUUID(a.getUUID());
            b.writeVarInt(duracion);
        }), "no deja quitar (o devolver) el móvil");
    }

    // ------------------------------------------------------------------ reproducir desde el panel

    /**
     * El op reproduce desde el panel un vídeo privado de otro: le llega entero, como está guardado, y queda apuntado como
     * lectura una vez cada 10 minutos. Sin permiso no llega nada ni se apunta nada; un id que no vale, o una foto, no.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void verVideoDesdeElPanel(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vv"), duena = jugador(h, "duena_vv"), curioso = jugador(h, "curioso_vv");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, duena, curioso), m -> {
            DatosFotos.Foto v = guardar(h, duena);
            String clave = Videos.CLAVE + v.id;
            byte[] guardado;
            try {
                guardado = Files.readAllBytes(Fotos.archivoVideo(s, v.id));
            } catch (java.io.IOException e) {
                throw new GameTestAssertException("no se puede leer el vídeo: " + e);
            }
            comprobar(Moderacion.LECTURAS.contains("ver_video"), "ver un vídeo no cuenta como lectura");

            // por el móvil (galería, chats o Minegram) el vídeo ajeno y privado no le llega al op: solo por ver_video
            m.movil.clear();
            for (String[] via : new String[][]{{"fotos", "video"}, {"chats", "video"}, {"minegram", "foto_video"}})
                movil(op, via[0], via[1], b -> b.writeUtf(v.id));
            Bajadas.vaciar(s);
            comprobar(trozosDe(m.movil, op, clave) == 0, "al op le llega por el móvil un vídeo ajeno y privado");
            comprobar(noHay(m.movil, op, v.id), "al op no se le dice por el móvil que no hay ese vídeo");
            comprobar(apuntadas(h, op, "ver_foto").isEmpty() && apuntadas(h, op, "ver_video").isEmpty(),
                    "pedirlo por el móvil queda apuntado (como foto o como vídeo)");

            // sin permiso: nada
            comprobar(!panel(curioso, "ver_video", b -> b.writeUtf(v.id)), "cualquiera reproduce vídeos desde el panel");
            Bajadas.vaciar(s);
            comprobar(trozosDe(m.movil, curioso, clave) == 0 && apuntadas(h, curioso, "ver_video").isEmpty(), "sin permiso le llega algo o se apunta");

            // el op: le llega entero y queda apuntado
            comprobar(panel(op, "ver_video", b -> b.writeUtf(v.id)), "el op no puede reproducir el vídeo");
            Bajadas.vaciar(s);
            comprobar(Arrays.equals(bajado(m.movil, op, clave), guardado), "al op no le llega el vídeo como está guardado");
            List<DatosModeracion.Entrada> l = apuntadas(h, op, "ver_video");
            comprobar(l.size() == 1 && duena.getUUID().equals(l.get(0).objetivo()), "reproducir el vídeo no queda apuntado a nombre de su dueña");
            // otra vez enseguida: no se apunta dos veces; pasados 10 minutos, sí
            panel(op, "ver_video", b -> b.writeUtf(v.id));
            Bajadas.vaciar(s);
            comprobar(apuntadas(h, op, "ver_video").size() == 1, "el mismo vídeo se apunta cada vez que se pide");
            m.reloj += Moviles.FOTO_CADA_MS;
            panel(op, "ver_video", b -> b.writeUtf(v.id));
            Bajadas.vaciar(s);
            comprobar(apuntadas(h, op, "ver_video").size() == 2, "pasados 10 minutos no se vuelve a apuntar");

            // un id que no vale, o una foto que no es vídeo: no sale nada
            comprobar(!panel(op, "ver_video", b -> b.writeUtf("../../etc")), "se acepta un id que no vale");
            DatosFotos.Foto foto = DatosFotos.de(s).nueva("e1e2e3e4e5e6e7e8", duena.getUUID(), 5L, 100, 10, 10);
            m.movil.clear();
            panel(op, "ver_video", b -> b.writeUtf(foto.id));
            Bajadas.vaciar(s);
            comprobar(trozosDe(m.movil, op, Videos.CLAVE + foto.id) == 0, "una foto sale como vídeo");

            // su propio vídeo no es una lectura de otro
            DatosFotos.Foto suyo = guardar(h, op);
            panel(op, "ver_video", b -> b.writeUtf(suyo.id));
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, op, Videos.CLAVE + suyo.id) != null, "el op no puede ver su propio vídeo");
            comprobar(apuntadas(h, op, "ver_video").size() == 2, "ver un vídeo propio queda apuntado como lectura");

            // uno que le han mandado a un chat suyo, o uno publicado en Minegram: tampoco es una lectura de otro
            DatosFotos.Foto enChat = guardar(h, duena), publicado = guardar(h, duena);
            Chat c = Chats.abrirPrivado(duena, op.getUUID());
            Chats.reiniciarTopes();
            comprobar(c != null && Fotos.mandar(duena, enChat.id, c.id), "no se manda el vídeo al chat con el op: la prueba no sirve");
            Minegram.reiniciarTopes();
            comprobar(Minegram.publicar(duena, publicado.id, "") == null, "no se publica el vídeo: la prueba no sirve");
            panel(op, "ver_video", b -> b.writeUtf(enChat.id));
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, op, Videos.CLAVE + enChat.id) != null, "el op no ve el vídeo de un chat suyo");
            panel(op, "ver_video", b -> b.writeUtf(publicado.id));
            Bajadas.vaciar(s);
            comprobar(bajado(m.movil, op, Videos.CLAVE + publicado.id) != null, "el op no ve un vídeo publicado");
            comprobar(apuntadas(h, op, "ver_video").size() == 2, "ver un vídeo de un chat suyo o publicado queda apuntado como lectura");
        });
        h.succeed();
    }

    /** Si mientras sale el vídeo deja de poder usar la sección (o se borra), se corta y se le dice que ya no está. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void verVideoSeCortaSinPermiso(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vc"), duena = jugador(h, "duena_vc");
        MinecraftServer s = h.getLevel().getServer();
        String id = "abcdef01234567c3";
        int largo = 40 * Subidas.TROZO + 100;
        Path p = Fotos.archivoVideo(s, id);
        DatosFotos d = DatosFotos.de(s);
        DatosFotos.Foto f = d.nueva(id, duena.getUUID(), 1, largo, 64, 80, 2000);
        try {
            byte[] datos = new byte[largo];
            new Random(5).nextBytes(datos);
            try {
                Files.createDirectories(p.getParent());
                Files.write(p, datos);
            } catch (java.io.IOException x) {
                throw new GameTestAssertException("no se puede escribir el vídeo de prueba: " + x);
            }
            montar(h, Set.of(op), List.of(op, duena), m -> {
                comprobar(panel(op, "ver_video", b -> b.writeUtf(id)), "el op no puede reproducir el vídeo");
                for (int i = 0; i < 3; i++) Bajadas.repartir(s);
                comprobar(Bajadas.pendiente(op.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo no está saliendo");
                // deja de ser op a mitad
                Panel.esOp = j -> false;
                for (int i = 0; i < 200; i++) Bajadas.repartir(s);
                int llegados = trozosDe(m.movil, op, Videos.CLAVE + id);
                comprobar(llegados < Subidas.trozos(largo) && llegados <= 3 + Bajadas.MIRAR_CADA, "sin permiso le sigue llegando el vídeo: " + llegados);
                comprobar(!Bajadas.pendiente(op.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo sigue en su cola");
                comprobar(noHay(m.movil, op, id), "no se le dice que ya no puede verlo");

                // vuelve a ser op y lo pide otra vez; a mitad, se borra: también se corta
                Panel.esOp = Set.of(op)::contains;
                m.movil.clear();
                comprobar(panel(op, "ver_video", b -> b.writeUtf(id)), "el op no puede volver a reproducir el vídeo");
                for (int i = 0; i < 3; i++) Bajadas.repartir(s);
                comprobar(Bajadas.pendiente(op.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo no vuelve a salir");
                d.quitar(f);
                for (int i = 0; i < 200; i++) Bajadas.repartir(s);
                llegados = trozosDe(m.movil, op, Videos.CLAVE + id);
                comprobar(llegados < Subidas.trozos(largo) && llegados <= 3 + Bajadas.MIRAR_CADA, "borrado le sigue llegando el vídeo: " + llegados);
                comprobar(!Bajadas.pendiente(op.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo borrado sigue en su cola");
                comprobar(noHay(m.movil, op, id), "no se le dice que el vídeo ya no está");
            });
        } finally {
            if (d.foto(id) != null) d.quitar(f);
            try {
                Files.deleteIfExists(p);
            } catch (java.io.IOException ignorada) {
            }
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ borrar desde moderación

    /**
     * Borrar un vídeo desde moderación quita el {@code .vid} y la miniatura, su publicación de Minegram y sus mensajes de
     * los chats (el que además tenía texto se queda con el texto); a la gente del chat le llega la lista al día.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void borrarVideoDesdeModeracion(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_bv"), duena = jugador(h, "duena_bv"), amigo = jugador(h, "amigo_bv");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, duena, amigo), m -> {
            DatosFotos.Foto v = guardar(h, duena);
            Path vid = Fotos.archivoVideo(s, v.id), mini = DatosFotos.carpeta(s).resolve(v.id + ".min.jpg");
            comprobar(Files.exists(vid) && Files.exists(mini), "no están los archivos del vídeo");
            Chat c = Chats.abrirPrivado(duena, amigo.getUUID());
            comprobar(c != null, "no se abre el chat");
            Chats.reiniciarTopes();
            comprobar(Fotos.mandar(duena, v.id, c.id), "no se manda el vídeo al chat");
            // otro mensaje con el vídeo pegado y texto, y uno normal
            CompoundTag adj = new CompoundTag();
            adj.putString("tipo", Fotos.TIPO);
            adj.putString("id", v.id);
            adj.putInt("ancho", v.ancho);
            adj.putInt("alto", v.alto);
            adj.putInt("duracion", v.duracion);
            Chats.reiniciarTopes();
            comprobar(Chats.enviarCon(duena, c.id, "mira qué vídeo", adj) != null, "no se manda el mensaje con texto y vídeo");
            Chats.reiniciarTopes();
            comprobar(Chats.enviar(amigo, c.id, "jaja"), "el amigo no puede escribir");
            Minegram.reiniciarTopes();
            comprobar(Minegram.publicar(duena, v.id, "mi vídeo") == null, "no se publica el vídeo");
            // en el mismo chat, otro vídeo y otra foto del amigo, que no se tocan
            DatosFotos.Foto otroVideo = guardar(h, amigo), otraFoto;
            try {
                otraFoto = Fotos.guardarYa(s, amigo.getUUID(), fotograma(90, 120, 3));
            } catch (Exception e) {
                throw new GameTestAssertException("no se puede guardar la foto de prueba: " + e);
            }
            Chats.reiniciarTopes();
            comprobar(Fotos.mandar(amigo, otroVideo.id, c.id), "el amigo no manda su vídeo");
            Chats.reiniciarTopes();
            comprobar(Fotos.mandar(amigo, otraFoto.id, c.id), "el amigo no manda su foto");
            long nSolo = mensajeCon(c, v.id, ""), nTexto = mensajeCon(c, v.id, "mira qué vídeo");
            comprobar(nSolo >= 0 && nTexto >= 0, "no están los mensajes con el vídeo: la prueba no sirve");
            int antes = c.mensajes.size();

            m.movil.clear();
            comprobar(panel(op, "borrar_foto", b -> {
                b.writeUtf(v.id);
                b.writeUtf("contenido no permitido");
            }), "no deja borrar el vídeo");
            comprobar(DatosFotos.de(s).foto(v.id) == null, "el vídeo sigue en el índice");
            comprobar(!Files.exists(vid) && !Files.exists(mini), "el .vid o la miniatura siguen en el disco");
            comprobar(DatosMinegram.de(s).deFoto(v.id) == null, "su publicación sigue en Minegram");
            boolean queda = false, texto = false;
            for (Mensaje x : c.mensajes) {
                if ("foto".equals(x.tipoAdjunto()) && v.id.equals(x.adjunto().getString("id"))) queda = true;
                if (x.texto().equals("mira qué vídeo") && x.adjunto() == null) texto = true;
            }
            comprobar(!queda, "en el chat sigue un mensaje con el vídeo borrado");
            comprobar(texto, "el mensaje que tenía texto se ha ido entero (o sigue con el vídeo)");
            comprobar(c.mensajes.size() == antes - 1, "no se ha quitado justo el mensaje que solo llevaba el vídeo: " + antes + " → " + c.mensajes.size());
            comprobar(m.movil.stream().anyMatch(e -> e.es(amigo, "chats", "chat")), "al amigo no le llega la lista de chats al día");
            // lo del amigo sigue: en el índice, en el disco y en el chat
            for (DatosFotos.Foto otra : List.of(otroVideo, otraFoto)) {
                comprobar(DatosFotos.de(s).foto(otra.id) != null, "se ha ido del índice " + otra.id + " (de otra persona)");
                Path archivo = otra.video() ? Fotos.archivoVideo(s, otra.id) : DatosFotos.carpeta(s).resolve(otra.id + ".jpg");
                comprobar(Files.exists(archivo) && Files.exists(DatosFotos.carpeta(s).resolve(otra.id + ".min.jpg")),
                        "se han ido del disco los archivos de " + otra.id + " (de otra persona)");
                comprobar(mensajeCon(c, otra.id, "") >= 0, "se ha ido del chat el mensaje con " + otra.id + " (de otra persona)");
                comprobar(Fotos.puedeVer(duena, otra.id), "la dueña ya no puede ver lo que le mandó el amigo");
            }
            // los del chat que están conectados se enteran: el mensaje que solo llevaba el vídeo se quita, el otro cambia
            for (ServerPlayer quien : List.of(duena, amigo)) {
                comprobar(m.movil.stream().anyMatch(e -> {
                    if (!e.es(quien, "chats", "quitado")) return false;
                    FriendlyByteBuf b = e.leer();
                    return b.readVarInt() == c.id && b.readLong() == nSolo;
                }), "a " + quien.getGameProfile().getName() + " no se le dice que se ha quitado el mensaje");
                comprobar(m.movil.stream().anyMatch(e -> {
                    if (!e.es(quien, "chats", "mensaje")) return false;
                    FriendlyByteBuf b = e.leer();
                    if (b.readVarInt() != c.id) return false;
                    Mensaje x = Mensaje.leer(b);
                    return x.n() == nTexto && x.adjunto() == null && !b.readBoolean();
                }), "a " + quien.getGameProfile().getName() + " no le llega (sin avisar) el mensaje sin el vídeo");
            }
            comprobar(apuntadas(h, op, "borrar_foto").size() == 1, "borrar el vídeo no queda apuntado");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ quitar el móvil

    /**
     * Quitar el móvil corta los vídeos: el que está a medio subir, el que está bajando, el que espera turno para
     * validarse y el que se está validando (ese acaba, pero no se guarda). Mientras dure no puede pedir ni subir vídeos.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarElMovilCortaLosVideos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_qv"), castigada = jugador(h, "castigada_qv"), otra = jugador(h, "otra_qv");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, castigada, otra), m -> {
            UUID id = castigada.getUUID();
            DatosFotos d = DatosFotos.de(s);
            byte[] datos = video(8);

            // a medio subir y bajando
            DatosFotos.Foto suyo = guardar(h, castigada);
            comprobar(movil(castigada, "fotos", "video", b -> b.writeUtf(suyo.id)), "no puede pedir su vídeo: la prueba no sirve");
            comprobar(Bajadas.pendiente(id, "fotos", Videos.CLAVE + suyo.id), "su vídeo no está saliendo: la prueba no sirve");
            Subidas.reiniciarTopes();
            empezar(castigada, 1, 200_000);
            comprobar(Subidas.aMedias(id, "camara", Videos.TIPO) == 1, "no empieza a subir un vídeo: la prueba no sirve");
            quitarMovil(op, castigada, 1);
            comprobar(Subidas.aMedias(id, "camara", Videos.TIPO) == 0, "sigue el vídeo a medio subir");
            comprobar(!Bajadas.pendiente(id, "fotos", Videos.CLAVE + suyo.id) && Bajadas.archivosEnCola(id) == 0, "le sigue bajando el vídeo");
            // mientras dure, nada
            comprobar(!movil(castigada, "fotos", "video", b -> b.writeUtf(suyo.id)), "sin móvil puede pedir un vídeo");
            Subidas.reiniciarTopes();
            empezar(castigada, 2, datos.length);
            comprobar(Subidas.aMedias(id, "camara", Videos.TIPO) == 0, "sin móvil empieza a subir un vídeo");
            quitarMovil(op, castigada, -1);

            // esperando turno y validándose: la validación va a mano
            List<Runnable> pendientes = new ArrayList<>();
            Videos.fondo = pendientes::add;
            m.movil.clear();
            subir(otra, 1, datos);
            subir(castigada, 3, datos);
            comprobar(Videos.validando() == 1 && Videos.enCola() == 1, "no hay uno validándose y otro esperando: la prueba no sirve ("
                    + Videos.validando() + ", " + Videos.enCola() + ")");
            quitarMovil(op, castigada, 1);
            comprobar(Videos.enCola() == 0, "el vídeo que esperaba turno sigue en la cola");
            comprobar(Subidas.CADUCADA.equals(resultado(m.movil, castigada, 3)), "al que esperaba turno no se le dice que se ha cortado: " + resultado(m.movil, castigada, 3));
            for (int k = 0; k < 20 && !pendientes.isEmpty(); k++) pendientes.remove(0).run();
            comprobar("hecha".equals(resultado(m.movil, otra, 1)), "el vídeo de otra no se guarda: " + resultado(m.movil, otra, 1));
            comprobar(d.videos(id) == 1, "se ha guardado un vídeo de quien no tiene móvil");
            quitarMovil(op, castigada, -1);

            // se está validando cuando se lo quitan: acaba, pero no se guarda (ni queda nada en el disco)
            m.movil.clear();
            Set<String> enDisco = archivos(s);
            subir(castigada, 4, datos);
            comprobar(pendientes.size() == 1 && Videos.validando() == 1, "su vídeo no se está validando: la prueba no sirve");
            quitarMovil(op, castigada, 1);
            pendientes.remove(0).run();
            comprobar(Subidas.CADUCADA.equals(resultado(m.movil, castigada, 4)), "el vídeo que se validaba se guarda sin móvil: " + resultado(m.movil, castigada, 4));
            comprobar(d.videos(id) == 1 && Videos.validando() == 0, "el vídeo que se validaba queda en la galería (o algo sigue validándose)");
            comprobar(archivos(s).equals(enDisco), "el .vid o la miniatura del vídeo que se validaba quedan en el disco");

            // un castigo corto: se lo quitan y se lo devuelven mientras se valida; tampoco se guarda
            quitarMovil(op, castigada, -1);
            m.movil.clear();
            subir(castigada, 5, datos);
            comprobar(pendientes.size() == 1 && Videos.validando() == 1, "su vídeo no se vuelve a validar: la prueba no sirve");
            quitarMovil(op, castigada, 1);
            quitarMovil(op, castigada, -1);
            pendientes.remove(0).run();
            comprobar(Subidas.CADUCADA.equals(resultado(m.movil, castigada, 5)), "con un castigo corto a mitad se guarda el vídeo: " + resultado(m.movil, castigada, 5));
            comprobar(d.videos(id) == 1 && archivos(s).equals(enDisco), "con un castigo corto a mitad queda el vídeo (en la galería o en el disco)");

            // y sin castigo, el siguiente se guarda
            m.movil.clear();
            subir(castigada, 6, datos);
            comprobar(pendientes.size() == 1, "su vídeo no se valida tras devolverle el móvil");
            pendientes.remove(0).run();
            comprobar("hecha".equals(resultado(m.movil, castigada, 6)) && d.videos(id) == 2, "tras el castigo no se guarda su vídeo: " + resultado(m.movil, castigada, 6));
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ silencio

    /** Silenciado no manda un vídeo a un chat ni lo publica con pie (sin pie, sí); sin silencio, todo vale. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void silencioYVideos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_sv"), bocas = jugador(h, "bocas_sv"), amiga = jugador(h, "amiga_sv");
        montar(h, Set.of(op), List.of(op, bocas, amiga), m -> {
            DatosFotos.Foto v = guardar(h, bocas);
            Chat c = Chats.abrirPrivado(bocas, amiga.getUUID());
            comprobar(c != null, "no se abre el chat");
            comprobar(Moderar.silenciar(op, bocas.getUUID(), 4), "no se silencia");
            int antes = c.mensajes.size();
            Chats.reiniciarTopes();
            movil(bocas, "fotos", "mandar", b -> {
                b.writeUtf(v.id);
                b.writeVarInt(c.id);
            });
            comprobar(c.mensajes.size() == antes && !v.chats.contains(c.id), "un silenciado manda un vídeo a un chat");
            Minegram.reiniciarTopes();
            comprobar(Minegram.SILENCIO.equals(Minegram.publicar(bocas, v.id, "mirad mi vídeo")), "un silenciado publica un vídeo con pie");
            comprobar(DatosMinegram.de(h.getLevel().getServer()).deFoto(v.id) == null, "se ha publicado igual");
            Minegram.reiniciarTopes();
            comprobar(Minegram.publicar(bocas, v.id, "") == null, "un silenciado no puede publicar su vídeo sin pie");
            // sin silencio, el control
            comprobar(Moderar.silenciar(op, bocas.getUUID(), -1), "no se quita el silencio");
            Chats.reiniciarTopes();
            movil(bocas, "fotos", "mandar", b -> {
                b.writeUtf(v.id);
                b.writeVarInt(c.id);
            });
            comprobar(c.mensajes.size() == antes + 1 && v.chats.contains(c.id), "sin silencio no manda el vídeo: la prueba no sirve");
        });
        h.succeed();
    }
}
