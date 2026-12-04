package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Contacto;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.chats.Resumen;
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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * La agenda y los chats, en el servidor: quién sale en la agenda, escribir y recibir, y sobre todo lo que un cliente
 * trucado no debe poder hacer. Las acciones se piden como las pediría un cliente ({@link MovilRed#despachar}) y se
 * mira lo que el servidor manda de vuelta ({@link MovilRed#salida}).
 */
public class ChatsPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static UUID id(String nombre) {
        return UUID.nameUUIDFromBytes(nombre.getBytes());
    }

    /** Un jugador de mentira distinto para cada prueba, conectado, con móvil o sin él. */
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

    /** Le quita o le da el móvil, y deja que el servidor se entere (como en su repaso de cada segundo). */
    private static void movil(ServerPlayer j, boolean lleva) {
        j.getInventory().clearContent();
        if (lleva) j.getInventory().setItem(5, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
    }

    private static DatosChats datos(GameTestHelper h) {
        return DatosChats.de(h.getLevel().getServer());
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    private static FriendlyByteBuf nada() {
        return buf(b -> {});
    }

    /** Algo que el servidor ha mandado a un jugador. */
    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos, int bytes) {
        boolean es(ServerPlayer j, String queApp, String queTipo) {
            return para.equals(j.getUUID()) && app.equals(queApp) && tipo.equals(queTipo);
        }
    }

    /** Hace algo y devuelve todo lo que el servidor ha mandado mientras tanto. */
    private static List<Envio> capturar(Runnable que) {
        List<Envio> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        MovilRed.salida = (quien, b) -> {
            int bytes = b.readableBytes();
            enviado.add(new Envio(quien.getUUID(), b.readUtf(), b.readUtf(), b, bytes));
        };
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
        }
        return enviado;
    }

    /** Lo último de ese tipo que se le ha mandado a ese jugador, o null. */
    private static FriendlyByteBuf ultimo(List<Envio> enviado, ServerPlayer j, String app, String tipo) {
        for (int i = enviado.size() - 1; i >= 0; i--)
            if (enviado.get(i).es(j, app, tipo)) return enviado.get(i).datos();
        return null;
    }

    private static long cuantos(List<Envio> enviado, ServerPlayer j) {
        return enviado.stream().filter(e -> e.para().equals(j.getUUID())).count();
    }

    /** El resumen de ese chat que le ha llegado a ese jugador (suelto, o al abrirlo), o null. */
    private static Resumen resumen(List<Envio> enviado, ServerPlayer j, int chat) {
        Resumen r = null;
        for (Envio e : enviado) {
            if (!e.es(j, "chats", "chat") && !e.es(j, "chats", "abierto")) continue;
            Resumen este = Resumen.leer(new FriendlyByteBuf(e.datos().copy()));
            if (este.id() == chat) r = este;
        }
        return r;
    }

    // ---- lo que pediría un cliente ----

    private static List<Contacto> agenda(ServerPlayer j) {
        List<Envio> enviado = capturar(() -> MovilRed.despachar(j, "agenda", "pedir", nada()));
        FriendlyByteBuf b = ultimo(enviado, j, "agenda", "lista");
        comprobar(b != null, "al pedir la agenda no llega nada");
        return b.readList(Contacto::leer);
    }

    private static Contacto en(List<Contacto> lista, ServerPlayer quien) {
        return lista.stream().filter(c -> c.id().equals(quien.getUUID())).findFirst().orElse(null);
    }

    private static boolean pedir(ServerPlayer j, String accion, Consumer<FriendlyByteBuf> escribir) {
        return MovilRed.despachar(j, "chats", accion, buf(escribir));
    }

    /** Abre (o crea) el chat entre los dos como lo haría el cliente de {@code a}. @return el chat, o null si no se puede */
    private static Chat abrir(GameTestHelper h, ServerPlayer a, ServerPlayer b) {
        pedir(a, "abrir", x -> x.writeUUID(b.getUUID()));
        return datos(h).privado(a.getUUID(), b.getUUID());
    }

    private static void decir(ServerPlayer j, Chat c, String texto) {
        Chats.reiniciarTopes();
        pedir(j, "enviar", x -> {
            x.writeVarInt(c.id);
            x.writeUtf(texto);
        });
    }

    private static void decir(ServerPlayer j, int chat, String texto) {
        Chats.reiniciarTopes();
        pedir(j, "enviar", x -> {
            x.writeVarInt(chat);
            x.writeUtf(texto);
        });
    }

    /** Pide crear un grupo como lo haría el cliente. @return el grupo recién creado, o null si no se ha creado */
    private static Chat grupo(GameTestHelper h, ServerPlayer creador, String nombre, ServerPlayer... gente) {
        List<Envio> enviado = capturar(() -> pedir(creador, "grupo", x -> {
            x.writeUtf(nombre);
            x.writeVarInt(gente.length);
            for (ServerPlayer g : gente) x.writeUUID(g.getUUID());
        }));
        FriendlyByteBuf b = ultimo(enviado, creador, "chats", "abierto");
        return b == null ? null : datos(h).chat(Resumen.leer(b).id());
    }

    private static void conChat(ServerPlayer j, String accion, int chat) {
        pedir(j, accion, x -> x.writeVarInt(chat));
    }

    private static void conChatYPersona(ServerPlayer j, String accion, int chat, UUID quien) {
        pedir(j, accion, x -> {
            x.writeVarInt(chat);
            x.writeUUID(quien);
        });
    }

    /** Cambia una opción de la configuración mientras dura algo, y la deja como estaba. */
    private static void conOpcion(String clave, int valor, Runnable que) {
        int antes = Config.SERVIDOR.entero(clave);
        comprobar(Config.SERVIDOR.fijar(clave, String.valueOf(valor)), "la opción " + clave + " no existe o no admite " + valor);
        try {
            que.run();
        } finally {
            Config.SERVIDOR.fijar(clave, String.valueOf(antes));
        }
    }

    // ---- agenda ----

    /** En la agenda salen los que llevan un móvil en el inventario, y nadie más. Tampoco uno mismo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void agendaSoloConMovil(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ag_ana"), b = jugador(h, "ag_beto"), c = jugador(h, "ag_carla", false);
        List<Contacto> lista = agenda(a);
        comprobar(en(lista, b) != null && en(lista, b).conectado() && en(lista, b).nombre().equals("ag_beto"), "no sale quien lleva móvil: " + lista);
        comprobar(en(lista, c) == null, "sale quien no lleva móvil");
        comprobar(en(lista, a) == null, "sale uno mismo");

        movil(c, true);
        comprobar(en(agenda(a), c) != null, "no aparece al coger un móvil");
        movil(b, false);
        comprobar(en(agenda(a), b) == null, "sigue saliendo después de soltar el móvil");
        // cuenta el inventario: con el móvil en un cofre (o sea, sin él encima) no se está
        comprobar(!Agenda.conMovil(h.getLevel().getServer(), b.getUUID()), "el servidor cree que aún lleva móvil");
        h.succeed();
    }

    /** Quien sale del servidor con el móvil encima sigue en la agenda, como desconectado; quien sale sin él, no. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void agendaRecuerdaDesconectados(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ad_ana"), b = jugador(h, "ad_beto"), c = jugador(h, "ad_carla", false), d = jugador(h, "ad_dani");
        Agenda.sale(b);
        Agenda.sale(c);
        movil(d, false);
        Agenda.sale(d);
        List<Contacto> lista = agenda(a);
        comprobar(en(lista, b) != null && !en(lista, b).conectado(), "quien salió con móvil no sale como desconectado: " + lista);
        comprobar(en(lista, c) == null, "quien salió sin móvil sigue en la agenda");
        comprobar(en(lista, d) == null, "quien soltó el móvil antes de salir sigue en la agenda");
        comprobar(datos(h).persona(b.getUUID()).movil && !datos(h).persona(d.getUUID()).movil, "no queda apuntado quién llevaba móvil");

        // al volver, otra vez conectado
        Agenda.revisar(b);
        comprobar(en(agenda(a), b).conectado(), "al volver sigue como desconectado");
        h.succeed();
    }

    // ---- escribir y recibir ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void privadoEnviarYRecibir(GameTestHelper h) {
        ServerPlayer a = jugador(h, "pr_ana"), b = jugador(h, "pr_beto");
        List<Envio> alAbrir = capturar(() -> pedir(a, "abrir", x -> x.writeUUID(b.getUUID())));
        Chat c = datos(h).privado(a.getUUID(), b.getUUID());
        comprobar(c != null && !c.grupo && c.es(a.getUUID()) && c.es(b.getUUID()) && c.miembros.size() == 2, "no se crea el chat entre los dos");
        Resumen r = resumen(alAbrir, a, c.id);
        comprobar(r != null && r.nombre().equals("pr_beto") && r.activo() && !r.grupo() && r.quien().equals(b.getUUID()),
                "a quien lo abre no le llega el chat con el nombre del otro: " + r);
        comprobar(ultimo(alAbrir, a, "chats", "abierto") != null, "no se le dice que lo abra");
        comprobar(cuantos(alAbrir, b) == 0, "al otro le llega un chat vacío");
        comprobar(abrir(h, a, b) == c && abrir(h, b, a) == c, "abrirlo otra vez crea otro chat");

        long antes = System.currentTimeMillis();
        List<Envio> alDecir = capturar(() -> decir(a, c, "hola"));
        comprobar(c.mensajes.size() == 1, "el mensaje no se guarda");
        Mensaje m = c.mensajes.get(0);
        comprobar(m.texto().equals("hola") && m.autor().equals(a.getUUID()) && m.nombre().equals("pr_ana"), "se guarda mal: " + m);
        comprobar(m.cuando() >= antes && m.cuando() <= System.currentTimeMillis(), "no lleva la hora de verdad");
        comprobar(datos(h).isDirty(), "no se marca para guardar");

        FriendlyByteBuf paraB = ultimo(alDecir, b, "chats", "mensaje");
        comprobar(paraB != null, "al otro no le llega el mensaje");
        comprobar(paraB.readVarInt() == c.id, "no dice de qué chat es");
        Mensaje recibido = Mensaje.leer(paraB);
        comprobar(recibido.texto().equals("hola") && recibido.autor().equals(a.getUUID()) && recibido.nombre().equals("pr_ana"), "llega otro mensaje: " + recibido);
        comprobar(paraB.readBoolean(), "al otro no se le avisa");
        FriendlyByteBuf paraA = ultimo(alDecir, a, "chats", "mensaje");
        comprobar(paraA != null && paraA.readVarInt() == c.id && Mensaje.leer(paraA).n() == m.n() && !paraA.readBoolean(),
                "a quien escribe no le vuelve su mensaje (o se le avisa de lo suyo)");

        Resumen deB = resumen(alDecir, b, c.id), deA = resumen(alDecir, a, c.id);
        comprobar(deB != null && deB.sinLeer() == 1 && deB.ultimoTexto().equals("hola") && deB.nombre().equals("pr_ana"), "el resumen del otro: " + deB);
        comprobar(deA != null && deA.sinLeer() == 0 && a.getUUID().equals(deA.ultimoAutor()), "el resumen de quien escribe: " + deA);

        decir(a, c, "¿estás?");
        comprobar(c.sinLeer(b.getUUID()) == 2 && c.sinLeer(a.getUUID()) == 0, "cuenta mal los sin leer");
        List<Envio> alLeer = capturar(() -> conChat(b, "leido", c.id));
        comprobar(c.sinLeer(b.getUUID()) == 0, "no se marca como leído");
        comprobar(resumen(alLeer, b, c.id) != null && resumen(alLeer, b, c.id).sinLeer() == 0, "no le vuelve el resumen ya leído");

        // el otro contesta
        decir(b, c, "sí");
        comprobar(c.mensajes.size() == 3 && c.mensajes.get(2).autor().equals(b.getUUID()) && c.sinLeer(a.getUUID()) == 1, "la respuesta no llega");
        h.succeed();
    }

    /** A quien está sin móvil (aunque esté conectado) le llega el mensaje, pero sin aviso. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void avisoSoloConMovil(GameTestHelper h) {
        ServerPlayer a = jugador(h, "av_ana"), b = jugador(h, "av_beto"), c = jugador(h, "av_carla");
        Chat g = grupo(h, a, "avisos", b, c);
        comprobar(g != null, "no se crea el grupo");
        movil(c, false);
        List<Envio> enviado = capturar(() -> decir(a, g, "hola a todos"));
        FriendlyByteBuf paraB = ultimo(enviado, b, "chats", "mensaje"), paraC = ultimo(enviado, c, "chats", "mensaje");
        comprobar(paraB != null && paraC != null, "no le llega a todo el grupo");
        paraB.readVarInt();
        Mensaje.leer(paraB);
        paraC.readVarInt();
        Mensaje.leer(paraC);
        comprobar(paraB.readBoolean(), "a quien lleva móvil no se le avisa");
        comprobar(!paraC.readBoolean(), "se avisa a quien no lleva móvil");
        h.succeed();
    }

    // ---- lo que no debe poder hacer un cliente trucado ----

    /** Quien no está en un chat no puede leerlo, escribir en él ni tocarlo, aunque sepa su número. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quienNoEstaNoPuedeNada(GameTestHelper h) {
        ServerPlayer a = jugador(h, "nm_ana"), b = jugador(h, "nm_beto"), intruso = jugador(h, "nm_intruso"), d = jugador(h, "nm_dani");
        Chat privado = abrir(h, a, b);
        decir(a, privado, "secreto");
        Chat g = grupo(h, a, "privadísimo", b);
        decir(a, g, "secreto de grupo");
        comprobar(privado.mensajes.size() == 1 && g != null && g.mensajes.size() == 1, "no se ha podido preparar la prueba");

        for (int chat : new int[]{privado.id, g.id, -1, 0, 987654321, Integer.MIN_VALUE}) {
            List<Envio> enviado = capturar(() -> {
                decir(intruso, chat, "me cuelo");
                pedir(intruso, "pagina", x -> {
                    x.writeVarInt(chat);
                    x.writeLong(Long.MAX_VALUE);
                });
                conChat(intruso, "leido", chat);
                conChat(intruso, "miembros", chat);
                conChat(intruso, "salir", chat);
                conChatYPersona(intruso, "anadir", chat, intruso.getUUID());
                conChatYPersona(intruso, "anadir", chat, d.getUUID());
                conChatYPersona(intruso, "quitar", chat, a.getUUID());
            });
            comprobar(enviado.isEmpty(), "pidiendo cosas del chat " + chat + " sin estar en él, el servidor manda algo: "
                    + enviado.stream().map(e -> e.app() + "/" + e.tipo()).toList());
        }
        comprobar(privado.mensajes.size() == 1 && g.mensajes.size() == 1, "un intruso ha escrito");
        comprobar(!privado.es(intruso.getUUID()) && !g.es(intruso.getUUID()) && !g.es(d.getUUID()), "un intruso ha metido gente");
        comprobar(privado.miembros.size() == 2 && g.miembros.size() == 2 && g.es(a.getUUID()), "un intruso ha sacado gente");
        comprobar(!Chats.enviar(intruso, privado.id, "x") && !Chats.enviarPagina(intruso, g.id, Long.MAX_VALUE)
                && !Chats.marcarLeido(intruso, g.id) && !Chats.enviarMiembros(intruso, g.id), "el servidor dice que sí a un intruso");

        // y tampoco le sale en su lista al entrar
        List<Envio> alEntrar = capturar(() -> Movil.sincronizar(intruso));
        for (Envio e : alEntrar) {
            if (!e.es(intruso, "chats", "lista")) continue;
            e.datos().readBoolean();
            e.datos().readVarInt();
            e.datos().readVarInt();
            for (Resumen r : e.datos().readList(Resumen::leer))
                comprobar(r.id() != privado.id && r.id() != g.id, "al entrar le llega un chat que no es suyo");
        }
        h.succeed();
    }

    /** El autor de un mensaje es siempre quien lo manda: no viaja en el paquete, así que no se puede fingir. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void noSePuedeSuplantar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "su_ana"), b = jugador(h, "su_beto");
        Chat c = abrir(h, a, b);
        // un paquete con cosas de más detrás (el UUID y el nombre de otro): lo que sobra se ignora
        pedir(a, "enviar", x -> {
            x.writeVarInt(c.id);
            x.writeUtf("soy beto, de verdad");
            x.writeUUID(b.getUUID());
            x.writeUtf("su_beto");
        });
        comprobar(c.mensajes.size() == 1, "no acepta el mensaje");
        comprobar(c.mensajes.get(0).autor().equals(a.getUUID()) && c.mensajes.get(0).nombre().equals("su_ana"),
                "el mensaje queda a nombre de " + c.mensajes.get(0).nombre());
        h.succeed();
    }

    /** El texto se limpia como el del chat del juego (sin caracteres de control ni §), se le quitan los espacios de los lados y no puede quedar vacío. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void textoLimpioYConTope(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tx_ana"), b = jugador(h, "tx_beto");
        Chat c = abrir(h, a, b);
        decir(a, c, "  hola§c\u0000\n mundo\u007F  ");
        comprobar(c.mensajes.size() == 1 && c.mensajes.get(0).texto().equals("holac mundo"), "no limpia el texto: «"
                + (c.mensajes.isEmpty() ? "" : c.mensajes.get(0).texto()) + "»");
        for (String vacio : new String[]{"", "   ", "\n\n", "§§", " \u0000 \u0007 "}) {
            decir(a, c, vacio);
            comprobar(c.mensajes.size() == 1, "acepta un mensaje vacío");
        }
        int tope = Config.SERVIDOR.entero(Chats.LARGO);
        comprobar(tope == 256, "el largo de fábrica de un mensaje es " + tope);
        decir(a, c, "x".repeat(tope));
        comprobar(c.mensajes.size() == 2 && c.mensajes.get(1).texto().length() == tope, "no acepta un mensaje del largo justo");
        decir(a, c, "x".repeat(tope + 1));
        decir(a, c, "x".repeat(20000));
        comprobar(c.mensajes.size() == 2, "acepta un mensaje más largo que el tope");
        conOpcion(Chats.LARGO, 16, () -> {
            decir(a, c, "x".repeat(17));
            comprobar(c.mensajes.size() == 2, "no hace caso al tope de la configuración");
            decir(a, c, "x".repeat(16));
            comprobar(c.mensajes.size() == 3, "con el tope cambiado no acepta uno que cabe");
        });
        h.succeed();
    }

    /** Un chat no crece sin fin: pasado el tope, se van los mensajes más viejos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void historialTieneTope(GameTestHelper h) {
        ServerPlayer a = jugador(h, "hi_ana"), b = jugador(h, "hi_beto");
        Chat c = abrir(h, a, b);
        comprobar(Config.SERVIDOR.entero(Chats.HISTORIAL) == 500, "el tope de fábrica de mensajes por chat es " + Config.SERVIDOR.entero(Chats.HISTORIAL));
        conOpcion(Chats.HISTORIAL, 10, () -> {
            for (int i = 1; i <= 15; i++) decir(a, c, "m" + i);
            comprobar(c.mensajes.size() == 10, "guarda " + c.mensajes.size() + " mensajes con el tope en 10");
            comprobar(c.mensajes.get(0).texto().equals("m6") && c.mensajes.get(9).texto().equals("m15"), "no se van los más viejos");
            comprobar(c.mensajes.get(9).n() == c.mensajes.get(0).n() + 9 && c.mensajes.get(0).n() == 6, "los números de mensaje se reutilizan");
            comprobar(c.sinLeer(b.getUUID()) == 10, "los sin leer cuentan mensajes que ya no están");
        });
        h.succeed();
    }

    /** Los mensajes se mandan por páginas, de la más nueva hacia atrás, y ninguna página es grande. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void mensajesPorPaginas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "pg_ana"), b = jugador(h, "pg_beto");
        Chat c = abrir(h, a, b);
        int total = Chats.POR_PAGINA * 2 + 10;
        // lo más largo que cabe, y con letras que ocupan más de un byte
        String relleno = "ñ".repeat(Config.SERVIDOR.entero(Chats.LARGO) - 4);
        for (int i = 1; i <= total; i++) decir(i % 2 == 0 ? a : b, c, String.format("%03d ", i) + relleno);
        comprobar(c.mensajes.size() == total, "no se han guardado todos: " + c.mensajes.size());

        long antesDe = Long.MAX_VALUE;
        int esperado = total;
        for (int pagina = 0; pagina < 3; pagina++) {
            long desde = antesDe;
            List<Envio> enviado = capturar(() -> pedir(b, "pagina", x -> {
                x.writeVarInt(c.id);
                x.writeLong(desde);
            }));
            comprobar(enviado.size() == 1 && enviado.get(0).es(b, "chats", "mensajes"), "al pedir una página llega otra cosa: " + enviado.size());
            comprobar(enviado.get(0).bytes() < 30000, "una página ocupa " + enviado.get(0).bytes() + " bytes");
            FriendlyByteBuf p = enviado.get(0).datos();
            comprobar(p.readVarInt() == c.id, "la página no dice de qué chat es");
            boolean hayMas = p.readBoolean();
            List<Mensaje> ms = p.readList(Mensaje::leer);
            int cuantos = pagina < 2 ? Chats.POR_PAGINA : 10;
            comprobar(ms.size() == cuantos, "la página " + pagina + " trae " + ms.size() + " mensajes");
            comprobar(hayMas == (pagina < 2), "la página " + pagina + " dice mal si quedan más");
            for (int i = 0; i < ms.size(); i++) {
                int numero = esperado - cuantos + 1 + i;
                comprobar(ms.get(i).texto().startsWith(String.format("%03d ", numero)), "en la página " + pagina + ", el mensaje " + i + " es " + ms.get(i).texto().substring(0, 4));
            }
            esperado -= cuantos;
            antesDe = ms.get(0).n();
        }
        // pedir más atrás de lo que hay no da nada raro
        List<Envio> vacia = capturar(() -> pedir(b, "pagina", x -> {
            x.writeVarInt(c.id);
            x.writeLong(-5L);
        }));
        FriendlyByteBuf p = ultimo(vacia, b, "chats", "mensajes");
        comprobar(p != null && p.readVarInt() == c.id && !p.readBoolean() && p.readList(Mensaje::leer).isEmpty(), "una página de antes del principio no sale vacía");
        h.succeed();
    }

    // ---- el móvil del otro ----

    /** Si el otro se queda sin móvil, el chat sigue ahí pero no se le puede escribir; cuando lo recupera, vuelve a funcionar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void privadoEnGrisSinMovil(GameTestHelper h) {
        ServerPlayer a = jugador(h, "gr_ana"), b = jugador(h, "gr_beto");
        Chat c = abrir(h, a, b);
        decir(a, c, "uno");

        List<Envio> alSoltar = capturar(() -> movil(b, false));
        Resumen gris = resumen(alSoltar, a, c.id);
        comprobar(gris != null && !gris.activo(), "al otro no se le avisa de que el chat queda en gris: " + gris);
        decir(a, c, "dos");
        comprobar(c.mensajes.size() == 1, "se puede escribir a quien no lleva móvil");
        comprobar(!Chats.enviar(a, c.id, "dos"), "el servidor dice que sí");
        comprobar(datos(h).privado(a.getUUID(), b.getUUID()) == c, "el chat se ha borrado");
        // quien no lleva móvil tampoco puede usar el suyo
        decir(b, c, "sin móvil");
        comprobar(c.mensajes.size() == 1, "escribe quien no lleva móvil");
        // y no se le puede abrir un chat nuevo
        ServerPlayer d = jugador(h, "gr_dani");
        comprobar(abrir(h, d, b) == null && !Chats.puedeAbrirChat(d, b.getUUID()), "se abre un chat nuevo con quien no lleva móvil");

        List<Envio> alRecuperar = capturar(() -> movil(b, true));
        comprobar(resumen(alRecuperar, a, c.id) != null && resumen(alRecuperar, a, c.id).activo(), "al recuperar el móvil no se avisa");
        decir(a, c, "tres");
        comprobar(c.mensajes.size() == 2, "con el móvil recuperado sigue sin poderse escribir");
        h.succeed();
    }

    /** A quien se fue con el móvil encima se le pueden dejar mensajes: los ve al volver. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void mensajesParaDesconectados(GameTestHelper h) {
        ServerPlayer a = jugador(h, "de_ana"), b = jugador(h, "de_beto");
        Agenda.sale(b);
        Chat c = abrir(h, a, b);
        comprobar(c != null, "no se puede abrir chat con un desconectado que llevaba móvil");
        List<Envio> enviado = capturar(() -> {
            decir(a, c, "cuando vuelvas");
            decir(a, c, "lee esto");
        });
        comprobar(c.mensajes.size() == 2, "no se le pueden dejar mensajes");
        comprobar(cuantos(enviado, b) == 0, "se le manda algo a quien no está");

        Agenda.revisar(b);
        List<Envio> alVolver = capturar(() -> Movil.sincronizar(b));
        Resumen r = null;
        for (Envio e : alVolver) {
            if (!e.es(b, "chats", "lista")) continue;
            e.datos().readBoolean();
            e.datos().readVarInt();
            e.datos().readVarInt();
            for (Resumen este : e.datos().readList(Resumen::leer)) if (este.id() == c.id) r = este;
        }
        comprobar(r != null && r.sinLeer() == 2 && r.ultimoTexto().equals("lee esto") && r.nombre().equals("de_ana"), "al volver no ve lo que le dejaron: " + r);
        h.succeed();
    }

    // ---- grupos ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void grupoSeCreaConLimites(GameTestHelper h) {
        ServerPlayer a = jugador(h, "gc_ana"), b = jugador(h, "gc_beto"), c = jugador(h, "gc_carla"), d = jugador(h, "gc_dani"),
                sinMovil = jugador(h, "gc_eva", false);
        comprobar(Config.SERVIDOR.entero(Chats.GENTE) == 16 && Config.SERVIDOR.entero(Chats.GRUPOS) == 20, "los límites de fábrica de los grupos no son 16 y 20");

        List<Envio> alCrear = capturar(() -> pedir(a, "grupo", x -> {
            x.writeUtf("  Los de la mina§  ");
            x.writeVarInt(5);
            // repetidos, uno mismo y alguien sin móvil: no cuentan
            for (ServerPlayer g : new ServerPlayer[]{b, c, b, a, sinMovil}) x.writeUUID(g.getUUID());
        }));
        FriendlyByteBuf abierto = ultimo(alCrear, a, "chats", "abierto");
        comprobar(abierto != null, "no se crea el grupo");
        Resumen r = Resumen.leer(abierto);
        Chat g = datos(h).chat(r.id());
        comprobar(r.grupo() && r.nombre().equals("Los de la mina") && r.miembros() == 3 && r.activo() && r.quien().equals(a.getUUID()), "el grupo sale mal: " + r);
        comprobar(g.grupo && g.miembros.size() == 3 && g.es(a.getUUID()) && g.es(b.getUUID()) && g.es(c.getUUID()) && !g.es(sinMovil.getUUID())
                && a.getUUID().equals(g.creador), "la gente del grupo no es la que toca");
        comprobar(resumen(alCrear, b, g.id) != null && resumen(alCrear, c, g.id) != null, "a los demás no les llega el grupo");
        comprobar(cuantos(alCrear, sinMovil) == 0, "le llega a quien no se ha podido meter");

        // todos pueden escribir y a todos les llega
        List<Envio> enviado = capturar(() -> decir(b, g, "buenas"));
        comprobar(g.mensajes.size() == 1 && ultimo(enviado, a, "chats", "mensaje") != null && ultimo(enviado, c, "chats", "mensaje") != null, "el grupo no reparte los mensajes");
        comprobar(resumen(enviado, c, g.id).ultimoNombre().equals("gc_beto"), "el resumen no dice quién escribió");

        // nombres que no valen, y grupos sin nadie más
        comprobar(grupo(h, a, "", b) == null && grupo(h, a, "  § ", b) == null, "acepta un grupo sin nombre");
        comprobar(grupo(h, a, "x".repeat(Chats.MAX_NOMBRE_GRUPO + 1), b) == null, "acepta un nombre demasiado largo");
        comprobar(grupo(h, a, "x".repeat(Chats.MAX_NOMBRE_GRUPO), b) != null, "no acepta un nombre del largo justo");
        comprobar(grupo(h, a, "solo yo") == null && grupo(h, a, "solo yo", a) == null && grupo(h, a, "nadie válido", sinMovil) == null, "acepta un grupo sin nadie más");

        // gente por grupo
        conOpcion(Chats.GENTE, 3, () -> {
            comprobar(grupo(h, a, "demasiados", b, c, d) == null, "acepta un grupo con más gente del tope");
            Chat justo = grupo(h, a, "justos", b, c);
            comprobar(justo != null, "no acepta un grupo con la gente justa");
            conChatYPersona(a, "anadir", justo.id, d.getUUID());
            comprobar(!justo.es(d.getUUID()) && justo.miembros.size() == 3, "se puede añadir gente a un grupo lleno");
        });
        // una lista absurda no tumba nada
        pedir(a, "grupo", x -> {
            x.writeUtf("enorme");
            x.writeVarInt(Integer.MAX_VALUE);
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void gruposPorJugadorTienenTope(GameTestHelper h) {
        ServerPlayer a = jugador(h, "gt_ana"), b = jugador(h, "gt_beto"), c = jugador(h, "gt_carla"), d = jugador(h, "gt_dani");
        conOpcion(Chats.GRUPOS, 2, () -> {
            comprobar(grupo(h, a, "uno", b) != null && grupo(h, a, "dos", b) != null, "no deja crear grupos dentro del tope");
            comprobar(grupo(h, a, "tres", c) == null, "deja crear más grupos del tope");
            comprobar(datos(h).grupos(a.getUUID()) == 2 && datos(h).grupos(b.getUUID()) == 2, "cuenta mal los grupos");
            // a quien ya está en el tope no se le mete en más: ni al crear, ni al añadir
            Chat otro = grupo(h, c, "de carla", b, d);
            comprobar(otro != null && !otro.es(b.getUUID()) && otro.es(d.getUUID()), "mete en un grupo nuevo a quien ya está en el tope");
            conChatYPersona(c, "anadir", otro.id, a.getUUID());
            comprobar(!otro.es(a.getUUID()), "añade a un grupo a quien ya está en el tope");
            // al salir de uno, vuelve a caber
            conChat(b, "salir", datos(h).de(b.getUUID()).get(0).id);
            conChatYPersona(c, "anadir", otro.id, b.getUUID());
            comprobar(otro.es(b.getUUID()), "después de salir de un grupo sigue sin caber en otro");
        });
        h.succeed();
    }

    /** Cualquiera puede salirse; solo quien creó el grupo añade y quita gente. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void grupoPermisos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "gp_ana"), b = jugador(h, "gp_beto"), c = jugador(h, "gp_carla"), d = jugador(h, "gp_dani"),
                sinMovil = jugador(h, "gp_eva", false);
        Chat g = grupo(h, a, "permisos", b, c);
        decir(a, g, "antes de que llegue dani");

        // quien no lo creó no añade ni quita
        conChatYPersona(b, "anadir", g.id, d.getUUID());
        conChatYPersona(b, "quitar", g.id, c.getUUID());
        conChatYPersona(b, "quitar", g.id, a.getUUID());
        comprobar(!g.es(d.getUUID()) && g.es(c.getUUID()) && g.es(a.getUUID()) && !Chats.anadir(b, g.id, d.getUUID()) && !Chats.quitar(b, g.id, c.getUUID()),
                "alguien que no creó el grupo añade o quita gente");

        // quien lo creó, sí
        List<Envio> alQuitar = capturar(() -> conChatYPersona(a, "quitar", g.id, c.getUUID()));
        comprobar(!g.es(c.getUUID()), "quien creó el grupo no puede quitar a alguien");
        FriendlyByteBuf fuera = ultimo(alQuitar, c, "chats", "fuera");
        comprobar(fuera != null && fuera.readVarInt() == g.id, "a quien quitan no se le dice");
        comprobar(resumen(alQuitar, b, g.id) != null && resumen(alQuitar, b, g.id).miembros() == 2, "a los demás no les llega que hay uno menos");
        List<Envio> yaFuera = capturar(() -> {
            decir(c, g, "sigo aquí");
            pedir(c, "pagina", x -> {
                x.writeVarInt(g.id);
                x.writeLong(Long.MAX_VALUE);
            });
        });
        comprobar(g.mensajes.size() == 1 && yaFuera.isEmpty(), "quien ya no está en el grupo sigue leyendo o escribiendo");

        List<Envio> alAnadir = capturar(() -> conChatYPersona(a, "anadir", g.id, d.getUUID()));
        comprobar(g.es(d.getUUID()), "quien creó el grupo no puede añadir a alguien");
        comprobar(resumen(alAnadir, d, g.id) != null && resumen(alAnadir, d, g.id).sinLeer() == 0, "a quien añaden no le llega el grupo (o le llega con mensajes viejos sin leer)");
        conChatYPersona(a, "anadir", g.id, sinMovil.getUUID());
        conChatYPersona(a, "anadir", g.id, UUID.randomUUID());
        conChatYPersona(a, "anadir", g.id, d.getUUID());
        comprobar(g.miembros.size() == 3 && !g.es(sinMovil.getUUID()), "se añade a quien no lleva móvil, a un desconocido o a alguien dos veces");
        decir(d, g, "ya estoy");
        comprobar(g.mensajes.size() == 2, "el recién llegado no puede escribir");

        // la gente del grupo: solo para los de dentro
        List<Envio> gente = capturar(() -> conChat(b, "miembros", g.id));
        FriendlyByteBuf m = ultimo(gente, b, "chats", "miembros");
        comprobar(m != null && m.readVarInt() == g.id && m.readUUID().equals(a.getUUID()), "no llega la gente del grupo con su creador");
        List<Contacto> lista = m.readList(Contacto::leer);
        comprobar(lista.size() == 3 && lista.get(0).id().equals(a.getUUID()) && lista.get(0).nombre().equals("gp_ana"), "la gente del grupo no es la que toca: " + lista);

        // quien lo creó no se quita a sí mismo con "quitar": se sale
        conChatYPersona(a, "quitar", g.id, a.getUUID());
        comprobar(g.es(a.getUUID()), "quien creó el grupo se ha quitado a sí mismo");

        // cualquiera se sale
        List<Envio> alSalir = capturar(() -> conChat(b, "salir", g.id));
        FriendlyByteBuf fueraB = ultimo(alSalir, b, "chats", "fuera");
        comprobar(!g.es(b.getUUID()) && fueraB != null && fueraB.readVarInt() == g.id, "no se puede salir del grupo");
        // si se sale quien lo creó, el grupo pasa al que más lleva
        conChat(a, "salir", g.id);
        comprobar(!g.es(a.getUUID()) && d.getUUID().equals(g.creador) && datos(h).chat(g.id) == g, "al salir quien lo creó, el grupo no pasa a otro");
        conChatYPersona(d, "anadir", g.id, b.getUUID());
        comprobar(g.es(b.getUUID()), "quien hereda el grupo no puede añadir gente");
        // cuando no queda nadie, se borra
        conChat(b, "salir", g.id);
        conChat(d, "salir", g.id);
        comprobar(datos(h).chat(g.id) == null && datos(h).de(d.getUUID()).stream().noneMatch(x -> x.id == g.id), "un grupo sin nadie no se borra");

        // de un chat entre dos no se sale, ni se añade ni se quita a nadie
        Chat privado = abrir(h, a, b);
        conChat(a, "salir", privado.id);
        conChatYPersona(a, "anadir", privado.id, d.getUUID());
        conChatYPersona(a, "quitar", privado.id, b.getUUID());
        comprobar(privado.miembros.size() == 2 && privado.es(a.getUUID()) && privado.es(b.getUUID()), "un chat entre dos se puede cambiar de gente");
        h.succeed();
    }

    // ---- el enganche para el vanish ----

    /**
     * «¿Puede A abrir un chat nuevo con B?» se pregunta en un solo sitio, y los admins podrán engancharse ahí: nadie
     * abre chat con alguien en vanish, él sí puede, y en un chat que ya existía se sigue pudiendo escribir.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void engancheParaElVanish(GameTestHelper h) {
        ServerPlayer a = jugador(h, "va_ana"), b = jugador(h, "va_beto"), oculto = jugador(h, "va_admin"), d = jugador(h, "va_dani");
        Chat deAntes = abrir(h, d, oculto);
        Chat grupoDeAntes = grupo(h, a, "antes", b);
        comprobar(deAntes != null && grupoDeAntes != null && Chats.puedeAbrirChat(a, oculto.getUUID()), "sin enganche, no se puede abrir un chat normal");

        BiPredicate<ServerPlayer, UUID> antes = Chats.permisoAbrir;
        Chats.permisoAbrir = (quien, aQuien) -> !aQuien.equals(oculto.getUUID());
        try {
            comprobar(!Chats.puedeAbrirChat(a, oculto.getUUID()), "el enganche no se consulta");
            comprobar(abrir(h, a, oculto) == null, "se abre un chat nuevo con alguien en vanish");
            comprobar(en(agenda(a), oculto) != null, "alguien en vanish desaparece de la agenda");

            // en un grupo nuevo no entra, y a uno que ya había no se le añade
            Chat g = grupo(h, a, "con admin", b, oculto);
            comprobar(g != null && g.es(b.getUUID()) && !g.es(oculto.getUUID()), "se mete en un grupo nuevo a alguien en vanish");
            comprobar(grupo(h, a, "solo admin", oculto) == null, "se crea un grupo solo con alguien en vanish");
            conChatYPersona(a, "anadir", grupoDeAntes.id, oculto.getUUID());
            comprobar(!grupoDeAntes.es(oculto.getUUID()), "se añade a un grupo a alguien en vanish");

            // él sí puede abrirlos
            comprobar(Chats.puedeAbrirChat(oculto, a.getUUID()), "quien está en vanish no puede abrir chats");
            Chat suyo = abrir(h, oculto, a);
            comprobar(suyo != null, "quien está en vanish no puede abrir un chat");
            // y en los que ya existen se sigue escribiendo, y abrirlos otra vez no falla
            decir(a, suyo, "te veo");
            decir(d, deAntes, "sigo aquí");
            comprobar(suyo.mensajes.size() == 1 && deAntes.mensajes.size() == 1, "en un chat que ya existía no se puede escribir");
            List<Envio> otraVez = capturar(() -> pedir(d, "abrir", x -> x.writeUUID(oculto.getUUID())));
            comprobar(ultimo(otraVez, d, "chats", "abierto") != null, "un chat que ya existía no se puede volver a abrir");
        } finally {
            Chats.permisoAbrir = antes;
        }
        comprobar(abrir(h, b, oculto) != null, "al quitar el enganche sigue sin poderse");
        h.succeed();
    }

    // ---- lo guardado ----

    /** Lo guardado vuelve igual, y lo que esta versión no entiende (de una más nueva) se conserva al volver a guardar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosVanYVuelven(GameTestHelper h) {
        UUID ana = id("dv_ana"), beto = id("dv_beto"), carla = id("dv_carla");
        DatosChats d = new DatosChats();
        d.recordar(ana, "dv_ana", true);
        d.recordar(beto, "dv_beto", false);
        Chat p = d.nuevoPrivado(ana, beto);
        p.anotar(ana, "dv_ana", "uno", 1000L, null, 500);
        CompoundTag foto = new CompoundTag();
        foto.putString("tipo", "foto");
        foto.putInt("id", 7);
        p.anotar(beto, "dv_beto", "dos", 2000L, foto, 500);
        Chat g = d.nuevoGrupo("grupo", carla);
        d.meter(g, ana);
        g.anotar(carla, "dv_carla", "hola grupo", 3000L, null, 500);

        CompoundTag guardado = d.save(new CompoundTag());
        comprobar(guardado.getInt("version") == DatosChats.VERSION, "no guarda la versión");
        DatosChats e = DatosChats.cargar(guardado);
        comprobar(e.persona(ana).movil && e.persona(ana).nombre.equals("dv_ana") && !e.persona(beto).movil, "las personas no vuelven igual");
        Chat p2 = e.privado(beto, ana), g2 = e.chat(g.id);
        comprobar(p2 != null && p2.id == p.id && !p2.grupo && p2.mensajes.size() == 2, "el chat entre dos no vuelve");
        Mensaje m = p2.mensajes.get(1);
        comprobar(m.n() == 2 && m.autor().equals(beto) && m.nombre().equals("dv_beto") && m.texto().equals("dos") && m.cuando() == 2000L, "el mensaje no vuelve igual: " + m);
        comprobar(m.tipoAdjunto().equals("foto") && m.adjunto().getInt("id") == 7 && p2.mensajes.get(0).adjunto() == null, "lo adjunto no vuelve igual");
        comprobar(p2.sinLeer(ana) == 1 && p2.sinLeer(beto) == 0, "no se guarda hasta dónde ha leído cada uno");
        comprobar(g2 != null && g2.grupo && g2.nombre.equals("grupo") && carla.equals(g2.creador) && g2.es(ana) && g2.es(carla) && g2.creado == g.creado, "el grupo no vuelve igual");
        comprobar(e.de(ana).size() == 2 && e.grupos(ana) == 1 && e.de(beto).size() == 1, "no se sabe en qué chats está cada uno");
        comprobar(e.nuevoGrupo("otro", ana).id > g.id && p2.anotar(ana, "dv_ana", "tres", 1L, null, 500).n() == 3, "los números se repiten después de cargar");

        // un archivo de una versión futura, con cosas que esta no conoce por todas partes
        CompoundTag futuro = d.save(new CompoundTag());
        futuro.putInt("version", 99);
        futuro.putString("cosa_nueva", "se queda");
        futuro.getCompound("personas").putString("no_es_un_uuid", "se queda");
        futuro.getCompound("personas").getCompound(ana.toString()).putString("estado", "ocupada");
        ListTag chats = futuro.getList("chats", CompoundTag.TAG_COMPOUND);
        CompoundTag primero = chats.getCompound(0);
        primero.putString("fondo", "playa");
        primero.getList("miembros", CompoundTag.TAG_COMPOUND).getCompound(0).putBoolean("silenciado", true);
        primero.getList("mensajes", CompoundTag.TAG_COMPOUND).getCompound(0).putString("reaccion", "corazon");
        CompoundTag mensajeRaro = new CompoundTag();
        mensajeRaro.putString("encuesta", "¿pizza?");
        primero.getList("mensajes", CompoundTag.TAG_COMPOUND).add(mensajeRaro);
        CompoundTag chatRaro = new CompoundTag();
        chatRaro.putString("canal", "anuncios");
        chats.add(chatRaro);

        DatosChats f = DatosChats.cargar(futuro);
        comprobar(f.privado(ana, beto) != null && f.privado(ana, beto).mensajes.size() == 2 && f.chats().size() == 2, "de un archivo más nuevo no se lee lo que sí se entiende");
        f.privado(ana, beto).anotar(ana, "dv_ana", "nuevo", 4000L, null, 500);
        CompoundTag otraVez = f.save(new CompoundTag());
        comprobar(otraVez.getInt("version") == 99, "rebaja la versión de un archivo más nuevo");
        comprobar(otraVez.getString("cosa_nueva").equals("se queda") && otraVez.getCompound("personas").getString("no_es_un_uuid").equals("se queda"), "pierde lo desconocido del archivo");
        comprobar(otraVez.getCompound("personas").getCompound(ana.toString()).getString("estado").equals("ocupada"), "pierde lo desconocido de una persona");
        ListTag chats2 = otraVez.getList("chats", CompoundTag.TAG_COMPOUND);
        comprobar(chats2.size() == 3, "pierde un chat que no entiende: quedan " + chats2.size());
        CompoundTag primero2 = null, raro2 = null;
        for (int i = 0; i < chats2.size(); i++) {
            if (chats2.getCompound(i).getString("canal").equals("anuncios")) raro2 = chats2.getCompound(i);
            else if (chats2.getCompound(i).getInt("id") == p.id) primero2 = chats2.getCompound(i);
        }
        comprobar(raro2 != null && primero2 != null && primero2.getString("fondo").equals("playa"), "pierde lo desconocido de un chat");
        comprobar(primero2.getList("miembros", CompoundTag.TAG_COMPOUND).getCompound(0).getBoolean("silenciado"), "pierde lo desconocido de un miembro");
        ListTag ms = primero2.getList("mensajes", CompoundTag.TAG_COMPOUND);
        comprobar(ms.size() == 4, "pierde un mensaje que no entiende (o el nuevo): quedan " + ms.size());
        boolean reaccion = false, encuesta = false, nuevo = false;
        for (int i = 0; i < ms.size(); i++) {
            reaccion |= ms.getCompound(i).getString("reaccion").equals("corazon") && ms.getCompound(i).getString("texto").equals("uno");
            encuesta |= ms.getCompound(i).getString("encuesta").equals("¿pizza?");
            nuevo |= ms.getCompound(i).getString("texto").equals("nuevo");
        }
        comprobar(reaccion && encuesta && nuevo, "pierde lo desconocido de los mensajes");

        // y va en su propio archivo, no en el de los datos por jugador
        comprobar((Object) datos(h) != com.nova3.movil.datos.DatosMovil.de(h.getLevel().getServer()), "los chats van en el archivo de los datos por jugador");
        h.succeed();
    }

    // ---- al entrar ----

    /** Al entrar llega la lista de chats con su último mensaje, y ni un solo mensaje más: esos se piden al abrir el chat. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void alEntrarSoloLaLista(GameTestHelper h) {
        ServerPlayer a = jugador(h, "en_ana"), b = jugador(h, "en_beto"), c = jugador(h, "en_carla");
        Chat p = abrir(h, a, b);
        for (int i = 1; i <= 40; i++) decir(a, p, "mensaje largo número " + i + " " + "x".repeat(200));
        Chat g = grupo(h, a, "entrada", b, c);
        decir(c, g, "último del grupo");
        // un chat vacío que abrió otro: no tiene por qué verlo todavía
        Chat vacio = abrir(h, c, b);
        comprobar(vacio != null && vacio.mensajes.isEmpty(), "no se ha podido preparar el chat vacío");

        List<Envio> enviado = capturar(() -> Movil.sincronizar(b));
        List<Resumen> lista = new ArrayList<>();
        int bytes = 0;
        boolean primera = true;
        for (Envio e : enviado) {
            if (!e.para().equals(b.getUUID())) continue;
            comprobar(!e.app().equals("agenda"), "la agenda manda algo al entrar");
            comprobar(!(e.app().equals("base") && e.tipo().equals("datos") && (peek(e).equals("chats") || peek(e).equals("agenda"))), "se mandan datos guardados de los chats sin más");
            if (!e.app().equals("chats")) continue;
            comprobar(e.tipo().equals("lista"), "al entrar los chats mandan «" + e.tipo() + "»");
            bytes += e.bytes();
            comprobar(e.datos().readBoolean() == primera, "solo el primer trozo de la lista debe vaciar la que había");
            primera = false;
            comprobar(e.datos().readVarInt() == Config.SERVIDOR.entero(Chats.LARGO) && e.datos().readVarInt() == Config.SERVIDOR.entero(Chats.GENTE),
                    "no llegan los límites del servidor");
            lista.addAll(e.datos().readList(Resumen::leer));
        }
        comprobar(!primera, "al entrar no llega la lista de chats");
        Resumen rp = lista.stream().filter(r -> r.id() == p.id).findFirst().orElse(null), rg = lista.stream().filter(r -> r.id() == g.id).findFirst().orElse(null);
        comprobar(rp != null && rp.sinLeer() == 40 && rp.ultimoTexto().startsWith("mensaje largo número 40") && rp.ultimoTexto().length() <= Chats.RESUMEN_TEXTO + 1,
                "el resumen del chat entre dos: " + rp);
        comprobar(rg != null && rg.sinLeer() == 1 && rg.ultimoTexto().equals("último del grupo") && rg.ultimoNombre().equals("en_carla") && rg.nombre().equals("entrada"),
                "el resumen del grupo: " + rg);
        comprobar(lista.stream().noneMatch(r -> r.id() == vacio.id), "sale un chat vacío que abrió otro");
        comprobar(bytes < 1500, "con tres chats, al entrar se mandan " + bytes + " bytes");
        // quien lo abrió sí lo ve
        List<Envio> deC = capturar(() -> Chats.alEntrar(c));
        boolean esta = false;
        for (Envio e : deC) {
            e.datos().readBoolean();
            e.datos().readVarInt();
            e.datos().readVarInt();
            esta |= e.datos().readList(Resumen::leer).stream().anyMatch(r -> r.id() == vacio.id);
        }
        comprobar(esta, "quien abrió un chat vacío no lo ve");
        h.succeed();
    }

    /** De qué app son unos datos guardados que se mandan (sin gastar el paquete). */
    private static String peek(Envio e) {
        return new FriendlyByteBuf(e.datos().copy()).readUtf();
    }


    /**
     * Sale del servidor alguien a quien hay que tratar como desconectado (un admin en vanish) después de soltar el
     * móvil: se conserva lo que había apuntado de su móvil y a los de sus chats no les llega nada.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void salirEnVanishNoSeNota(GameTestHelper h) {
        ServerPlayer admin = jugador(h, "sv_admin"), vecino = jugador(h, "sv_vecino");
        Chat c = abrir(h, vecino, admin);
        comprobar(c != null, "no se abre el chat");
        decir(vecino, c, "hola");
        java.util.function.Predicate<UUID> antes = Agenda.comoDesconectado;
        try {
            // para comparar: sin vanish, soltar el móvil y salir sí se nota
            admin.getInventory().clearContent();
            List<Envio> normal = capturar(() -> Agenda.sale(admin));
            comprobar(resumen(normal, vecino, c.id) != null && !Agenda.conMovil(admin.server, admin.getUUID()), "sin vanish, salir sin móvil no se nota");
            comprobar(Agenda.conectado(admin.getUUID()) == null, "después de salir sigue como conectado");

            // vuelve con móvil, entra en vanish, lo suelta y sale
            movil(admin, true);
            comprobar(Agenda.conMovil(admin.server, admin.getUUID()), "al volver con móvil no queda apuntado");
            Agenda.comoDesconectado = quien -> quien.equals(admin.getUUID());
            admin.getInventory().clearContent();
            List<Envio> enviado = capturar(() -> Agenda.sale(admin));
            comprobar(cuantos(enviado, vecino) == 0, "al salir en vanish, al otro le llegan " + cuantos(enviado, vecino) + " cosas");
            comprobar(datos(h).persona(admin.getUUID()).movil, "al salir en vanish se pierde lo apuntado de su móvil");
            comprobar(Agenda.conectado(admin.getUUID()) == null, "después de salir en vanish sigue como conectado");
            Agenda.comoDesconectado = antes;
            comprobar(Agenda.conMovil(admin.server, admin.getUUID()), "ya fuera, se ha olvidado de que llevaba móvil al salir");
        } finally {
            Agenda.comoDesconectado = antes;
        }
        h.succeed();
    }
}
