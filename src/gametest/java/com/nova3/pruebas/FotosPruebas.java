package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.chats.Resumen;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.fotos.Imagenes;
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
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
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
import java.util.function.LongSupplier;

/**
 * La cámara y la galería en el servidor: la subida por trozos y todo lo que un cliente trucado podría intentar con
 * ella, el tope de fotos, borrar, quién puede bajar qué, mandar fotos a los chats y el índice guardado. Se pide todo
 * como lo pediría un cliente ({@link MovilRed#despachar}) y se mira lo que contesta el servidor ({@link MovilRed#salida}).
 * El trabajo de fondo de las fotos se hace en el mismo hilo ({@link Fotos#fondo}) para poder mirarlo al momento.
 */
public class FotosPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(nombre.getBytes()), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        return jugador(h, nombre, true);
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

    /** Hace algo (con el trabajo de fondo en este mismo hilo) y devuelve todo lo que el servidor ha mandado mientras. */
    private static List<Envio> capturar(Runnable que) {
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        Executor fondoAntes = Fotos.fondo, discoAntes = Fotos.disco;
        MovilRed.salida = (quien, b) -> enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b));
        Fotos.fondo = Runnable::run;
        Fotos.disco = Runnable::run;
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
            Fotos.fondo = fondoAntes;
            Fotos.disco = discoAntes;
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

    // ---- imágenes de prueba ----

    /** Un JPEG de ruido (comprime mal: ocupa varios trozos). */
    private static byte[] ruido(int w, int h, long semilla) {
        Random r = new Random(semilla);
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = r.nextInt(0x1000000);
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.95F);
    }

    /** Un JPEG pequeño y liso (un degradado). */
    private static byte[] degradado(int w, int h) {
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) px[y * w + x] = ((x * 255 / w) << 16) | ((y * 255 / h) << 8) | 0x40;
        return Imagenes.jpeg(Imagenes.deEnteros(px, w, h), 0.9F);
    }

    // ---- la subida, como la haría el cliente ----

    private static void empezar(ServerPlayer j, String tipo, int ref, int total, int n) {
        pedir(j, "camara", "subir", b -> {
            b.writeUtf(tipo);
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

    private static byte[] parte(byte[] datos, int i) {
        int desde = i * Subidas.TROZO;
        return Arrays.copyOfRange(datos, desde, Math.min(datos.length, desde + Subidas.TROZO));
    }

    /** En qué acabó la subida {@code ref}: {@code hecha}, {@code sigue}, el motivo del fallo, o {@code nada}. */
    private static String resultado(List<Envio> enviado, ServerPlayer j, int ref) {
        String r = "nada";
        for (Envio e : enviado) {
            if (!e.es(j, "camara", "subida")) continue;
            FriendlyByteBuf b = e.leer();
            if (b.readVarInt() != ref) continue;
            int estado = b.readVarInt();
            r = estado == Subidas.SIGUE ? "sigue" : estado == Subidas.HECHA ? "hecha" : b.readUtf();
        }
        return r;
    }

    /** Sube algo entero (los trozos de atrás adelante) y dice en qué acabó. */
    private static String subir(ServerPlayer j, int ref, byte[] datos) {
        int n = Subidas.trozos(datos.length);
        List<Envio> enviado = capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(j, "foto", ref, datos.length, n);
            for (int i = n - 1; i >= 0; i--) trozo(j, ref, i, parte(datos, i));
        });
        return resultado(enviado, j, ref);
    }

    /** Sube una foto y devuelve su id (falla si no se guarda). */
    private static String foto(GameTestHelper h, ServerPlayer j, int ref) {
        String r = subir(j, ref, degradado(120, 160));
        comprobar(r.equals("hecha"), "una foto normal no se guarda: " + r);
        List<DatosFotos.Foto> suyas = DatosFotos.de(servidor(h)).pagina(j.getUUID(), Long.MAX_VALUE, 1);
        comprobar(!suyas.isEmpty(), "la foto no está en el índice");
        return suyas.get(0).id;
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

    /** Pide una foto como lo haría el cliente (por esa app) y deja que salga entera. */
    private static List<Envio> pedirFoto(GameTestHelper h, ServerPlayer j, String app, String id, boolean entera) {
        return capturar(() -> {
            pedir(j, app, entera ? "ver" : "mini", b -> b.writeUtf(id));
            Bajadas.vaciar(servidor(h));
        });
    }

    /** Si ese jugador puede bajar la miniatura (y no recibe nada más que eso o «no hay»). */
    private static boolean puedeBajar(GameTestHelper h, ServerPlayer j, String app, String id) {
        List<Envio> enviado = pedirFoto(h, j, app, id, false);
        boolean llega = bajado(enviado, j, "m:" + id) != null, no = noHay(enviado, j, id);
        comprobar(llega != no, "al pedir una foto llega a la vez la foto y «no hay» (o ninguna de las dos)");
        return llega;
    }

    private static boolean mandar(ServerPlayer j, String id, int chat) {
        Chats.reiniciarTopes();
        return pedir(j, "fotos", "mandar", b -> {
            b.writeUtf(id);
            b.writeVarInt(chat);
        }) && DatosFotos.de(j.server).foto(id) != null && DatosFotos.de(j.server).foto(id).chats.contains(chat);
    }

    // ------------------------------------------------------------------ la subida

    /** Una foto llega en trozos desordenados y con uno repetido, se valida y se guarda en su archivo con su miniatura. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void subidaCompleta(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_ana");
        byte[] datos = ruido(400, 300, 1);
        int n = Subidas.trozos(datos.length);
        comprobar(n >= 3, "la foto de prueba debería ocupar varios trozos y ocupa " + n);
        List<Envio> enviado = capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(a, "foto", 7, datos.length, n);
            trozo(a, 7, n - 1, parte(datos, n - 1));
            trozo(a, 7, 0, parte(datos, 0));
            trozo(a, 7, 0, parte(datos, 0));
            for (int i = 1; i < n - 1; i++) trozo(a, 7, i, parte(datos, i));
        });
        comprobar(resultado(enviado, a, 7).equals("hecha"), "la subida no acaba bien: " + resultado(enviado, a, 7));
        MinecraftServer s = servidor(h);
        DatosFotos d = DatosFotos.de(s);
        comprobar(d.cuantas(a.getUUID()) == 1, "no queda apuntada en el índice");
        DatosFotos.Foto f = d.pagina(a.getUUID(), Long.MAX_VALUE, 1).get(0);
        comprobar(Fotos.idValido(f.id) && f.ancho == 400 && f.alto == 300 && f.dueno.equals(a.getUUID()),
                "se apunta mal: " + f.id + " " + f.ancho + "x" + f.alto);
        try {
            Path carpeta = DatosFotos.carpeta(s);
            byte[] guardada = Files.readAllBytes(carpeta.resolve(f.id + ".jpg"));
            comprobar(guardada.length == f.bytes && Imagenes.leerJpeg(guardada, Fotos.MAX_LADO).getWidth() == 400,
                    "el archivo no es una foto de las medidas que se subieron");
            byte[] mini = Files.readAllBytes(carpeta.resolve(f.id + ".min.jpg"));
            comprobar(mini.length <= Fotos.MINI_BYTES && Imagenes.leerJpeg(mini, Fotos.MINI_LADO).getWidth() == Fotos.MINI_LADO,
                    "la miniatura no está bien hecha");
        } catch (Exception e) {
            throw new GameTestAssertException("no se pueden leer los archivos de la foto: " + e);
        }
        comprobar(d.isDirty(), "el índice no queda marcado para escribirse");
        FriendlyByteBuf nueva = ultimo(enviado, a, "fotos", "nueva");
        comprobar(nueva != null && FotoInfo.leer(nueva).id().equals(f.id), "al dueño no le llega la foto nueva");
        comprobar(Subidas.aMedias(a.getUUID()) == 0, "la subida se queda a medias después de acabar");
        // otra subida con el mismo número, ya acabada la anterior, vale
        comprobar(subir(a, 7, degradado(64, 64)).equals("hecha"), "no se puede reutilizar el número de una subida acabada");
        h.succeed();
    }

    /** Lo que no cuadra se rechaza y no se guarda nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void subidaQueNoCuadra(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_beto");
        DatosFotos d = DatosFotos.de(servidor(h));
        byte[] buena = ruido(400, 300, 2);
        int n = Subidas.trozos(buena.length);

        // un tipo que no existe, un total negativo, o un número de trozos que no cuadra con el total
        List<Envio> e1 = capturar(() -> {
            empezar(a, "video", 1, 1000, 1);
            empezar(a, "foto", 2, -5, 1);
            empezar(a, "foto", 3, buena.length, n + 1);
        });
        comprobar(resultado(e1, a, 1).equals(Subidas.NO_VALE) && resultado(e1, a, 2).equals(Subidas.NO_VALE)
                && resultado(e1, a, 3).equals(Subidas.NO_VALE), "se acepta una subida mal pedida");

        // más grande que el tope
        int tope = Fotos.maxBytes();
        List<Envio> e2 = capturar(() -> empezar(a, "foto", 4, tope + 1, Subidas.trozos(tope + 1)));
        comprobar(resultado(e2, a, 4).equals(Subidas.GRANDE), "se acepta una foto más grande que el tope");

        // un trozo que no mide lo que tiene que medir, y uno fuera de rango
        List<Envio> e3 = capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(a, "foto", 5, buena.length, n);
            trozo(a, 5, 0, Arrays.copyOf(parte(buena, 0), Subidas.TROZO - 1));
            Subidas.reiniciarTopes();
            empezar(a, "foto", 6, buena.length, n);
            trozo(a, 6, n, new byte[10]);
            // el último más largo de la cuenta
            Subidas.reiniciarTopes();
            empezar(a, "foto", 8, buena.length, n);
            trozo(a, 8, n - 1, Arrays.copyOf(parte(buena, n - 1), parte(buena, n - 1).length + 1));
        });
        comprobar(resultado(e3, a, 5).equals(Subidas.TAMANO), "se acepta un trozo corto: " + resultado(e3, a, 5));
        comprobar(resultado(e3, a, 6).equals(Subidas.NO_VALE), "se acepta un trozo fuera de rango: " + resultado(e3, a, 6));
        comprobar(resultado(e3, a, 8).equals(Subidas.TAMANO), "se acepta un último trozo largo: " + resultado(e3, a, 8));
        comprobar(Subidas.aMedias(a.getUUID()) == 0, "las subidas rechazadas se quedan a medias");

        // llega entera pero no es un JPEG; un JPEG cortado; un JPEG que mide de más
        byte[] basura = new byte[50_000];
        new Random(3).nextBytes(basura);
        byte[] cortado = Arrays.copyOf(buena, buena.length - 100);
        comprobar(subir(a, 9, basura).equals("no_jpeg"), "se guarda algo que no es un JPEG");
        comprobar(subir(a, 10, cortado).equals("no_jpeg"), "se guarda un JPEG cortado");
        comprobar(subir(a, 11, degradado(1400, 40)).equals("medidas"), "se guarda una foto de más de " + Fotos.MAX_LADO + " px");
        comprobar(subir(a, 12, degradado(8, 8)).equals("medidas"), "se guarda una foto diminuta");
        comprobar(d.cuantas(a.getUUID()) == 0, "algo de lo rechazado ha entrado en el índice");
        h.succeed();
    }

    /** Nadie tiene más de dos subidas a la vez; al cancelar una queda sitio. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void demasiadasSubidas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_carla");
        List<Envio> e = capturar(() -> {
            Subidas.reiniciarTopes();
            empezar(a, "foto", 1, 1000, 1);
            Subidas.reiniciarTopes();
            empezar(a, "foto", 2, 1000, 1);
            Subidas.reiniciarTopes();
            empezar(a, "foto", 3, 1000, 1);
        });
        comprobar(resultado(e, a, 1).equals("sigue") && resultado(e, a, 2).equals("sigue"), "no se pueden empezar dos subidas");
        comprobar(resultado(e, a, 3).equals(Subidas.MUCHAS), "se puede empezar una tercera: " + resultado(e, a, 3));
        List<Envio> e2 = capturar(() -> {
            pedir(a, "camara", "cancelar", b -> b.writeVarInt(1));
            Subidas.reiniciarTopes();
            empezar(a, "foto", 4, 1000, 1);
        });
        comprobar(resultado(e2, a, 4).equals("sigue"), "al cancelar no queda sitio");
        capturar(() -> {
            pedir(a, "camara", "cancelar", b -> b.writeVarInt(2));
            pedir(a, "camara", "cancelar", b -> b.writeVarInt(4));
        });
        comprobar(Subidas.aMedias(a.getUUID()) == 0, "cancelar no las quita");
        h.succeed();
    }

    /** Una subida abandonada se tira a los 30 s sin trozos, y se avisa; lo que llegue después ya no entra. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void subidaCaduca(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_dani");
        LongSupplier antes = Subidas.ahora;
        long[] reloj = {1_000_000L};
        Subidas.ahora = () -> reloj[0];
        try {
            byte[] datos = ruido(400, 300, 4);
            int n = Subidas.trozos(datos.length);
            capturar(() -> {
                Subidas.reiniciarTopes();
                empezar(a, "foto", 1, datos.length, n);
                trozo(a, 1, 0, parte(datos, 0));
            });
            reloj[0] += Subidas.CADUCA_MS - 1000;
            List<Envio> e1 = capturar(() -> Subidas.revisar(servidor(h)));
            comprobar(resultado(e1, a, 1).equals("nada") && Subidas.aMedias(a.getUUID()) == 1, "caduca antes de tiempo");
            reloj[0] += 2000;
            List<Envio> e2 = capturar(() -> Subidas.revisar(servidor(h)));
            comprobar(resultado(e2, a, 1).equals(Subidas.CADUCADA), "no se avisa de que ha caducado: " + resultado(e2, a, 1));
            comprobar(Subidas.aMedias(a.getUUID()) == 0, "la subida caducada sigue ocupando sitio");
            List<Envio> e3 = capturar(() -> {
                for (int i = 1; i < n; i++) trozo(a, 1, i, parte(datos, i));
            });
            comprobar(resultado(e3, a, 1).equals(Subidas.CADUCADA), "lo que llega después de caducar no se rechaza");
            comprobar(DatosFotos.de(servidor(h)).cuantas(a.getUUID()) == 0, "la foto caducada se ha guardado");
        } finally {
            Subidas.ahora = antes;
        }
        h.succeed();
    }

    /** Más de 30 trozos en un segundo cortan la subida. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void subidaDemasiadoRapida(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_eva");
        LongSupplier antes = Subidas.ahora;
        Subidas.ahora = () -> 5_000_000L;
        try {
            conOpcion(Fotos.MAX_KB, 1500, () -> {
                int total = (Subidas.TROZOS_POR_SEGUNDO + 10) * Subidas.TROZO;
                List<Envio> e = capturar(() -> {
                    Subidas.reiniciarTopes();
                    empezar(a, "foto", 1, total, Subidas.trozos(total));
                    for (int i = 0; i <= Subidas.TROZOS_POR_SEGUNDO; i++) trozo(a, 1, i, new byte[Subidas.TROZO]);
                });
                comprobar(resultado(e, a, 1).equals(Subidas.RAPIDO), "no se corta una subida demasiado rápida: " + resultado(e, a, 1));
                comprobar(Subidas.aMedias(a.getUUID()) == 0, "la subida cortada sigue ocupando sitio");
            });
        } finally {
            Subidas.ahora = antes;
        }
        h.succeed();
    }

    /** Al llegar al tope de fotos, no se guardan más hasta que se borra alguna. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topeDeFotos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fs_fede");
        conOpcion(Fotos.POR_JUGADOR, 2, () -> {
            foto(h, a, 1);
            String segunda = foto(h, a, 2);
            comprobar(subir(a, 3, degradado(100, 100)).equals(Fotos.LLENO), "se guarda una foto más del tope");
            comprobar(DatosFotos.de(servidor(h)).cuantas(a.getUUID()) == 2, "con el tope lleno cambia el número de fotos");
            capturar(() -> pedir(a, "fotos", "borrar", b -> b.writeUtf(segunda)));
            comprobar(subir(a, 4, degradado(100, 100)).equals("hecha"), "después de borrar una no se puede hacer otra");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ borrar, ver y mandar

    /** Solo el dueño borra; al borrar se van el índice y los archivos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void borrarFoto(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fb_ana"), b = jugador(h, "fb_beto");
        String id = foto(h, a, 1);
        MinecraftServer s = servidor(h);
        Path archivo = DatosFotos.carpeta(s).resolve(id + ".jpg"), mini = DatosFotos.carpeta(s).resolve(id + ".min.jpg");
        List<Envio> e1 = capturar(() -> pedir(b, "fotos", "borrar", x -> x.writeUtf(id)));
        comprobar(DatosFotos.de(s).foto(id) != null && Files.exists(archivo), "otro jugador ha borrado mi foto");
        comprobar(noHay(e1, b, id), "a quien intenta borrar una foto ajena no se le contesta como si no existiera");
        List<Envio> e2 = capturar(() -> pedir(a, "fotos", "borrar", x -> x.writeUtf(id)));
        comprobar(DatosFotos.de(s).foto(id) == null, "la foto sigue en el índice");
        comprobar(!Files.exists(archivo) && !Files.exists(mini), "los archivos de la foto siguen en el disco");
        comprobar(ultimo(e2, a, "fotos", "borrada") != null, "al dueño no se le dice que se ha borrado");
        comprobar(!puedeBajar(h, a, "fotos", id), "una foto borrada se puede bajar");
        h.succeed();
    }

    /** El dueño y la gente de los chats donde se mandó pueden bajarla; nadie más, ni quien sale del grupo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quienPuedeBajar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fv_ana"), b = jugador(h, "fv_beto"), c = jugador(h, "fv_carla");
        String id = foto(h, a, 1);
        MinecraftServer s = servidor(h);
        comprobar(puedeBajar(h, a, "fotos", id), "el dueño no puede bajar su miniatura");
        List<Envio> entera = pedirFoto(h, a, "fotos", id, true);
        try {
            comprobar(Arrays.equals(bajado(entera, a, "f:" + id), Files.readAllBytes(DatosFotos.carpeta(s).resolve(id + ".jpg"))),
                    "la foto entera no llega igual que está guardada");
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede leer la foto: " + e);
        }
        comprobar(!puedeBajar(h, b, "fotos", id), "alguien ajeno puede bajar mi foto");
        comprobar(!puedeBajar(h, b, "fotos", "0123456789abcdef"), "se puede bajar una foto que no existe");

        Chat grupo = Chats.crearGrupo(a, "fv grupo", List.of(b.getUUID()));
        comprobar(grupo != null, "no se crea el grupo de la prueba");
        comprobar(!puedeBajar(h, b, "fotos", id), "estar en un chat con el dueño deja ver fotos que no se han mandado ahí");
        List<Envio> alMandar = capturar(() -> comprobar(mandar(a, id, grupo.id), "el dueño no puede mandar su foto a su grupo"));
        FriendlyByteBuf m = ultimo(alMandar, b, "chats", "mensaje");
        comprobar(m != null && m.readVarInt() == grupo.id, "a la gente del grupo no le llega el mensaje con la foto");
        Mensaje msj = Mensaje.leer(m);
        comprobar(msj.tipoAdjunto().equals(Fotos.TIPO) && msj.adjunto().getString("id").equals(id) && msj.adjunto().getInt("ancho") == 120,
                "el mensaje no dice qué foto lleva: " + msj.adjunto());
        Resumen r = null;
        for (Envio e : alMandar)
            if (e.es(b, "chats", "chat")) r = Resumen.leer(e.leer());
        comprobar(r != null && r.ultimoTipo().equals(Fotos.TIPO), "en la lista de chats no se ve que lo último es una foto");
        FriendlyByteBuf ok = ultimo(alMandar, a, "fotos", "mandada");
        comprobar(ok != null && ok.readUtf().equals(id) && ok.readVarInt() == grupo.id && ok.readBoolean(), "al dueño no se le dice que se ha mandado");

        comprobar(puedeBajar(h, b, "fotos", id), "alguien del grupo no puede bajar la foto que se mandó");
        comprobar(puedeBajar(h, b, "chats", id), "con la app Chats no se puede bajar una foto de un chat");
        comprobar(!puedeBajar(h, c, "fotos", id), "alguien que no está en el grupo puede bajar la foto");
        List<Envio> enteraB = pedirFoto(h, b, "fotos", id, true);
        try {
            comprobar(Arrays.equals(bajado(enteraB, b, "f:" + id), Files.readAllBytes(DatosFotos.carpeta(s).resolve(id + ".jpg"))),
                    "alguien del grupo no baja la foto entera");
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede leer la foto: " + e);
        }

        Chats.salir(b, grupo.id);
        comprobar(!puedeBajar(h, b, "fotos", id), "quien se ha salido del grupo sigue pudiendo bajar la foto");
        comprobar(puedeBajar(h, a, "fotos", id), "el dueño ya no puede bajar su foto");
        h.succeed();
    }

    /** Mandar una foto sigue las reglas de un mensaje: chat propio, que se pueda escribir y el tope por segundo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void mandarAChats(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fm_ana"), b = jugador(h, "fm_beto"), c = jugador(h, "fm_carla"), d = jugador(h, "fm_dani");
        String id = foto(h, a, 1);
        DatosChats dc = DatosChats.de(servidor(h));

        // un chat en el que no estoy
        Chat ajeno = Chats.abrirPrivado(b, c.getUUID());
        comprobar(!mandar(a, id, ajeno.id), "se puede mandar una foto a un chat ajeno");
        comprobar(ajeno.mensajes.isEmpty(), "al chat ajeno le ha llegado algo");
        comprobar(!puedeBajar(h, b, "fotos", id), "la gente del chat ajeno puede ver la foto");

        // un chat en gris (el otro ya no lleva móvil)
        Chat conDani = Chats.abrirPrivado(a, d.getUUID());
        d.getInventory().clearContent();
        Agenda.revisar(d);
        comprobar(!mandar(a, id, conDani.id), "se puede mandar una foto a un chat en gris");
        comprobar(conDani.mensajes.isEmpty(), "al chat en gris le ha llegado algo");

        // una foto que no es mía a un chat mío
        Chat conB = Chats.abrirPrivado(a, b.getUUID());
        String deB = foto(h, b, 2);
        comprobar(!mandar(a, deB, conB.id), "se puede mandar una foto ajena");

        // el tope de mensajes por segundo cuenta igual
        Chats.reiniciarTopes();
        int bien = 0;
        for (int i = 0; i < Chats.MENSAJES_POR_SEGUNDO + 2; i++)
            if (pedir(a, "fotos", "mandar", x -> {
                x.writeUtf(id);
                x.writeVarInt(conB.id);
            }) && conB.mensajes.size() > bien) bien++;
        comprobar(bien == Chats.MENSAJES_POR_SEGUNDO, "mandando fotos no cuenta el tope de mensajes por segundo: " + bien);
        comprobar(dc.chat(conB.id).ultimo().tipoAdjunto().equals(Fotos.TIPO), "el último mensaje no lleva la foto");
        h.succeed();
    }

    // ------------------------------------------------------------------ el índice

    /** El índice vuelve igual del disco y conserva lo que esta versión no entiende. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void indiceVaYVuelve(GameTestHelper h) {
        UUID dueno = UUID.nameUUIDFromBytes("fi_ana".getBytes());
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", 9);
        tag.putLong("siguiente", 50);
        tag.putString("del_futuro", "hola");
        ListTag fotos = new ListTag();
        CompoundTag f = new CompoundTag();
        f.putString("id", "00112233445566ff");
        f.putUUID("dueno", dueno);
        f.putLong("n", 12);
        f.putLong("cuando", 123456789L);
        f.putInt("bytes", 1000);
        f.putInt("ancho", 300);
        f.putInt("alto", 400);
        f.put("chats", new IntArrayTag(new int[]{4, 9}));
        f.putString("filtro_del_futuro", "sepia");
        fotos.add(f);
        CompoundTag rara = new CompoundTag();
        rara.putString("id", "no es un id");
        rara.putInt("algo", 3);
        fotos.add(rara);
        tag.put("fotos", fotos);

        DatosFotos d = DatosFotos.cargar(tag);
        DatosFotos.Foto leida = d.foto("00112233445566ff");
        comprobar(leida != null && leida.dueno.equals(dueno) && leida.n == 12 && leida.cuando == 123456789L && leida.bytes == 1000
                && leida.ancho == 300 && leida.alto == 400 && leida.chats.contains(4) && leida.chats.contains(9), "la foto no se lee bien");
        comprobar(d.cuantas(dueno) == 1 && d.todas().size() == 1, "la foto rara cuenta como foto");
        DatosFotos.Foto nueva = d.nueva("aabbccddeeff0011", dueno, 5L, 10, 20, 30);
        comprobar(nueva.n == 50, "el número de la siguiente foto no sigue al guardado: " + nueva.n);

        CompoundTag guardado = d.save(new CompoundTag());
        comprobar(guardado.getInt("version") == 9 && guardado.getString("del_futuro").equals("hola"), "se pierde lo de fuera de las fotos");
        DatosFotos e = DatosFotos.cargar(guardado);
        comprobar(e.cuantas(dueno) == 2 && e.foto("aabbccddeeff0011") != null && e.foto("aabbccddeeff0011").ancho == 20,
                "la foto nueva no vuelve");
        CompoundTag otraVez = e.save(new CompoundTag());
        ListTag l = otraVez.getList("fotos", CompoundTag.TAG_COMPOUND);
        boolean conservaFiltro = false, conservaRara = false;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag t = l.getCompound(i);
            if (t.getString("id").equals("00112233445566ff")) conservaFiltro = t.getString("filtro_del_futuro").equals("sepia");
            if (t.getString("id").equals("no es un id")) conservaRara = t.getInt("algo") == 3;
        }
        comprobar(conservaFiltro, "se pierde lo desconocido de una foto");
        comprobar(conservaRara, "se pierde una foto que no se entiende");
        comprobar(otraVez.getLong("siguiente") == 51, "se pierde el número de la siguiente foto");
        h.succeed();
    }

    /** Las páginas de la galería: de la más nueva a la más vieja, sin repetir ni saltarse ninguna. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void paginasDeLaGaleria(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fp_ana");
        DatosFotos d = DatosFotos.de(servidor(h));
        for (int i = 0; i < Fotos.POR_PAGINA + 3; i++) d.nueva(String.format("%016x", 0xF0000L + i), a.getUUID(), i, 1, 20, 20);
        List<Envio> e1 = capturar(() -> pedir(a, "fotos", "pagina", b -> b.writeLong(Long.MAX_VALUE)));
        FriendlyByteBuf p1 = ultimo(e1, a, "fotos", "pagina");
        comprobar(p1 != null && p1.readBoolean() && p1.readBoolean(), "la primera página no dice que hay más");
        List<FotoInfo> l1 = p1.readList(FotoInfo::leer);
        comprobar(l1.size() == Fotos.POR_PAGINA && l1.get(0).n() > l1.get(1).n(), "la primera página viene mal: " + l1.size());
        long ultimoN = l1.get(l1.size() - 1).n();
        List<Envio> e2 = capturar(() -> pedir(a, "fotos", "pagina", b -> b.writeLong(ultimoN)));
        FriendlyByteBuf p2 = ultimo(e2, a, "fotos", "pagina");
        comprobar(p2 != null && !p2.readBoolean() && !p2.readBoolean(), "la segunda página dice que hay más");
        List<FotoInfo> l2 = p2.readList(FotoInfo::leer);
        comprobar(l2.size() == 3 && l2.get(0).n() < ultimoN, "la segunda página viene mal: " + l2.size());
        // la página de otro jugador no trae las mías
        ServerPlayer b = jugador(h, "fp_beto");
        List<Envio> e3 = capturar(() -> pedir(b, "fotos", "pagina", x -> x.writeLong(Long.MAX_VALUE)));
        FriendlyByteBuf p3 = ultimo(e3, b, "fotos", "pagina");
        p3.readBoolean();
        p3.readBoolean();
        comprobar(p3.readList(FotoInfo::leer).isEmpty(), "en mi galería salen fotos de otro");
        // se limpia: son fotos sin archivo
        for (DatosFotos.Foto f : d.pagina(a.getUUID(), Long.MAX_VALUE, 100)) d.quitar(f);
        h.succeed();
    }

    // ------------------------------------------------------------------ lo que pidió la revisión

    /** Un JPEG con un comentario enorme pegado: se acepta la imagen, pero lo guardado ya no lleva el comentario. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void seGuardaSinLoPegado(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fl_ana");
        byte[] limpio = degradado(200, 150);
        byte[] marca = "NOVA3SECRETO".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        byte[] relleno = new byte[20_000];
        for (int i = 0; i < relleno.length; i++) relleno[i] = marca[i % marca.length];
        // SOI, un segmento COM (FFFE + largo) con el relleno, y el resto del JPEG
        byte[] conCom = new byte[limpio.length + 4 + relleno.length];
        conCom[0] = (byte) 0xFF;
        conCom[1] = (byte) 0xD8;
        conCom[2] = (byte) 0xFF;
        conCom[3] = (byte) 0xFE;
        conCom[4] = (byte) ((relleno.length + 2) >> 8);
        conCom[5] = (byte) ((relleno.length + 2) & 0xFF);
        System.arraycopy(relleno, 0, conCom, 6, relleno.length);
        System.arraycopy(limpio, 2, conCom, 6 + relleno.length, limpio.length - 2);
        comprobar(subir(a, 1, conCom).equals("hecha"), "un JPEG con un comentario no se acepta");
        DatosFotos.Foto f = DatosFotos.de(servidor(h)).pagina(a.getUUID(), Long.MAX_VALUE, 1).get(0);
        try {
            byte[] guardada = Files.readAllBytes(DatosFotos.carpeta(servidor(h)).resolve(f.id + ".jpg"));
            String texto = new String(guardada, java.nio.charset.StandardCharsets.ISO_8859_1);
            comprobar(!texto.contains("NOVA3SECRETO"), "lo que venía pegado a la foto se ha guardado");
            comprobar(guardada.length < conCom.length, "lo guardado no es la foto limpia");
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se puede leer la foto: " + e);
        }
        h.succeed();
    }

    /** Unos pocos bytes que dicen medir 60000×60000 se rechazan por la cabecera, sin descomprimirlos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cabeceraMentirosa(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fc_ana");
        byte[] mentira = degradado(32, 32);
        boolean cambiado = false;
        for (int i = 2; i + 8 < mentira.length; i++) {
            int m = mentira[i + 1] & 0xFF;
            if ((mentira[i] & 0xFF) == 0xFF && (m == 0xC0 || m == 0xC1 || m == 0xC2)) {
                // FFC0 largo(2) precisión(1) alto(2) ancho(2)
                mentira[i + 5] = (byte) 0xEA;
                mentira[i + 6] = (byte) 0x60;
                mentira[i + 7] = (byte) 0xEA;
                mentira[i + 8] = (byte) 0x60;
                cambiado = true;
                break;
            }
        }
        comprobar(cambiado, "no se encuentra la cabecera del JPEG de prueba");
        long antes = System.nanoTime();
        String motivo;
        try {
            Imagenes.leerJpeg(mentira, Fotos.MAX_LADO);
            motivo = "aceptado";
        } catch (Imagenes.NoVale e) {
            motivo = e.getMessage();
        }
        long ms = (System.nanoTime() - antes) / 1_000_000L;
        comprobar(motivo.equals("medidas"), "un JPEG que dice medir 60000x60000 no se rechaza por sus medidas: " + motivo);
        comprobar(ms < 500, "rechazarlo ha tardado " + ms + " ms: parece que se ha descomprimido");
        comprobar(subir(a, 1, mentira).equals("medidas"), "subido, se acepta");
        comprobar(DatosFotos.de(servidor(h)).cuantas(a.getUUID()) == 0, "se ha guardado");
        h.succeed();
    }

    /** Cuando las fotos de todos llegan al tope total, nadie guarda más. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topeTotal(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ft_ana");
        DatosFotos d = DatosFotos.de(servidor(h));
        // una foto de mentira (solo en el índice) que ocupa más que el tope de 1 MB
        DatosFotos.Foto enorme = d.nueva("ffff0000ffff0000", UUID.nameUUIDFromBytes("ft_otro".getBytes()), 1, 2 * 1024 * 1024, 10, 10);
        try {
            conOpcion(Fotos.MAX_TOTAL_MB, 1, () ->
                    comprobar(subir(a, 1, degradado(100, 100)).equals(Fotos.LLENO), "con el disco al tope se guarda otra foto"));
        } finally {
            d.quitar(enorme);
        }
        comprobar(d.cuantas(a.getUUID()) == 0, "con el tope total lleno ha entrado una foto");
        comprobar(subir(a, 2, degradado(100, 100)).equals("hecha"), "al dejar sitio no se puede guardar");
        h.succeed();
    }

    /** Cada jugador empieza como mucho una subida de foto cada poco tiempo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ritmoDeFotos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fr_ana");
        comprobar(subir(a, 1, degradado(100, 100)).equals("hecha"), "la primera foto no se guarda");
        byte[] otra = degradado(100, 100);
        List<Envio> e = capturar(() -> empezar(a, "foto", 2, otra.length, Subidas.trozos(otra.length)));
        comprobar(resultado(e, a, 2).equals(Subidas.ESPERA), "se puede empezar otra foto justo después: " + resultado(e, a, 2));
        h.succeed();
    }

    /** El servidor dice qué trozo falta (para que el cliente lo reenvíe), y una subida no dura más de su vida máxima. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void trozoQueFaltaYVidaMaxima(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fv2_ana");
        LongSupplier antes = Subidas.ahora;
        long[] reloj = {9_000_000L};
        Subidas.ahora = () -> reloj[0];
        try {
            byte[] datos = ruido(400, 300, 5);
            int n = Subidas.trozos(datos.length);
            List<Envio> e = capturar(() -> {
                Subidas.reiniciarTopes();
                empezar(a, "foto", 1, datos.length, n);
                trozo(a, 1, 0, parte(datos, 0));
                trozo(a, 1, 2, parte(datos, 2));
            });
            FriendlyByteBuf ultima = null;
            for (Envio x : e)
                if (x.es(a, "camara", "subida")) ultima = x.leer();
            comprobar(ultima != null && ultima.readVarInt() == 1 && ultima.readVarInt() == Subidas.SIGUE, "no contesta a los trozos");
            comprobar(ultima.readVarInt() == 2 && ultima.readVarInt() == 1, "no dice que falta el trozo 1");
            // sigue mandando (nunca caduca por estar parada), pero pasa de la vida máxima
            for (long t = 0; t <= Subidas.VIDA_MAX_MS; t += 20_000L) {
                reloj[0] += 20_000L;
                capturar(() -> {
                    Subidas.reiniciarTopes();
                    trozo(a, 1, 0, parte(datos, 0));
                });
            }
            List<Envio> e2 = capturar(() -> Subidas.revisar(servidor(h)));
            comprobar(resultado(e2, a, 1).equals(Subidas.CADUCADA), "una subida que dura más de la vida máxima no se corta");
            comprobar(Subidas.aMedias(a.getUUID()) == 0, "la subida cortada sigue ocupando sitio");
        } finally {
            Subidas.ahora = antes;
        }
        h.succeed();
    }

    /** Con la app Chats apagada no se puede mandar una foto a un chat. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void conChatsApagados(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fa_ana"), b = jugador(h, "fa_beto");
        String id = foto(h, a, 1);
        Chat c = Chats.abrirPrivado(a, b.getUUID());
        comprobar(Config.SERVIDOR.fijar("movil.chats.activa", "false"), "no existe el interruptor de los chats");
        try {
            comprobar(!mandar(a, id, c.id), "con la app Chats apagada se manda una foto");
            comprobar(c.mensajes.isEmpty(), "con la app Chats apagada llega un mensaje");
        } finally {
            Config.SERVIDOR.fijar("movil.chats.activa", "true");
        }
        comprobar(mandar(a, id, c.id), "con la app Chats encendida no se manda");
        h.succeed();
    }

    /** La cola de bajadas: tope por jugador, «ya está pendiente» y que se tira al salir. Y lo que se está leyendo no se lee dos veces. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void colaDeBajadas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fq_ana");
        comprobar(!Bajadas.mandar(a, "fotos", "x", new byte[Bajadas.MAX_EN_COLA + 1]), "cabe más del tope en la cola");
        comprobar(Bajadas.mandar(a, "fotos", "uno", new byte[3 * 1024 * 1024]), "no cabe algo que sí cabe");
        comprobar(!Bajadas.mandar(a, "fotos", "dos", new byte[2 * 1024 * 1024]), "la cola se pasa del tope");
        comprobar(Bajadas.pendiente(a.getUUID(), "fotos", "uno") && !Bajadas.pendiente(a.getUUID(), "fotos", "dos"), "no se sabe qué está pendiente");
        Bajadas.olvidar(a.getUUID());
        comprobar(Bajadas.enCola(a.getUUID()) == 0 && !Bajadas.pendiente(a.getUUID(), "fotos", "uno"), "al salir no se tira la cola");

        String id = foto(h, a, 1);
        List<Runnable> enEspera = new ArrayList<>();
        Executor antes = Fotos.disco;
        Fotos.disco = enEspera::add;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaAntes = MovilRed.salida;
        MovilRed.salida = (quien, b) -> {};
        try {
            pedir(a, "fotos", "ver", b -> b.writeUtf(id));
            pedir(a, "fotos", "ver", b -> b.writeUtf(id));
            comprobar(enEspera.size() == 1 && Fotos.leyendo() == 1, "la misma foto se lee dos veces a la vez: " + enEspera.size());
            for (Runnable r : enEspera) r.run();
            comprobar(Fotos.leyendo() == 0 && Bajadas.pendiente(a.getUUID(), "fotos", "f:" + id), "al acabar de leer no se pone en cola");
        } finally {
            Fotos.disco = antes;
            MovilRed.salida = salidaAntes;
            Bajadas.olvidar(a.getUUID());
        }
        h.succeed();
    }

    /** Al arrancar se borran los archivos sueltos de la carpeta de fotos, pero solo si el índice se leyó bien. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void limpiezaDeLaCarpeta(GameTestHelper h) {
        ServerPlayer a = jugador(h, "fk_ana");
        MinecraftServer s = servidor(h);
        String id = foto(h, a, 1);
        Path carpeta = DatosFotos.carpeta(s), suelta = carpeta.resolve("0000000000c0ffee.jpg"), temporal = carpeta.resolve("algo.jpg.tmp"),
                otra = carpeta.resolve("leeme.txt");
        try {
            Files.write(suelta, new byte[]{1, 2, 3});
            Files.write(temporal, new byte[]{1, 2, 3});
            Files.write(otra, new byte[]{1});
            capturar(() -> Fotos.limpiarCarpeta(s, false));
            comprobar(Files.exists(suelta) && Files.exists(temporal), "con el índice sin leer bien se borran archivos");
            capturar(() -> Fotos.limpiarCarpeta(s, true));
            comprobar(!Files.exists(suelta) && !Files.exists(temporal), "no se borran los archivos sueltos");
            comprobar(Files.exists(carpeta.resolve(id + ".jpg")) && Files.exists(carpeta.resolve(id + ".min.jpg")), "se ha borrado una foto del índice");
            comprobar(Files.exists(otra), "se ha borrado algo que no es de las fotos");
            Files.deleteIfExists(otra);
        } catch (java.io.IOException e) {
            throw new GameTestAssertException("no se pueden escribir los archivos de prueba: " + e);
        }
        h.succeed();
    }

    /** Con {@code dias_sin_entrar}, las fotos de quien lleva más días sin entrar se borran (y con 0, nunca). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void fotosDeQuienNoEntra(GameTestHelper h) {
        MinecraftServer s = servidor(h);
        UUID viejo = UUID.nameUUIDFromBytes("fd_viejo".getBytes()), nuevo = UUID.nameUUIDFromBytes("fd_nuevo".getBytes());
        DatosChats dc = DatosChats.de(s);
        dc.recordar(viejo, "fd_viejo", false).visto = System.currentTimeMillis() - 40L * 86_400_000L;
        dc.recordar(nuevo, "fd_nuevo", false).visto = System.currentTimeMillis() - 2L * 86_400_000L;
        List<Envio> e = capturar(() -> {
            try {
                Fotos.guardarYa(s, viejo, degradado(64, 64));
                Fotos.guardarYa(s, nuevo, degradado(64, 64));
            } catch (Exception x) {
                throw new GameTestAssertException("no se pueden preparar las fotos: " + x);
            }
            conOpcion(Fotos.DIAS_SIN_ENTRAR, 0, () -> Fotos.limpiarViejas(s));
        });
        DatosFotos d = DatosFotos.de(s);
        comprobar(d.cuantas(viejo) == 1 && d.cuantas(nuevo) == 1, "con 0 días se borran fotos");
        String delViejo = d.pagina(viejo, Long.MAX_VALUE, 1).get(0).id;
        capturar(() -> conOpcion(Fotos.DIAS_SIN_ENTRAR, 30, () -> Fotos.limpiarViejas(s)));
        comprobar(d.cuantas(viejo) == 0, "no se borran las fotos de quien lleva 40 días sin entrar");
        comprobar(!Files.exists(DatosFotos.carpeta(s).resolve(delViejo + ".jpg")), "su archivo sigue en el disco");
        comprobar(d.cuantas(nuevo) == 1, "se borran las de quien entró hace 2 días");
        capturar(() -> comprobar(Fotos.borrarTodasDe(s, nuevo) == 1 && d.cuantas(nuevo) == 0, "borrarTodasDe no las borra"));
        h.succeed();
    }
}
