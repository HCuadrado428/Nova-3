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
        // la perdida solo se escribe en un chat que ya existe
        comprobar(Chats.abrirPrivado(a, b.getUUID()) != null, "no se abre el chat");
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
        comprobar(apuntado.equals(List.of("tap_ana>tap_beto:false:65000")), "no se apunta quién llamó a quién y cuánto duró: " + apuntado);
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
        // a quien le está sonando no le llega nada (la llama d: a c le toca esperar para volver a llamar a d)
        Llamadas.colgar(c);
        Llamada l = Llamadas.llamar(d, c.getUUID(), true);
        comprobar(l != null, "no suena la segunda");
        comprobar(!Llamadas.camara(c, Llamada.CAM_TRASERA), "quien aún no la ha cogido puede poner la cámara");
        Llamadas.colgar(d);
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
        // Voz es global: se guarda la regla que hay (la de otras pruebas) y se vuelve a poner tal cual
        Map<UUID, Set<UUID>> antes = Voz.regla();
        Voz.fijar(Map.of(x, Set.of(y, z), y, Set.of(x)));
        try {
            comprobar(Voz.destinos(x).equals(Set.of(y, z)) && Voz.destinos(z).isEmpty(), "los destinos no son los de la regla");
            comprobar(Voz.quitarCopia(x, y) && !Voz.quitarCopia(z, x), "la copia de cercanía se quita a quien no toca");
            Voz.marcarHabla(x, 1000L);
            comprobar(Voz.habla(x, 1200L) && !Voz.habla(x, 2000L) && !Voz.habla(y, 1000L), "quién habla no sale bien");
            // quien no está en una llamada (o la tiene silenciada) no se apunta
            Voz.marcarHabla(z, 1000L);
            comprobar(!Voz.habla(z, 1100L), "se apunta que habla quien no está en una llamada");
        } finally {
            Voz.olvidar(x);
            Voz.fijar(antes);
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

    // ------------------------------------------------------------------ los grupos: quien sale, sale de la llamada

    @GameTest(template = EMPTY_STRUCTURE)
    public void salirDelGrupoSacaDeLaLlamada(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tsg_ana"), b = jugador(h, "tsg_beto"), c = jugador(h, "tsg_carla"), d = jugador(h, "tsg_dani");
        Chat g = Chats.crearGrupo(a, "Salida", List.of(b.getUUID(), c.getUUID(), d.getUUID()));
        comprobar(g != null, "no se crea el grupo");
        Llamada l = Llamadas.llamarGrupo(a, g.id, false);
        comprobar(l != null && Llamadas.coger(b) && Llamadas.coger(c), "no empieza la de grupo");
        // a b le echan del grupo en mitad de la llamada: fuera al momento, sin esperar al repaso
        List<Envio> e = capturar(() -> comprobar(Chats.quitar(a, g.id, b.getUUID()), "no se puede quitar a b"));
        comprobar(fin(e, b) == Llamadas.FIN_CORTADA && Llamadas.de(b.getUUID()) == null, "al echarle del grupo sigue en la llamada");
        comprobar(Voz.destinos(a.getUUID()).equals(Set.of(c.getUUID())) && Voz.destinos(b.getUUID()).isEmpty(), "le sigue llegando la voz");
        // d sale del grupo mientras le suena: deja de sonarle y ya no la puede coger
        comprobar(Chats.salir(d, g.id), "d no puede salir");
        comprobar(!Llamadas.ocupado(d.getUUID()) && !Llamadas.coger(d), "a quien ha salido le sigue sonando");
        comprobar(Llamadas.de(a.getUUID()) == l && Llamadas.de(c.getUUID()) == l, "la llamada de los que quedan se ha roto");
        // sale c: a se queda solo y se acaba
        comprobar(Chats.salir(c, g.id), "c no puede salir");
        comprobar(!Llamadas.ocupado(a.getUUID()) && !Llamadas.ocupado(c.getUUID()), "la llamada sigue con uno solo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void fueraDelGrupoNoCogeNiSigue(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tfg_ana"), b = jugador(h, "tfg_beto"), c = jugador(h, "tfg_carla");
        Chat g = Chats.crearGrupo(a, "Fuera", List.of(b.getUUID(), c.getUUID()));
        comprobar(g != null, "no se crea el grupo");
        Llamadas.llamarGrupo(a, g.id, true);
        comprobar(Llamadas.coger(b), "b no la coge");
        // aunque no llegue el aviso de los chats (lo saca otro sistema), el repaso y el coger lo miran
        DatosChats d = DatosChats.de(h.getLevel().getServer());
        d.sacar(g, b.getUUID());
        comprobar(Llamadas.revisar(b) && !Llamadas.ocupado(b.getUUID()), "el repaso no saca a quien ya no está en el grupo");
        d.sacar(g, c.getUUID());
        comprobar(!Llamadas.coger(c) && !Llamadas.ocupado(c.getUUID()), "quien ya no está en el grupo la coge");
        comprobar(!Llamadas.ocupado(a.getUUID()), "la llamada sigue sin nadie");
        // el grupo borrado (se queda vacío): fuera todos
        Chat g2 = Chats.crearGrupo(a, "Borrado", List.of(b.getUUID()));
        comprobar(g2 != null, "no se crea el segundo grupo");
        comprobar(Llamadas.llamarGrupo(a, g2.id, false) != null && Llamadas.coger(b), "no empieza la del segundo grupo");
        d.sacar(g2, b.getUUID());
        d.sacar(g2, a.getUUID());
        comprobar(d.chat(g2.id) == null, "el grupo vacío no se borra");
        comprobar(Llamadas.revisar(a) && !Llamadas.ocupado(a.getUUID()) && !Llamadas.ocupado(b.getUUID()), "la llamada de un grupo borrado sigue");
        h.succeed();
    }

    // ------------------------------------------------------------------ el vanish no se descubre

    @GameTest(template = EMPTY_STRUCTURE)
    public void tonoSoloAQuienRecibe(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tto_ana"), b = jugador(h, "tto_beto"), c = jugador(h, "tto_carla");
        List<UUID> suena = new ArrayList<>();
        Consumer<ServerPlayer> antes = Llamadas.tono;
        Llamadas.tono = j -> suena.add(j.getUUID());
        try {
            Llamadas.llamar(a, b.getUUID(), false);
            comprobar(suena.equals(List.of(b.getUUID())), "el tono no le suena solo a quien recibe: " + suena);
            Llamadas.colgar(a);
            Chat g = Chats.crearGrupo(a, "Tono", List.of(b.getUUID(), c.getUUID()));
            suena.clear();
            Llamadas.llamarGrupo(a, g.id, false);
            comprobar(suena.size() == 2 && suena.containsAll(List.of(b.getUUID(), c.getUUID())), "en grupo el tono no va a cada uno: " + suena);
            Llamadas.colgar(a);
        } finally {
            Llamadas.tono = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishEnGrupoYCielo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tvg_ana"), b = jugador(h, "tvg_beto"), admin = jugador(h, "tvg_admin");
        Chat g = Chats.crearGrupo(a, "Con admin", List.of(b.getUUID(), admin.getUUID()));
        comprobar(g != null, "no se crea el grupo");
        BiPredicate<ServerPlayer, UUID> verAntes = Agenda.verConectado;
        Predicate<UUID> desconAntes = Agenda.comoDesconectado;
        // como el vanish: nadie le ve conectado menos él
        Agenda.verConectado = verAntes.and((para, quien) -> !quien.equals(admin.getUUID()) || para.getUUID().equals(admin.getUUID()));
        Agenda.comoDesconectado = desconAntes.or(u -> u.equals(admin.getUUID()));
        try {
            List<Envio> e = capturar(() -> comprobar(Llamadas.llamarGrupo(a, g.id, false) != null, "no se puede llamar al grupo"));
            comprobar(!Llamadas.ocupado(admin.getUUID()) && cuantos(e, admin, "estado") == 0, "al admin en vanish le suena la de grupo");
            EstadoLlamada eb = estado(e, b);
            comprobar(eb != null && eb.persona(admin.getUUID()) == null, "el admin en vanish sale en la gente de la llamada");
            Llamadas.colgar(a);
            // si llama él, sí se sabe
            List<Envio> e2 = capturar(() -> comprobar(Llamadas.llamarGrupo(admin, g.id, false) != null, "el admin no puede llamar al grupo"));
            EstadoLlamada ea = estado(e2, a);
            comprobar(ea != null && ea.persona(admin.getUUID()) != null, "cuando llama él no sale quién llama");
            Llamadas.colgar(admin);
            // su cielo no dice dónde está
            comprobar(Llamadas.cielo(admin) == Llamadas.CIELO_NEUTRO, "el cielo del admin en vanish dice dónde está");
            comprobar(Llamadas.cielo(a) != Llamadas.CIELO_NEUTRO, "el cielo de los demás es el neutro");
        } finally {
            Agenda.verConectado = verAntes;
            Agenda.comoDesconectado = desconAntes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void perdidaSinChatNoLoAbre(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tpc_ana"), b = jugador(h, "tpc_beto");
        Llamada l = Llamadas.llamar(a, b.getUUID(), false);
        comprobar(l != null, "no suena");
        Llamadas.caducar(h.getLevel().getServer(), l, l.creada + 30_000L);
        comprobar(Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) == 1, "no queda la perdida en el historial");
        comprobar(DatosChats.de(h.getLevel().getServer()).privado(a.getUUID(), b.getUUID()) == null, "la perdida abre un chat que no había");
        h.succeed();
    }

    // ------------------------------------------------------------------ contra el spam

    @GameTest(template = EMPTY_STRUCTURE)
    public void esperaPorPareja(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tep_ana"), b = jugador(h, "tep_beto");
        long[] t = {50_000_000L};
        LongSupplier antes = Llamadas.reloj;
        Llamadas.reloj = () -> t[0];
        try {
            comprobar(Llamadas.llamar(a, b.getUUID(), false) != null, "no suena la primera");
            Llamadas.colgar(b);
            // justo después de que la rechace, a no puede volver a llamarle
            List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "se puede volver a llamar al momento"));
            comprobar(fin(e, a) == Llamadas.FIN_ESPERA && cuantos(e, b, "estado") == 0, "no se dice que espere, o a b le suena");
            // b a a, sí (la espera es de quien llama)
            comprobar(Llamadas.llamar(b, a.getUUID(), false) != null, "b no puede devolver la llamada");
            Llamadas.colgar(b);
            // a los 5 s, sí; si la vuelve a rechazar, el doble
            t[0] += Llamadas.ESPERA_MS;
            comprobar(Llamadas.llamar(a, b.getUUID(), false) != null, "a los 5 s no se puede llamar");
            Llamadas.colgar(b);
            t[0] += Llamadas.ESPERA_MS;
            comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "tras dos seguidas la espera no crece");
            t[0] += Llamadas.ESPERA_MS;
            comprobar(Llamadas.llamar(a, b.getUUID(), false) != null, "tras 10 s no se puede llamar");
            // si la coge, vuelve a ser de 5 s
            comprobar(Llamadas.coger(b), "b no la coge");
            Llamadas.colgar(a);
            comprobar(Llamadas.esperaHasta(a.getUUID(), b.getUUID()) == t[0] + Llamadas.ESPERA_MS, "después de una cogida la espera no vuelve a 5 s");
        } finally {
            Llamadas.reloj = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void topeDeLlamadasPorMinuto(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tpm_ana");
        List<ServerPlayer> otros = new ArrayList<>();
        for (String n : List.of("tpm_b", "tpm_c", "tpm_d", "tpm_e")) otros.add(jugador(h, n));
        long[] t = {60_000_000L};
        LongSupplier antes = Llamadas.reloj;
        Llamadas.reloj = () -> t[0];
        try {
            conOpcion(Llamadas.POR_MINUTO, 3, () -> {
                for (int i = 0; i < 3; i++) {
                    comprobar(Llamadas.llamar(a, otros.get(i).getUUID(), false) != null, "no deja la llamada " + (i + 1));
                    Llamadas.colgar(a);
                    t[0] += 1000L;
                }
                List<Envio> e = capturar(() -> comprobar(Llamadas.llamar(a, otros.get(3).getUUID(), false) == null, "deja pasar del tope por minuto"));
                comprobar(fin(e, a) == Llamadas.FIN_ESPERA, "no se dice que espere");
                t[0] += 60_000L;
                comprobar(Llamadas.llamar(a, otros.get(3).getUUID(), false) != null, "pasado el minuto sigue sin dejar");
                Llamadas.colgar(a);
            });
        } finally {
            Llamadas.reloj = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void unaPerdidaEnElChatPorMinuto(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tpu_ana"), b = jugador(h, "tpu_beto");
        Chat c = Chats.abrirPrivado(a, b.getUUID());
        comprobar(c != null, "no se abre el chat");
        long[] t = {70_000_000L};
        LongSupplier antes = Llamadas.reloj;
        Llamadas.reloj = () -> t[0];
        try {
            int[] escritas = {0};
            Runnable perdida = () -> {
                Llamada l = Llamadas.llamar(a, b.getUUID(), false);
                comprobar(l != null, "no suena");
                Mensaje antesDe = c.ultimo();
                t[0] = l.creada + 30_000L;
                Llamadas.caducar(h.getLevel().getServer(), l, t[0]);
                if (c.ultimo() != antesDe) escritas[0]++;
            };
            perdida.run();
            comprobar(escritas[0] == 1, "la primera perdida no se escribe");
            t[0] += Llamadas.ESPERA_MS;
            perdida.run();
            comprobar(escritas[0] == 1, "se escribe otra perdida a los 35 s");
            t[0] += 30_000L;
            perdida.run();
            comprobar(escritas[0] == 2, "pasado el minuto no se escribe la perdida");
        } finally {
            Llamadas.reloj = antes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ocupadoRepetidoUnaPerdida(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tor_ana"), b = jugador(h, "tor_beto"), c = jugador(h, "tor_carla");
        enLlamada(b, c);
        for (int i = 0; i < 3; i++) comprobar(Llamadas.llamar(a, b.getUUID(), false) == null, "se puede llamar a quien está ocupado");
        int deAna = 0;
        ListTag hb = Llamadas.historial(h.getLevel().getServer(), b.getUUID());
        for (int i = 0; i < hb.size(); i++) {
            CompoundTag x = hb.getCompound(i);
            if (x.getByte("t") == Llamadas.PERDIDA && x.hasUUID("o") && x.getUUID("o").equals(a.getUUID())) deAna++;
        }
        comprobar(deAna == 1 && Llamadas.sinVer(h.getLevel().getServer(), b.getUUID()) == 1, "cada «ocupado» repetido cuenta como perdida: " + deAna);
        Llamadas.colgar(b);
        h.succeed();
    }

    /** Cuántas veces se le ha mandado a ese jugador su historial (los datos guardados de la app). */
    private static long historiales(List<Envio> enviado, ServerPlayer j) {
        return enviado.stream().filter(e -> e.para().equals(j.getUUID()) && e.app().equals(Movil.BASE) && e.tipo().equals("datos")
                && new FriendlyByteBuf(e.datos().copy()).readUtf().equals("llamadas")).count();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void historialConLimite(GameTestHelper h) {
        ServerPlayer x = jugador(h, "thl_x"), y = jugador(h, "thl_y"), z = jugador(h, "thl_z");
        long[] t = {80_000_000L};
        LongSupplier antes = Llamadas.reloj;
        Llamadas.reloj = () -> t[0];
        try {
            List<Envio> uno = capturar(() -> {
                Llamadas.llamar(x, y.getUUID(), false);
                Llamadas.colgar(y);
            });
            comprobar(historiales(uno, x) == 1 && historiales(uno, y) == 1, "la primera vez no se manda el historial al momento");
            // en el mismo segundo, otra: a x no se le manda aún
            List<Envio> dos = capturar(() -> {
                Llamadas.llamar(z, x.getUUID(), false);
                Llamadas.colgar(x);
                Llamadas.enviarHistoriales(h.getLevel().getServer(), t[0] + 500L);
            });
            comprobar(historiales(dos, x) == 0, "el historial se manda a cada llamada");
            List<Envio> tres = capturar(() -> Llamadas.enviarHistoriales(h.getLevel().getServer(), t[0] + Llamadas.HISTORIAL_CADA_MS));
            comprobar(historiales(tres, x) == 1, "el historial pendiente no se manda luego");
        } finally {
            Llamadas.reloj = antes;
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ lo barato

    @GameTest(template = EMPTY_STRUCTURE)
    public void canalAtascadoNoRecibeVideo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tca_ana"), b = jugador(h, "tca_beto"), c = jugador(h, "tca_carla");
        Chat g = Chats.crearGrupo(a, "Canal", List.of(b.getUUID(), c.getUUID()));
        Llamadas.llamarGrupo(a, g.id, true);
        comprobar(Llamadas.coger(b) && Llamadas.coger(c) && Llamadas.camara(a, Llamada.CAM_TRASERA), "no empieza la videollamada");
        Predicate<ServerPlayer> antes = Llamadas.canalLibre;
        Llamadas.canalLibre = j -> !j.getUUID().equals(b.getUUID());
        try {
            byte[] foto = jpeg(64, 64, 11);
            List<Envio> e = capturar(() -> comprobar(Llamadas.fotograma(a, foto), "no se reenvía"));
            comprobar(cuantos(e, b, "fotograma") == 0 && cuantos(e, c, "fotograma") == 1, "se le manda vídeo a quien tiene el canal lleno");
        } finally {
            Llamadas.canalLibre = antes;
            Llamadas.colgar(a);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void desconectarseLimpia(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tdl_ana"), b = jugador(h, "tdl_beto");
        enLlamada(a, b);
        Llamadas.camara(a, Llamada.CAM_TRASERA);
        comprobar(Llamadas.fotograma(a, jpeg(64, 64, 12)), "no se reenvía");
        long ahora = System.currentTimeMillis();
        Voz.marcarHabla(a.getUUID(), ahora);
        comprobar(Llamadas.conCuentaDeVideo(a.getUUID()) && Voz.habla(a.getUUID(), ahora), "no se apunta lo de la llamada");
        Llamadas.alDesconectar(h.getLevel().getServer(), a.getUUID());
        comprobar(!Llamadas.ocupado(b.getUUID()), "al salir del servidor no se corta");
        comprobar(!Llamadas.conCuentaDeVideo(a.getUUID()) && !Voz.habla(a.getUUID(), ahora), "al salir del servidor queda lo suyo en memoria");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void moderacionEnElRepasoYEnCadaAccion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tmr_ana"), b = jugador(h, "tmr_beto"), c = jugador(h, "tmr_carla");
        BiPredicate<ServerPlayer, UUID> permisoAntes = Llamadas.permisoLlamar;
        Predicate<ServerPlayer> usarAntes = Llamadas.puedeUsar;
        boolean[] bloqueado = {false};
        UUID[] castigado = {null};
        Llamadas.permisoLlamar = permisoAntes.and((quien, aQuien) -> !bloqueado[0] || !aQuien.equals(b.getUUID()));
        Llamadas.puedeUsar = usarAntes.and(j -> !j.getUUID().equals(castigado[0]));
        try {
            // la moderación le quita el permiso a mitad de llamada: el repaso le saca
            enLlamada(a, b);
            bloqueado[0] = true;
            List<Envio> e = capturar(() -> comprobar(Llamadas.revisar(b), "el repaso no mira el permiso de llamar"));
            comprobar(fin(e, a) == Llamadas.FIN_CORTADA && !Llamadas.ocupado(a.getUUID()), "a la otra persona no se le corta");
            // castigado: hasta el repaso, no puede tocar nada
            enLlamada(a, c);
            castigado[0] = c.getUUID();
            comprobar(!Llamadas.silenciar(c, true) && !Llamadas.camara(c, Llamada.CAM_TRASERA), "el castigado puede tocar el micro o la cámara");
            castigado[0] = null;
            Llamadas.camara(c, Llamada.CAM_TRASERA);
            castigado[0] = c.getUUID();
            comprobar(!Llamadas.fotograma(c, jpeg(64, 64, 13)), "el castigado puede mandar vídeo");
            Llamadas.colgar(a);
        } finally {
            Llamadas.permisoLlamar = permisoAntes;
            Llamadas.puedeUsar = usarAntes;
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void vozSoloDeLaLlamadaQueCambia(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tvl_ana"), b = jugador(h, "tvl_beto");
        UUID fantasma = id("tvl_fantasma"), otro = id("tvl_otro");
        // una regla que no es de esta llamada (como la de otra llamada en curso)
        Voz.cambiar(Set.of(), Map.of(fantasma, Set.of(otro)));
        try {
            enLlamada(a, b);
            Llamadas.silenciar(a, true);
            Llamadas.colgar(a);
            comprobar(Voz.destinos(fantasma).equals(Set.of(otro)), "al cambiar una llamada se rehace la voz de todas");
            comprobar(Voz.destinos(a.getUUID()).isEmpty() && Voz.destinos(b.getUUID()).isEmpty(), "la voz de la llamada acabada sigue");
        } finally {
            Voz.cambiar(Set.of(fantasma), Map.of());
        }
        h.succeed();
    }
}
