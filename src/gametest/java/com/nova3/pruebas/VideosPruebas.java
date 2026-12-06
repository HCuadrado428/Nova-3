package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.fotos.VideoArchivo;
import com.nova3.movil.fotos.Videos;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Los vídeos cortos en el servidor: la subida y todo lo que un cliente trucado podría mandar (fotogramas rotos,
 * medidas mentirosas, demasiados fotogramas, tiempos que no avanzan o absurdos, demasiado grande), los topes, borrar,
 * quién puede bajarlos, mandarlos a un chat y publicarlos en Minegram, y la bajada en flujo desde el disco (que nunca
 * carga el archivo entero). El trabajo de fondo se hace en el mismo hilo para poder mirarlo al momento.
 */
public class VideosPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(nombre.getBytes()), nombre));
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static MinecraftServer servidor(GameTestHelper h) {
        return h.getLevel().getServer();
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos) {
        boolean es(ServerPlayer j, String queApp, String queTipo) {
            return para.equals(j.getUUID()) && app.equals(queApp) && tipo.equals(queTipo);
        }

        FriendlyByteBuf leer() {
            return new FriendlyByteBuf(datos.copy());
        }
    }

    /** Hace algo (con todo el trabajo de fondo en este hilo) y devuelve lo que el servidor ha mandado mientras. */
    private static List<Envio> capturar(Runnable que) {
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        Executor fondoAntes = Fotos.fondo, discoAntes = Fotos.disco, videosAntes = Videos.fondo, bajadasAntes = Bajadas.disco;
        MovilRed.salida = (quien, b) -> enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b));
        Fotos.fondo = Runnable::run;
        Fotos.disco = Runnable::run;
        Videos.fondo = Runnable::run;
        Bajadas.disco = Runnable::run;
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
            Fotos.fondo = fondoAntes;
            Fotos.disco = discoAntes;
            Videos.fondo = videosAntes;
            Bajadas.disco = bajadasAntes;
        }
        return enviado;
    }

    private static FriendlyByteBuf ultimo(List<Envio> enviado, ServerPlayer j, String app, String tipo) {
        for (int i = enviado.size() - 1; i >= 0; i--)
            if (enviado.get(i).es(j, app, tipo)) return enviado.get(i).leer();
        return null;
    }

    private static boolean pedir(ServerPlayer j, String app, String accion, Consumer<FriendlyByteBuf> escribir) {
        return MovilRed.despachar(j, app, accion, buf(escribir));
    }

    private static void conOpcion(String clave, int valor, Runnable que) {
        int antes = Config.SERVIDOR.entero(clave);
        comprobar(Config.SERVIDOR.fijar(clave, String.valueOf(valor)), "la opción " + clave + " no existe o no admite " + valor);
        try {
            que.run();
        } finally {
            Config.SERVIDOR.fijar(clave, String.valueOf(antes));
        }
    }

    // ---- vídeos de prueba ----

    /** Un fotograma liso con un degradado que cambia con {@code k}. */
    private static byte[] fotograma(int w, int h, int k) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) px[y * w + x] = (((x + k * 7) * 255 / (w + 70)) << 16) | ((y * 255 / h) << 8) | ((k * 20) & 0xFF);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.85F);
    }

    /** Un fotograma de ruido (comprime muy mal). */
    private static byte[] ruido(int w, int h, long semilla) {
        Random r = new Random(semilla);
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = r.nextInt(0x1000000);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.98F);
    }

    private static int[] cada(int n, int ms) {
        int[] t = new int[n];
        for (int i = 0; i < n; i++) t[i] = i * ms;
        return t;
    }

    /** Un vídeo de {@code n} fotogramas de w×h a 10 por segundo. */
    private static byte[] video(int w, int h, int n) {
        List<byte[]> f = new ArrayList<>();
        for (int i = 0; i < n; i++) f.add(fotograma(w, h, i));
        return VideoArchivo.escribir(w, h, n * 100, cada(n, 100), f);
    }

    /** Un vídeo con esas medidas (en la cabecera), esa duración, esos tiempos y esos fotogramas. */
    private static byte[] video(int w, int h, int duracion, int[] tiempos, List<byte[]> fotogramas) {
        return VideoArchivo.escribir(w, h, duracion, tiempos, fotogramas);
    }

    private static List<byte[]> fotogramas(int w, int h, int n) {
        List<byte[]> f = new ArrayList<>();
        for (int i = 0; i < n; i++) f.add(fotograma(w, h, i));
        return f;
    }

    // ---- la subida, como la haría el cliente ----

    private static void empezar(ServerPlayer j, int ref, int total, int n) {
        pedir(j, "camara", "subir", b -> {
            b.writeUtf(Videos.TIPO);
            b.writeVarInt(ref);
            b.writeVarInt(total);
            b.writeVarInt(n);
        });
    }

    private static void trozo(ServerPlayer j, int ref, int i, byte[] datos) {
        pedir(j, "camara", "trozo", b -> {
            b.writeVarInt(ref);
            b.writeVarInt(i);
            b.writeByteArray(datos);
        });
    }

    /**
     * En qué acabó la subida {@code ref}: {@code hecha}, el motivo del primer fallo (los trozos que llegan después de
     * un fallo solo reciben «caducada»), {@code sigue} o {@code nada}.
     */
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

    /** Sube un vídeo entero y dice en qué acabó (sin el tope de una subida cada 3 s). */
    private static String subir(ServerPlayer j, int ref, byte[] datos) {
        int n = Subidas.trozos(datos.length);
        List<Envio> enviado = capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(j, ref, datos.length, n);
            for (int i = 0; i < n; i++) {
                if (i % Subidas.TROZOS_POR_SEGUNDO == Subidas.TROZOS_POR_SEGUNDO - 1) Subidas.reiniciarTopes();
                int desde = i * Subidas.TROZO;
                trozo(j, ref, i, Arrays.copyOfRange(datos, desde, Math.min(datos.length, desde + Subidas.TROZO)));
            }
        });
        return resultado(enviado, j, ref);
    }

    /** Sube un vídeo y devuelve su id (falla si no se guarda). */
    private static String subirVideo(GameTestHelper h, ServerPlayer j, int ref) {
        String r = subir(j, ref, video(90, 120, 12));
        comprobar(r.equals("hecha"), "un vídeo normal no se guarda: " + r);
        List<DatosFotos.Foto> suyas = DatosFotos.de(servidor(h)).pagina(j.getUUID(), Long.MAX_VALUE, 1);
        comprobar(!suyas.isEmpty() && suyas.get(0).video(), "el vídeo no está en el índice");
        return suyas.get(0).id;
    }

    private static Path archivo(GameTestHelper h, String id) {
        return Fotos.archivoVideo(servidor(h), id);
    }

    // ---- la bajada ----

    /** Lo que le ha llegado entero a ese jugador con esa clave, o null. */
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

    private static boolean noHay(List<Envio> enviado, ServerPlayer j, String id) {
        for (Envio e : enviado)
            if (e.es(j, "fotos", "no_hay") && e.leer().readUtf().equals(id)) return true;
        return false;
    }

    /** Pide un vídeo por esa app (como el cliente) y devuelve lo que le llega entero, o null si «no hay». */
    private static byte[] bajar(GameTestHelper h, ServerPlayer j, String app, String id) {
        String accion = app.equals("minegram") ? "foto_video" : "video";
        List<Envio> e = capturar(() -> {
            pedir(j, app, accion, b -> b.writeUtf(id));
            Bajadas.vaciar(servidor(h));
        });
        byte[] llega = bajado(e, j, Videos.CLAVE + id);
        comprobar((llega != null) != noHay(e, j, id), "al pedir un vídeo llega a la vez el vídeo y «no hay» (o ninguno)");
        return llega;
    }

    // ------------------------------------------------------------------ la subida

    /** Un vídeo llega por trozos, se valida, se vuelve a armar y se guarda con su índice de tiempos y su miniatura. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void subidaDeUnVideo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vs_ana");
        byte[] datos = video(90, 120, 12);
        List<Envio> enviado = new ArrayList<>();
        int n = Subidas.trozos(datos.length);
        enviado.addAll(capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(a, 3, datos.length, n);
            for (int i = n - 1; i >= 0; i--)
                trozo(a, 3, i, Arrays.copyOfRange(datos, i * Subidas.TROZO, Math.min(datos.length, (i + 1) * Subidas.TROZO)));
        }));
        comprobar(resultado(enviado, a, 3).equals("hecha"), "el vídeo no se guarda: " + resultado(enviado, a, 3));
        DatosFotos d = DatosFotos.de(servidor(h));
        comprobar(d.videos(a.getUUID()) == 1 && d.soloFotos(a.getUUID()) == 0, "no se cuenta como vídeo");
        DatosFotos.Foto f = d.pagina(a.getUUID(), Long.MAX_VALUE, 1).get(0);
        comprobar(f.video() && f.duracion == 1200 && f.ancho == 90 && f.alto == 120, "se apunta mal: " + f.duracion + " ms, " + f.ancho + "x" + f.alto);
        try {
            byte[] guardado = Files.readAllBytes(archivo(h, f.id));
            comprobar(guardado.length == f.bytes, "lo apuntado no es lo que ocupa el archivo");
            VideoArchivo.Indice ix = VideoArchivo.leer(guardado, Videos.limites());
            comprobar(ix.n() == 12 && ix.duracion == 1200 && Arrays.equals(ix.tiempos, cada(12, 100)), "el índice de tiempos no es el que se subió");
            for (int i = 0; i < ix.n(); i++)
                comprobar(Imagenes.leerJpeg(ix.fotograma(guardado, i), Videos.MAX_LADO).getWidth() == 90, "el fotograma " + i + " no está bien");
            byte[] mini = Files.readAllBytes(DatosFotos.carpeta(servidor(h)).resolve(f.id + ".min.jpg"));
            comprobar(Imagenes.leerJpeg(mini, Fotos.MINI_LADO).getHeight() == 120, "la miniatura no es el primer fotograma");
        } catch (Exception e) {
            throw new GameTestAssertException("no se puede leer el vídeo guardado: " + e);
        }
        FriendlyByteBuf nueva = ultimo(enviado, a, "fotos", "nueva");
        comprobar(nueva != null, "al dueño no le llega el vídeo nuevo");
        FotoInfo info = FotoInfo.leer(nueva);
        comprobar(info.id().equals(f.id) && info.duracion() == 1200 && info.video(), "lo que le llega no dice que es un vídeo ni cuánto dura");
        FriendlyByteBuf estado = ultimo(enviado, a, "camara", "estado");
        comprobar(estado != null, "no se le dice cómo va su galería");
        estado.readVarInt();
        estado.readVarInt();
        estado.readVarInt();
        comprobar(estado.readVarInt() == 1 && estado.readVarInt() == Videos.porJugador() && estado.readVarInt() == Videos.maxBytes()
                && estado.readVarInt() == Videos.maxSegundos(), "el estado no cuenta los vídeos ni sus topes");
        h.succeed();
    }

    /** Lo que un cliente trucado puede mandar como vídeo se rechaza con su motivo, y no se guarda nada. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void videosQueNoValen(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vn_ana");
        DatosFotos d = DatosFotos.de(servidor(h));
        int ref = 10;
        List<byte[]> f5 = fotogramas(64, 80, 5);

        // un fotograma roto: cortado a medias
        List<byte[]> rotos = fotogramas(64, 80, 5);
        rotos.set(2, Arrays.copyOf(rotos.get(2), rotos.get(2).length / 2));
        comprobar(subir(a, ref++, video(64, 80, 500, cada(5, 100), rotos)).equals("no_jpeg"), "un fotograma cortado se acepta");
        // un fotograma que no es una imagen
        List<byte[]> basura = fotogramas(64, 80, 5);
        byte[] b = new byte[3000];
        new Random(3).nextBytes(b);
        basura.set(4, b);
        comprobar(subir(a, ref++, video(64, 80, 500, cada(5, 100), basura)).equals("no_jpeg"), "un fotograma de basura se acepta");

        // medidas mentirosas: la cabecera dice una cosa y los fotogramas otra
        comprobar(subir(a, ref++, video(90, 120, 500, cada(5, 100), f5)).equals("medidas"), "fotogramas que no miden lo que dice el vídeo se aceptan");
        comprobar(subir(a, ref++, video(4000, 4000, 500, cada(5, 100), f5)).equals("medidas"), "un vídeo de 4000x4000 se acepta");
        comprobar(subir(a, ref++, video(8, 8, 500, cada(5, 100), f5)).equals("medidas"), "un vídeo de 8x8 se acepta");
        // un fotograma que dice medir 60000x60000 (solo la cabecera): se rechaza sin descomprimirlo
        List<byte[]> mentira = fotogramas(64, 80, 5);
        byte[] m = mentira.get(1).clone();
        for (int i = 2; i + 8 < m.length; i++)
            if ((m[i] & 0xFF) == 0xFF && (m[i + 1] & 0xFF) == 0xC0) {
                m[i + 5] = (byte) 0xEA;
                m[i + 6] = (byte) 0x60;
                m[i + 7] = (byte) 0xEA;
                m[i + 8] = (byte) 0x60;
                break;
            }
        mentira.set(1, m);
        long t0 = System.nanoTime();
        String r = subir(a, ref++, video(64, 80, 500, cada(5, 100), mentira));
        comprobar(r.equals("medidas"), "un fotograma con la cabecera mentirosa se acepta: " + r);
        comprobar((System.nanoTime() - t0) / 1_000_000L < 1500, "rechazarlo ha tardado demasiado: parece que se ha descomprimido");

        // demasiados fotogramas: más de los que caben en su duración, o ninguno
        comprobar(subir(a, ref++, video(64, 80, 1000, cada(40, 25), fotogramas(64, 80, 40))).equals(VideoArchivo.FOTOGRAMAS),
                "40 fotogramas en un segundo se aceptan");
        comprobar(subir(a, ref++, video(64, 80, 500, new int[0], List.of())).equals(VideoArchivo.FOTOGRAMAS), "un vídeo sin fotogramas se acepta");

        // tiempos que no avanzan o absurdos
        comprobar(subir(a, ref++, video(64, 80, 500, new int[]{0, 100, 100, 200, 300}, f5)).equals(VideoArchivo.TIEMPOS), "tiempos repetidos se aceptan");
        comprobar(subir(a, ref++, video(64, 80, 500, new int[]{0, 200, 100, 300, 400}, f5)).equals(VideoArchivo.TIEMPOS), "tiempos hacia atrás se aceptan");
        comprobar(subir(a, ref++, video(64, 80, 500, new int[]{50, 150, 250, 350, 450}, f5)).equals(VideoArchivo.TIEMPOS), "un vídeo que no empieza en 0 se acepta");
        comprobar(subir(a, ref++, video(64, 80, 500, new int[]{0, 10, 20, 30, 40}, f5)).equals(VideoArchivo.TIEMPOS), "fotogramas cada 10 ms se aceptan");
        comprobar(subir(a, ref++, video(64, 80, 400, cada(5, 100), f5)).equals(VideoArchivo.TIEMPOS), "un fotograma después del final se acepta");
        comprobar(subir(a, ref++, video(64, 80, 9000, new int[]{0, 100, 200, 300, 8000}, f5)).equals(VideoArchivo.TIEMPOS), "un hueco de 7 s se acepta");
        comprobar(subir(a, ref++, video(64, 80, 600_000, cada(5, 100), f5)).equals(VideoArchivo.TIEMPOS), "un vídeo de 10 minutos se acepta");
        comprobar(subir(a, ref++, video(64, 80, -5, cada(5, 100), f5)).equals(VideoArchivo.TIEMPOS), "una duración negativa se acepta");
        comprobar(subir(a, ref++, video(64, 80, 100, new int[]{0}, f5.subList(0, 1))).equals(VideoArchivo.TIEMPOS), "un vídeo de 0,1 s se acepta");

        // lo que no cuadra con el archivo
        byte[] bueno = video(64, 80, 5);
        byte[] pegado = Arrays.copyOf(bueno, bueno.length + 100);
        comprobar(subir(a, ref++, pegado).equals(VideoArchivo.NO_VALE), "un vídeo con algo pegado detrás se acepta");
        comprobar(subir(a, ref++, Arrays.copyOf(bueno, bueno.length - 10)).equals(VideoArchivo.NO_VALE), "un vídeo cortado se acepta");
        byte[] otraMagia = bueno.clone();
        otraMagia[0] = 'X';
        comprobar(subir(a, ref++, otraMagia).equals(VideoArchivo.NO_VALE), "algo que no es un vídeo se acepta");
        comprobar(subir(a, ref++, fotograma(64, 80, 1)).equals(VideoArchivo.NO_VALE), "una foto suelta se acepta como vídeo");

        // demasiado grande: un fotograma que pasa de su tope, y un vídeo que pasa del tope de la configuración
        List<byte[]> gordo = fotogramas(400, 400, 3);
        gordo.set(1, ruido(400, 400, 1));
        comprobar(gordo.get(1).length > Videos.MAX_FOTOGRAMA, "el fotograma de ruido de la prueba no es tan grande");
        comprobar(subir(a, ref++, video(400, 400, 300, cada(3, 100), gordo)).equals(VideoArchivo.GRANDE), "un fotograma enorme se acepta");
        int refGrande = ref++;
        conOpcion(Videos.MAX_KB, 256, () -> {
            List<byte[]> l = new ArrayList<>();
            for (int i = 0; i < 6; i++) l.add(ruido(240, 320, i));
            byte[] v = video(240, 320, 600, cada(6, 100), l);
            comprobar(v.length > 256 * 1024, "el vídeo de prueba no pasa del tope");
            comprobar(subir(a, refGrande, v).equals(Subidas.GRANDE), "un vídeo más grande que el tope se acepta");
        });

        comprobar(d.cuantas(a.getUUID()) == 0, "se ha guardado algo que no valía");
        comprobar(Subidas.aMedias(a.getUUID()) == 0, "alguna subida se ha quedado a medias");
        h.succeed();
    }

    /** Los vídeos tienen su propio tope por jugador (aparte de las fotos), y cuentan en el tope total de disco. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topesDeVideos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vt_ana");
        DatosFotos d = DatosFotos.de(servidor(h));
        conOpcion(Videos.POR_JUGADOR, 2, () -> {
            comprobar(subir(a, 1, video(64, 80, 4)).equals("hecha"), "el primer vídeo no se guarda");
            comprobar(subir(a, 2, video(64, 80, 4)).equals("hecha"), "el segundo vídeo no se guarda");
            comprobar(subir(a, 3, video(64, 80, 4)).equals(Fotos.LLENO), "con el tope de vídeos lleno se guarda otro");
            comprobar(d.videos(a.getUUID()) == 2, "hay " + d.videos(a.getUUID()) + " vídeos");
            // las fotos van aparte
            List<Envio> e = capturar(() -> {
                Subidas.reiniciarTopes();
                byte[] foto = fotograma(100, 100, 3);
                empezar2(a, 4, foto);
            });
            comprobar(resultado(e, a, 4).equals("hecha"), "con el tope de vídeos lleno no se pueden hacer fotos: " + resultado(e, a, 4));
            comprobar(d.soloFotos(a.getUUID()) == 1 && d.cuantas(a.getUUID()) == 3, "las fotos y los vídeos se cuentan mal");
        });
        // el tope total: un vídeo de mentira que ocupa más que 1 MB (solo en el índice)
        ServerPlayer b = jugador(h, "vt_beto");
        DatosFotos.Foto enorme = d.nueva("eeee0000eeee0000", UUID.nameUUIDFromBytes("vt_otro".getBytes()), 1, 2 * 1024 * 1024, 10, 10, 1000);
        try {
            conOpcion(Fotos.MAX_TOTAL_MB, 1, () ->
                    comprobar(subir(b, 1, video(64, 80, 4)).equals(Fotos.LLENO), "con el disco al tope se guarda otro vídeo"));
        } finally {
            d.quitar(enorme);
        }
        comprobar(d.videos(b.getUUID()) == 0, "con el tope total lleno ha entrado un vídeo");
        // con 0 no se puede grabar
        conOpcion(Videos.POR_JUGADOR, 0, () -> comprobar(subir(b, 2, video(64, 80, 4)).equals(Fotos.LLENO), "con el tope a 0 se guarda un vídeo"));
        // y cada jugador empieza un vídeo cada poco
        comprobar(subir(b, 3, video(64, 80, 4)).equals("hecha"), "sin topes no se guarda");
        byte[] otro = video(64, 80, 4);
        List<Envio> e = capturar(() -> empezar(b, 4, otro.length, Subidas.trozos(otro.length)));
        comprobar(resultado(e, b, 4).equals(Subidas.ESPERA), "se puede empezar otro vídeo justo después: " + resultado(e, b, 4));
        h.succeed();
    }

    private static void empezar2(ServerPlayer j, int ref, byte[] foto) {
        pedir(j, "camara", "subir", x -> {
            x.writeUtf(Fotos.TIPO);
            x.writeVarInt(ref);
            x.writeVarInt(foto.length);
            x.writeVarInt(Subidas.trozos(foto.length));
        });
        trozo(j, ref, 0, foto);
    }

    /** El dueño borra un vídeo: fuera del índice y del disco (vídeo y miniatura). Nadie más puede. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void borrarVideo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vb_ana"), b = jugador(h, "vb_beto");
        String id = subirVideo(h, a, 1);
        DatosFotos d = DatosFotos.de(servidor(h));
        Path vid = archivo(h, id), mini = DatosFotos.carpeta(servidor(h)).resolve(id + ".min.jpg");
        comprobar(Files.exists(vid) && Files.exists(mini), "no están los archivos del vídeo");
        capturar(() -> pedir(b, "fotos", "borrar", x -> x.writeUtf(id)));
        comprobar(d.foto(id) != null && Files.exists(vid), "otro ha podido borrar mi vídeo");
        List<Envio> e = capturar(() -> pedir(a, "fotos", "borrar", x -> x.writeUtf(id)));
        comprobar(d.foto(id) == null && d.videos(a.getUUID()) == 0, "el vídeo sigue en el índice");
        comprobar(!Files.exists(vid) && !Files.exists(mini), "los archivos del vídeo siguen en el disco");
        comprobar(ultimo(e, a, "fotos", "borrada") != null, "al dueño no se le dice que se ha borrado");
        comprobar(bajar(h, a, "fotos", id) == null, "un vídeo borrado se puede bajar");
        h.succeed();
    }

    /** El dueño y la gente de los chats donde se mandó pueden bajarlo entero; nadie más. La «foto entera» de un vídeo es su miniatura. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quienPuedeBajarUnVideo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vq_ana"), b = jugador(h, "vq_beto"), c = jugador(h, "vq_carla");
        String id = subirVideo(h, a, 1);
        byte[] guardado;
        try {
            guardado = Files.readAllBytes(archivo(h, id));
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede leer el vídeo: " + e);
        }
        comprobar(Arrays.equals(bajar(h, a, "fotos", id), guardado), "al dueño no le llega el vídeo como está guardado");
        comprobar(bajar(h, b, "fotos", id) == null, "alguien ajeno puede bajar mi vídeo");
        comprobar(bajar(h, b, "chats", id) == null, "alguien ajeno puede bajar mi vídeo por los chats");
        comprobar(bajar(h, b, "fotos", "0123456789abcdef") == null, "se puede bajar un vídeo que no existe");

        // la «foto entera» de un vídeo es su miniatura (no el archivo del vídeo)
        List<Envio> e = capturar(() -> {
            pedir(a, "fotos", "ver", x -> x.writeUtf(id));
            Bajadas.vaciar(servidor(h));
        });
        byte[] entera = bajado(e, a, "f:" + id);
        comprobar(entera != null && entera.length <= Fotos.MINI_BYTES, "pedir el vídeo como foto entera no da su miniatura");

        Chat grupo = Chats.crearGrupo(a, "vq grupo", List.of(b.getUUID()));
        comprobar(grupo != null, "no se crea el grupo");
        comprobar(bajar(h, b, "fotos", id) == null, "estar en un chat con el dueño deja ver vídeos que no se han mandado ahí");
        Chats.reiniciarTopes();
        capturar(() -> pedir(a, "fotos", "mandar", x -> {
            x.writeUtf(id);
            x.writeVarInt(grupo.id);
        }));
        comprobar(Arrays.equals(bajar(h, b, "chats", id), guardado), "alguien del grupo no puede bajar el vídeo que se mandó");
        comprobar(bajar(h, c, "fotos", id) == null, "alguien que no está en el grupo puede bajar el vídeo");
        Chats.salir(b, grupo.id);
        comprobar(bajar(h, b, "fotos", id) == null, "quien se ha salido del grupo sigue pudiendo bajar el vídeo");
        h.succeed();
    }

    /** Un vídeo se manda a un chat como una foto: el mensaje dice qué vídeo es y cuánto dura. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void mandarVideoAUnChat(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vm_ana"), b = jugador(h, "vm_beto");
        String id = subirVideo(h, a, 1);
        Chat c = Chats.abrirPrivado(a, b.getUUID());
        Chats.reiniciarTopes();
        List<Envio> e = capturar(() -> pedir(a, "fotos", "mandar", x -> {
            x.writeUtf(id);
            x.writeVarInt(c.id);
        }));
        FriendlyByteBuf m = ultimo(e, b, "chats", "mensaje");
        comprobar(m != null && m.readVarInt() == c.id, "al otro no le llega el mensaje con el vídeo");
        Mensaje msj = Mensaje.leer(m);
        CompoundTag adj = msj.adjunto();
        comprobar(msj.tipoAdjunto().equals(Fotos.TIPO) && adj.getString("id").equals(id) && adj.getInt("duracion") == 1200 && adj.getInt("ancho") == 90,
                "el mensaje no dice qué vídeo lleva ni cuánto dura: " + adj);
        comprobar(DatosFotos.de(servidor(h)).foto(id).chats.contains(c.id), "el vídeo no se apunta en el chat");
        com.nova3.movil.chats.Resumen r = null;
        for (Envio x : e)
            if (x.es(b, "chats", "chat")) r = com.nova3.movil.chats.Resumen.leer(x.leer());
        comprobar(r != null && r.ultimoTipo().equals(Videos.TIPO), "en la lista de chats lo último no sale como vídeo: " + (r == null ? null : r.ultimoTipo()));
        // uno ajeno no se puede mandar
        String deB = subirVideo(h, b, 2);
        Chats.reiniciarTopes();
        int antes = c.mensajes.size();
        capturar(() -> pedir(a, "fotos", "mandar", x -> {
            x.writeUtf(deB);
            x.writeVarInt(c.id);
        }));
        comprobar(c.mensajes.size() == antes, "se puede mandar un vídeo ajeno");
        h.succeed();
    }

    /** Un vídeo se publica en Minegram: la publicación dice que es un vídeo y cualquiera con móvil lo puede bajar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void publicarVideoEnMinegram(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vg_ana"), b = jugador(h, "vg_beto");
        String id = subirVideo(h, a, 1);
        comprobar(bajar(h, b, "minegram", id) == null, "antes de publicarlo otro puede bajar el vídeo por Minegram");
        Minegram.reiniciarTopes();
        List<Envio> e = capturar(() -> pedir(a, "minegram", "publicar", x -> {
            x.writeUtf(id);
            x.writeUtf("Mi vídeo");
        }));
        FriendlyByteBuf r = ultimo(e, a, "minegram", "publicada");
        comprobar(r != null && r.readUtf().isEmpty(), "no se puede publicar un vídeo propio");
        FriendlyByteBuf pub = ultimo(e, a, "minegram", "publicacion");
        comprobar(pub != null, "no llega la publicación");
        com.nova3.movil.minegram.Info.Publicacion p = com.nova3.movil.minegram.Info.Publicacion.leer(pub);
        comprobar(p.foto().equals(id) && p.video() && p.duracion() == 1200, "la publicación no dice que es un vídeo de 1,2 s");
        byte[] llega = bajar(h, b, "minegram", id);
        comprobar(llega != null && llega.length == DatosFotos.de(servidor(h)).foto(id).bytes, "publicado, otro no puede bajar el vídeo");
        // borrar el vídeo de la galería quita la publicación y vuelve a ser privado
        capturar(() -> pedir(a, "fotos", "borrar", x -> x.writeUtf(id)));
        comprobar(!Minegram.publica(servidor(h), id), "borrado el vídeo, sigue publicado");
        comprobar(bajar(h, b, "minegram", id) == null, "borrado el vídeo, se puede bajar");
        h.succeed();
    }

    // ------------------------------------------------------------------ la bajada en flujo

    /**
     * Un archivo más grande que el tope de la cola sale entero, leído del disco de trozo en trozo: en memoria nunca hay
     * más de un trozo, y nunca se lee más de un trozo de una vez.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bajadaEnFlujo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vf_ana");
        MinecraftServer s = servidor(h);
        Path p = DatosFotos.carpeta(s).resolve("prueba_flujo.bin");
        byte[] datos = new byte[6 * 1024 * 1024 + 1234];
        new Random(7).nextBytes(datos);
        try {
            Files.createDirectories(p.getParent());
            Files.write(p, datos);
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede escribir el archivo de prueba: " + e);
        }
        comprobar(datos.length > Bajadas.MAX_EN_COLA, "el archivo de prueba no pasa del tope de la cola");
        long[] maxMemoria = {0};
        List<Envio> e = capturar(() -> {
            comprobar(Bajadas.mandarArchivo(a, "fotos", "v:flujo", p, datos.length), "no se pone en cola un archivo grande");
            comprobar(Bajadas.enCola(a.getUUID()) == 0, "el archivo cuenta como si estuviera en memoria");
            for (int i = 0; i < 10000 && Bajadas.pendiente(a.getUUID(), "fotos", "v:flujo"); i++) {
                maxMemoria[0] = Math.max(maxMemoria[0], Bajadas.bytesEnMemoria(a.getUUID()));
                Bajadas.repartir(s);
            }
        });
        comprobar(maxMemoria[0] <= Subidas.TROZO, "en memoria ha llegado a haber " + maxMemoria[0] + " bytes del archivo");
        comprobar(Bajadas.mayorLectura() <= Subidas.TROZO, "se han leído " + Bajadas.mayorLectura() + " bytes de una vez");
        comprobar(Arrays.equals(bajado(e, a, "v:flujo"), datos), "el archivo no llega igual que está en el disco");

        // si desaparece mientras sale, se deja de mandar (y no se rompe nada)
        List<Envio> e2 = capturar(() -> {
            comprobar(Bajadas.mandarArchivo(a, "fotos", "v:flujo2", p, datos.length), "no se pone en cola otra vez");
            Bajadas.repartir(s);
            try {
                Files.delete(p);
            } catch (java.io.IOException x) {
                throw new GameTestAssertException("no se puede borrar el archivo de prueba: " + x);
            }
            for (int i = 0; i < 400; i++) Bajadas.repartir(s);
        });
        comprobar(!Bajadas.pendiente(a.getUUID(), "fotos", "v:flujo2"), "un archivo borrado sigue en la cola");
        comprobar(bajado(e2, a, "v:flujo2") == null, "de un archivo borrado llega algo entero");
        h.succeed();
    }

    /** Un archivo que no mide lo que se dijo no sale, y cada jugador tiene un tope de archivos en cola. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topesDeLaBajadaEnFlujo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vf_beto");
        MinecraftServer s = servidor(h);
        Path p = DatosFotos.carpeta(s).resolve("prueba_flujo_b.bin");
        byte[] datos = new byte[100_000];
        try {
            Files.createDirectories(p.getParent());
            Files.write(p, datos);
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede escribir el archivo de prueba: " + e);
        }
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaAntes = MovilRed.salida;
        Executor antes = Bajadas.disco;
        List<Runnable> enEspera = new ArrayList<>();
        Bajadas.disco = enEspera::add;
        MovilRed.salida = (q, x) -> {};
        try {
            for (int i = 0; i < Bajadas.ARCHIVOS_POR_JUGADOR; i++)
                comprobar(Bajadas.mandarArchivo(a, "fotos", "v:t" + i, p, datos.length), "no cabe el archivo " + i);
            comprobar(!Bajadas.mandarArchivo(a, "fotos", "v:otro", p, datos.length), "un jugador puede tener más archivos en cola que el tope");
            comprobar(!Bajadas.mandarArchivo(a, "fotos", "v:enorme", p, Bajadas.MAX_ARCHIVO + 1), "se acepta un archivo más grande que el tope");
            comprobar(enEspera.size() == Bajadas.ARCHIVOS_POR_JUGADOR, "se lee más de un trozo por delante: " + enEspera.size());
            Bajadas.olvidar(a.getUUID());
            for (Runnable r : enEspera) r.run();
        } finally {
            Bajadas.disco = antes;
            MovilRed.salida = salidaAntes;
        }
        // dice que mide más de lo que mide: no sale nada
        List<Envio> e = capturar(() -> {
            comprobar(Bajadas.mandarArchivo(a, "fotos", "v:miente", p, datos.length + 5), "no se pone en cola");
            for (int i = 0; i < 50; i++) Bajadas.repartir(s);
        });
        comprobar(bajado(e, a, "v:miente") == null && !Bajadas.pendiente(a.getUUID(), "fotos", "v:miente"),
                "sale un archivo que no mide lo que se dijo");
        try {
            Files.deleteIfExists(p);
        } catch (java.io.IOException ignorada) {
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ el índice

    /** La duración de un vídeo se guarda en el índice y vuelve igual; la limpieza respeta los vídeos del índice. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void indiceYLimpieza(GameTestHelper h) {
        UUID dueno = UUID.nameUUIDFromBytes("vi_ana".getBytes());
        DatosFotos d = new DatosFotos();
        d.nueva("00000000000000a1", dueno, 5, 1000, 64, 80, 2500);
        d.nueva("00000000000000a2", dueno, 6, 1000, 64, 80);
        DatosFotos vuelta = DatosFotos.cargar(d.save(new CompoundTag()));
        comprobar(vuelta.foto("00000000000000a1").duracion == 2500 && vuelta.foto("00000000000000a2").duracion == 0, "la duración no vuelve del disco");
        comprobar(vuelta.videos(dueno) == 1 && vuelta.soloFotos(dueno) == 1, "al leerlo no se cuentan bien los vídeos");

        ServerPlayer a = jugador(h, "vi_beto");
        MinecraftServer s = servidor(h);
        String id = subirVideo(h, a, 1);
        Path suelto = DatosFotos.carpeta(s).resolve("00000000c0ffee00.vid");
        try {
            Files.write(suelto, new byte[]{1, 2, 3});
            capturar(() -> Fotos.limpiarCarpeta(s, true));
            comprobar(!Files.exists(suelto), "no se borra un vídeo suelto que no está en el índice");
            comprobar(Files.exists(archivo(h, id)), "se ha borrado un vídeo del índice");
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede escribir el archivo de prueba: " + e);
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ armar lo grabado (cliente, Java puro)

    private static VideoArchivo.Indice leerBien(byte[] datos, VideoArchivo.Limites l, String que) {
        try {
            return VideoArchivo.leer(datos, l);
        } catch (Imagenes.NoVale e) {
            throw new GameTestAssertException(que + ": el servidor lo rechazaría por " + e.getMessage());
        }
    }

    /**
     * Lo que arma el cliente al parar de grabar pasa siempre las reglas del servidor: un parón de más de 3 s (en medio o
     * al final) se rellena repitiendo el fotograma anterior, sin pasar de los fotogramas por segundo; el primero empieza
     * en 0; la duración no pasa de la máxima; y si no cabe, se quitan fotogramas del final.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void armarLoGrabado(GameTestHelper h) {
        VideoArchivo.Limites l = Videos.limites(15);
        int max = 4096 * 1024;
        List<byte[]> f = fotogramas(64, 80, 5);
        int[] conParon = {0, 100, 200, 5200, 5300};
        // tal cual, el servidor lo rechaza
        boolean rechazado = false;
        try {
            VideoArchivo.leer(video(64, 80, 5400, conParon, f), l);
        } catch (Imagenes.NoVale e) {
            rechazado = e.getMessage().equals(VideoArchivo.TIEMPOS);
        }
        comprobar(rechazado, "un vídeo con un parón de 5 s debería rechazarse si no se rellena");
        VideoArchivo.Armado a = VideoArchivo.armar(64, 80, conParon, f, 5400, 100, max, l);
        comprobar(a != null, "con un parón en medio no se arma nada");
        VideoArchivo.Indice ix = leerBien(a.datos(), l, "con un parón en medio");
        comprobar(ix.duracion == 5400 && a.duracion() == 5400, "el vídeo no dura lo que se grabó: " + ix.duracion);
        comprobar(ix.n() > 5 && ix.n() <= l.maxFotogramas(5400), "no se ha rellenado el parón: " + ix.n() + " fotogramas");
        comprobar(Arrays.equals(ix.fotograma(a.datos(), ix.en(3000)), f.get(2)), "durante el parón no se ve el fotograma de antes");
        comprobar(Arrays.equals(ix.fotograma(a.datos(), ix.en(5250)), f.get(3)), "después del parón no sigue el vídeo");
        for (int t : ix.tiempos) comprobar(t % 100 == 0, "una marca de relleno no va en su hueco: " + t);

        // el primer fotograma no llegó a tiempo: el siguiente empieza en 0
        VideoArchivo.Armado b = VideoArchivo.armar(64, 80, new int[]{300, 400, 500}, f.subList(0, 3), 900, 100, max, l);
        comprobar(b != null && b.tiempos()[0] == 0, "no empieza en 0");
        leerBien(b.datos(), l, "sin el primer fotograma");
        // un parón al final (el juego se quedó colgado y se paró por tiempo)
        VideoArchivo.Armado c = VideoArchivo.armar(64, 80, new int[]{0, 100}, f.subList(0, 2), 7000, 100, max, l);
        comprobar(c != null && c.duracion() == 7000, "con un parón al final no dura lo que se grabó");
        leerBien(c.datos(), l, "con un parón al final");
        // más largo que lo que se admite: se corta
        VideoArchivo.Armado d = VideoArchivo.armar(64, 80, cada(5, 100), f, 60_000, 100, max, l);
        comprobar(d != null && d.duracion() <= l.maxDuracion(), "pasa de la duración máxima: " + (d == null ? -1 : d.duracion()));
        leerBien(d.datos(), l, "más largo que el máximo");
        // no cabe: fuera los del final, y lo que queda vale
        int tope = VideoArchivo.cabecera(3) + f.get(0).length + f.get(1).length + f.get(2).length;
        VideoArchivo.Armado e = VideoArchivo.armar(64, 80, cada(5, 100), f, 500, 100, tope, l);
        comprobar(e != null && e.datos().length <= tope && e.tiempos().length == 3, "lo que no cabe no se recorta bien");
        leerBien(e.datos(), l, "recortado para que quepa");
        // demasiado corto, o sin fotogramas: nada
        comprobar(VideoArchivo.armar(64, 80, new int[]{0}, f.subList(0, 1), 100, 100, max, l) == null, "se arma un vídeo de 0,1 s");
        comprobar(VideoArchivo.armar(64, 80, new int[0], List.of(), 1000, 100, max, l) == null, "se arma un vídeo sin fotogramas");
        h.succeed();
    }

    // ------------------------------------------------------------------ lo que se admite al empezar

    private static void cancelar(ServerPlayer j, int ref) {
        pedir(j, "camara", "cancelar", b -> b.writeVarInt(ref));
    }

    /** Sube un vídeo entero, sin capturar nada (quien llama ya lo hace). */
    private static void subirSin(ServerPlayer j, int ref, byte[] datos) {
        int n = Subidas.trozos(datos.length);
        empezar(j, ref, datos.length, n);
        for (int i = 0; i < n; i++)
            trozo(j, ref, i, Arrays.copyOfRange(datos, i * Subidas.TROZO, Math.min(datos.length, (i + 1) * Subidas.TROZO)));
    }

    /**
     * Lo que no se va a poder guardar se rechaza al empezar, antes de mandar un solo trozo: el tope de vídeos del
     * jugador y, entre todos, lo que puede haber a medias en la memoria del servidor.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void seRechazaAlEmpezar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ve_ana"), b = jugador(h, "ve_beto");
        int total = 600 * 1024, n = Subidas.trozos(total);
        conOpcion(Videos.POR_JUGADOR, 0, () -> {
            List<Envio> e = capturar(() -> {
                Subidas.reiniciarTopes();
                empezar(a, 1, total, n);
            });
            comprobar(resultado(e, a, 1).equals(Fotos.LLENO), "con el tope de vídeos lleno se empieza a subir: " + resultado(e, a, 1));
            comprobar(Subidas.aMedias(a.getUUID()) == 0, "se ha quedado algo a medias");
        });
        conOpcion(Subidas.MAX_MB_A_MEDIAS, 1, () -> {
            List<Envio> e = capturar(() -> {
                Subidas.reiniciarTopes();
                empezar(a, 2, total, n);
                comprobar(Subidas.bytesAMedias() >= total, "lo que está a medias no se cuenta");
                empezar(b, 3, total, n);
                cancelar(a, 2);
                empezar(b, 4, total, n);
                cancelar(b, 4);
            });
            comprobar(resultado(e, a, 2).equals("sigue"), "la primera subida no empieza: " + resultado(e, a, 2));
            comprobar(resultado(e, b, 3).equals(Subidas.OCUPADO), "se pasa del tope de lo que puede haber a medias: " + resultado(e, b, 3));
            comprobar(resultado(e, b, 4).equals("sigue"), "al cancelar la otra no queda sitio: " + resultado(e, b, 4));
        });
        comprobar(Subidas.aMedias(a.getUUID()) == 0 && Subidas.aMedias(b.getUUID()) == 0, "se ha quedado algo a medias");
        h.succeed();
    }

    /** Cada jugador empieza un vídeo cada {@link Videos#MS_ENTRE_VIDEOS} ms: antes, «espera»; después, sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void esperaEntreVideos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vw_ana");
        java.util.function.LongSupplier antes = Subidas.ahora;
        long[] t = {5_000_000L};
        Subidas.ahora = () -> t[0];
        try {
            byte[] v = video(64, 80, 4);
            List<Envio> e = capturar(() -> {
                Subidas.reiniciarTopes();
                subirSin(a, 1, v);
                t[0] += Videos.MS_ENTRE_VIDEOS - 1000;
                subirSin(a, 2, v);
                t[0] += 1000;
                subirSin(a, 3, v);
            });
            comprobar(resultado(e, a, 1).equals("hecha"), "el primer vídeo no se guarda: " + resultado(e, a, 1));
            comprobar(resultado(e, a, 2).equals(Subidas.ESPERA), "se puede empezar otro vídeo enseguida: " + resultado(e, a, 2));
            comprobar(resultado(e, a, 3).equals("hecha"), "pasado el tiempo no se puede subir otro: " + resultado(e, a, 3));
        } finally {
            Subidas.ahora = antes;
        }
        h.succeed();
    }

    /**
     * Validar no se acapara: uno por jugador a la vez, unos pocos esperando turno entre todos (no se rechazan), y si no
     * queda sitio, «ocupado» al empezar. Al acabar uno empieza el siguiente, y al final se han guardado todos.
     */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void colaDeValidacion(GameTestHelper h) {
        int n = Videos.A_LA_VEZ + Videos.EN_COLA;
        List<ServerPlayer> js = new ArrayList<>();
        for (int i = 0; i <= n; i++) js.add(jugador(h, "vc_" + i));
        byte[] v = video(64, 80, 4);
        List<Runnable> pendientes = new ArrayList<>();
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaAntes = MovilRed.salida;
        Executor fondoAntes = Fotos.fondo, discoAntes = Fotos.disco, videosAntes = Videos.fondo, bajadasAntes = Bajadas.disco;
        MovilRed.salida = (quien, b) -> enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b));
        Fotos.fondo = Runnable::run;
        Fotos.disco = Runnable::run;
        Bajadas.disco = Runnable::run;
        Videos.fondo = pendientes::add;
        try {
            Subidas.reiniciarTopes();
            for (int i = 0; i < n; i++) subirSin(js.get(i), 1, v);
            comprobar(Videos.validando() == Videos.A_LA_VEZ && Videos.enCola() == Videos.EN_COLA,
                    "se validan " + Videos.validando() + " y esperan " + Videos.enCola());
            comprobar(pendientes.size() == Videos.A_LA_VEZ, "se ha puesto a validar más de los que se pueden a la vez: " + pendientes.size());
            for (int i = 0; i < n; i++)
                comprobar(resultado(enviado, js.get(i), 1).equals("sigue"), "un vídeo que espera turno se rechaza: " + resultado(enviado, js.get(i), 1));
            // no queda sitio: «ocupado» al empezar, sin recibir nada
            empezar(js.get(n), 1, v.length, Subidas.trozos(v.length));
            comprobar(resultado(enviado, js.get(n), 1).equals(Fotos.OCUPADO), "sin sitio en la cola se empieza a subir: " + resultado(enviado, js.get(n), 1));
            // uno por jugador: el que tiene uno validándose no puede empezar otro
            Subidas.reiniciarTopes();
            empezar(js.get(0), 2, v.length, Subidas.trozos(v.length));
            comprobar(resultado(enviado, js.get(0), 2).equals(Fotos.OCUPADO), "con un vídeo validándose se empieza otro: " + resultado(enviado, js.get(0), 2));
            // se van validando: cada uno que acaba da paso al siguiente
            for (int k = 0; k < 100 && !pendientes.isEmpty(); k++) pendientes.remove(0).run();
            for (int i = 0; i < n; i++)
                comprobar(resultado(enviado, js.get(i), 1).equals("hecha"), "el vídeo " + i + " no se guarda: " + resultado(enviado, js.get(i), 1));
            comprobar(Videos.validando() == 0 && Videos.enCola() == 0, "se queda algo validándose o en la cola");
        } finally {
            MovilRed.salida = salidaAntes;
            Fotos.fondo = fondoAntes;
            Fotos.disco = discoAntes;
            Videos.fondo = videosAntes;
            Bajadas.disco = bajadasAntes;
            Fotos.reiniciar();
        }
        h.succeed();
    }

    /** Un fotograma de ruido con esa calidad. */
    private static byte[] ruido(int w, int h, long semilla, float calidad) {
        Random r = new Random(semilla);
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = r.nextInt(0x1000000);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), calidad);
    }

    /** Validar cada vídeo tiene un presupuesto de compresiones y de tiempo: si se pasa, se rechaza con «lento». */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400)
    public void presupuestoDeValidacion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vp_ana");
        long plazo = Videos.plazoMs;
        int porFotograma = Videos.codificacionesPorFotograma, extra = Videos.codificacionesExtra;
        try {
            Videos.plazoMs = 0;
            comprobar(subir(a, 1, video(64, 80, 5)).equals(Videos.LENTO), "sin tiempo, el vídeo se valida igual");
            Videos.plazoMs = plazo;
            conOpcion(Videos.MAX_KB, 256, () -> {
                // fotogramas de ruido poco comprimidos: al volver a comprimirlos con más calidad no caben a la primera
                List<byte[]> l = new ArrayList<>();
                int bytes = VideoArchivo.cabecera(40);
                for (int i = 0; i < 40; i++) {
                    byte[] f = ruido(100, 130, i, 0.5F);
                    if (bytes + f.length > 240 * 1024) break;
                    bytes += f.length;
                    l.add(f);
                }
                comprobar(l.size() >= 5, "el vídeo de ruido de la prueba tiene muy pocos fotogramas: " + l.size());
                byte[] v = video(100, 130, l.size() * 100, cada(l.size(), 100), l);
                Videos.codificacionesPorFotograma = 1;
                Videos.codificacionesExtra = 0;
                comprobar(subir(a, 2, v).equals(Videos.LENTO), "un vídeo que no cabe a la primera pasa con una compresión por fotograma");
                Videos.codificacionesPorFotograma = porFotograma;
                Videos.codificacionesExtra = extra;
                String r = subir(a, 3, v);
                comprobar(r.equals("hecha"), "con el presupuesto normal el mismo vídeo no se guarda: " + r);
            });
        } finally {
            Videos.plazoMs = plazo;
            Videos.codificacionesPorFotograma = porFotograma;
            Videos.codificacionesExtra = extra;
        }
        comprobar(DatosFotos.de(servidor(h)).videos(a.getUUID()) == 1, "se ha guardado algo que no valía");
        h.succeed();
    }

    // ------------------------------------------------------------------ la bajada: turnos, permisos y fallos

    private static Path archivoDePrueba(GameTestHelper h, String nombre, int largo) {
        Path p = DatosFotos.carpeta(servidor(h)).resolve(nombre);
        byte[] datos = new byte[largo];
        new Random(largo).nextBytes(datos);
        try {
            Files.createDirectories(p.getParent());
            Files.write(p, datos);
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede escribir el archivo de prueba: " + e);
        }
        return p;
    }

    private static int trozosDe(List<Envio> enviado, ServerPlayer j, String clave) {
        int n = 0;
        for (Envio e : enviado)
            if (e.es(j, "fotos", "bajada") && e.leer().readUtf().equals(clave)) n++;
        return n;
    }

    /** Una miniatura no espera detrás de un vídeo entero: lo de cada jugador sale por turnos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void loPequenoNoEspera(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vy_ana");
        MinecraftServer s = servidor(h);
        Path p = archivoDePrueba(h, "prueba_turnos.bin", 1024 * 1024);
        byte[] mini = new byte[2000];
        List<Envio> e = capturar(() -> {
            comprobar(Bajadas.mandarArchivo(a, "fotos", "v:turnos", p, 1024 * 1024), "no se pone el vídeo en cola");
            comprobar(Bajadas.mandar(a, "fotos", "m:turnos", mini), "no se pone la miniatura en cola");
            for (int i = 0; i < 3; i++) Bajadas.repartir(s);
        });
        comprobar(bajado(e, a, "m:turnos") != null, "la miniatura espera detrás del vídeo");
        comprobar(trozosDe(e, a, "v:turnos") >= 1, "el vídeo no avanza mientras sale la miniatura");
        Bajadas.olvidar(a.getUUID());
        try {
            Files.deleteIfExists(p);
        } catch (java.io.IOException ignorada) {
        }
        h.succeed();
    }

    /**
     * Mientras sale un vídeo se vuelve a mirar cada pocos trozos si aún puede verlo: quien se sale del chat a mitad deja
     * de recibirlo (y se le dice que ya no está). Quien se va del servidor a mitad no deja nada en memoria.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bajadaQueSeCorta(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vk_ana"), b = jugador(h, "vk_beto");
        MinecraftServer s = servidor(h);
        DatosFotos d = DatosFotos.de(s);
        String id = "abcdef01234567a1";
        int largo = 40 * Subidas.TROZO + 100;
        Path p = Fotos.archivoVideo(s, id);
        DatosFotos.Foto f = d.nueva(id, a.getUUID(), 1, largo, 64, 80, 2000);
        try {
            byte[] datos = new byte[largo];
            new Random(11).nextBytes(datos);
            try {
                Files.createDirectories(p.getParent());
                Files.write(p, datos);
            } catch (java.io.IOException x) {
                throw new GameTestAssertException("no se puede escribir el vídeo de prueba: " + x);
            }
            Chat grupo = Chats.crearGrupo(a, "vk grupo", List.of(b.getUUID()));
            comprobar(grupo != null, "no se crea el grupo");
            Chats.reiniciarTopes();
            capturar(() -> comprobar(Fotos.mandar(a, id, grupo.id), "no se manda el vídeo al grupo"));
            List<Envio> e = capturar(() -> {
                pedir(b, "chats", "video", x -> x.writeUtf(id));
                for (int i = 0; i < 3; i++) Bajadas.repartir(s);
                comprobar(Bajadas.pendiente(b.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo no está saliendo");
                Chats.salir(b, grupo.id);
                for (int i = 0; i < 200; i++) Bajadas.repartir(s);
            });
            int llegados = trozosDe(e, b, Videos.CLAVE + id);
            comprobar(llegados < Subidas.trozos(largo), "quien se ha salido del chat recibe el vídeo entero");
            comprobar(llegados <= 3 + Bajadas.MIRAR_CADA, "se siguen mandando trozos mucho después de salir del chat: " + llegados);
            comprobar(!Bajadas.pendiente(b.getUUID(), "fotos", Videos.CLAVE + id), "el vídeo sigue en su cola");
            comprobar(noHay(e, b, id), "no se le dice que ya no puede verlo");

            // el dueño se va a mitad: nada en memoria
            capturar(() -> {
                pedir(a, "fotos", "video", x -> x.writeUtf(id));
                for (int i = 0; i < 3; i++) Bajadas.repartir(s);
                comprobar(Bajadas.pendiente(a.getUUID(), "fotos", Videos.CLAVE + id), "al dueño no le sale el vídeo");
                Bajadas.olvidar(a.getUUID());
                Subidas.olvidar(a.getUUID());
            });
            comprobar(Bajadas.bytesEnMemoria(a.getUUID()) == 0 && Bajadas.archivosEnCola(a.getUUID()) == 0
                    && !Bajadas.pendiente(a.getUUID(), "fotos", Videos.CLAVE + id), "al irse a mitad queda algo en memoria");
        } finally {
            d.quitar(f);
            try {
                Files.deleteIfExists(p);
            } catch (java.io.IOException ignorada) {
            }
        }
        h.succeed();
    }

    private static boolean sinVideo(List<Envio> enviado, ServerPlayer j, String id) {
        for (Envio e : enviado)
            if (e.es(j, "fotos", "sin_video") && e.leer().readUtf().equals(id)) return true;
        return false;
    }

    /** Si el servidor no puede mandar un vídeo (demasiados en camino, o no se puede leer), se lo dice al cliente. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void videoQueNoSePuedeMandar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "vx_ana");
        MinecraftServer s = servidor(h);
        DatosFotos d = DatosFotos.de(s);
        // está en el índice pero su archivo no se puede leer
        String id = "abcdef01234567b2";
        DatosFotos.Foto f = d.nueva(id, a.getUUID(), 1, 50_000, 64, 80, 2000);
        Path p = archivoDePrueba(h, "prueba_sin_video.bin", 1000);
        try {
            List<Envio> e = capturar(() -> {
                pedir(a, "fotos", "video", x -> x.writeUtf(id));
                for (int i = 0; i < 5; i++) Bajadas.repartir(s);
            });
            comprobar(sinVideo(e, a, id), "de un vídeo que no se puede leer no se le dice nada");
            comprobar(!Bajadas.pendiente(a.getUUID(), "fotos", Videos.CLAVE + id), "un vídeo que no se puede leer sigue en la cola");
            // demasiados archivos en camino
            List<Envio> e2 = capturar(() -> {
                for (int i = 0; i < Bajadas.ARCHIVOS_POR_JUGADOR; i++)
                    comprobar(Bajadas.mandarArchivo(a, "fotos", "v:lleno" + i, p, 1000), "no cabe el archivo " + i);
                pedir(a, "fotos", "video", x -> x.writeUtf(id));
            });
            comprobar(sinVideo(e2, a, id), "con la cola llena no se le dice que no se puede mandar");
        } finally {
            Bajadas.olvidar(a.getUUID());
            d.quitar(f);
            try {
                Files.deleteIfExists(p);
            } catch (java.io.IOException ignorada) {
            }
        }
        h.succeed();
    }
}
