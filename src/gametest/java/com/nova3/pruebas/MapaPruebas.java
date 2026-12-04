package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Vanish;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.mapa.DatosMapa;
import com.nova3.movil.mapa.Mapa;
import com.nova3.movil.mapa.Punto;
import com.nova3.movil.mapa.Ubicacion;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * La app Mapa, en el servidor: los puntos guardados (validar, tope, solo los tuyos) y la ubicación compartida (a quién,
 * cuánto dura, caducar, parar, quién recibe qué) y, sobre todo, que no delate a nadie: un admin en vanish es, para quien
 * no puede verle, exactamente igual que un desconectado. Las acciones se piden como las pediría un cliente
 * ({@link MovilRed#despachar}) y se mira lo que el servidor manda de vuelta ({@link MovilRed#salida}).
 */
public class MapaPruebas implements FabricGameTest {

    private static final String DIM = "minecraft:overworld";

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static UUID id(String nombre) {
        return UUID.nameUUIDFromBytes(("mapa_" + nombre).getBytes());
    }

    /** Un jugador de mentira distinto para cada prueba, conectado, con móvil o sin él. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(id(nombre), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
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

    /** Algo que el servidor ha mandado a un jugador. */
    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos) {
        boolean es(ServerPlayer j, String queTipo) {
            return para.equals(j.getUUID()) && app.equals("mapa") && tipo.equals(queTipo);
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

    private static List<Envio> de(List<Envio> enviado, ServerPlayer j, String tipo) {
        return enviado.stream().filter(e -> e.es(j, tipo)).toList();
    }

    private static long cuantos(List<Envio> enviado, ServerPlayer j) {
        return enviado.stream().filter(e -> e.para().equals(j.getUUID())).count();
    }

    /** Lo que se le manda a ese jugador, tal cual, para comparar dos veces. */
    private static List<String> tal(List<Envio> enviado, ServerPlayer j) {
        List<String> l = new ArrayList<>();
        for (Envio e : enviado)
            if (e.para().equals(j.getUUID())) l.add(e.app() + "/" + e.tipo() + ":" + ByteBufUtil.hexDump(e.datos()));
        return l;
    }

    /** Una ubicación recibida, leída como la lee el cliente. */
    private record Recibida(UUID de, String nombre, long hasta, boolean hay, int x, int y, int z, String dim, long cuando, boolean directo) {
        static Recibida leer(FriendlyByteBuf b0) {
            FriendlyByteBuf b = new FriendlyByteBuf(b0.copy());
            UUID de = b.readUUID();
            String nombre = b.readUtf();
            long hasta = b.readLong();
            if (!b.readBoolean()) return new Recibida(de, nombre, hasta, false, 0, 0, 0, "", 0, false);
            return new Recibida(de, nombre, hasta, true, b.readInt(), b.readInt(), b.readInt(), b.readUtf(), b.readLong(), b.readBoolean());
        }
    }

    private static Recibida ultima(List<Envio> enviado, ServerPlayer j) {
        List<Envio> l = de(enviado, j, "ubicacion");
        return l.isEmpty() ? null : Recibida.leer(l.get(l.size() - 1).datos());
    }

    // ---- lo que pediría un cliente ----

    private static boolean guardar(ServerPlayer j, String nombre, int color, int x, int y, int z, String dim) {
        Mapa.reiniciarTopes();
        int antes = DatosMapa.de(j.server).puntos(j.getUUID()).lista.size();
        MovilRed.despachar(j, "mapa", "guardar", buf(b -> {
            b.writeUtf(nombre);
            b.writeByte(color);
            b.writeInt(x);
            b.writeInt(y);
            b.writeInt(z);
            b.writeUtf(dim);
        }));
        return DatosMapa.de(j.server).puntos(j.getUUID()).lista.size() > antes;
    }

    private static boolean compartir(ServerPlayer j, UUID a, int minutos) {
        Mapa.reiniciarTopes();
        int antes = DatosMapa.de(j.server).de(j.getUUID()).size();
        long hastaAntes = DatosMapa.de(j.server).compartida(j.getUUID(), a) == null ? -1 : DatosMapa.de(j.server).compartida(j.getUUID(), a).hasta;
        MovilRed.despachar(j, "mapa", "compartir", buf(b -> {
            b.writeUUID(a);
            b.writeVarInt(minutos);
        }));
        DatosMapa.Compartida c = DatosMapa.de(j.server).compartida(j.getUUID(), a);
        return DatosMapa.de(j.server).de(j.getUUID()).size() > antes || (c != null && c.hasta != hastaAntes);
    }

    private static void parar(ServerPlayer j, UUID a) {
        Mapa.reiniciarTopes();
        MovilRed.despachar(j, "mapa", "parar", buf(b -> b.writeUUID(a)));
    }

    /** Deja a ese jugador sin puntos ni ubicaciones compartidas (las pruebas pueden repetirse en el mismo mundo). */
    private static void limpio(ServerPlayer j) {
        DatosMapa d = DatosMapa.de(j.server);
        for (Long n : new ArrayList<>(d.puntos(j.getUUID()).lista.keySet())) d.borrarPunto(j.getUUID(), n);
        Ubicacion.parar(j, Ubicacion.TODOS);
        for (DatosMapa.Compartida c : d.para(j.getUUID())) d.dejar(c.de, c.a);
    }

    // ================================================================== puntos

    @GameTest(template = EMPTY_STRUCTURE)
    public void puntosSeGuardanYSeValidan(GameTestHelper h) {
        ServerPlayer a = jugador(h, "pt_ana", true), b = jugador(h, "pt_beto", true);
        limpio(a);
        limpio(b);
        int arriba = h.getLevel().getMaxBuildHeight(), abajo = h.getLevel().getMinBuildHeight();

        List<Envio> enviado = capturar(() -> comprobar(guardar(a, "  Mi casa  ", 3, 100, 64, -200, DIM), "un punto bueno no se guarda"));
        comprobar(de(enviado, a, "punto").size() == 1, "al guardar no le llega el punto");
        Punto p = Punto.leer(de(enviado, a, "punto").get(0).datos());
        comprobar(p.nombre().equals("Mi casa") && p.color() == 3 && p.x() == 100 && p.y() == 64 && p.z() == -200 && p.dim().equals(DIM),
                "el punto no se guarda como se pidió: " + p);
        comprobar(cuantos(enviado, b) == 0, "a otro le llega mi punto");

        // lo que no vale
        comprobar(!guardar(a, "   ", 0, 0, 64, 0, DIM), "se guarda un punto sin nombre");
        comprobar(!guardar(a, "§§§", 0, 0, 64, 0, DIM), "se guarda un punto con un nombre que se queda vacío al limpiarlo");
        comprobar(!guardar(a, "x".repeat(Mapa.MAX_NOMBRE + 1), 0, 0, 64, 0, DIM), "se guarda un nombre larguísimo");
        comprobar(!guardar(a, "Color", Mapa.COLORES.length, 0, 64, 0, DIM), "se guarda un color que no existe");
        comprobar(!guardar(a, "Color", -1, 0, 64, 0, DIM), "se guarda un color negativo");
        comprobar(!guardar(a, "Alto", 0, 0, arriba, 0, DIM), "se guarda un punto por encima del mundo");
        comprobar(!guardar(a, "Bajo", 0, 0, abajo - 1, 0, DIM), "se guarda un punto por debajo del mundo");
        comprobar(!guardar(a, "Lejos", 0, 30_000_001, 64, 0, DIM), "se guarda un punto fuera del borde del mundo");
        comprobar(!guardar(a, "Lejos", 0, 0, 64, -2_000_000_000, DIM), "se guarda un punto fuera del borde del mundo (z)");
        comprobar(!guardar(a, "Dim", 0, 0, 64, 0, "nova3:no_existe"), "se guarda un punto en una dimensión que no existe");
        comprobar(!guardar(a, "Dim", 0, 0, 64, 0, "Esto No::Vale"), "se guarda un punto con una dimensión ilegible");
        comprobar(guardar(a, "Nether", 1, 10, 40, 10, "minecraft:the_nether"), "no se guarda un punto en el Nether");

        // solo los tuyos: otro no ve ni borra mis puntos
        List<Envio> suyos = capturar(() -> MovilRed.despachar(b, "mapa", "pedir", buf(x -> {})));
        FriendlyByteBuf lista = de(suyos, b, "puntos").get(0).datos();
        lista.readBoolean();
        comprobar(lista.readList(Punto::leer).isEmpty(), "otro jugador recibe mis puntos");
        Mapa.reiniciarTopes();
        MovilRed.despachar(b, "mapa", "borrar", buf(x -> x.writeVarLong(p.n())));
        comprobar(DatosMapa.de(a.server).puntos(a.getUUID()).lista.containsKey(p.n()), "otro jugador borra mi punto");

        List<Envio> mios = capturar(() -> {
            Mapa.reiniciarTopes();
            MovilRed.despachar(a, "mapa", "pedir", buf(x -> {}));
        });
        FriendlyByteBuf l2 = de(mios, a, "puntos").get(0).datos();
        comprobar(l2.readBoolean() && l2.readList(Punto::leer).size() == 2, "al pedir mis puntos no llegan los dos");

        List<Envio> borrado = capturar(() -> {
            Mapa.reiniciarTopes();
            MovilRed.despachar(a, "mapa", "borrar", buf(x -> x.writeVarLong(p.n())));
        });
        comprobar(!DatosMapa.de(a.server).puntos(a.getUUID()).lista.containsKey(p.n()), "no puedo borrar mi punto");
        comprobar(de(borrado, a, "borrado").size() == 1, "al borrar no se le dice al cliente");
        limpio(a);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void puntosTopeYRitmo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tope_ana", true);
        limpio(a);
        String antes = String.valueOf(Mapa.maxPuntos());
        try {
            Config.SERVIDOR.fijar(Mapa.PUNTOS, "3");
            for (int i = 0; i < 3; i++) comprobar(guardar(a, "P" + i, 0, i, 64, 0, DIM), "no cabe el punto " + i);
            comprobar(!guardar(a, "Sobra", 0, 9, 64, 0, DIM), "se pasa del tope de puntos");
            limpio(a);
            Config.SERVIDOR.fijar(Mapa.PUNTOS, "50");
            // muchas acciones en el mismo segundo: solo se atienden unas pocas
            Mapa.reiniciarTopes();
            for (int i = 0; i < 20; i++) {
                int x = i;
                MovilRed.despachar(a, "mapa", "guardar", buf(b -> {
                    b.writeUtf("R" + x);
                    b.writeByte(0);
                    b.writeInt(x);
                    b.writeInt(64);
                    b.writeInt(0);
                    b.writeUtf(DIM);
                }));
            }
            int hechos = DatosMapa.de(a.server).puntos(a.getUUID()).lista.size();
            comprobar(hechos == Mapa.ACCIONES_POR_SEGUNDO, "el tope por segundo no frena: " + hechos);
        } finally {
            Config.SERVIDOR.fijar(Mapa.PUNTOS, antes);
            Mapa.reiniciarTopes();
            limpio(a);
        }
        h.succeed();
    }

    // ================================================================== compartir

    @GameTest(template = EMPTY_STRUCTURE)
    public void compartirSoloConLaAgendaYDuracionesValidas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "co_ana", true), b = jugador(h, "co_beto", true), sin = jugador(h, "co_sin", false),
                otro = jugador(h, "co_otro", true);
        for (ServerPlayer j : new ServerPlayer[]{a, b, sin, otro}) limpio(j);
        LongSupplier reloj = Mapa.reloj;
        long[] ahora = {1_000_000L};
        Mapa.reloj = () -> ahora[0];
        try {
            comprobar(!compartir(a, a.getUUID(), 15), "se comparte con uno mismo");
            comprobar(!compartir(a, sin.getUUID(), 15), "se comparte con quien no lleva móvil (no sale en la agenda)");
            comprobar(!compartir(a, id("nadie"), 15), "se comparte con alguien que no existe");
            comprobar(!compartir(a, Ubicacion.TODOS, 15), "se comparte con «todos»");
            for (int m : new int[]{0, -1, 1, 10, 16, 45, 61, 120, Integer.MAX_VALUE})
                comprobar(!compartir(a, b.getUUID(), m), "se acepta compartir " + m + " minutos");
            comprobar(DatosMapa.de(a.server).de(a.getUUID()).isEmpty(), "ha quedado algo compartido");

            net.minecraft.core.BlockPos sitio = h.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
            a.setPos(sitio.getX() + 0.5, sitio.getY(), sitio.getZ() + 0.5);
            List<Envio> enviado = capturar(() -> comprobar(compartir(a, b.getUUID(), 15), "no se comparte con alguien de la agenda"));
            comprobar(de(enviado, b, "compartida").size() == 1, "a quien recibe no le llega el aviso");
            Recibida r = ultima(enviado, b);
            comprobar(r != null && r.hay() && r.directo() && r.x() == a.getBlockX() && r.z() == a.getBlockZ() && r.dim().equals(DIM),
                    "a quien recibe no le llega mi posición de verdad: " + r);
            comprobar(r.hasta() == ahora[0] + 15 * 60_000L, "no dura 15 minutos");
            comprobar(de(enviado, a, "mias").size() == 1, "a quien comparte no le llega su lista");
            comprobar(cuantos(enviado, otro) == 0 && cuantos(enviado, sin) == 0, "a otros les llega mi ubicación");
            // cambiar la duración (las tres de la lista valen): cuenta desde ahora
            for (int m : new int[]{30, 60, 15}) {
                comprobar(compartir(a, b.getUUID(), m), "no se puede cambiar a " + m + " minutos");
                comprobar(DatosMapa.de(a.server).compartida(a.getUUID(), b.getUUID()).hasta == ahora[0] + m * 60_000L, "no se cambia a " + m);
            }

            // quien está desconectado pero llevaba móvil también está en la agenda
            UUID fuera = id("co_fuera");
            DatosChats.de(a.server).recordar(fuera, "co_fuera", true);
            comprobar(compartir(a, fuera, 30), "no se comparte con alguien desconectado de la agenda");

            // tope de gente a la vez
            for (int i = 0; DatosMapa.de(a.server).de(a.getUUID()).size() < Ubicacion.MAX_COMPARTIDAS; i++) {
                UUID x = id("co_tope" + i);
                DatosChats.de(a.server).recordar(x, "co_tope" + i, true);
                comprobar(compartir(a, x, 15), "no se comparte con " + i);
            }
            UUID sobra = id("co_sobra");
            DatosChats.de(a.server).recordar(sobra, "co_sobra", true);
            comprobar(!compartir(a, sobra, 15), "se pasa del tope de gente con quien compartir");
            comprobar(compartir(a, b.getUUID(), 30), "con el tope lleno no se puede alargar una que ya existe");
        } finally {
            Mapa.reloj = reloj;
            for (ServerPlayer j : new ServerPlayer[]{a, b, sin, otro}) limpio(j);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compartirQuienRecibeQueCaducaYParar(GameTestHelper h) {
        ServerPlayer a = jugador(h, "rq_ana", true), b = jugador(h, "rq_beto", true), c = jugador(h, "rq_carla", true),
                otro = jugador(h, "rq_otro", true);
        for (ServerPlayer j : new ServerPlayer[]{a, b, c, otro}) limpio(j);
        MinecraftServer s = servidor(h);
        LongSupplier reloj = Mapa.reloj;
        long[] ahora = {5_000_000L};
        Mapa.reloj = () -> ahora[0];
        try {
            a.setPos(100.5, 70, 100.5);
            comprobar(compartir(a, b.getUUID(), 15) && compartir(a, c.getUUID(), 30), "no se puede compartir");

            // se mueve: a los que la reciben les llega la posición nueva (la del servidor); a nadie más
            a.setPos(250.5, 80, -30.5);
            ahora[0] += 3000;
            List<Envio> enviado = capturar(() -> Ubicacion.actualizar(s));
            Recibida rb = ultima(enviado, b), rc = ultima(enviado, c);
            comprobar(rb != null && rb.x() == 250 && rb.y() == 80 && rb.z() == -31 && rb.directo(), "a Beto no le llega la posición nueva: " + rb);
            comprobar(rc != null && rc.x() == 250, "a Carla no le llega la posición nueva");
            comprobar(cuantos(enviado, otro) == 0 && cuantos(enviado, a) == 0, "le llega a quien no la ha recibido");

            // sin moverse y con la misma hora, no se repite
            comprobar(capturar(() -> Ubicacion.actualizar(s)).isEmpty(), "se repite lo mismo sin haber cambiado nada");

            // a los 15 minutos caduca la de Beto (y solo esa)
            ahora[0] += 15 * 60_000L;
            enviado = capturar(() -> Ubicacion.actualizar(s));
            comprobar(de(enviado, b, "fin").size() == 1, "a Beto no se le dice que se acabó");
            comprobar(de(enviado, b, "ubicacion").isEmpty(), "a Beto le sigue llegando después de caducar");
            comprobar(de(enviado, a, "mias").size() == 1, "a quien compartía no se le dice que ha caducado");
            comprobar(DatosMapa.de(s).compartida(a.getUUID(), b.getUUID()) == null, "la de Beto no ha caducado");
            comprobar(DatosMapa.de(s).compartida(a.getUUID(), c.getUUID()) != null, "la de Carla ha caducado antes de tiempo");
            a.setPos(0.5, 70, 0.5);
            ahora[0] += 3000;
            enviado = capturar(() -> Ubicacion.actualizar(s));
            comprobar(cuantos(enviado, b) == 0, "a Beto le llega algo después de caducar");
            comprobar(ultima(enviado, c) != null, "a Carla deja de llegarle");

            // parar
            enviado = capturar(() -> parar(a, c.getUUID()));
            comprobar(de(enviado, c, "fin").size() == 1, "a Carla no se le dice que se ha parado");
            comprobar(DatosMapa.de(s).de(a.getUUID()).isEmpty(), "no se para");
            ahora[0] += 3000;
            comprobar(capturar(() -> Ubicacion.actualizar(s)).isEmpty(), "sigue llegando después de parar");
            comprobar(DatosMapa.de(s).posicion(a.getUUID()) == null, "se sigue recordando dónde estaba quien ya no comparte");

            // parar con todos a la vez; y otro no puede parar lo mío
            compartir(a, b.getUUID(), 15);
            compartir(a, c.getUUID(), 15);
            parar(b, a.getUUID());
            comprobar(DatosMapa.de(s).de(a.getUUID()).size() == 2, "otro para lo que comparto yo");
            enviado = capturar(() -> parar(a, Ubicacion.TODOS));
            comprobar(de(enviado, b, "fin").size() == 1 && de(enviado, c, "fin").size() == 1 && DatosMapa.de(s).de(a.getUUID()).isEmpty(),
                    "parar con todos no para con todos");

            // al entrar, quien recibe tiene lo que le comparten (y solo eso)
            compartir(a, b.getUUID(), 60);
            enviado = capturar(() -> Ubicacion.alEntrar(b));
            comprobar(ultima(enviado, b) != null && ultima(enviado, b).de().equals(a.getUUID()), "al entrar no le llega lo que le comparten");
            enviado = capturar(() -> Ubicacion.alEntrar(otro));
            comprobar(de(enviado, otro, "ubicacion").isEmpty(), "al entrar le llega lo que no le comparten");
        } finally {
            Mapa.reloj = reloj;
            for (ServerPlayer j : new ServerPlayer[]{a, b, c, otro}) limpio(j);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void compartirApagadoEnLaConfiguracion(GameTestHelper h) {
        ServerPlayer a = jugador(h, "cf_ana", true), b = jugador(h, "cf_beto", true);
        limpio(a);
        limpio(b);
        MinecraftServer s = servidor(h);
        try {
            comprobar(compartir(a, b.getUUID(), 15), "no se puede compartir con todo encendido");
            Config.SERVIDOR.fijar(Mapa.COMPARTIR, "false");
            comprobar(!compartir(a, b.getUUID(), 30), "se puede compartir con el compartir apagado");
            UUID fuera = id("cf_fuera");
            DatosChats.de(s).recordar(fuera, "cf_fuera", true);
            comprobar(!compartir(a, fuera, 15), "se puede compartir con otro con el compartir apagado");
            a.setPos(a.getX() + 40, a.getY(), a.getZ());
            List<Envio> enviado = capturar(() -> Ubicacion.actualizar(s));
            comprobar(de(enviado, b, "ubicacion").isEmpty(), "con el compartir apagado se sigue mandando la posición");
            comprobar(DatosMapa.de(s).de(a.getUUID()).isEmpty(), "con el compartir apagado sigue habiendo compartidas");
            enviado = capturar(() -> Mapa.alEntrar(b));
            comprobar(de(enviado, b, "ubicacion").isEmpty(), "con el compartir apagado al entrar llegan ubicaciones");
            FriendlyByteBuf lim = de(enviado, b, "limites").get(0).datos();
            lim.readVarInt();
            comprobar(!lim.readBoolean(), "los límites no dicen que el compartir está apagado");
        } finally {
            Config.SERVIDOR.fijar(Mapa.COMPARTIR, "true");
            limpio(a);
            limpio(b);
        }
        h.succeed();
    }


    // ================================================================== apagar, avisos y posiciones

    /**
     * Con el compartir o la app Mapa apagados (cambiado con el servidor en marcha), se terminan todas las compartidas:
     * a quien recibía le llega {@code fin}, a quien compartía su lista vacía, y se olvidan las últimas posiciones.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void apagarTerminaTodasLasCompartidas(GameTestHelper h) {
        ServerPlayer a = jugador(h, "ap_ana", true), b = jugador(h, "ap_beto", true), c = jugador(h, "ap_carla", true);
        for (ServerPlayer j : new ServerPlayer[]{a, b, c}) limpio(j);
        MinecraftServer s = servidor(h);
        try {
            for (String clave : new String[]{Mapa.COMPARTIR, "movil.mapa.activa"}) {
                comprobar(compartir(a, b.getUUID(), 30) && compartir(c, b.getUUID(), 15), "no se puede compartir con todo encendido (" + clave + ")");
                // alguien que ya no comparte pero del que quedó una posición (de un archivo viejo)
                DatosMapa.de(s).posicion(id("ap_suelto"), new DatosMapa.Posicion(1, 2, 3, DIM, 5L));
                comprobar(DatosMapa.de(s).posicion(a.getUUID()) != null, "no se apunta la posición de quien comparte");
                Config.SERVIDOR.fijar(clave, "false");
                List<Envio> enviado = capturar(() -> comprobar(Ubicacion.revisarApagado(s), "no se ve apagado: " + clave));
                comprobar(de(enviado, b, "fin").size() == 2, "a quien recibía no le llega «fin» de las dos (" + clave + ")");
                comprobar(de(enviado, a, "mias").size() == 1 && de(enviado, c, "mias").size() == 1, "a quien compartía no le llega su lista (" + clave + ")");
                comprobar(DatosMapa.de(s).todas().stream().noneMatch(x -> x.a.equals(b.getUUID())), "quedan compartidas con el compartir apagado (" + clave + ")");
                comprobar(DatosMapa.de(s).posicion(a.getUUID()) == null && DatosMapa.de(s).posicion(id("ap_suelto")) == null,
                        "quedan posiciones guardadas (" + clave + ")");
                // y nada más: ni otra vez, ni al entrar
                comprobar(capturar(() -> Ubicacion.actualizar(s)).stream().noneMatch(e -> e.para().equals(b.getUUID())), "se sigue mandando algo (" + clave + ")");
                comprobar(de(capturar(() -> Ubicacion.alEntrar(b)), b, "ubicacion").isEmpty(), "al entrar llegan ubicaciones (" + clave + ")");
                Config.SERVIDOR.fijar(clave, "true");
                comprobar(!Ubicacion.revisarApagado(s), "encendido otra vez y se ve apagado (" + clave + ")");
            }
        } finally {
            Config.SERVIDOR.fijar(Mapa.COMPARTIR, "true");
            Config.SERVIDOR.fijar("movil.mapa.activa", "true");
            for (ServerPlayer j : new ServerPlayer[]{a, b, c}) limpio(j);
        }
        h.succeed();
    }

    /** El aviso con cartel: solo al empezar (no al alargar), y como mucho uno por pareja cada 10 minutos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void avisoSoloAlEmpezarYNoMasDeUnoCadaDiezMinutos(GameTestHelper h) {
        ServerPlayer a = jugador(h, "av_ana", true), b = jugador(h, "av_beto", true), c = jugador(h, "av_carla", true);
        for (ServerPlayer j : new ServerPlayer[]{a, b, c}) limpio(j);
        LongSupplier reloj = Mapa.reloj;
        long[] ahora = {70_000_000L};
        Mapa.reloj = () -> ahora[0];
        try {
            List<Envio> e = capturar(() -> compartir(a, b.getUUID(), 15));
            comprobar(de(e, b, "compartida").size() == 1, "al empezar no hay aviso");
            e = capturar(() -> comprobar(compartir(a, b.getUUID(), 60), "no se alarga"));
            comprobar(de(e, b, "compartida").isEmpty(), "al alargarla avisa otra vez");
            comprobar(ultima(e, b) != null && ultima(e, b).hasta() == ahora[0] + 60 * 60_000L, "al alargarla no le llega la hora nueva");
            // parar y volver a empezar enseguida: llega la compartida, pero sin cartel
            parar(a, b.getUUID());
            ahora[0] += 60_000L;
            e = capturar(() -> comprobar(compartir(a, b.getUUID(), 15), "no se vuelve a compartir"));
            comprobar(de(e, b, "compartida").isEmpty(), "parar y volver a empezar avisa antes de 10 minutos");
            comprobar(ultima(e, b) != null, "sin cartel no llega la ubicación");
            // otra pareja tiene su propio aviso
            e = capturar(() -> compartir(a, c.getUUID(), 15));
            comprobar(de(e, c, "compartida").size() == 1, "otra pareja se queda sin aviso");
            // pasados 10 minutos, otra vez
            parar(a, b.getUUID());
            ahora[0] += Ubicacion.MS_ENTRE_AVISOS;
            e = capturar(() -> compartir(a, b.getUUID(), 30));
            comprobar(de(e, b, "compartida").size() == 1, "pasados 10 minutos no avisa");
        } finally {
            Mapa.reloj = reloj;
            for (ServerPlayer j : new ServerPlayer[]{a, b, c}) limpio(j);
        }
        h.succeed();
    }

    /** Quien está en vanish comparte (o para) su ubicación: le llega igual, pero sin cartel ni sonido a quien no puede verle. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishCompartirSinCartel(GameTestHelper h) {
        ServerPlayer admin = jugador(h, "vc_admin", true), r = jugador(h, "vc_receptor", true), otroAdmin = jugador(h, "vc_otro_admin", true);
        for (ServerPlayer j : new ServerPlayer[]{admin, r, otroAdmin}) limpio(j);
        java.util.function.BiPredicate<ServerPlayer, UUID> antes = Agenda.verConectado;
        Agenda.verConectado = antes.and((para, quien) -> !quien.equals(admin.getUUID()) || para.getUUID().equals(otroAdmin.getUUID()));
        try {
            List<Envio> e = capturar(() -> {
                comprobar(compartir(admin, r.getUUID(), 30), "en vanish no se puede compartir");
                comprobar(compartir(admin, otroAdmin.getUUID(), 30), "en vanish no se puede compartir con otro admin");
            });
            comprobar(de(e, r, "compartida").isEmpty(), "a quien no puede ver al admin le sale el cartel");
            comprobar(ultima(e, r) != null, "a quien no puede ver al admin no le llega la compartida");
            comprobar(de(e, otroAdmin, "compartida").size() == 1, "a quien sí le ve no le sale el cartel");
            e = capturar(() -> parar(admin, Ubicacion.TODOS));
            comprobar(de(e, r, "fin").size() == 1 && de(e, r, "compartida").isEmpty(), "al parar no llega «fin» o llega un cartel");
        } finally {
            Agenda.verConectado = antes;
            for (ServerPlayer j : new ServerPlayer[]{admin, r, otroAdmin}) limpio(j);
        }
        h.succeed();
    }

    /** Quien está quieto no hace que se escriba el archivo cada pocos segundos: solo al moverse, o una vez por minuto. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void posicionSoloMarcaCambiosAlMoverse(GameTestHelper h) {
        DatosMapa d = DatosMapa.cargar(new CompoundTag());
        UUID u = id("pos_quieto");
        d.posicion(u, new DatosMapa.Posicion(10, 64, 10, DIM, 1_000L));
        comprobar(d.isDirty(), "la primera posición no se apunta");
        d.setDirty(false);
        d.posicion(u, new DatosMapa.Posicion(10, 64, 10, DIM, 4_000L));
        comprobar(!d.isDirty(), "quieto, se marca para escribir a los 3 segundos");
        d.posicion(u, new DatosMapa.Posicion(10, 64, 10, DIM, 59_000L));
        comprobar(!d.isDirty() && d.posicion(u).cuando() == 1_000L, "quieto, se marca antes del minuto");
        d.posicion(u, new DatosMapa.Posicion(10, 64, 10, DIM, 61_000L));
        comprobar(d.isDirty() && d.posicion(u).cuando() == 61_000L, "quieto, no se pone al día la hora al minuto");
        d.setDirty(false);
        d.posicion(u, new DatosMapa.Posicion(11, 64, 10, DIM, 62_000L));
        comprobar(d.isDirty() && d.posicion(u).x() == 11, "al moverse no se apunta");
        d.setDirty(false);
        d.posicion(u, new DatosMapa.Posicion(11, 64, 10, "minecraft:the_nether", 63_000L));
        comprobar(d.isDirty(), "al cambiar de dimensión no se apunta");
        h.succeed();
    }

    // ================================================================== vanish

    /**
     * Lo que le llega a quien recibe la ubicación de alguien que se desconecta y de alguien que entra en vanish es lo
     * mismo, byte a byte: la última posición de antes, sin «en directo», y después nada. Quien sí puede ver al admin la
     * sigue recibiendo en directo.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishIgualQueDesconectado(GameTestHelper h) {
        ServerPlayer admin = jugador(h, "va_admin", true), r = jugador(h, "va_receptor", true), otroAdmin = jugador(h, "va_otro_admin", true);
        for (ServerPlayer j : new ServerPlayer[]{admin, r, otroAdmin}) limpio(j);
        MinecraftServer s = servidor(h);

        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida;
        Vanish.Listado listado = Vanish.salidaListado;
        Consumer<ServerPlayer> tab = Etiquetas.salidaTab;
        Set<ServerPlayer> ops = Set.of(admin, otroAdmin);
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> {};
        Vanish.salidaListado = (aQuien, de, visible) -> {};
        Etiquetas.salidaTab = j -> {};
        LongSupplier reloj = Mapa.reloj;
        long[] ahora = {9_000_000L};
        Mapa.reloj = () -> ahora[0];
        try {
            List<List<String>> visto = new ArrayList<>();
            Recibida[] ultimaVista = new Recibida[2];
            for (int vez = 0; vez < 2; vez++) {
                boolean vanish = vez == 1;
                // siempre igual: misma hora, mismos sitios
                ahora[0] = 9_000_000L;
                Agenda.revisar(admin);
                admin.setPos(10.5, 70, 10.5);
                comprobar(compartir(admin, r.getUUID(), 30), "no se puede compartir");
                if (vanish) comprobar(compartir(admin, otroAdmin.getUUID(), 30), "no se puede compartir con el otro admin");
                ahora[0] += 3000;
                Ubicacion.actualizar(s);
                admin.setPos(20.5, 71, 20.5);
                ahora[0] += 3000;
                Ubicacion.actualizar(s);

                // se va (o entra en vanish) y sigue moviéndose
                if (vanish) comprobar(Vanish.poner(admin, true) && Vanish.esta(admin), "el admin no entra en vanish");
                else Agenda.sale(admin);
                admin.setPos(500.5, 90, -500.5);
                ahora[0] += 3000;
                List<String> todo = new ArrayList<>();
                List<Envio> primero = capturar(() -> Ubicacion.actualizar(s));
                todo.addAll(tal(primero, r));
                ultimaVista[vez] = ultima(primero, r);
                if (vanish) {
                    Recibida suya = ultima(primero, otroAdmin);
                    comprobar(suya != null && suya.directo() && suya.x() == 500, "el otro admin no sigue viendo en directo al que está en vanish: " + suya);
                }
                admin.setPos(600.5, 90, -600.5);
                ahora[0] += 3000;
                List<Envio> despues = capturar(() -> Ubicacion.actualizar(s));
                todo.add("--");
                todo.addAll(tal(despues, r));
                todo.add("--");
                todo.addAll(tal(capturar(() -> Ubicacion.alEntrar(r)), r));
                todo.add("--");
                todo.addAll(tal(capturar(() -> Mapa.alEntrar(r)), r));
                visto.add(todo);

                if (vanish) Vanish.poner(admin, false);
                Agenda.revisar(admin);
                Ubicacion.parar(admin, Ubicacion.TODOS);
            }
            Recibida u = ultimaVista[0];
            comprobar(u != null && u.hay() && !u.directo() && u.x() == 20 && u.y() == 71 && u.z() == 20,
                    "al desconectarse no queda la última posición conocida: " + u);
            comprobar(ultimaVista[1] != null && !ultimaVista[1].directo() && ultimaVista[1].x() == 20,
                    "al entrar en vanish se ve algo distinto de la última posición de antes: " + ultimaVista[1]);
            comprobar(visto.get(0).equals(visto.get(1)),
                    "lo que recibe quien no puede verle no es igual con vanish que desconectado:\n" + visto.get(0) + "\n" + visto.get(1));
        } finally {
            Vanish.poner(admin, false);
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            Vanish.salidaListado = listado;
            Etiquetas.salidaTab = tab;
            Mapa.reloj = reloj;
            Agenda.revisar(admin);
            for (ServerPlayer j : new ServerPlayer[]{admin, r, otroAdmin}) limpio(j);
        }
        h.succeed();
    }

    // ================================================================== archivo

    /** Lo que no se entiende (de una versión más nueva) vuelve al archivo tal cual; lo que se entiende, también. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosVanYVuelvenConservandoLoDesconocido(GameTestHelper h) {
        UUID ana = id("dat_ana"), beto = id("dat_beto");
        CompoundTag raiz = new CompoundTag();
        raiz.putInt("version", 7);
        raiz.putString("del_futuro", "hola");

        CompoundTag puntos = new CompoundTag();
        CompoundTag suyos = new CompoundTag();
        suyos.putLong("siguiente", 4);
        suyos.putString("extra_jugador", "x");
        ListTag lista = new ListTag();
        CompoundTag p = new CompoundTag();
        p.putLong("n", 2);
        p.putString("nombre", "Casa");
        p.putInt("color", 5);
        p.putInt("x", 1);
        p.putInt("y", 2);
        p.putInt("z", 3);
        p.putString("dim", DIM);
        p.putString("icono", "estrella");
        lista.add(p);
        CompoundTag roto = new CompoundTag();
        roto.putString("nombre", "sin número");
        lista.add(roto);
        suyos.put("lista", lista);
        puntos.put(ana.toString(), suyos);
        puntos.putString("no_es_un_jugador", "z");
        raiz.put("puntos", puntos);

        ListTag compartidas = new ListTag();
        CompoundTag c = new CompoundTag();
        c.putUUID("de", ana);
        c.putUUID("a", beto);
        c.putLong("hasta", 123456L);
        c.putBoolean("silencio", true);
        compartidas.add(c);
        CompoundTag mala = new CompoundTag();
        mala.putString("que", "es esto");
        compartidas.add(mala);
        raiz.put("compartidas", compartidas);

        CompoundTag posiciones = new CompoundTag();
        CompoundTag pos = new CompoundTag();
        pos.putInt("x", 7);
        pos.putInt("y", 8);
        pos.putInt("z", 9);
        pos.putString("dim", DIM);
        pos.putLong("cuando", 55L);
        pos.putFloat("giro", 1.5F);
        posiciones.put(ana.toString(), pos);
        raiz.put("posiciones", posiciones);

        DatosMapa d = DatosMapa.cargar(raiz.copy());
        Punto leido = d.puntos(ana).lista.get(2L).punto;
        comprobar(leido.nombre().equals("Casa") && leido.color() == 5 && leido.z() == 3, "el punto no se lee bien: " + leido);
        comprobar(d.puntos(ana).siguiente == 4, "el siguiente número no se lee");
        comprobar(d.compartida(ana, beto) != null && d.compartida(ana, beto).hasta == 123456L, "la compartida no se lee");
        comprobar(d.posicion(ana) != null && d.posicion(ana).x() == 7, "la última posición no se lee");
        // un punto nuevo no pisa números
        comprobar(d.nuevoPunto(ana, "Nuevo", 0, 0, 0, 0, DIM).n() == 4, "un punto nuevo repite número");

        CompoundTag vuelta = d.save(new CompoundTag());
        comprobar(vuelta.getInt("version") == 7, "se pierde la versión más nueva");
        comprobar(vuelta.getString("del_futuro").equals("hola"), "se pierde lo desconocido de la raíz");
        CompoundTag vp = vuelta.getCompound("puntos");
        comprobar(vp.getString("no_es_un_jugador").equals("z"), "se pierde lo que no es de un jugador");
        CompoundTag va = vp.getCompound(ana.toString());
        comprobar(va.getString("extra_jugador").equals("x"), "se pierde lo desconocido de un jugador");
        ListTag vl = va.getList("lista", 10);
        comprobar(vl.size() == 3, "se pierden puntos (los ilegibles también vuelven): " + vl.size());
        boolean conIcono = false, conRoto = false;
        for (int i = 0; i < vl.size(); i++) {
            conIcono |= vl.getCompound(i).getString("icono").equals("estrella");
            conRoto |= vl.getCompound(i).getString("nombre").equals("sin número");
        }
        comprobar(conIcono, "se pierde lo desconocido de un punto");
        comprobar(conRoto, "se pierde un punto que no se entiende");
        ListTag vc = vuelta.getList("compartidas", 10);
        comprobar(vc.size() == 2, "se pierden compartidas");
        boolean silencio = false, que = false;
        for (int i = 0; i < vc.size(); i++) {
            silencio |= vc.getCompound(i).getBoolean("silencio");
            que |= vc.getCompound(i).getString("que").equals("es esto");
        }
        comprobar(silencio && que, "se pierde lo desconocido de las compartidas");
        comprobar(vuelta.getCompound("posiciones").getCompound(ana.toString()).getFloat("giro") == 1.5F, "se pierde lo desconocido de una posición");

        // y otra vuelta más da lo mismo
        CompoundTag otra = DatosMapa.cargar(vuelta.copy()).save(new CompoundTag());
        comprobar(otra.equals(vuelta), "dos vueltas no dan lo mismo");
        h.succeed();
    }
}
