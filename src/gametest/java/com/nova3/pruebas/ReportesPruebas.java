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
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Admins 4: los reportes. Crear desde el móvil (lo que valida y los topes), la foto adjunta (solo suya; el admin la ve y
 * queda apuntado), quién ve qué en el panel (por rango; contra un admin, solo los op), atender, responder y cerrar,
 * reabrir, la respuesta en el móvil del autor, el aviso a los admins (también en vanish) y {@code /ayuda}.
 */
public class ReportesPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (condicion) return;
        com.nova3.Nova3.LOG.error("Prueba de reportes: {}", mensaje);
        throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto para cada prueba, con móvil y «conectado». */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("reportes_" + nombre).getBytes()), nombre));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1)));
        j.setPos(c.x, c.y, c.z);
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        j.setGameMode(GameType.SURVIVAL);
        Agenda.revisar(j);
        return j;
    }

    private record Envio(ServerPlayer aQuien, String donde, String tipo, FriendlyByteBuf datos) {}

    private record Mensaje(ServerPlayer aQuien, Component texto) {}

    private static final class Mundillo {
        final List<Envio> panel = new ArrayList<>();
        final List<Envio> movil = new ArrayList<>();
        final List<Mensaje> avisos = new ArrayList<>();
        final List<Mensaje> mensajes = new ArrayList<>();
        final List<String> lineas = new ArrayList<>();
        long reloj = 2_000_000_000L;

        Envio ultimo(List<Envio> l, ServerPlayer aQuien, String donde, String tipo) {
            for (int i = l.size() - 1; i >= 0; i--) {
                Envio e = l.get(i);
                if (e.aQuien() == aQuien && e.donde().equals(donde) && e.tipo().equals(tipo)) return e;
            }
            return null;
        }

        /** El error con que ha contestado el servidor al último «crear» de ese jugador ("" si fue bien). */
        String resultado(ServerPlayer j) {
            Envio e = ultimo(movil, j, Reportes.APP.id(), "resultado");
            if (e == null) return null;
            FriendlyByteBuf b = new FriendlyByteBuf(e.datos().copy());
            return b.readUtf();
        }

        /** Los números de los reportes que le han llegado a ese admin en la última lista. */
        List<Long> lista(ServerPlayer j) {
            Envio e = ultimo(panel, j, Reportes.REPORTES, "lista");
            List<Long> l = new ArrayList<>();
            if (e == null) return l;
            FriendlyByteBuf b = new FriendlyByteBuf(e.datos().copy());
            b.readVarInt();
            b.readBoolean();
            b.readBoolean();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                l.add(b.readVarLong());
                b.readVarInt();
                b.readVarInt();
                b.readUtf();
                b.readUtf();
                b.readLong();
                b.readUtf();
                b.readBoolean();
                b.readUtf();
            }
            return l;
        }

        boolean lineaCon(String... trozos) {
            for (String l : lineas) {
                boolean todos = true;
                for (String t : trozos) todos &= l.contains(t);
                if (todos) return true;
            }
            return false;
        }

        boolean avisado(ServerPlayer j) {
            return avisos.stream().anyMatch(a -> a.aQuien() == j);
        }
    }

    /** Hace la prueba con esos op y lo deja todo como estaba (salidas, hora, rangos, reportes y castigos de la prueba). */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> todos, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida, salidaMovil = MovilRed.salida;
        BiConsumer<ServerPlayer, Component> avisoSalida = Reportes.avisoSalida, mensajeSalida = Reportes.mensajeSalida;
        Function<MinecraftServer, Collection<ServerPlayer>> conectados = Reportes.conectados;
        Consumer<String> registro = Moderacion.registro;
        LongSupplier ahora = Moderacion.ahora;
        BiPredicate<MinecraftServer, UUID> opFuera = Moderacion.opDesconectado;
        DatosAdmin datos = DatosAdmin.de(s);
        Set<String> habia = new HashSet<>();
        datos.rangos().forEach(r -> habia.add(r.id()));
        Mundillo m = new Mundillo();
        Panel.esOp = ops::contains;
        Moderacion.opDesconectado = (srv, id) -> false;
        PanelRed.salida = (j, b) -> m.panel.add(new Envio(j, b.readUtf(), b.readUtf(), b));
        MovilRed.salida = (j, b) -> m.movil.add(new Envio(j, b.readUtf(), b.readUtf(), b));
        Reportes.avisoSalida = (j, c) -> m.avisos.add(new Mensaje(j, c));
        Reportes.mensajeSalida = (j, c) -> m.mensajes.add(new Mensaje(j, c));
        Reportes.conectados = srv -> todos;
        Moderacion.registro = m.lineas::add;
        Moderacion.ahora = () -> m.reloj;
        PanelRed.nuevoSegundo();
        MovilRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            MovilRed.salida = salidaMovil;
            Reportes.avisoSalida = avisoSalida;
            Reportes.mensajeSalida = mensajeSalida;
            Reportes.conectados = conectados;
            Moderacion.registro = registro;
            Moderacion.ahora = ahora;
            Moderacion.opDesconectado = opFuera;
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
                datos.vanish(j.getUUID(), false);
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

    /** Lo que haría la app Ayuda al pulsar «Enviar». */
    private static boolean crear(ServerPlayer j, int tipo, String quien, String texto, String foto) {
        MovilRed.nuevoSegundo();
        return MovilRed.despachar(j, Reportes.APP.id(), "crear", buf(b -> {
            b.writeVarInt(tipo);
            b.writeUtf(quien);
            b.writeUtf(texto);
            b.writeUtf(foto);
        }));
    }

    private static boolean panel(ServerPlayer j, String accion, Consumer<FriendlyByteBuf> escribir) {
        PanelRed.nuevoSegundo();
        return PanelRed.despachar(j, Reportes.REPORTES, accion, buf(escribir));
    }

    private static void lista(ServerPlayer j, int filtro) {
        panel(j, "pedir_lista", b -> {
            b.writeVarInt(filtro);
            b.writeLong(Long.MAX_VALUE);
        });
    }

    /** El último reporte de ese autor. */
    private static Reporte ultimoDe(GameTestHelper h, ServerPlayer autor) {
        List<Reporte> l = DatosReportes.de(h.getLevel().getServer()).pagina(r -> r.autor.equals(autor.getUUID()), Long.MAX_VALUE, 1);
        return l.isEmpty() ? null : l.get(0);
    }

    private static int cuantosDe(GameTestHelper h, ServerPlayer autor) {
        return DatosReportes.de(h.getLevel().getServer()).cuantos(r -> r.autor.equals(autor.getUUID()));
    }

    private static List<DatosModeracion.Entrada> apuntadas(GameTestHelper h, ServerPlayer autor, String tipo) {
        return DatosModeracion.de(h.getLevel().getServer()).pagina(e -> autor.getUUID().equals(e.autor()) && e.tipo().equals(tipo), Long.MAX_VALUE, 1000);
    }

    private static final String ERR = "movil.nova3.ayuda.error.";

    // ------------------------------------------------------------------ crear

    /** Lo que llega de la app se valida: tipo, texto, a quién; y un reporte bueno queda guardado y apuntado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void crearValidaLoQueLlega(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_crea"), beto = jugador(h, "beto_crea");
        montar(h, Set.of(), List.of(ana, beto), m -> {
            crear(ana, 7, "", "hola", "");
            comprobar((ERR + "tipo").equals(m.resultado(ana)), "acepta un tipo que no existe");
            crear(ana, -1, "", "hola", "");
            comprobar((ERR + "tipo").equals(m.resultado(ana)), "acepta un tipo negativo");
            crear(ana, Reporte.BUG, "", "   ", "");
            comprobar((ERR + "texto").equals(m.resultado(ana)), "acepta un texto vacío");
            crear(ana, Reporte.BUG, "", "a".repeat(Reportes.MAX_TEXTO + 1), "");
            comprobar((ERR + "texto").equals(m.resultado(ana)), "acepta un texto demasiado largo");
            crear(ana, Reporte.BUG, "", "con §ccolores", "");
            comprobar((ERR + "texto").equals(m.resultado(ana)), "acepta códigos de color");
            crear(ana, Reporte.BUG, "", "dos\nlíneas", "");
            comprobar((ERR + "texto").equals(m.resultado(ana)), "acepta saltos de línea");
            crear(ana, Reporte.JUGADOR, "NoExisteNadieAsi", "me ha robado", "");
            comprobar((ERR + "quien").equals(m.resultado(ana)), "acepta reportar a alguien que no existe");
            crear(ana, Reporte.JUGADOR, "ana_crea", "me reporto", "");
            comprobar((ERR + "tu_mismo").equals(m.resultado(ana)), "deja reportarse a uno mismo");
            comprobar(cuantosDe(h, ana) == 0, "algo malo ha quedado guardado");
            comprobar(m.lineas.isEmpty(), "algo malo ha quedado apuntado");

            // uno bueno, contra Beto (escrito en minúsculas)
            crear(ana, Reporte.JUGADOR, "BETO_CREA", "  Beto me ha matado en la zona segura  ", "");
            comprobar("".equals(m.resultado(ana)), "no acepta un reporte bueno: " + m.resultado(ana));
            Reporte r = ultimoDe(h, ana);
            comprobar(r != null && r.tipo == Reporte.JUGADOR && beto.getUUID().equals(r.contra) && r.texto.equals("Beto me ha matado en la zona segura"),
                    "el reporte no se guarda como se ha mandado");
            comprobar(r.estado == Reporte.ABIERTO && r.dimension.equals("minecraft:overworld") && r.x == ana.getBlockX() && r.y == ana.getBlockY(),
                    "la posición no se guarda sola");
            comprobar(apuntadas(h, ana, "reporte_crear").size() == 1 && m.lineaCon("reporte_crear", "ana_crea", "beto_crea"), "crear no queda apuntado con su autor");
            comprobar(m.ultimo(m.movil, ana, Reportes.APP.id(), "mis") != null, "no le llega su lista");
        });
        h.succeed();
    }

    /** Los topes: 3 abiertos a la vez, uno cada 60 s y 10 al día. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void topesContraLaInundacion(GameTestHelper h) {
        ServerPlayer pesado = jugador(h, "pesado"), op = jugador(h, "op_topes");
        montar(h, Set.of(op), List.of(pesado, op), m -> {
            comprobar(crear(pesado, Reporte.BUG, "", "primero", "") && "".equals(m.resultado(pesado)), "el primero no entra");
            crear(pesado, Reporte.BUG, "", "segundo enseguida", "");
            comprobar((ERR + "espera").equals(m.resultado(pesado)), "deja hacer dos seguidos");
            m.reloj += 61_000L;
            crear(pesado, Reporte.BUG, "", "segundo", "");
            m.reloj += 61_000L;
            crear(pesado, Reporte.BUG, "", "tercero", "");
            comprobar(cuantosDe(h, pesado) == 3, "no entran tres separados");
            m.reloj += 61_000L;
            crear(pesado, Reporte.BUG, "", "cuarto", "");
            comprobar((ERR + "abiertos").equals(m.resultado(pesado)), "deja tener más de tres abiertos");
            // al cerrarlos puede seguir, hasta 10 en el día
            for (int i = 0; i < 12; i++) {
                for (Reporte x : new ArrayList<>(DatosReportes.de(h.getLevel().getServer()).todos()))
                    if (x.autor.equals(pesado.getUUID()) && !x.cerrado()) Reportes.cerrar(op, x.n, "Hecho");
                m.reloj += 61_000L;
                crear(pesado, Reporte.BUG, "", "otro más " + i, "");
            }
            comprobar(cuantosDe(h, pesado) == 10, "en un día entran " + cuantosDe(h, pesado) + " y no 10");
            comprobar((ERR + "dia").equals(m.resultado(pesado)), "no dice que ya ha hecho los del día");
            m.reloj += 24 * 60 * 60_000L;
            crear(pesado, Reporte.BUG, "", "al día siguiente", "");
            comprobar("".equals(m.resultado(pesado)), "al día siguiente no puede");
        });
        h.succeed();
    }

    /** La foto tiene que ser suya; la ve el admin que puede ver el reporte (apuntado) y nadie más. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void fotoAdjunta(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_foto"), otro = jugador(h, "otro_foto"), mod = jugador(h, "mod_foto"), curioso = jugador(h, "curioso_foto");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(), List.of(ana, otro, mod, curioso), m -> {
            DatosFotos d = DatosFotos.de(s);
            DatosFotos.Foto suya = d.nueva("a0a0a0a0b1b2b3b4", ana.getUUID(), 5L, 100, 10, 10);
            DatosFotos.Foto ajena = d.nueva("c0c0c0c0d1d2d3d4", otro.getUUID(), 5L, 100, 10, 10);
            try {
                crear(ana, Reporte.BUG, "", "mira esto", ajena.id);
                comprobar((ERR + "foto").equals(m.resultado(ana)), "acepta una foto ajena");
                crear(ana, Reporte.BUG, "", "mira esto", "zzzz");
                comprobar((ERR + "foto").equals(m.resultado(ana)), "acepta un id de foto que no vale");
                crear(ana, Reporte.BUG, "", "mira esto", "e0e0e0e0e0e0e0e0");
                comprobar((ERR + "foto").equals(m.resultado(ana)), "acepta una foto que no existe");
                crear(ana, Reporte.BUG, "", "mira esto", suya.id);
                comprobar("".equals(m.resultado(ana)) && suya.id.equals(ultimoDe(h, ana).foto), "no acepta su propia foto");

                // un moderador de rango (sin la sección Móvil) la ve, y queda apuntado; el curioso, no
                Rango r = rango(h, "Ayudantes", Reportes.REPORTES);
                DatosAdmin.de(s).asignar(mod.getUUID(), r.id());
                comprobar(!Fotos.puedeVer(curioso, suya.id), "cualquiera ve la foto de un reporte");
                comprobar(Fotos.puedeVer(mod, suya.id), "el admin no ve la foto del reporte");
                comprobar(apuntadas(h, mod, "ver_foto").size() == 1, "ver la foto del reporte no queda apuntado");
                comprobar(!Fotos.puedeVer(mod, ajena.id), "con la sección Reportes ve fotos que no son de ningún reporte");
                // y por el panel solo se piden fotos de reportes
                comprobar(!panel(mod, "pedir_foto", b -> { b.writeUtf(ajena.id); b.writeBoolean(false); }), "por el panel se pide una foto ajena");
                comprobar(!panel(curioso, "pedir_foto", b -> { b.writeUtf(suya.id); b.writeBoolean(false); }), "sin la sección se pide la foto");
            } finally {
                d.quitar(suya);
                d.quitar(ajena);
            }
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ permisos

    /** Sin la sección no se ve ni se toca nada; con un rango que la da, sí. Desde el móvil nadie ve los ajenos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void permisosDeLaSeccion(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_perm"), listo = jugador(h, "listo_perm"), mod = jugador(h, "mod_perm");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(), List.of(ana, listo, mod), m -> {
            crear(ana, Reporte.PREGUNTA, "", "¿Cómo se hace el banco?", "");
            long n = ultimoDe(h, ana).n;
            comprobar(!m.avisado(listo), "avisa a quien no tiene la sección");
            for (String accion : new String[]{"atender", "ir_alli", "ir_jugador", "reabrir", "pedir_reporte"})
                comprobar(!panel(listo, accion, b -> b.writeVarLong(n)), "sin permiso se atiende «" + accion + "»");
            comprobar(!panel(listo, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("cerrado"); }), "sin permiso se cierra");
            comprobar(!panel(listo, "pedir_lista", b -> { b.writeVarInt(0); b.writeLong(Long.MAX_VALUE); }), "sin permiso se ve la lista");
            comprobar(ultimoDe(h, ana).estado == Reporte.ABIERTO && m.panel.isEmpty(), "sin permiso ha cambiado o contestado algo");
            // el comando del aviso tampoco
            s.getCommands().performPrefixedCommand(listo.createCommandSourceStack(), "reportes " + n);
            comprobar(m.ultimo(m.panel, listo, Reportes.REPORTES, "abrir") == null, "el comando abre el panel sin permiso");
            // desde el móvil, cada uno solo los suyos
            MovilRed.despachar(listo, Reportes.APP.id(), "pedir", buf(b -> {}));
            FriendlyByteBuf mis = new FriendlyByteBuf(m.ultimo(m.movil, listo, Reportes.APP.id(), "mis").datos().copy());
            comprobar(mis.readVarInt() == 0, "desde el móvil se ven reportes ajenos");

            // con un rango que da la sección
            Rango r = rango(h, "Soporte", Reportes.REPORTES);
            DatosAdmin.de(s).asignar(mod.getUUID(), r.id());
            lista(mod, Reportes.ABIERTOS);
            comprobar(m.lista(mod).contains(n), "el rango no ve el reporte en la lista");
            comprobar(panel(mod, "atender", b -> b.writeVarLong(n)) && ultimoDe(h, ana).estado == Reporte.ATENDIENDO, "el rango no puede atender");
            lista(mod, Reportes.MIOS);
            comprobar(m.lista(mod).contains(n), "no sale en «míos» al atenderlo");
            s.getCommands().performPrefixedCommand(mod.createCommandSourceStack(), "reportes " + n);
            comprobar(m.ultimo(m.panel, mod, Reportes.REPORTES, "abrir") != null, "el comando del aviso no abre el panel a quien puede");
        });
        h.succeed();
    }

    /** Un reporte contra un admin (op o de rango) solo lo ven los op: ni lista, ni aviso, ni acciones para el rango. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void contraUnAdminSoloOp(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_admin"), op = jugador(h, "op_admin"), mod = jugador(h, "mod_admin"), mod2 = jugador(h, "mod2_admin");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(ana, op, mod, mod2), m -> {
            Rango r = rango(h, "Soporte2", Reportes.REPORTES);
            DatosAdmin.de(s).asignar(mod.getUUID(), r.id());
            DatosAdmin.de(s).asignar(mod2.getUUID(), r.id());
            crear(ana, Reporte.JUGADOR, "mod_admin", "mod_admin abusa de su rango", "");
            Reporte contraMod = ultimoDe(h, ana);
            comprobar(contraMod != null && contraMod.contraAdmin, "no se apunta que va contra un admin");
            comprobar(m.avisado(op), "no se avisa al op");
            comprobar(!m.avisado(mod) && !m.avisado(mod2), "se avisa a un admin de rango de un reporte contra un admin");
            lista(mod, Reportes.ABIERTOS);
            comprobar(!m.lista(mod).contains(contraMod.n), "el admin reportado lo ve en su lista");
            lista(mod2, Reportes.ABIERTOS);
            comprobar(!m.lista(mod2).contains(contraMod.n), "otro admin de rango lo ve en su lista");
            panel(mod, "pedir_reporte", b -> b.writeVarLong(contraMod.n));
            comprobar(m.ultimo(m.panel, mod, Reportes.REPORTES, "reporte") == null, "el admin reportado lo abre");
            panel(mod, "cerrar", b -> { b.writeVarLong(contraMod.n); b.writeUtf("aquí no ha pasado nada"); });
            comprobar(!contraMod.cerrado(), "el admin reportado cierra su propio reporte");
            s.getCommands().performPrefixedCommand(mod.createCommandSourceStack(), "reportes " + contraMod.n);
            comprobar(m.ultimo(m.panel, mod, Reportes.REPORTES, "abrir") == null, "el comando del aviso lo abre al admin reportado");
            lista(op, Reportes.ABIERTOS);
            comprobar(m.lista(op).contains(contraMod.n), "el op no lo ve");

            // contra un op, igual
            m.reloj += 61_000L;
            crear(ana, Reporte.JUGADOR, "op_admin", "el op me ha quitado la casa", "");
            Reporte contraOp = ultimoDe(h, ana);
            lista(mod2, Reportes.ABIERTOS);
            comprobar(!m.lista(mod2).contains(contraOp.n), "un admin de rango ve un reporte contra un op");
            // si después le quitan el rango, sigue siendo de los op
            DatosAdmin.de(s).asignar(mod.getUUID(), "");
            lista(mod2, Reportes.ABIERTOS);
            comprobar(!m.lista(mod2).contains(contraMod.n), "al quitarle el rango, el reporte contra él se ve");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ atender, cerrar, reabrir

    /** Atender, responder y cerrar (la respuesta llega al móvil), reabrir; todo apuntado con su autor. En vanish, «el staff». */
    @GameTest(template = EMPTY_STRUCTURE)
    public void atenderCerrarReabrir(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_ciclo"), op = jugador(h, "op_ciclo");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(ana, op), m -> {
            crear(ana, Reporte.BUG, "", "Se me ha caído el cofre al vacío", "");
            Reporte r = ultimoDe(h, ana);
            long n = r.n;
            comprobar(panel(op, "atender", b -> b.writeVarLong(n)) && r.estado == Reporte.ATENDIENDO && op.getUUID().equals(r.atiende), "no se atiende");
            comprobar(apuntadas(h, op, "reporte_atender").size() == 1, "atender no queda apuntado");
            // sin respuesta no se cierra
            panel(op, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("   "); });
            comprobar(!r.cerrado(), "se cierra sin respuesta");
            panel(op, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("x".repeat(Reportes.MAX_TEXTO + 1)); });
            comprobar(!r.cerrado(), "se cierra con una respuesta demasiado larga");
            panel(op, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("Te lo he devuelto, mira tu inventario"); });
            comprobar(r.cerrado() && r.respuesta.equals("Te lo he devuelto, mira tu inventario") && !r.visto, "no se cierra con la respuesta");
            comprobar(apuntadas(h, op, "reporte_cerrar").size() == 1, "cerrar no queda apuntado");
            // al móvil de Ana: la respuesta, con quién; y un número sobre el icono
            Envio resp = m.ultimo(m.movil, ana, Reportes.APP.id(), "respuesta");
            comprobar(resp != null, "la respuesta no llega al móvil");
            FriendlyByteBuf b1 = new FriendlyByteBuf(resp.datos().copy());
            comprobar(b1.readVarLong() == n && b1.readUtf().equals("op_ciclo") && b1.readUtf().startsWith("Te lo he"), "la respuesta llega mal");
            comprobar(m.mensajes.stream().anyMatch(x -> x.aQuien() == ana), "la respuesta no llega al chat");
            FriendlyByteBuf av = new FriendlyByteBuf(m.ultimo(m.movil, ana, Reportes.APP.id(), "avisos").datos().copy());
            comprobar(av.readVarInt() == 1, "no hay número sobre el icono");
            MovilRed.despachar(ana, Reportes.APP.id(), "visto", buf(b -> {}));
            comprobar(r.visto, "al mirarlo no queda visto");
            // ya cerrado no se cierra otra vez; se reabre
            panel(op, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("otra"); });
            comprobar(r.respuesta.startsWith("Te lo he"), "se cierra dos veces");
            comprobar(panel(op, "reabrir", b -> b.writeVarLong(n)) && r.estado == Reporte.ABIERTO && r.atiende == null, "no se reabre");
            comprobar(apuntadas(h, op, "reporte_reabrir").size() == 1, "reabrir no queda apuntado");

            // en vanish: a Ana le dice «el staff»
            DatosAdmin.de(s).vanish(op.getUUID(), true);
            panel(op, "cerrar", b -> { b.writeVarLong(n); b.writeUtf("Arreglado"); });
            FriendlyByteBuf b2 = new FriendlyByteBuf(m.ultimo(m.movil, ana, Reportes.APP.id(), "respuesta").datos().copy());
            comprobar(b2.readVarLong() == n && b2.readUtf().isEmpty(), "en vanish se le dice quién le ha respondido");
            comprobar(r.enVanish, "no se apunta que estaba en vanish");
            // ir allí, apuntado
            comprobar(panel(op, "ir_alli", b -> b.writeVarLong(n)), "no se puede ir allí");
            comprobar(apuntadas(h, op, "reporte_ir").size() == 1, "ir allí no queda apuntado");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ avisos, silenciados, sin móvil

    /** Al llegar uno se avisa a los admins con la sección, también en vanish, con un clic que lleva a /reportes. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void avisoALosAdmins(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_aviso"), op = jugador(h, "op_aviso"), oculto = jugador(h, "oculto_aviso"), nadie = jugador(h, "nadie_aviso");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op, oculto), List.of(ana, op, oculto, nadie), m -> {
            DatosAdmin.de(s).vanish(oculto.getUUID(), true);
            crear(ana, Reporte.PREGUNTA, "", "¿Dónde está la tienda?", "");
            long n = ultimoDe(h, ana).n;
            comprobar(m.avisado(op) && m.avisado(oculto), "no avisa a todos los admins (también en vanish)");
            comprobar(!m.avisado(nadie) && !m.avisado(ana), "avisa a quien no es admin");
            Component c = m.avisos.get(0).texto();
            ClickEvent clic = c.getStyle().getClickEvent();
            comprobar(clic != null && clic.getAction() == ClickEvent.Action.RUN_COMMAND && clic.getValue().equals("/reportes " + n), "el aviso no lleva al reporte");
            // el contador de la pestaña
            Envio cont = m.ultimo(m.panel, op, Reportes.REPORTES, "contador");
            comprobar(cont != null && new FriendlyByteBuf(cont.datos().copy()).readVarInt() >= 1, "no llega el contador de abiertos");
        });
        h.succeed();
    }

    /** Un silenciado sí reporta desde el móvil; con el móvil retenido no, pero le queda /ayuda (también congelado). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void silenciadosYSinMovil(GameTestHelper h) {
        ServerPlayer callado = jugador(h, "callado"), op = jugador(h, "op_callado");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(callado, op), m -> {
            comprobar(Moderar.silenciar(op, callado.getUUID(), 2) && Moderacion.silenciado(callado), "no se silencia");
            crear(callado, Reporte.OTRO, "", "Me han silenciado sin motivo", "");
            comprobar("".equals(m.resultado(callado)) && cuantosDe(h, callado) == 1, "un silenciado no puede reportar");

            m.reloj += 61_000L;
            comprobar(Moviles.quitarMovil(op, callado.getUUID(), 1) && Moderacion.sinMovil(callado), "no se quita el móvil");
            comprobar(!crear(callado, Reporte.OTRO, "", "por el móvil retenido", ""), "con el móvil retenido la app funciona");
            s.getCommands().performPrefixedCommand(callado.createCommandSourceStack(), "ayuda Necesito hablar con un admin");
            Reporte r = ultimoDe(h, callado);
            comprobar(cuantosDe(h, callado) == 2 && r.texto.equals("Necesito hablar con un admin") && r.tipo == Reporte.OTRO, "/ayuda no crea el reporte");
            // con los mismos topes
            s.getCommands().performPrefixedCommand(callado.createCommandSourceStack(), "ayuda otra vez");
            comprobar(cuantosDe(h, callado) == 2, "/ayuda se salta los topes");
            // congelado también puede
            m.reloj += 61_000L;
            comprobar(Moderar.congelar(op, callado.getUUID(), true), "no se congela");
            s.getCommands().performPrefixedCommand(callado.createCommandSourceStack(), "ayuda Estoy congelado");
            comprobar(cuantosDe(h, callado) == 3, "un congelado no puede usar /ayuda");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ el archivo

    /** Guardar y volver a leer deja lo mismo, y lo que no se entiende se conserva. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void archivoConservaLoDesconocido(GameTestHelper h) {
        CompoundTag raiz = new CompoundTag();
        raiz.putInt("version", 9);
        raiz.putString("de_otra_version", "hola");
        raiz.putLong("siguiente", 40);
        ListTag l = new ListTag();
        CompoundTag t = new CompoundTag();
        t.putLong("n", 7);
        t.putLong("cuando", 123);
        t.putUUID("autor", UUID.nameUUIDFromBytes("x".getBytes()));
        t.putString("autor_nombre", "Equis");
        t.putInt("tipo", 1);
        t.putString("texto", "algo");
        t.putInt("estado", Reporte.CERRADO);
        t.putString("respuesta", "vale");
        t.putString("campo_nuevo", "guárdame");
        l.add(t);
        CompoundTag roto = new CompoundTag();
        roto.putString("sin_numero", "?");
        l.add(roto);
        raiz.put("reportes", l);
        DatosReportes d = DatosReportes.cargar(raiz);
        comprobar(d.reporte(7) != null && d.reporte(7).cerrado() && d.reporte(7).respuesta.equals("vale"), "no se lee un reporte");
        CompoundTag otra = d.save(new CompoundTag());
        comprobar(otra.getInt("version") == 9 && otra.getString("de_otra_version").equals("hola"), "no conserva lo de otra versión");
        ListTag l2 = otra.getList("reportes", 10);
        comprobar(l2.size() == 2, "se pierde un reporte (o el ilegible)");
        boolean conserva = false;
        for (int i = 0; i < l2.size(); i++) conserva |= l2.getCompound(i).getString("campo_nuevo").equals("guárdame");
        comprobar(conserva, "no conserva lo que no entiende de un reporte");
        Reporte nuevo = d.nuevo(1, UUID.randomUUID(), "Y", 0, null, "", false, "t", "", "minecraft:overworld", 0, 0, 0, 1000);
        comprobar(nuevo.n == 40, "el siguiente número no sigue al guardado");
        // el tope de cerrados: se van los más viejos, los abiertos nunca
        d.recortar(0);
        comprobar(d.reporte(7) == null && d.reporte(40) != null, "el tope de cerrados no recorta bien");
        comprobar(Config.SERVIDOR.entero(Reportes.CERRADOS_MAX) >= 10, "falta la opción del tope de cerrados");
        h.succeed();
    }
}
