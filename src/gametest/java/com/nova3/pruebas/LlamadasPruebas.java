package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.Imagenes;
import com.nova3.movil.llamadas.EstadoLlamada;
import com.nova3.movil.llamadas.Jpeg;
import com.nova3.movil.llamadas.Llamada;
import com.nova3.movil.llamadas.Llamadas;
import com.nova3.movil.llamadas.TopeBytes;
import com.nova3.movil.llamadas.Voz;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Las llamadas del móvil, en el servidor: llamar, coger, colgar, ocupado, perdida, las reglas (sin móvil, vanish,
 * moderación), a quién se reenvía la voz y el vídeo (solo a los de la llamada) y el tope de bytes.
 */
public class LlamadasPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static UUID id(String nombre) {
        return UUID.nameUUIDFromBytes(nombre.getBytes());
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(id(nombre), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        return jugador(h, nombre, true);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos) {
        boolean es(ServerPlayer j, String queTipo) {
            return para.equals(j.getUUID()) && app.equals("llamadas") && tipo.equals(queTipo);
        }
    }

    private static List<Envio> capturar(Runnable que) {
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        MovilRed.salida = (quien, b) -> enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b));
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
        }
        return enviado;
    }

    private static FriendlyByteBuf ultimo(List<Envio> enviado, ServerPlayer j, String tipo) {
        for (int i = enviado.size() - 1; i >= 0; i--)
            if (enviado.get(i).es(j, tipo)) return new FriendlyByteBuf(enviado.get(i).datos().copy());
        return null;
    }

    private static long cuantos(List<Envio> enviado, ServerPlayer j, String tipo) {
        return enviado.stream().filter(e -> e.es(j, tipo)).count();
    }

    /** El motivo del último «fin» que le ha llegado a ese jugador, o -1. */
    private static int fin(List<Envio> enviado, ServerPlayer j) {
        FriendlyByteBuf b = ultimo(enviado, j, "fin");
        return b == null ? -1 : b.readVarInt();
    }

    private static EstadoLlamada estado(List<Envio> enviado, ServerPlayer j) {
        FriendlyByteBuf b = ultimo(enviado, j, "estado");
        return b == null ? null : EstadoLlamada.leer(b);
    }

    private static boolean pedir(ServerPlayer j, String accion, Consumer<FriendlyByteBuf> escribir) {
        return MovilRed.despachar(j, "llamadas", accion, buf(escribir));
    }

    private static boolean pedirLlamar(ServerPlayer a, ServerPlayer b, boolean video) {
        return pedir(a, "llamar", x -> {
            x.writeUUID(b.getUUID());
            x.writeBoolean(video);
        });
    }

    /** a llama a b y b la coge. */
    private static Llamada enLlamada(ServerPlayer a, ServerPlayer b) {
        Llamada l = Llamadas.llamar(a, b.getUUID(), false);
        comprobar(l != null, "no empieza la llamada de " + a.getGameProfile().getName());
        comprobar(Llamadas.coger(b), "no se puede coger");
        return l;
    }

    /** Un JPEG de verdad: cuadros de 8×8 de colores al azar (ocupa algo, pero no tanto como el ruido puro). */
    private static byte[] jpeg(int w, int h, long semilla) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Random r = new Random(semilla);
        int[] colores = new int[((w + 7) / 8) * ((h + 7) / 8)];
        for (int i = 0; i < colores.length; i++) colores[i] = r.nextInt(0xFFFFFF);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) img.setRGB(x, y, colores[(y / 8) * ((w + 7) / 8) + x / 8]);
        return Imagenes.jpeg(img, 0.7F);
    }

    private static void conOpcion(String clave, int valor, Runnable que) {
        int antes = Config.SERVIDOR.entero(clave);
        comprobar(Config.SERVIDOR.fijar(clave, String.valueOf(valor)), "la opción " + clave + " no admite " + valor);
        try {
            que.run();
        } finally {
            Config.SERVIDOR.fijar(clave, String.valueOf(antes));
        }
    }

    private static CompoundTag ultimaDelHistorial(GameTestHelper h, ServerPlayer j) {
        ListTag l = Llamadas.historial(h.getLevel().getServer(), j.getUUID());
        return l.isEmpty() ? null : l.getCompound(0);
    }

    // ------------------------------------------------------------------ llamar, coger, colgar

    @GameTest(template = EMPTY_STRUCTURE)
    public void llamarCogerYColgar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tll_ana"), b = jugador(h, "tll_beto");
        List<Envio> alLlamar = capturar(() -> comprobar(pedirLlamar(a, b, false), "llamar no se atiende"));
        EstadoLlamada eb = estado(alLlamar, b), ea = estado(alLlamar, a);
        comprobar(eb != null && ea != null, "al llamar no les llega el estado a los dos");
        comprobar(eb.persona(b.getUUID()).estado() == Llamada.SONANDO && eb.nombre().equals("tll_ana") && eb.msEnCurso() < 0,
                "a quien recibe no le sale sonando la llamada de ll_ana");
        comprobar(ea.nombre().equals("tll_beto"), "quien llama no ve a quién llama");
        comprobar(Voz.destinos(a.getUUID()).isEmpty(), "la voz pasa antes de cogerla");

        List<Envio> alCoger = capturar(() -> comprobar(pedir(b, "coger", x -> {}), "coger no se atiende"));
        EstadoLlamada en = estado(alCoger, a);
        comprobar(en != null && en.persona(b.getUUID()).estado() == Llamada.DENTRO && en.msEnCurso() >= 0, "al cogerla no está en curso");
        comprobar(Voz.destinos(a.getUUID()).equals(Set.of(b.getUUID())) && Voz.destinos(b.getUUID()).equals(Set.of(a.getUUID())),
                "la voz no va del uno al otro");
        comprobar(Voz.quitarCopia(a.getUUID(), b.getUUID()), "si están al lado lo oiría dos veces");

        List<Envio> alColgar = capturar(() -> comprobar(pedir(a, "colgar", x -> {}), "colgar no se atiende"));
        comprobar(fin(alColgar, a) == Llamadas.FIN_COLGADA && fin(alColgar, b) == Llamadas.FIN_COLGADA, "al colgar no les llega el fin");
        comprobar(!Llamadas.ocupado(a.getUUID()) && !Llamadas.ocupado(b.getUUID()), "siguen en llamada después de colgar");
        comprobar(Voz.destinos(a.getUUID()).isEmpty() && Voz.destinos(b.getUUID()).isEmpty(), "la voz sigue pasando después de colgar");
        CompoundTag ha = ultimaDelHistorial(h, a), hb = ultimaDelHistorial(h, b);
        comprobar(ha != null && ha.getByte("t") == Llamadas.HECHA && ha.getUUID("o").equals(b.getUUID()), "en el historial de quien llama no está la hecha");
        comprobar(hb != null && hb.getByte("t") == Llamadas.RECIBIDA && hb.getUUID("o").equals(a.getUUID()), "en el historial de quien recibe no está la recibida");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void rechazar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tre_ana"), b = jugador(h, "tre_beto");
        Llamadas.llamar(a, b.getUUID(), true);
        List<Envio> e = capturar(() -> Llamadas.colgar(b));
        comprobar(fin(e, a) == Llamadas.FIN_RECHAZADA, "a quien llama no le dice que la han rechazado");
        comprobar(!Llamadas.ocupado(a.getUUID()) && !Llamadas.ocupado(b.getUUID()), "la llamada rechazada sigue");
        CompoundTag hb = ultimaDelHistorial(h, b);
        comprobar(hb != null && hb.getByte("t") == Llamadas.PERDIDA && hb.getBoolean("v"), "la rechazada no queda en el historial");
        comprobar(Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) == 0, "la que he rechazado yo cuenta como perdida sin ver");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ocupado(GameTestHelper h) {
        ServerPlayer a = jugador(h, "toc_ana"), b = jugador(h, "toc_beto"), c = jugador(h, "toc_carla");
        enLlamada(b, c);
        List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "se puede llamar a quien ya está hablando"));
        comprobar(fin(e, a) == Llamadas.FIN_OCUPADO, "no da ocupado");
        comprobar(cuantos(e, b, "estado") == 0 && cuantos(e, c, "estado") == 0, "la llamada en curso se entera");
        comprobar(Llamadas.de(b.getUUID()) == Llamadas.de(c.getUUID()), "la llamada en curso se ha roto");
        CompoundTag hb = ultimaDelHistorial(h, b);
        comprobar(hb != null && hb.getByte("t") == Llamadas.PERDIDA && Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) >= 1,
                "a quien estaba ocupado no le queda como perdida");
        // y quien ya está en una no puede hacer otra
        comprobar(Llamadas.llamar(b, a.getUUID(), false) == null, "desde una llamada se puede empezar otra");
        Llamadas.colgar(b);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void perdidaALos30Segundos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tpe_ana"), b = jugador(h, "tpe_beto");
        Llamada l = Llamadas.llamar(a, b.getUUID(), false);
        comprobar(l != null, "no suena");
        // a los 29 s sigue sonando
        Llamadas.caducar(h.getLevel().getServer(), l, l.creada + 29_000L);
        comprobar(Llamadas.ocupado(b.getUUID()), "se corta antes de tiempo");
        List<Envio> e = capturar(() -> Llamadas.caducar(h.getLevel().getServer(), l, l.creada + 30_000L));
        comprobar(fin(e, a) == Llamadas.FIN_SIN_RESPUESTA && fin(e, b) == Llamadas.FIN_PERDIDA, "a los 30 s no se da por perdida");
        comprobar(!Llamadas.ocupado(a.getUUID()) && !Llamadas.ocupado(b.getUUID()), "sigue sonando");
        comprobar(Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) == 1, "no cuenta como perdida sin ver");
        Chat c = DatosChats.de(h.getLevel().getServer()).privado(a.getUUID(), b.getUUID());
        Mensaje m = c == null ? null : c.ultimo();
        comprobar(m != null && m.texto().equals("Llamada perdida") && m.autor().equals(a.getUUID()) && m.tipoAdjunto().equals("llamada"),
                "en el chat no queda la llamada perdida");
        // al mirarla deja de contar
        comprobar(pedir(b, "visto", x -> {}), "visto no se atiende");
        comprobar(Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) == 0, "después de mirarla sigue sin ver");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void quienLlamaCuelgaAntes(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tqc_ana"), b = jugador(h, "tqc_beto");
        Llamadas.llamar(a, b.getUUID(), false);
        List<Envio> e = capturar(() -> Llamadas.colgar(a));
        comprobar(fin(e, a) == Llamadas.FIN_COLGADA && fin(e, b) == Llamadas.FIN_PERDIDA, "al cancelar no se avisa bien");
        comprobar(ultimaDelHistorial(h, b).getByte("t") == Llamadas.PERDIDA, "a quien le sonaba no le queda como perdida");
        h.succeed();
    }

    // ------------------------------------------------------------------ las reglas

    @GameTest(template = EMPTY_STRUCTURE)
    public void sinMovil(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tsm_ana"), b = jugador(h, "tsm_beto", false), c = jugador(h, "tsm_carla");
        // sin móvil no se recibe
        List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "se puede llamar a quien no lleva móvil"));
        comprobar(fin(e, a) == Llamadas.FIN_NO_DISPONIBLE, "no da no disponible");
        // sin móvil no se llama (ni por la red)
        comprobar(!pedirLlamar(b, a, false) && Llamadas.llamar(b, a.getUUID(), false) == null, "se puede llamar sin móvil");
        // perder el móvil en mitad de una llamada la corta
        enLlamada(a, c);
        c.getInventory().clearContent();
        List<Envio> corte = capturar(() -> comprobar(Llamadas.revisar(c), "sin móvil sigue en la llamada"));
        comprobar(fin(corte, a) == Llamadas.FIN_CORTADA && !Llamadas.ocupado(a.getUUID()), "a la otra persona no se le corta");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishComoLosChats(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tva_ana"), admin = jugador(h, "tva_admin"), b = jugador(h, "tva_beto"), c = jugador(h, "tva_carla");
        BiPredicate<ServerPlayer, UUID> antes = Chats.permisoAbrir;
        // como el vanish: nadie le abre chat al admin, él sí puede
        Chats.permisoAbrir = antes.and((quien, aQuien) -> !aQuien.equals(admin.getUUID()));
        try {
            List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, admin.getUUID(), false) == null, "se puede llamar a un admin en vanish"));
            comprobar(fin(e, a) == Llamadas.FIN_NO_DISPONIBLE, "no da lo mismo que a un desconectado");
            comprobar(cuantos(e, admin, "estado") == 0, "al admin le llega la llamada");
            // él sí puede llamar
            comprobar(Llamadas.llamar(admin, b.getUUID(), false) != null, "el admin en vanish no puede llamar");
            Llamadas.colgar(admin);
            // con un chat suyo con alguien, ese alguien sí le puede llamar
            comprobar(Chats.abrirPrivado(admin, a.getUUID()) != null, "el admin no puede abrir chat");
            comprobar(Llamadas.llamar(a, admin.getUUID(), false) != null, "con chat con el admin no se le puede llamar");
            Llamadas.colgar(a);
            // (a b le ha llamado él: le queda la perdida en un chat con él; a c, no)
            comprobar(Llamadas.llamar(c, admin.getUUID(), false) == null, "sin chat con el admin se le puede llamar");
        } finally {
            Chats.permisoAbrir = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void moderacionSilencioYRetenido(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tmo_ana"), b = jugador(h, "tmo_beto"), c = jugador(h, "tmo_carla");
        Predicate<ServerPlayer> antes = Llamadas.puedeUsar;
        UUID[] castigado = {b.getUUID()};
        Llamadas.puedeUsar = antes.and(j -> !j.getUUID().equals(castigado[0]));
        try {
            List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "se puede llamar a un castigado"));
            comprobar(fin(e, a) == Llamadas.FIN_NO_DISPONIBLE, "no da no disponible");
            comprobar(Llamadas.llamar(b, a.getUUID(), false) == null, "un castigado puede llamar");
            // castigado en mitad de una llamada: se le corta
            castigado[0] = null;
            enLlamada(a, b);
            castigado[0] = b.getUUID();
            List<Envio> corte = capturar(() -> comprobar(Llamadas.revisar(b), "el castigado sigue en la llamada"));
            comprobar(fin(corte, a) == Llamadas.FIN_CORTADA, "a la otra persona no se le corta");
            comprobar(Llamadas.llamar(a, c.getUUID(), false) != null, "los demás no pueden llamar");
            Llamadas.colgar(a);
        } finally {
            Llamadas.puedeUsar = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void apunteDeModeracion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tap_ana"), b = jugador(h, "tap_beto");
        Llamadas.Apunte antes = Llamadas.apunte;
        List<String> apuntado = new ArrayList<>();
        long[] t = {1_000_000L};
        LongSupplier relojAntes = Llamadas.reloj;
        Llamadas.apunte = (s, quien, aQuien, video, ms) -> apuntado.add(quien + ">" + String.join(",", aQuien) + ":" + video + ":" + ms);
        Llamadas.reloj = () -> t[0];
        try {
            enLlamada(a, b);
            t[0] += 65_000L;
            Llamadas.colgar(b);
        } finally {
            Llamadas.apunte = antes;
            Llamadas.reloj = relojAntes;
        }
        comprobar(apuntado.equals(List.of("ttap_ana>tap_beto:false:65000")), "no se apunta quién llamó a quién y cuánto duró: " + apuntado);
        comprobar(ultimaDelHistorial(h, a).getLong("d") == 65_000L, "el historial no tiene lo que duró");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void grupo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tgr_ana"), b = jugador(h, "tgr_beto"), c = jugador(h, "tgr_carla"), d = jugador(h, "tgr_dani"),
                fuera = jugador(h, "tgr_fuera");
        Chat g = Chats.crearGrupo(a, "Cuadrilla", List.of(b.getUUID(), c.getUUID(), d.getUUID()));
        comprobar(g != null, "no se crea el grupo");
        // quien no está en el grupo no lo puede llamar
        comprobar(Llamadas.llamarGrupo(fuera, g.id, false) == null, "se puede llamar a un grupo ajeno");
        conOpcion(Llamadas.MAX_GRUPO, 3, () -> {
            Llamada l = Llamadas.llamarGrupo(a, g.id, true);
            comprobar(l != null && l.miembros().size() == 3, "no respeta el máximo de gente: " + (l == null ? 0 : l.miembros().size()));
        });
        Llamada l = Llamadas.de(a.getUUID());
        comprobar(Llamadas.coger(b) && Llamadas.coger(c), "no se coge la de grupo");
        comprobar(!Llamadas.ocupado(d.getUUID()), "le suena a uno que no cabe");
        comprobar(Voz.destinos(a.getUUID()).equals(Set.of(b.getUUID(), c.getUUID())), "la voz no va a todos los del grupo");
        comprobar(!Voz.destinos(a.getUUID()).contains(d.getUUID()) && !Voz.destinos(a.getUUID()).contains(fuera.getUUID()), "la voz va a quien no está");
        // silenciado: lo suyo no va a nadie y, si están al lado, se le oye como siempre
        Llamadas.silenciar(a, true);
        comprobar(Voz.destinos(a.getUUID()).isEmpty() && !Voz.quitarCopia(a.getUUID(), b.getUUID()), "silenciado sigue pasando la voz");
        comprobar(Voz.destinos(b.getUUID()).contains(a.getUUID()), "silenciado deja de oír");
        // uno cuelga y los otros dos siguen
        Llamadas.colgar(a);
        comprobar(Llamadas.de(b.getUUID()) == l && Llamadas.de(c.getUUID()) == l, "al irse uno se corta para todos");
        Llamadas.colgar(b);
        comprobar(!Llamadas.ocupado(c.getUUID()), "se queda uno solo en la llamada");
        CompoundTag hc = ultimaDelHistorial(h, c);
        comprobar(hc.getInt("g") == g.id && hc.getString("n").equals("Cuadrilla") && !hc.contains("o"), "en el historial no sale el grupo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void desconectarseCorta(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tde_ana"), b = jugador(h, "tde_beto");
        enLlamada(a, b);
        List<Envio> e = capturar(() -> Llamadas.salir(h.getLevel().getServer(), b.getUUID(), Llamadas.FIN_CORTADA));
        comprobar(fin(e, a) == Llamadas.FIN_CORTADA && !Llamadas.ocupado(a.getUUID()), "al irse uno no se le corta al otro");
        h.succeed();
    }

    // ------------------------------------------------------------------ el vídeo

    @GameTest(template = EMPTY_STRUCTURE)
    public void fotogramasSoloALaLlamada(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tfo_ana"), b = jugador(h, "tfo_beto"), c = jugador(h, "tfo_carla"), d = jugador(h, "tfo_dani"),
                e = jugador(h, "tfo_eva");
        enLlamada(a, b);
        enLlamada(c, d);
        byte[] foto = jpeg(160, 213, 1);
        // con la cámara apagada no se manda nada
        comprobar(!Llamadas.fotograma(a, foto), "se reenvía sin la cámara de atrás puesta");
        comprobar(pedir(a, "camara", x -> x.writeVarInt(Llamada.CAM_TRASERA)), "cambiar la cámara no se atiende");
        comprobar(!Llamadas.camara(a, 7), "vale una cámara que no existe");
        List<Envio> env = capturar(() -> comprobar(pedir(a, "fotograma", x -> x.writeByteArray(foto)), "el fotograma no se atiende"));
        FriendlyByteBuf fb = ultimo(env, b, "fotograma");
        comprobar(fb != null && fb.readUUID().equals(a.getUUID()) && fb.readByteArray().length == foto.length, "a la otra persona no le llega");
        for (ServerPlayer otro : List.of(a, c, d, e))
            comprobar(cuantos(env, otro, "fotograma") == 0, "le llega el vídeo a " + otro.getGameProfile().getName() + ", que no está en esa llamada");
        // lo que no es un JPEG que valga, se tira
        byte[] basura = new byte[2000];
        new Random(3).nextBytes(basura);
        comprobar(!Llamadas.fotograma(a, basura), "se reenvía algo que no es un JPEG");
        comprobar(!Llamadas.fotograma(a, jpeg(400, 300, 2)), "se reenvía un fotograma demasiado grande de lado");
        comprobar(!Llamadas.fotograma(a, new byte[Llamadas.MAX_FOTOGRAMA + 1]), "se reenvía uno que ocupa demasiado");
        comprobar(!Llamadas.fotograma(c, foto), "se reenvía de quien no tiene la cámara de atrás");
        // a quien le está sonando no le llega nada
        Llamadas.colgar(c);
        Llamada l = Llamadas.llamar(c, d.getUUID(), true);
        comprobar(l != null, "no suena la segunda");
        comprobar(!Llamadas.camara(d, Llamada.CAM_TRASERA), "quien aún no la ha cogido puede poner la cámara");
        Llamadas.colgar(c);
        Llamadas.colgar(a);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void topeDeBytesYFotogramas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ttb_ana"), b = jugador(h, "ttb_beto");
        enLlamada(a, b);
        Llamadas.camara(a, Llamada.CAM_TRASERA);
        byte[] foto = jpeg(64, 64, 5);
        comprobar(foto.length > Llamadas.MIN_FOTOGRAMA && foto.length < 8000, "el JPEG de prueba mide " + foto.length);
        long[] t = {7_000_000L};
        LongSupplier antes = Llamadas.reloj;
        Llamadas.reloj = () -> t[0];
        try {
            // 64 kbps = 8000 bytes por segundo en la llamada: caben los que quepan y el resto se tira
            conOpcion(Llamadas.KBPS_LLAMADA, 64, () -> {
                int pasan = 0;
                for (int i = 0; i < 10; i++) if (Llamadas.fotograma(a, foto)) pasan++;
                comprobar(pasan == Math.min(Llamadas.MAX_FPS, 8000 / foto.length), "pasan " + pasan + " fotogramas de " + foto.length + " bytes con 8000 por segundo");
                // al segundo siguiente, otra vez
                t[0] += 1000L;
                comprobar(Llamadas.fotograma(a, foto), "al segundo siguiente sigue cortado");
            });
            // más de 10 por segundo de una persona, no
            t[0] += 1000L;
            int pasan = 0;
            for (int i = 0; i < 15; i++) if (Llamadas.fotograma(a, foto)) pasan++;
            comprobar(pasan == Llamadas.MAX_FPS, "pasan " + pasan + " fotogramas en un segundo");
            // y el tope de todo el servidor
            t[0] += 1000L;
            conOpcion(Llamadas.KBPS_TOTAL, 256, () -> {
                int n = 0;
                for (int i = 0; i < 10; i++) if (Llamadas.fotograma(a, foto)) n++;
                comprobar(n == Math.min(Llamadas.MAX_FPS, 32000 / foto.length), "el tope del servidor no corta bien: " + n);
            });
        } finally {
            Llamadas.reloj = antes;
            Llamadas.colgar(a);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void presupuestoPorEmisor(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tpr_ana"), b = jugador(h, "tpr_beto");
        Llamada l = enLlamada(a, b);
        Llamadas.camara(a, Llamada.CAM_TRASERA);
        int uno = Llamadas.presupuesto(l);
        Llamadas.camara(b, Llamada.CAM_TRASERA);
        comprobar(Llamadas.presupuesto(l) == uno / 2, "con dos mandando vídeo no se reparte");
        comprobar(uno == Config.SERVIDOR.entero(Llamadas.KBPS_LLAMADA) * 125, "el presupuesto no sale de la configuración");
        Llamadas.colgar(a);
        h.succeed();
    }

    // ------------------------------------------------------------------ lo puro

    @GameTest(template = EMPTY_STRUCTURE)
    public void reenvioDeVozPuro(GameTestHelper h) {
        UUID x = id("tvz_x"), y = id("tvz_y"), z = id("tvz_z");
        // Voz es global: se trabaja con una copia de la regla que hay y se deja como estaba
        Voz.fijar(Map.of(x, Set.of(y, z), y, Set.of(x)));
        try {
            comprobar(Voz.destinos(x).equals(Set.of(y, z)) && Voz.destinos(z).isEmpty(), "los destinos no son los de la regla");
            comprobar(Voz.quitarCopia(x, y) && !Voz.quitarCopia(z, x), "la copia de cercanía se quita a quien no toca");
            Voz.marcarHabla(x, 1000L);
            comprobar(Voz.habla(x, 1200L) && !Voz.habla(x, 2000L) && !Voz.habla(y, 1000L), "quién habla no sale bien");
        } finally {
            Voz.olvidar(x);
            // ninguna otra prueba deja llamadas a medias: la regla vuelve a estar vacía
            Voz.fijar(Map.of());
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void jpegYTopePuros(GameTestHelper h) {
        int[] m = Jpeg.medida(jpeg(40, 30, 9));
        comprobar(m != null && m[0] == 40 && m[1] == 30, "no lee lo que mide un JPEG");
        comprobar(Jpeg.medida(new byte[]{(byte) 0xFF, (byte) 0xD8, 1, 2, 3, (byte) 0xFF, (byte) 0xD9}) == null, "acepta una cabecera rota");
        comprobar(Jpeg.medida(new byte[10]) == null && Jpeg.medida(null) == null, "acepta cualquier cosa");
        TopeBytes t = new TopeBytes();
        comprobar(t.gastar("k", 600, 1000, 5_500L) && !t.gastar("k", 600, 1000, 5_900L) && t.gastar("k", 600, 1000, 6_000L), "el tope por segundo no va");
        h.succeed();
    }
}
