package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Vanish;
import com.nova3.banco.Banco;
import com.nova3.banco.Cajero;
import com.nova3.banco.DatosBanco;
import com.nova3.banco.Dinero;
import com.nova3.banco.Movimiento;
import com.nova3.banco.Resultado;
import com.nova3.config.Config;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.datos.ArchivoSeguro;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * El banco, en el servidor: el cajero, el Bizum, el historial y los datos guardados. Sobre todo, lo que no puede
 * pasar: que se cree, se duplique o se pierda dinero, que el cajero funcione sin estar delante, o que el banco delate
 * a un admin en vanish. Las acciones se piden como las pediría un cliente ({@link Cajero#despachar},
 * {@link MovilRed#despachar}) y se mira lo que el servidor manda de vuelta.
 */
public class BancoPruebas implements FabricGameTest {

    /** Dónde queda el cajero dentro de la zona de la prueba. */
    private static final BlockPos SITIO = new BlockPos(1, 2, 1);

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static UUID id(String nombre) {
        return UUID.nameUUIDFromBytes(("banco_" + nombre).getBytes());
    }

    /** Un jugador de mentira distinto para cada prueba, con el inventario vacío (o solo con un móvil, en la última casilla). */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(id(nombre), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(35, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        return j;
    }

    private static MinecraftServer servidor(GameTestHelper h) {
        return h.getLevel().getServer();
    }

    private static long saldo(ServerPlayer j) {
        return Banco.saldo(j.server, j.getUUID());
    }

    /** Deja el saldo de ese jugador en esa cantidad (con un ajuste, como haría un admin). */
    private static void conSaldo(ServerPlayer j, long cuanto) {
        long cambio = cuanto - saldo(j);
        if (cambio != 0) comprobar(Banco.mover(j.server, j.getUUID(), cambio, "prueba"), "no se puede preparar el saldo");
    }

    private static int cuantos(ServerPlayer j, Item que) {
        int n = 0;
        for (ItemStack s : j.getInventory().items)
            if (s.is(que)) n += s.getCount();
        return n;
    }

    private static int casillasCon(ServerPlayer j, Item que) {
        int n = 0;
        for (ItemStack s : j.getInventory().items)
            if (s.is(que)) n++;
        return n;
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    // ---- el cajero ----

    /** Pone un cajero y deja a esos jugadores delante de él, a dos bloques. @return dónde está, en el mundo */
    private static BlockPos cajero(GameTestHelper h, ServerPlayer... delante) {
        h.setBlock(SITIO.below(), Blocks.STONE);
        h.setBlock(SITIO, Cajero.BLOQUE);
        BlockPos pos = h.absolutePos(SITIO);
        for (ServerPlayer j : delante) acercar(j, pos);
        return pos;
    }

    private static void acercar(ServerPlayer j, BlockPos pos) {
        j.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 2.5D);
    }

    /** Lo que el cajero contesta a una operación. */
    private record Respuesta(Resultado resultado, long pedido, long hecho, long saldo) {}

    /** Algo que el cajero ha mandado a un jugador. */
    private record EnvioCajero(UUID para, String tipo, FriendlyByteBuf datos) {}

    private static List<EnvioCajero> capturarCajero(Runnable que) {
        List<EnvioCajero> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = Cajero.salida;
        Cajero.salida = (quien, b) -> enviado.add(new EnvioCajero(quien.getUUID(), b.readUtf(), b));
        try {
            que.run();
        } finally {
            Cajero.salida = antes;
        }
        return enviado;
    }

    /** Pide algo en el cajero como lo pediría un cliente y devuelve lo que contesta el servidor. */
    private static Respuesta pedir(ServerPlayer j, String accion, BlockPos pos, Long cuanto) {
        boolean[] atendida = new boolean[1];
        // las pruebas hacen muchas operaciones seguidas: el tope por segundo tiene su propia prueba
        Cajero.reiniciarTopes();
        List<EnvioCajero> enviado = capturarCajero(() -> atendida[0] = Cajero.despachar(j, accion, buf(b -> {
            b.writeBlockPos(pos);
            if (cuanto != null) b.writeVarLong(cuanto);
        })));
        comprobar(atendida[0], "el cajero no atiende «" + accion + "»");
        for (int i = enviado.size() - 1; i >= 0; i--) {
            EnvioCajero e = enviado.get(i);
            if (!e.para().equals(j.getUUID()) || !e.tipo().equals("resultado")) continue;
            FriendlyByteBuf b = e.datos();
            return new Respuesta(Resultado.deNumero(b.readVarInt()), b.readVarLong(), b.readVarLong(), b.readVarLong());
        }
        throw new GameTestAssertException("el cajero no contesta a «" + accion + "»");
    }

    private static Respuesta ingresar(ServerPlayer j, BlockPos pos, long cuanto) {
        return pedir(j, "ingresar", pos, cuanto);
    }

    private static Respuesta retirar(ServerPlayer j, BlockPos pos, long cuanto) {
        return pedir(j, "retirar", pos, cuanto);
    }

    /** Las esmeraldas (sueltas o en bloque) que hay tiradas cerca de ese sitio. */
    private static int tiradas(GameTestHelper h, BlockPos pos) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(6.0D),
                e -> e.getItem().is(Items.EMERALD) || e.getItem().is(Items.EMERALD_BLOCK)).size();
    }

    // ---- el móvil ----

    /** Algo que el servidor ha mandado al móvil de un jugador. */
    private record Envio(UUID para, String app, String tipo, FriendlyByteBuf datos, int bytes) {
        boolean es(ServerPlayer j, String queTipo) {
            return para.equals(j.getUUID()) && app.equals("banco") && tipo.equals(queTipo);
        }
    }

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

    private static FriendlyByteBuf ultimo(List<Envio> enviado, ServerPlayer j, String tipo) {
        for (int i = enviado.size() - 1; i >= 0; i--)
            if (enviado.get(i).es(j, tipo)) return enviado.get(i).datos();
        return null;
    }

    private static FriendlyByteBuf bizumBuf(UUID a, long n, String concepto) {
        return buf(b -> {
            b.writeUUID(a);
            b.writeVarLong(n);
            b.writeUtf(concepto);
        });
    }

    /** Pide un Bizum como lo pediría un cliente y devuelve lo que contesta el servidor. */
    private static Resultado bizum(ServerPlayer de, UUID a, long n, String concepto) {
        Banco.reiniciarTopes();
        List<Envio> enviado = capturar(() -> MovilRed.despachar(de, "banco", "bizum", bizumBuf(a, n, concepto)));
        FriendlyByteBuf r = ultimo(enviado, de, "resultado");
        comprobar(r != null, "el banco no contesta al Bizum");
        return Resultado.deNumero(r.readVarInt());
    }

    /** Lo que el servidor le cuenta a un jugador de su cuenta. */
    private record Estado(long saldo, int maxBizum, long quedaHoy, int maxConcepto, int sinVer) {
        static Estado leer(FriendlyByteBuf b) {
            return new Estado(b.readVarLong(), b.readVarInt(), b.readVarLong(), b.readVarInt(), b.readVarInt());
        }
    }

    private static Estado estado(ServerPlayer j) {
        List<Envio> enviado = capturar(() -> MovilRed.despachar(j, "banco", "estado", buf(b -> {})));
        FriendlyByteBuf b = ultimo(enviado, j, "estado");
        comprobar(b != null, "al pedir el estado no llega nada");
        return Estado.leer(b);
    }

    private static Movimiento ultimoMovimiento(ServerPlayer j) {
        List<Movimiento> l = Banco.historial(j.server, j.getUUID(), Long.MAX_VALUE, 1);
        return l.isEmpty() ? null : l.get(0);
    }

    // ================================================================== el cajero: ingresar

    /** Ingresar quita del inventario exactamente lo que suma al saldo, con bloques, con sueltas y con cambio. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ingresarQuitaExactamenteLoQueSuma(GameTestHelper h) {
        ServerPlayer j = jugador(h, "ing_ana", false);
        BlockPos pos = cajero(h, j);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 20));
        j.getInventory().setItem(1, new ItemStack(Items.EMERALD_BLOCK, 3));
        j.getInventory().setItem(2, new ItemStack(Items.DIAMOND, 5));
        long total = Dinero.enInventario(j);
        comprobar(total == 47, "20 esmeraldas y 3 bloques deberían valer 47 y valen " + total);

        Respuesta r = ingresar(j, pos, 12);
        comprobar(r.resultado() == Resultado.HECHO && r.hecho() == 12 && r.saldo() == 12 && saldo(j) == 12, "no ingresa 12: " + r);
        comprobar(Dinero.enInventario(j) == 35, "tras ingresar 12 debería llevar 35 y lleva " + Dinero.enInventario(j));
        comprobar(cuantos(j, Items.EMERALD_BLOCK) == 2 && cuantos(j, Items.EMERALD) == 17, "no gasta un bloque y tres sueltas");

        // 26 = dos bloques y 8 sueltas
        r = ingresar(j, pos, 26);
        comprobar(r.resultado() == Resultado.HECHO && saldo(j) == 38 && Dinero.enInventario(j) == 9, "no ingresa 26: " + r);
        comprobar(cuantos(j, Items.EMERALD_BLOCK) == 0 && cuantos(j, Items.EMERALD) == 9, "quedan mal las esmeraldas");
        comprobar(cuantos(j, Items.DIAMOND) == 5, "el cajero toca lo que no es dinero");

        // con solo bloques, ingresar 5 rompe un bloque y devuelve 4 esmeraldas de cambio
        j.getInventory().clearContent();
        j.getInventory().setItem(4, new ItemStack(Items.EMERALD_BLOCK, 2));
        r = ingresar(j, pos, 5);
        comprobar(r.resultado() == Resultado.HECHO && saldo(j) == 43, "no ingresa 5 de un bloque: " + r);
        comprobar(cuantos(j, Items.EMERALD_BLOCK) == 1 && cuantos(j, Items.EMERALD) == 4, "el cambio no es un bloque y cuatro esmeraldas");
        comprobar(Dinero.enInventario(j) + saldo(j) == 18 + 38, "se ha creado o perdido dinero con el cambio");

        Movimiento m = ultimoMovimiento(j);
        comprobar(m != null && m.tipo().equals(Movimiento.INGRESO) && m.cantidad() == 5 && m.saldo() == 43, "el ingreso no queda en el historial: " + m);
        comprobar(tiradas(h, pos) == 0, "hay esmeraldas por el suelo");
        h.succeed();
    }

    /** Si el cambio no cabe en el inventario, no se ingresa nada y todo queda como estaba. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ingresarSinSitioParaElCambioNoHaceNada(GameTestHelper h) {
        ServerPlayer j = jugador(h, "cambio_ana", false);
        BlockPos pos = cajero(h, j);
        for (int i = 0; i < 36; i++) j.getInventory().setItem(i, new ItemStack(Items.EMERALD_BLOCK, 64));
        long antes = Dinero.enInventario(j);
        Respuesta r = ingresar(j, pos, 5);
        comprobar(r.resultado() == Resultado.SIN_HUECO && r.hecho() == 0, "debería decir que no cabe el cambio: " + r);
        comprobar(saldo(j) == 0 && Dinero.enInventario(j) == antes && cuantos(j, Items.EMERALD) == 0, "ha tocado algo sin poder dar el cambio");
        // un bloque entero sí se puede
        r = ingresar(j, pos, 9);
        comprobar(r.resultado() == Resultado.HECHO && saldo(j) == 9 && Dinero.enInventario(j) == antes - 9, "no ingresa un bloque entero: " + r);
        comprobar(tiradas(h, pos) == 0, "hay esmeraldas por el suelo");
        h.succeed();
    }

    /** Importes que no valen: cero, negativos, más de lo que se lleva, enormes. Nada cambia. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ingresarImportesRaros(GameTestHelper h) {
        ServerPlayer j = jugador(h, "raro_ana", false);
        BlockPos pos = cajero(h, j);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 10));
        ItemStack especial = new ItemStack(Items.EMERALD, 7);
        especial.setHoverName(Component.literal("La de la suerte"));
        j.getInventory().setItem(1, especial);
        comprobar(Dinero.enInventario(j) == 10, "una esmeralda con nombre cuenta como dinero");

        for (long malo : new long[]{0, -1, -10, Long.MIN_VALUE}) {
            Respuesta r = ingresar(j, pos, malo);
            comprobar(r.resultado() == Resultado.IMPORTE && r.hecho() == 0, "acepta ingresar " + malo + ": " + r);
        }
        for (long malo : new long[]{11, 17, 1000, Long.MAX_VALUE}) {
            Respuesta r = ingresar(j, pos, malo);
            comprobar(r.resultado() == Resultado.SIN_EFECTIVO && r.hecho() == 0, "acepta ingresar " + malo + " llevando 10: " + r);
        }
        comprobar(saldo(j) == 0 && cuantos(j, Items.EMERALD) == 17, "un importe que no vale ha movido algo");

        // «ingresar todo» se lleva lo que es dinero y deja lo demás
        Respuesta r = pedir(j, "ingresar_todo", pos, null);
        comprobar(r.resultado() == Resultado.HECHO && r.hecho() == 10 && saldo(j) == 10, "ingresar todo no ingresa 10: " + r);
        comprobar(cuantos(j, Items.EMERALD) == 7, "ingresar todo se lleva la esmeralda con nombre");
        r = pedir(j, "ingresar_todo", pos, null);
        comprobar(r.resultado() == Resultado.SIN_EFECTIVO && saldo(j) == 10, "ingresar todo sin nada que ingresar: " + r);

        // la misma petición dos veces seguidas no ingresa dos veces
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 10));
        comprobar(ingresar(j, pos, 10).resultado() == Resultado.HECHO, "no ingresa 10");
        comprobar(ingresar(j, pos, 10).resultado() == Resultado.SIN_EFECTIVO && saldo(j) == 20, "la misma petición repetida ingresa dos veces");
        h.succeed();
    }

    /** Una cuenta no pasa del máximo: lo que no cabe en ella no se ingresa (y no se pierde). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ingresarNoPasaDelMaximo(GameTestHelper h) {
        ServerPlayer j = jugador(h, "max_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, Banco.SALDO_MAXIMO - 5);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 10));
        Respuesta r = ingresar(j, pos, 10);
        comprobar(r.resultado() == Resultado.LLENO && saldo(j) == Banco.SALDO_MAXIMO - 5 && cuantos(j, Items.EMERALD) == 10, "ingresa por encima del máximo: " + r);
        r = pedir(j, "ingresar_todo", pos, null);
        comprobar(r.resultado() == Resultado.HECHO && r.hecho() == 5 && saldo(j) == Banco.SALDO_MAXIMO && cuantos(j, Items.EMERALD) == 5,
                "ingresar todo no se queda en lo que cabe: " + r);
        conSaldo(j, 0);
        h.succeed();
    }

    // ================================================================== el cajero: retirar

    /** Retirar da los menos objetos posibles: bloques y, lo que no llega a bloque, sueltas. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void retirarDaElMinimoDeObjetos(GameTestHelper h) {
        ServerPlayer j = jugador(h, "ret_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 1000);
        Respuesta r = retirar(j, pos, 29);
        comprobar(r.resultado() == Resultado.HECHO && r.hecho() == 29 && r.saldo() == 971 && saldo(j) == 971, "no retira 29: " + r);
        comprobar(cuantos(j, Items.EMERALD_BLOCK) == 3 && cuantos(j, Items.EMERALD) == 2, "29 no sale como 3 bloques y 2 esmeraldas");
        comprobar(casillasCon(j, Items.EMERALD_BLOCK) == 1 && casillasCon(j, Items.EMERALD) == 1, "no lo junta en dos montones");

        // lo siguiente se apila con lo que ya lleva
        r = retirar(j, pos, 8);
        comprobar(r.resultado() == Resultado.HECHO && cuantos(j, Items.EMERALD) == 10 && casillasCon(j, Items.EMERALD) == 1, "no apila las esmeraldas: " + r);
        Movimiento m = ultimoMovimiento(j);
        comprobar(m != null && m.tipo().equals(Movimiento.RETIRADA) && m.cantidad() == -8 && m.saldo() == 963, "la retirada no queda en el historial: " + m);

        r = pedir(j, "retirar_todo", pos, null);
        comprobar(r.resultado() == Resultado.HECHO && r.hecho() == 963 && saldo(j) == 0, "retirar todo no lo retira todo: " + r);
        comprobar(Dinero.enInventario(j) == 1000, "lo retirado no suma lo que había: " + Dinero.enInventario(j));
        r = pedir(j, "retirar_todo", pos, null);
        comprobar(r.resultado() == Resultado.SIN_SALDO && Dinero.enInventario(j) == 1000, "retirar todo sin saldo da algo: " + r);
        comprobar(tiradas(h, pos) == 0, "hay esmeraldas por el suelo");
        h.succeed();
    }

    /** Si no cabe todo, se da lo que cabe y el resto se queda en el saldo. Nada va al suelo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void retirarSoloLoQueCabe(GameTestHelper h) {
        ServerPlayer j = jugador(h, "cabe_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 5000);

        // lleno del todo: no se retira nada
        for (int i = 0; i < 36; i++) j.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        Respuesta r = retirar(j, pos, 100);
        comprobar(r.resultado() == Resultado.SIN_HUECO && r.hecho() == 0 && saldo(j) == 5000, "retira con el inventario lleno: " + r);

        // solo queda sitio en un montón de esmeraldas empezado: caben 4
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 60));
        r = retirar(j, pos, 100);
        comprobar(r.resultado() == Resultado.PARCIAL && r.hecho() == 4 && r.pedido() == 100 && saldo(j) == 4996, "no retira justo lo que cabe: " + r);
        comprobar(cuantos(j, Items.EMERALD) == 64, "no completa el montón de esmeraldas");
        Movimiento m = ultimoMovimiento(j);
        comprobar(m != null && m.cantidad() == -4 && m.saldo() == 4996, "el historial no apunta lo retirado de verdad: " + m);

        // una sola casilla libre: cabe un montón de bloques y nada más
        j.getInventory().setItem(0, ItemStack.EMPTY);
        r = retirar(j, pos, 64 * 9 + 5);
        comprobar(r.resultado() == Resultado.PARCIAL && r.hecho() == 64 * 9 && saldo(j) == 4996 - 576, "no se queda en un montón de bloques: " + r);
        comprobar(cuantos(j, Items.EMERALD_BLOCK) == 64 && cuantos(j, Items.EMERALD) == 0, "no da 64 bloques");
        comprobar(cuantos(j, Items.STONE) == 35 * 64, "ha quitado cosas del inventario para hacer sitio");
        comprobar(tiradas(h, pos) == 0, "lo que no cabía ha ido al suelo");
        comprobar(saldo(j) + Dinero.enInventario(j) == 4996, "se ha creado o perdido dinero");
        conSaldo(j, 0);
        h.succeed();
    }

    /** Importes que no valen al retirar: cero, negativos, más de lo que hay. Nada cambia. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void retirarImportesRaros(GameTestHelper h) {
        ServerPlayer j = jugador(h, "retraro_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 50);
        for (long malo : new long[]{0, -1, -50, Long.MIN_VALUE}) {
            Respuesta r = retirar(j, pos, malo);
            comprobar(r.resultado() == Resultado.IMPORTE && r.hecho() == 0, "acepta retirar " + malo + ": " + r);
        }
        for (long malo : new long[]{51, 5000, Long.MAX_VALUE}) {
            Respuesta r = retirar(j, pos, malo);
            comprobar(r.resultado() == Resultado.SIN_SALDO && r.hecho() == 0, "acepta retirar " + malo + " teniendo 50: " + r);
        }
        comprobar(saldo(j) == 50 && Dinero.enInventario(j) == 0, "un importe que no vale ha movido algo");
        // dos veces lo mismo: la segunda ya no hay saldo
        comprobar(retirar(j, pos, 50).resultado() == Resultado.HECHO, "no retira 50");
        comprobar(retirar(j, pos, 50).resultado() == Resultado.SIN_SALDO && Dinero.enInventario(j) == 50 && saldo(j) == 0, "la misma petición repetida da dinero dos veces");
        h.succeed();
    }

    // ================================================================== el cajero: estar delante

    /** El cajero solo funciona delante de él, y se comprueba en cada acción: lejos, sin bloque o apagado, nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroSoloDelante(GameTestHelper h) {
        ServerPlayer j = jugador(h, "lejos_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 100);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 30));
        comprobar(Cajero.delante(j, pos), "a dos bloques no está delante");
        comprobar(ingresar(j, pos, 10).resultado() == Resultado.HECHO && saldo(j) == 110, "delante del cajero no funciona");

        // se aleja con la pantalla «abierta» (el cliente puede seguir mandando lo que quiera)
        j.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 30.5D);
        for (String accion : new String[]{"ingresar", "retirar"}) {
            Respuesta r = pedir(j, accion, pos, 5L);
            comprobar(r.resultado() == Resultado.LEJOS && r.hecho() == 0, "lejos del cajero se puede " + accion + ": " + r);
        }
        for (String accion : new String[]{"ingresar_todo", "retirar_todo"}) {
            Respuesta r = pedir(j, accion, pos, null);
            comprobar(r.resultado() == Resultado.LEJOS && r.hecho() == 0, "lejos del cajero se puede " + accion + ": " + r);
        }
        comprobar(saldo(j) == 110 && cuantos(j, Items.EMERALD) == 20, "lejos del cajero se ha movido dinero");
        // justo fuera del alcance tampoco; justo dentro, sí
        j.setPos(pos.getX() + 0.5D, pos.getY() - 1.12D, pos.getZ() + 0.5D + Cajero.ALCANCE + 0.2D);
        comprobar(!Cajero.delante(j, pos), "un poco más allá del alcance sigue valiendo");
        j.setPos(pos.getX() + 0.5D, pos.getY() - 1.12D, pos.getZ() + 0.5D + Cajero.ALCANCE - 0.2D);
        comprobar(Cajero.delante(j, pos), "justo dentro del alcance no vale");

        // delante de un sitio donde no hay cajero
        acercar(j, pos);
        comprobar(retirar(j, pos.above(3), 5).resultado() == Resultado.LEJOS, "funciona un cajero que no existe");
        comprobar(retirar(j, pos.below(), 5).resultado() == Resultado.LEJOS, "un bloque de piedra hace de cajero");

        // los cajeros apagados en la configuración
        Config.SERVIDOR.fijar("banco.cajero.activo", "false");
        try {
            comprobar(retirar(j, pos, 5).resultado() == Resultado.LEJOS, "funciona con los cajeros apagados");
            comprobar(capturarCajero(() -> usar(h, j)).isEmpty(), "se abre la pantalla con los cajeros apagados");
        } finally {
            Config.SERVIDOR.fijar("banco.cajero.activo", "true");
        }

        // rompen el cajero mientras lo tenía abierto
        h.setBlock(SITIO, Blocks.AIR);
        comprobar(retirar(j, pos, 5).resultado() == Resultado.LEJOS && pedir(j, "retirar_todo", pos, null).resultado() == Resultado.LEJOS,
                "funciona después de romper el cajero");
        comprobar(saldo(j) == 110 && cuantos(j, Items.EMERALD) == 20, "sin cajero se ha movido dinero");
        conSaldo(j, 0);
        h.succeed();
    }

    /** Clic derecho de ese jugador sobre el cajero, como en el juego. */
    private static void usar(GameTestHelper h, ServerPlayer j) {
        BlockPos pos = h.absolutePos(SITIO);
        BlockState estado = h.getLevel().getBlockState(pos);
        estado.use(h.getLevel(), j, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pos), Direction.NORTH, pos, false));
    }

    /** El bloque: al usarlo el servidor abre la pantalla con el saldo; tiene receta, se recupera al romperlo y no hace falta móvil. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroBloque(GameTestHelper h) {
        ServerPlayer j = jugador(h, "bloque_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 321);
        List<EnvioCajero> enviado = capturarCajero(() -> usar(h, j));
        comprobar(enviado.size() == 1 && enviado.get(0).tipo().equals("abrir") && enviado.get(0).para().equals(j.getUUID()), "al usar el cajero no se abre: " + enviado.size());
        FriendlyByteBuf b = enviado.get(0).datos();
        comprobar(b.readBlockPos().equals(pos) && b.readVarLong() == 321, "al abrir no llega la posición y el saldo");
        // desde lejos, usar el bloque no abre nada
        j.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 30.5D);
        comprobar(capturarCajero(() -> usar(h, j)).isEmpty(), "se abre desde lejos");

        BlockState estado = h.getLevel().getBlockState(pos);
        comprobar(estado.getValue(HorizontalDirectionalBlock.FACING) == Direction.NORTH, "el cajero no mira al norte por defecto");
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockState girado = estado.setValue(HorizontalDirectionalBlock.FACING, d);
            comprobar(!girado.getShape(h.getLevel(), pos).isEmpty(), "el cajero no tiene forma mirando a " + d);
        }
        List<ItemStack> botin = Block.getDrops(estado, h.getLevel(), pos, null);
        comprobar(botin.size() == 1 && botin.get(0).is(Cajero.OBJETO), "al romperlo no se recupera el cajero: " + botin);
        comprobar(h.getLevel().getRecipeManager().byKey(Nova3.id("cajero")).isPresent(), "el cajero no tiene receta");
        comprobar(saldo(j) == 321, "romper o usar el cajero toca el saldo");
        conSaldo(j, 0);
        h.succeed();
    }

    /** Paquetes hechos a mano: acciones que no existen, datos cortos o de más. Se ignoran sin tocar nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroPaquetesAMano(GameTestHelper h) {
        ServerPlayer j = jugador(h, "mano_ana", false);
        BlockPos pos = cajero(h, j);
        conSaldo(j, 100);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 30));
        List<EnvioCajero> enviado = capturarCajero(() -> {
            comprobar(!Cajero.despachar(j, "regalar", buf(b -> b.writeBlockPos(pos))), "atiende una acción que no existe");
            comprobar(!Cajero.despachar(j, "", buf(b -> {})), "atiende una acción sin nombre");
            comprobar(!Cajero.despachar(j, "ingresar", buf(b -> {})), "atiende un ingreso sin datos");
            comprobar(!Cajero.despachar(j, "retirar", buf(b -> b.writeBlockPos(pos))), "atiende una retirada sin importe");
            comprobar(!Cajero.despachar(j, "retirar", buf(b -> b.writeBytes(new byte[500]))), "atiende un paquete enorme");
            comprobar(!Cajero.despachar(j, "abrir", buf(b -> b.writeBlockPos(pos))), "un cliente puede pedir que se abra la pantalla");
        });
        comprobar(enviado.isEmpty(), "contesta a paquetes que no se entienden");
        comprobar(saldo(j) == 100 && cuantos(j, Items.EMERALD) == 30, "un paquete hecho a mano ha movido dinero");
        // sin móvil, el móvil no atiende nada del banco; el cajero sí funciona
        comprobar(!MovilRed.despachar(j, "banco", "bizum", bizumBuf(id("mano_otro"), 10, "")), "sin móvil se puede pedir un Bizum");
        comprobar(Banco.bizum(j, id("mano_otro"), 10, "") == Resultado.SIN_MOVIL && saldo(j) == 100, "sin móvil se hace un Bizum");
        comprobar(retirar(j, pos, 10).resultado() == Resultado.HECHO, "sin móvil no funciona el cajero");
        conSaldo(j, 0);
        h.succeed();
    }

    /** Dos jugadores en el mismo cajero y el inventario cambiando entre una acción y otra: cada cuenta va por su lado y el total no cambia. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroDosALaVezYElInventarioCambia(GameTestHelper h) {
        ServerPlayer a = jugador(h, "dos_ana", false), b = jugador(h, "dos_beto", false);
        BlockPos pos = cajero(h, a, b);
        a.getInventory().setItem(0, new ItemStack(Items.EMERALD, 64));
        b.getInventory().setItem(0, new ItemStack(Items.EMERALD_BLOCK, 8));
        long total = 64 + 72;

        comprobar(ingresar(a, pos, 30).resultado() == Resultado.HECHO, "Ana no ingresa");
        comprobar(pedir(b, "ingresar_todo", pos, null).hecho() == 72, "Beto no ingresa todo");
        comprobar(retirar(a, pos, 40).resultado() == Resultado.SIN_SALDO, "Ana retira del saldo de Beto");
        comprobar(retirar(b, pos, 20).resultado() == Resultado.HECHO, "Beto no retira");
        comprobar(retirar(a, pos, 30).resultado() == Resultado.HECHO, "Ana no retira lo suyo");
        comprobar(saldo(a) == 0 && saldo(b) == 52, "los saldos se han mezclado: " + saldo(a) + " y " + saldo(b));
        comprobar(saldo(a) + saldo(b) + Dinero.enInventario(a) + Dinero.enInventario(b) == total, "el total ha cambiado");

        // Ana abre el cajero con 64 encima, las tira (o se las quitan) y entonces pide ingresar: el servidor mira lo que lleva ahora
        comprobar(capturarCajero(() -> usar(h, a)).size() == 1, "a Ana no se le abre el cajero");
        a.getInventory().clearContent();
        Respuesta r = ingresar(a, pos, 64);
        comprobar(r.resultado() == Resultado.SIN_EFECTIVO && saldo(a) == 0, "ingresa lo que ya no lleva: " + r);
        r = pedir(a, "ingresar_todo", pos, null);
        comprobar(r.resultado() == Resultado.SIN_EFECTIVO && saldo(a) == 0, "ingresar todo ingresa lo que ya no lleva: " + r);

        // Beto pide retirar todo y, entre medias, se le llena el inventario
        for (int i = 0; i < 36; i++) b.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
        r = pedir(b, "retirar_todo", pos, null);
        comprobar(r.resultado() == Resultado.SIN_HUECO && saldo(b) == 52, "retira sin sitio: " + r);
        comprobar(tiradas(h, pos) == 0, "hay esmeraldas por el suelo");
        conSaldo(b, 0);
        h.succeed();
    }

    // ================================================================== Bizum

    /** Un Bizum resta a uno y suma al otro lo mismo, queda en los dos historiales y avisa a quien lo recibe. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bizumRestaAUnoYSumaAlOtro(GameTestHelper h) {
        ServerPlayer a = jugador(h, "biz_ana", true), b = jugador(h, "biz_beto", true);
        conSaldo(a, 500);
        conSaldo(b, 20);
        Banco.reiniciarTopes();
        List<Envio> enviado = capturar(() -> comprobar(MovilRed.despachar(a, "banco", "bizum", bizumBuf(b.getUUID(), 150, "  la cena§c  ")), "el banco no atiende el Bizum"));
        FriendlyByteBuf res = ultimo(enviado, a, "resultado");
        comprobar(res != null && Resultado.deNumero(res.readVarInt()) == Resultado.HECHO && res.readVarLong() == 150, "el Bizum no sale bien");
        comprobar(saldo(a) == 350 && saldo(b) == 170, "los saldos no son 350 y 170: " + saldo(a) + " y " + saldo(b));

        Movimiento ma = ultimoMovimiento(a), mb = ultimoMovimiento(b);
        comprobar(ma.tipo().equals(Movimiento.ENVIADO) && ma.cantidad() == -150 && ma.saldo() == 350 && b.getUUID().equals(ma.otro())
                && ma.nombre().equals("biz_beto"), "quien envía no lo tiene en su historial: " + ma);
        comprobar(mb.tipo().equals(Movimiento.RECIBIDO) && mb.cantidad() == 150 && mb.saldo() == 170 && a.getUUID().equals(mb.otro())
                && mb.nombre().equals("biz_ana"), "quien recibe no lo tiene en su historial: " + mb);
        comprobar(ma.concepto().equals("la cenac") && mb.concepto().equals("la cenac"), "el concepto no se limpia: «" + ma.concepto() + "»");

        // a cada uno le llega su saldo nuevo; a quien recibe, además, el aviso
        FriendlyByteBuf ea = ultimo(enviado, a, "estado"), eb = ultimo(enviado, b, "estado"), aviso = ultimo(enviado, b, "recibido");
        comprobar(ea != null && Estado.leer(ea).saldo() == 350, "a quien envía no le llega su saldo");
        comprobar(eb != null && aviso != null, "a quien recibe no le llega el saldo o el aviso");
        Estado suyo = Estado.leer(eb);
        comprobar(suyo.saldo() == 170 && suyo.sinVer() == 1, "a quien recibe no le llega bien su estado: " + suyo);
        Movimiento avisado = Movimiento.leer(aviso);
        comprobar(avisado.cantidad() == 150 && avisado.nombre().equals("biz_ana") && aviso.readBoolean(), "el aviso no dice quién ni cuánto, o no suena");
        comprobar(ultimo(enviado, a, "recibido") == null, "el aviso le llega a quien envía");

        // al mirar el banco, deja de tener Bizum sin ver
        MovilRed.despachar(b, "banco", "visto", buf(x -> {}));
        comprobar(estado(b).sinVer() == 0, "sigue con Bizum sin ver después de mirarlo");

        // quien recibe sin el móvil encima cobra igual (por la puerta de dentro: por la app ya no saldría en la agenda), pero no suena
        b.getInventory().clearContent();
        enviado = capturar(() -> Banco.transferir(servidor(h), a.getUUID(), b.getUUID(), 10, ""));
        aviso = ultimo(enviado, b, "recibido");
        comprobar(aviso != null && saldo(b) == 180, "sin móvil no cobra");
        Movimiento.leer(aviso);
        comprobar(!aviso.readBoolean(), "suena el aviso sin llevar el móvil");
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    /** Lo que no puede ser un Bizum: importe que no vale, sin saldo, a uno mismo, a quien no está en la agenda, concepto enorme. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bizumCasosRaros(GameTestHelper h) {
        ServerPlayer a = jugador(h, "raro_biz_ana", true), b = jugador(h, "raro_biz_beto", true), sinMovil = jugador(h, "raro_biz_carla", false);
        conSaldo(a, 100);
        long antesB = saldo(b);

        for (long malo : new long[]{0, -1, -100, Long.MIN_VALUE})
            comprobar(bizum(a, b.getUUID(), malo, "") == Resultado.IMPORTE, "acepta un Bizum de " + malo);
        comprobar(bizum(a, b.getUUID(), 101, "") == Resultado.SIN_SALDO, "envía más de lo que tiene");
        comprobar(bizum(a, b.getUUID(), Long.MAX_VALUE, "") == Resultado.TOPE, "acepta un Bizum enorme");
        comprobar(bizum(a, a.getUUID(), 10, "") == Resultado.DESTINATARIO, "se hace un Bizum a sí mismo");
        comprobar(bizum(a, id("no_existe"), 10, "") == Resultado.DESTINATARIO, "envía a alguien que no existe");
        comprobar(bizum(a, sinMovil.getUUID(), 10, "") == Resultado.DESTINATARIO, "envía a quien no sale en su agenda");
        comprobar(bizum(a, b.getUUID(), 10, "x".repeat(Banco.MAX_CONCEPTO + 1)) == Resultado.CONCEPTO, "acepta un concepto demasiado largo");
        // un concepto absurdo de largo ni se lee
        List<Envio> enviado = capturar(() -> comprobar(!MovilRed.despachar(a, "banco", "bizum", bizumBuf(b.getUUID(), 10, "x".repeat(2000))), "atiende un concepto de 2000 letras"));
        comprobar(ultimo(enviado, a, "resultado") == null, "contesta a un paquete que no se entiende");
        comprobar(!MovilRed.despachar(a, "banco", "bizum", buf(x -> x.writeUUID(b.getUUID()))), "atiende un Bizum sin importe");
        comprobar(saldo(a) == 100 && saldo(b) == antesB, "un Bizum que no vale ha movido dinero");
        comprobar(Banco.saldo(servidor(h), id("no_existe")) == 0 && saldo(sinMovil) == 0, "ha llegado dinero a quien no debía");

        // con el concepto justo de largo, sí
        comprobar(bizum(a, b.getUUID(), 10, "x".repeat(Banco.MAX_CONCEPTO)) == Resultado.HECHO && saldo(a) == 90, "no acepta un concepto del máximo");

        // quien recibe no puede pasar del máximo: no se mueve nada
        conSaldo(b, Banco.SALDO_MAXIMO - 5);
        comprobar(bizum(a, b.getUUID(), 10, "") == Resultado.LLENO && saldo(a) == 90 && saldo(b) == Banco.SALDO_MAXIMO - 5, "desborda la cuenta de quien recibe");
        comprobar(estado(a).quedaHoy() == Config.SERVIDOR.entero(Banco.MAX_DIA) - 10, "un Bizum que no sale gasta el tope del día: " + estado(a));
        comprobar(bizum(a, b.getUUID(), 5, "") == Resultado.HECHO && saldo(b) == Banco.SALDO_MAXIMO, "no deja llegar justo al máximo");

        // demasiados seguidos: el tercero del mismo segundo no sale
        Banco.reiniciarTopes();
        conSaldo(b, 0);
        for (int i = 0; i < Banco.BIZUM_POR_SEGUNDO; i++)
            comprobar(Banco.bizum(a, b.getUUID(), 1, "") == Resultado.HECHO, "no acepta el Bizum " + i);
        comprobar(Banco.bizum(a, b.getUUID(), 1, "") == Resultado.DEPRISA && saldo(b) == Banco.BIZUM_POR_SEGUNDO, "no frena los Bizum en ráfaga");
        Banco.reiniciarTopes();

        // con la app apagada en la configuración, nada
        Config.SERVIDOR.fijar("movil.banco.activa", "false");
        try {
            long antes = saldo(a);
            comprobar(!MovilRed.despachar(a, "banco", "bizum", bizumBuf(b.getUUID(), 1, "")) && saldo(a) == antes, "con la app apagada se hace un Bizum");
        } finally {
            Config.SERVIDOR.fijar("movil.banco.activa", "true");
        }
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    /** El máximo por Bizum y el máximo al día, que vuelve a empezar al día siguiente. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bizumTopes(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tope_ana", true), b = jugador(h, "tope_beto", true);
        conSaldo(a, 1000);
        LongSupplier antes = Banco.hoy;
        Config.SERVIDOR.fijar(Banco.MAX_BIZUM, "80");
        Config.SERVIDOR.fijar(Banco.MAX_DIA, "100");
        Banco.hoy = () -> 20000L;
        try {
            Estado e = estado(a);
            comprobar(e.maxBizum() == 80 && e.quedaHoy() == 100 && e.saldo() == 1000, "el estado no trae los límites: " + e);
            comprobar(bizum(a, b.getUUID(), 81, "") == Resultado.TOPE, "pasa del máximo por Bizum");
            comprobar(bizum(a, b.getUUID(), 60, "") == Resultado.HECHO, "no acepta 60");
            comprobar(estado(a).quedaHoy() == 40, "no descuenta del tope del día: " + estado(a));
            comprobar(bizum(a, b.getUUID(), 50, "") == Resultado.TOPE_DIARIO && saldo(a) == 940, "pasa del máximo del día");
            comprobar(bizum(a, b.getUUID(), 40, "") == Resultado.HECHO && estado(a).quedaHoy() == 0, "no deja llegar justo al máximo del día");
            comprobar(bizum(a, b.getUUID(), 1, "") == Resultado.TOPE_DIARIO, "pasa del máximo del día de uno en uno");
            // recibir no gasta el tope de quien recibe
            comprobar(estado(b).quedaHoy() == 100, "recibir gasta el tope del día");
            Banco.hoy = () -> 20001L;
            comprobar(estado(a).quedaHoy() == 100, "al día siguiente no vuelve a empezar");
            comprobar(bizum(a, b.getUUID(), 80, "") == Resultado.HECHO && saldo(a) == 820 && saldo(b) == 180, "al día siguiente no deja enviar");
        } finally {
            Banco.hoy = antes;
            Config.SERVIDOR.fijar(Banco.MAX_BIZUM, "10000");
            Config.SERVIDOR.fijar(Banco.MAX_DIA, "50000");
        }
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    /** Lo que se le manda a ese jugador, tal cual, para comparar dos veces. */
    private static List<String> paraEl(List<Envio> enviado, ServerPlayer j) {
        List<String> l = new ArrayList<>();
        for (Envio e : enviado)
            if (e.para().equals(j.getUUID())) l.add(e.app() + "/" + e.tipo() + ":" + ByteBufUtil.hexDump(e.datos()));
        return l;
    }

    /**
     * A un desconectado se le puede enviar, y a un admin en vanish igual: quien envía recibe exactamente lo mismo en
     * los dos casos (y lo mismo que con alguien conectado a la vista), así que el banco no delata nada.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void bizumADesconectadosYEnVanish(GameTestHelper h) {
        ServerPlayer a = jugador(h, "van_ana", true), admin = jugador(h, "van_admin", true), vecino = jugador(h, "van_vecino", true);
        UUID fuera = id("van_fuera");
        DatosChats.de(servidor(h)).recordar(fuera, "van_fuera", true);
        comprobar(Agenda.conectado(fuera) == null, "el desconectado está conectado");

        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida;
        Vanish.Listado listado = Vanish.salidaListado;
        Consumer<ServerPlayer> tab = Etiquetas.salidaTab;
        Set<ServerPlayer> ops = Set.of(admin);
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> {};
        Vanish.salidaListado = (aQuien, de, visible) -> {};
        Etiquetas.salidaTab = j -> {};
        LongSupplier hoy = Banco.hoy;
        Banco.hoy = () -> 30000L;
        try {
            comprobar(Vanish.poner(admin, true) && Vanish.esta(admin), "el admin no entra en vanish");
            comprobar(!Agenda.seVeConectado(a, admin.getUUID()) && Agenda.seVeConectado(a, vecino.getUUID()), "el vanish no está tapando al admin");

            List<List<String>> visto = new ArrayList<>();
            List<Resultado> resultados = new ArrayList<>();
            for (UUID destino : new UUID[]{fuera, admin.getUUID(), vecino.getUUID()}) {
                // siempre desde la misma situación: 100 de saldo y nada enviado hoy
                conSaldo(a, 100);
                DatosBanco.de(servidor(h)).cuenta(a.getUUID()).enviadoHoy = 0;
                Banco.reiniciarTopes();
                long antes = Banco.saldo(servidor(h), destino);
                List<Envio> enviado = capturar(() -> MovilRed.despachar(a, "banco", "bizum", bizumBuf(destino, 30, "toma")));
                comprobar(saldo(a) == 70 && Banco.saldo(servidor(h), destino) == antes + 30, "el Bizum no llega a " + destino);
                visto.add(paraEl(enviado, a));
                // y cuando no se puede, el motivo también es el mismo
                resultados.add(bizum(a, destino, 5000, ""));
                if (destino.equals(admin.getUUID())) {
                    FriendlyByteBuf aviso = ultimo(enviado, admin, "recibido");
                    comprobar(aviso != null, "al admin en vanish no le llega su aviso");
                    Movimiento.leer(aviso);
                    comprobar(aviso.readBoolean(), "al admin en vanish no le suena el aviso");
                }
            }
            comprobar(!visto.get(0).isEmpty(), "a quien envía no le llega nada");
            comprobar(visto.get(0).equals(visto.get(1)), "enviar a un admin en vanish no es igual que a un desconectado: " + visto.get(0) + " / " + visto.get(1));
            comprobar(visto.get(0).equals(visto.get(2)), "enviar a un conectado no es igual que a un desconectado: " + visto.get(0) + " / " + visto.get(2));
            comprobar(resultados.get(0) == Resultado.SIN_SALDO && resultados.get(1) == resultados.get(0) && resultados.get(2) == resultados.get(0),
                    "el error cambia según quién sea: " + resultados);

            // en la agenda que usa el banco para elegir, el admin sale como desconectado
            List<Envio> agenda = capturar(() -> MovilRed.despachar(a, "banco", "agenda", buf(b -> {})));
            boolean encontrado = false;
            for (Envio e : agenda) {
                if (!e.para().equals(a.getUUID()) || !e.app().equals("agenda") || !e.tipo().equals("lista")) continue;
                for (com.nova3.movil.chats.Contacto c : e.datos().readList(com.nova3.movil.chats.Contacto::leer))
                    if (c.id().equals(admin.getUUID())) {
                        encontrado = true;
                        comprobar(!c.conectado(), "la agenda del banco enseña conectado al admin en vanish");
                    }
            }
            comprobar(encontrado, "el admin en vanish no sale en la agenda del banco");
        } finally {
            Vanish.poner(admin, false);
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            Vanish.salidaListado = listado;
            Etiquetas.salidaTab = tab;
            Banco.hoy = hoy;
        }
        conSaldo(a, 0);
        h.succeed();
    }

    // ================================================================== historial

    /** El historial tiene tope por jugador, se pide por páginas y al entrar no se manda. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void historialConTopeYPorPaginas(GameTestHelper h) {
        ServerPlayer j = jugador(h, "hist_ana", true);
        Config.SERVIDOR.fijar(Banco.HISTORIAL, "50");
        try {
            for (int i = 0; i < 60; i++) Banco.mover(servidor(h), j.getUUID(), 1, "ajuste " + i);
            DatosBanco.Cuenta c = DatosBanco.de(servidor(h)).cuenta(j.getUUID());
            comprobar(c.movimientos.size() == 50, "el historial guarda " + c.movimientos.size() + " movimientos con el tope en 50");
            comprobar(c.movimientos.peekFirst().n() == 11 && c.movimientos.peekLast().n() == 60, "no se borran los más viejos");
            comprobar(saldo(j) == 60, "borrar historial viejo cambia el saldo");

            long antesDe = Long.MAX_VALUE;
            int[] esperados = {20, 20, 10};
            long siguiente = 60;
            for (int p = 0; p < esperados.length; p++) {
                final long desde = antesDe;
                List<Envio> enviado = capturar(() -> MovilRed.despachar(j, "banco", "historial", buf(b -> b.writeLong(desde))));
                FriendlyByteBuf b = ultimo(enviado, j, "movimientos");
                comprobar(b != null, "no llega la página " + p);
                boolean hayMas = b.readBoolean();
                List<Movimiento> pagina = b.readList(Movimiento::leer);
                comprobar(pagina.size() == esperados[p] && pagina.size() <= Banco.POR_PAGINA, "la página " + p + " trae " + pagina.size());
                for (Movimiento m : pagina) comprobar(m.n() == siguiente--, "la página " + p + " no va del más nuevo al más viejo");
                comprobar(hayMas == (p < esperados.length - 1), "la página " + p + " dice mal si quedan más");
                antesDe = pagina.get(pagina.size() - 1).n();
            }
            // pedir más allá del final, o con números absurdos, no rompe nada
            for (long raro : new long[]{11, 0, -5, Long.MIN_VALUE}) {
                List<Envio> enviado = capturar(() -> MovilRed.despachar(j, "banco", "historial", buf(b -> b.writeLong(raro))));
                FriendlyByteBuf b = ultimo(enviado, j, "movimientos");
                comprobar(b != null && !b.readBoolean() && b.readList(Movimiento::leer).isEmpty(), "pedir antes de " + raro + " trae algo");
            }

            // al entrar solo va el saldo y los límites: ni un movimiento
            List<Envio> alEntrar = capturar(() -> Movil.sincronizar(j));
            int deBanco = 0;
            for (Envio e : alEntrar) {
                if (!e.app().equals("banco")) continue;
                deBanco++;
                comprobar(e.tipo().equals("estado") && e.bytes() < 64, "al entrar el banco manda «" + e.tipo() + "» de " + e.bytes() + " bytes");
            }
            comprobar(deBanco == 1, "al entrar el banco manda " + deBanco + " paquetes");
            // y el historial de otro no se puede pedir: la acción no lleva de quién, siempre es el propio
            comprobar(Banco.historial(servidor(h), id("hist_nadie"), Long.MAX_VALUE, 10).isEmpty(), "quien no tiene cuenta tiene historial");
        } finally {
            Config.SERVIDOR.fijar(Banco.HISTORIAL, "200");
        }
        conSaldo(j, 0);
        h.succeed();
    }

    // ================================================================== para los admins y el registro

    /** La puerta para el panel de admins: ver y cambiar saldos sin romper las reglas, y todo queda en el registro con [Banco]. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void apiParaAdminsYRegistro(GameTestHelper h) {
        ServerPlayer a = jugador(h, "api_ana", true), b = jugador(h, "api_beto", true);
        BlockPos pos = cajero(h, a);
        MinecraftServer s = servidor(h);
        List<String> lineas = new ArrayList<>();
        Consumer<String> antes = Banco.registro;
        Banco.registro = lineas::add;
        try {
            comprobar(Banco.saldo(s, id("api_nadie")) == 0, "quien no tiene cuenta no tiene 0");
            List<Envio> enviado = capturar(() -> comprobar(Banco.mover(s, a.getUUID(), 300, "regalo de bienvenida"), "no deja sumar saldo"));
            comprobar(saldo(a) == 300 && lineas.size() == 1, "el ajuste no se hace o no se apunta");
            FriendlyByteBuf e = ultimo(enviado, a, "estado");
            comprobar(e != null && Estado.leer(e).saldo() == 300, "al jugador no le llega su saldo nuevo tras un ajuste");
            Movimiento m = ultimoMovimiento(a);
            comprobar(m.tipo().equals(Movimiento.AJUSTE) && m.cantidad() == 300 && m.concepto().equals("regalo de bienvenida"), "el ajuste no queda en el historial: " + m);
            comprobar(Banco.mover(s, a.getUUID(), -100, "multa") && saldo(a) == 200, "no deja restar saldo");
            comprobar(Banco.titulares(s).contains(a.getUUID()), "la cuenta no sale entre los titulares");

            // lo que no puede hacer ni un admin: dejar un saldo negativo, pasar del máximo, desbordar
            for (long malo : new long[]{0, -201, Long.MIN_VALUE, Banco.SALDO_MAXIMO, Long.MAX_VALUE})
                comprobar(!Banco.mover(s, a.getUUID(), malo, "no") && saldo(a) == 200, "acepta un ajuste de " + malo);
            comprobar(lineas.size() == 2, "apunta ajustes que no se han hecho");
            comprobar(Banco.transferir(s, a.getUUID(), b.getUUID(), 0, "") == Resultado.IMPORTE
                    && Banco.transferir(s, a.getUUID(), b.getUUID(), -5, "") == Resultado.IMPORTE
                    && Banco.transferir(s, a.getUUID(), b.getUUID(), 201, "") == Resultado.SIN_SALDO
                    && Banco.transferir(s, a.getUUID(), a.getUUID(), 5, "") == Resultado.DESTINATARIO, "la puerta de dentro acepta una transferencia que no vale");
            comprobar(saldo(a) == 200 && saldo(b) == 0 && lineas.size() == 2, "una transferencia que no vale ha movido o apuntado algo");

            // cada movimiento de verdad, una línea
            a.getInventory().setItem(0, new ItemStack(Items.EMERALD, 5));
            ingresar(a, pos, 5);
            retirar(a, pos, 14);
            bizum(a, b.getUUID(), 40, "a medias");
            comprobar(lineas.size() == 5, "no hay una línea por movimiento: " + lineas);
            for (String linea : lineas) comprobar(linea.startsWith("[Banco] "), "una línea del registro no empieza por [Banco]: " + linea);
            comprobar(lineas.get(0).contains("api_ana") && lineas.get(0).contains("+300") && lineas.get(0).contains("regalo de bienvenida"), "el ajuste no dice a quién, cuánto y por qué: " + lineas.get(0));
            comprobar(lineas.get(2).contains("api_ana") && lineas.get(2).contains("ingresa 5"), "el ingreso no se apunta bien: " + lineas.get(2));
            comprobar(lineas.get(3).contains("api_ana") && lineas.get(3).contains("retira 14"), "la retirada no se apunta bien: " + lineas.get(3));
            comprobar(lineas.get(4).contains("api_ana") && lineas.get(4).contains("api_beto") && lineas.get(4).contains("40") && lineas.get(4).contains("a medias"),
                    "el Bizum no se apunta bien: " + lineas.get(4));
            comprobar(Banco.historial(s, a.getUUID(), Long.MAX_VALUE, 100).size() == 5 && Banco.historial(s, b.getUUID(), Long.MAX_VALUE, 100).size() == 1,
                    "los historiales no cuadran con lo que ha pasado");
        } finally {
            Banco.registro = antes;
        }
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    // ================================================================== los datos guardados

    /** Los datos se guardan y se vuelven a leer igual, en su propio archivo, y lo que no se entiende se conserva. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosSeGuardanYConservanLoDesconocido(GameTestHelper h) throws IOException {
        UUID ana = id("datos_ana"), beto = id("datos_beto");
        DatosBanco d = new DatosBanco();
        DatosBanco.Cuenta c = d.cuenta(ana);
        c.saldo = 1234;
        c.dia = 20000;
        c.enviadoHoy = 77;
        c.sinVer = 2;
        d.anotar(c, Movimiento.INGRESO, null, "", 1300, "", 10);
        d.anotar(c, Movimiento.ENVIADO, beto, "Beto", -66, "pizza", 10);
        CompoundTag guardado = d.save(new CompoundTag());
        comprobar(guardado.getInt("version") == DatosBanco.VERSION, "no guarda la versión");

        DatosBanco e = DatosBanco.cargar(guardado);
        DatosBanco.Cuenta ce = e.siTiene(ana);
        comprobar(ce != null && ce.saldo == 1234 && ce.dia == 20000 && ce.enviadoHoy == 77 && ce.sinVer == 2 && ce.siguiente == 3, "la cuenta no vuelve igual");
        comprobar(new ArrayList<>(ce.movimientos).equals(new ArrayList<>(c.movimientos)), "el historial no vuelve igual");
        comprobar(e.siTiene(beto) == null, "aparece una cuenta que no había");

        // un archivo de una versión futura, con cosas que esta no conoce por todas partes
        CompoundTag futuro = guardado.copy();
        futuro.putInt("version", 99);
        futuro.putString("cosa_nueva", "se queda");
        CompoundTag cuentas = futuro.getCompound("cuentas");
        CompoundTag rara = new CompoundTag();
        rara.putString("que", "no es una cuenta");
        cuentas.put("no_es_un_uuid", rara);
        CompoundTag suya = cuentas.getCompound(ana.toString());
        suya.putString("tarjeta", "oro");
        ListTag ms = suya.getList("movimientos", CompoundTag.TAG_COMPOUND);
        ms.getCompound(0).putString("sucursal", "norte");
        CompoundTag prestamo = new CompoundTag();
        prestamo.putLong("n", 3);
        prestamo.putLong("cantidad", 500);
        prestamo.putString("tipo", "prestamo");
        ms.add(prestamo);
        CompoundTag roto = new CompoundTag();
        roto.putString("esto", "no es un movimiento");
        ms.add(roto);

        DatosBanco f = DatosBanco.cargar(futuro);
        DatosBanco.Cuenta cf = f.siTiene(ana);
        comprobar(cf != null && cf.saldo == 1234 && cf.movimientos.size() == 3 && cf.movimientos.peekLast().tipo().equals("prestamo") && cf.siguiente == 4,
                "de un archivo más nuevo no se lee lo que sí se entiende");
        CompoundTag otraVez = f.save(new CompoundTag());
        comprobar(otraVez.getInt("version") == 99, "rebaja la versión de un archivo más nuevo");
        comprobar(otraVez.getString("cosa_nueva").equals("se queda") && otraVez.getCompound("cuentas").getCompound("no_es_un_uuid").getString("que").equals("no es una cuenta"),
                "pierde lo desconocido del archivo");
        CompoundTag suyaOtraVez = otraVez.getCompound("cuentas").getCompound(ana.toString());
        ListTag msOtraVez = suyaOtraVez.getList("movimientos", CompoundTag.TAG_COMPOUND);
        comprobar(suyaOtraVez.getString("tarjeta").equals("oro"), "pierde lo desconocido de una cuenta");
        comprobar(msOtraVez.size() == 4 && msOtraVez.getCompound(0).getString("sucursal").equals("norte") && msOtraVez.getCompound(2).getString("tipo").equals("prestamo")
                && msOtraVez.getCompound(3).getString("esto").equals("no es un movimiento"), "pierde lo desconocido de los movimientos");

        // un saldo imposible en el archivo no se usa tal cual
        futuro.getCompound("cuentas").getCompound(ana.toString()).putLong("saldo", -500);
        comprobar(DatosBanco.cargar(futuro).siTiene(ana).saldo == 0, "se queda con un saldo negativo del archivo");
        futuro.getCompound("cuentas").getCompound(ana.toString()).putLong("saldo", Long.MAX_VALUE);
        comprobar(DatosBanco.cargar(futuro).siTiene(ana).saldo == Banco.SALDO_MAXIMO, "se queda con un saldo por encima del máximo");

        // va en su propio archivo, y un archivo dañado deja copia en vez de perderse
        MinecraftServer s = servidor(h);
        comprobar((Object) DatosBanco.de(s) != DatosMovil.de(s) && (Object) DatosBanco.de(s) != DatosChats.de(s), "el banco comparte archivo con otra cosa");
        comprobar(DatosBanco.archivo(s).getFileName().toString().equals("nova3_banco.dat") && DatosBanco.archivo(s).getParent().getFileName().toString().equals("data"),
                "el banco no se guarda en data/nova3_banco.dat: " + DatosBanco.archivo(s));
        Path carpeta = Files.createTempDirectory("nova3-banco");
        Path danado = carpeta.resolve("nova3_banco.dat");
        Files.write(danado, new byte[]{9, 8, 7, 6, 5, 4});
        Path copia = ArchivoSeguro.respaldarSiEstaRoto(danado);
        comprobar(copia != null && Files.size(copia) == 6 && copia.getFileName().toString().startsWith("nova3_banco.dat.roto-"), "un archivo del banco dañado no deja copia");
        h.succeed();
    }


    // ================================================================== la revisión: disco, archivo roto, creativo y topes

    /** El saldo de esa persona tal como está ahora mismo en el archivo del banco, o -1 si no sale. */
    private static long saldoEnDisco(MinecraftServer s, UUID quien) {
        Path f = DatosBanco.archivo(s);
        if (!Files.isRegularFile(f)) return -1;
        try {
            CompoundTag cuentas = NbtIo.readCompressed(f.toFile()).getCompound("data").getCompound("cuentas");
            return cuentas.contains(quien.toString()) ? cuentas.getCompound(quien.toString()).getLong("saldo") : -1;
        } catch (IOException e) {
            throw new GameTestAssertException("el archivo del banco no se puede leer: " + e);
        }
    }

    private static FriendlyByteBuf retirada(BlockPos pos, long cuanto) {
        return buf(b -> {
            b.writeBlockPos(pos);
            b.writeVarLong(cuanto);
        });
    }

    /** Con qué aviso se abre la pantalla del cajero al usar el bloque (null: sin aviso). */
    private static Resultado avisoAlAbrir(GameTestHelper h, ServerPlayer j, BlockPos pos) {
        List<EnvioCajero> enviado = capturarCajero(() -> usar(h, j));
        comprobar(enviado.size() == 1 && enviado.get(0).tipo().equals("abrir"), "al usar el cajero no se abre: " + enviado.size());
        FriendlyByteBuf b = enviado.get(0).datos();
        comprobar(b.readBlockPos().equals(pos), "al abrir no llega la posición");
        b.readVarLong();
        if (!b.isReadable()) return null;
        int aviso = b.readVarInt();
        return aviso == 0 ? null : Resultado.deNumero(aviso - 1);
    }

    /**
     * Un cierre brusco no puede duplicar ni perder dinero: al acabar el tic en que cambia, el archivo del banco ya
     * está en el disco con el saldo nuevo, y el jugador que ha movido efectivo queda guardado en ese mismo momento.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroDejaElDineroEnDisco(GameTestHelper h) throws IOException {
        ServerPlayer j = jugador(h, "disco_ana", false);
        MinecraftServer s = servidor(h);
        UUID id = j.getUUID();
        BlockPos pos = cajero(h, j);
        conSaldo(j, 0);
        j.getInventory().setItem(0, new ItemStack(Items.EMERALD, 50));
        List<UUID> guardados = new ArrayList<>();
        Consumer<ServerPlayer> antes = Cajero.guardarJugador;
        Cajero.guardarJugador = x -> guardados.add(x.getUUID());
        try {
            Banco.alFinalDelTic(s);
            guardados.clear();
            comprobar(ingresar(j, pos, 37).resultado() == Resultado.HECHO, "no ingresa");
            Banco.alFinalDelTic(s);
            comprobar(saldoEnDisco(s, id) == 37, "tras ingresar 37, al acabar el tic en el disco hay " + saldoEnDisco(s, id));
            comprobar(guardados.equals(List.of(id)), "tras ingresar no se guarda al jugador (una vez): " + guardados);
            // sin cambios, ni se vuelve a escribir ni se guarda a nadie
            Banco.alFinalDelTic(s);
            comprobar(guardados.size() == 1 && !DatosBanco.volcar(s), "sin cambios se vuelve a escribir el archivo o a guardar al jugador");
            // dos operaciones en el mismo tic: un guardado; y una que no mueve nada no cuenta
            comprobar(retirar(j, pos, 4).resultado() == Resultado.HECHO && retirar(j, pos, 3).resultado() == Resultado.HECHO, "no retira");
            comprobar(retirar(j, pos, 5000).resultado() == Resultado.SIN_SALDO, "retira lo que no tiene");
            Banco.alFinalDelTic(s);
            comprobar(saldoEnDisco(s, id) == 30 && guardados.equals(List.of(id, id)), "tras retirar, en el disco hay " + saldoEnDisco(s, id) + " y se ha guardado a " + guardados);
            comprobar(retirar(j, pos, 5000).resultado() == Resultado.SIN_SALDO, "retira lo que no tiene");
            Banco.alFinalDelTic(s);
            comprobar(guardados.size() == 2, "una operación que no mueve nada guarda al jugador");
            // lo que no pasa por el cajero (un Bizum, un ajuste) también llega al disco, sin guardar a nadie
            comprobar(Banco.mover(s, id, 5, "prueba") && DatosBanco.volcar(s) && saldoEnDisco(s, id) == 35 && guardados.size() == 2, "un ajuste no llega al disco");
            // y el guardado de siempre del mundo sigue funcionando
            comprobar(Banco.mover(s, id, 1, "prueba"), "no se puede ajustar");
            s.overworld().getDataStorage().save();
            comprobar(saldoEnDisco(s, id) == 36, "el guardado normal del mundo ya no guarda el banco: " + saldoEnDisco(s, id));
            comprobar(!Files.exists(DatosBanco.archivo(s).resolveSibling("nova3_banco.dat.tmp")), "queda un archivo a medias al lado");
        } finally {
            Cajero.guardarJugador = antes;
        }

        // el guardado de verdad de un jugador deja su archivo en el mundo, con lo que lleva encima
        Path suyo = s.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
        Files.deleteIfExists(suyo);
        j.getInventory().clearContent();
        j.getInventory().setItem(3, new ItemStack(Items.EMERALD, 11));
        Cajero.guardarJugador.accept(j);
        comprobar(Files.isRegularFile(suyo), "guardar al jugador no deja su archivo en el mundo");
        boolean estan = false;
        for (net.minecraft.nbt.Tag t : NbtIo.readCompressed(suyo.toFile()).getList("Inventory", CompoundTag.TAG_COMPOUND))
            estan |= ((CompoundTag) t).getString("id").equals("minecraft:emerald") && ((CompoundTag) t).getByte("Count") == 11;
        comprobar(estan, "en el archivo del jugador no está lo que lleva encima");
        Files.deleteIfExists(suyo);
        j.getInventory().clearContent();

        // y sin llamar a nada: el servidor lo hace solo al acabar cada tic
        conSaldo(j, 4242);
        h.runAfterDelay(2, () -> {
            long hay = saldoEnDisco(s, id);
            conSaldo(j, 0);
            comprobar(hay == 4242, "dos tics después de cambiar el saldo, en el disco hay " + hay);
            h.succeed();
        });
    }

    /**
     * Si el archivo del banco no se pudo leer al arrancar, los cajeros y el Bizum quedan cerrados con su propio motivo
     * en vez de seguir con saldos a cero. Y de cada archivo que se lee bien queda una copia al lado.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void conElArchivoRotoElBancoCierra(GameTestHelper h) throws IOException {
        ServerPlayer a = jugador(h, "roto_ana", true), b = jugador(h, "roto_beto", true);
        MinecraftServer s = servidor(h);
        BlockPos pos = cajero(h, a);
        conSaldo(a, 500);
        conSaldo(b, 0);
        a.getInventory().setItem(0, new ItemStack(Items.EMERALD, 20));
        comprobar(!DatosBanco.roto(s) && avisoAlAbrir(h, a, pos) == null, "el banco de las pruebas está cerrado sin motivo");
        DatosBanco.marcarRoto(s, true);
        try {
            comprobar(DatosBanco.roto(s), "no queda marcado como roto");
            comprobar(ingresar(a, pos, 10).resultado() == Resultado.CERRADO && retirar(a, pos, 10).resultado() == Resultado.CERRADO
                    && pedir(a, "ingresar_todo", pos, null).resultado() == Resultado.CERRADO && pedir(a, "retirar_todo", pos, null).resultado() == Resultado.CERRADO,
                    "con el archivo roto el cajero sigue funcionando");
            comprobar(bizum(a, b.getUUID(), 10, "") == Resultado.CERRADO, "con el archivo roto se puede hacer un Bizum");
            comprobar(Banco.transferir(s, a.getUUID(), b.getUUID(), 10, "") == Resultado.CERRADO && !Banco.mover(s, a.getUUID(), 10, "prueba"),
                    "con el archivo roto se mueve dinero por dentro");
            comprobar(saldo(a) == 500 && saldo(b) == 0 && cuantos(a, Items.EMERALD) == 20, "con el archivo roto se ha movido dinero");
            comprobar(avisoAlAbrir(h, a, pos) == Resultado.CERRADO, "la pantalla del cajero no se abre avisando de que está cerrado");
        } finally {
            DatosBanco.marcarRoto(s, false);
        }
        comprobar(retirar(a, pos, 10).resultado() == Resultado.HECHO && saldo(a) == 490, "al dejar de estar roto no vuelve a funcionar");
        conSaldo(a, 0);

        // de un archivo que se lee bien queda una copia «.bien»; uno roto no la pisa
        Path carpeta = Files.createTempDirectory("nova3-banco-copias");
        Path archivo = carpeta.resolve("nova3_banco.dat"), bien = carpeta.resolve("nova3_banco.dat.bien");
        comprobar(ArchivoSeguro.comprobar(archivo) == ArchivoSeguro.Estado.NO_HAY && !Files.exists(bien), "un archivo que no existe no está «sin archivo»");
        CompoundTag bueno = new CompoundTag();
        bueno.putInt("marca", 7);
        NbtIo.writeCompressed(bueno, archivo.toFile());
        comprobar(ArchivoSeguro.comprobar(archivo) == ArchivoSeguro.Estado.BIEN, "un archivo bueno no se da por bueno");
        comprobar(Files.isRegularFile(bien) && NbtIo.readCompressed(bien.toFile()).getInt("marca") == 7, "de un archivo que se lee bien no queda copia «.bien»");
        Files.write(archivo, new byte[]{9, 8, 7, 6, 5, 4});
        comprobar(ArchivoSeguro.comprobar(archivo) == ArchivoSeguro.Estado.ROTO, "un archivo dañado no se da por roto");
        comprobar(NbtIo.readCompressed(bien.toFile()).getInt("marca") == 7, "un archivo roto pisa la última copia buena");
        try (java.util.stream.Stream<Path> lista = Files.list(carpeta)) {
            comprobar(lista.anyMatch(p -> p.getFileName().toString().startsWith("nova3_banco.dat.roto-")), "un archivo roto no deja su copia «.roto»");
        }
        // lo mismo para los demás archivos del mod (chats, rangos), que pasan por la otra puerta
        Path chats = carpeta.resolve("nova3_chats.dat");
        NbtIo.writeCompressed(bueno, chats.toFile());
        comprobar(ArchivoSeguro.respaldarSiEstaRoto(chats) == null && Files.isRegularFile(carpeta.resolve("nova3_chats.dat.bien")), "los demás archivos no dejan copia «.bien»");
        h.succeed();
    }

    /** El cajero no admite a nadie en modo creativo, ni para ingresar ni para retirar, con su propio motivo. El Bizum sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroNoAdmiteCreativo(GameTestHelper h) {
        ServerPlayer a = jugador(h, "crea_ana", true), b = jugador(h, "crea_beto", true);
        BlockPos pos = cajero(h, a);
        conSaldo(a, 300);
        conSaldo(b, 0);
        a.getInventory().setItem(0, new ItemStack(Items.EMERALD_BLOCK, 10));
        a.setGameMode(GameType.CREATIVE);
        try {
            comprobar(ingresar(a, pos, 9).resultado() == Resultado.CREATIVO && pedir(a, "ingresar_todo", pos, null).resultado() == Resultado.CREATIVO,
                    "en creativo se puede ingresar");
            comprobar(retirar(a, pos, 9).resultado() == Resultado.CREATIVO && pedir(a, "retirar_todo", pos, null).resultado() == Resultado.CREATIVO,
                    "en creativo se puede retirar");
            comprobar(saldo(a) == 300 && cuantos(a, Items.EMERALD_BLOCK) == 10 && cuantos(a, Items.EMERALD) == 0, "en creativo el cajero ha movido dinero");
            comprobar(avisoAlAbrir(h, a, pos) == Resultado.CREATIVO, "la pantalla del cajero no se abre avisando de que en creativo no se puede");
            // desde lejos sigue mandando lo de siempre: no se le cuenta nada a quien no está delante
            a.setPos(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 30.5D);
            comprobar(retirar(a, pos, 9).resultado() == Resultado.LEJOS, "desde lejos y en creativo no dice que está lejos");
            acercar(a, pos);
            // el Bizum no saca dinero de la nada: sigue pudiendo
            comprobar(bizum(a, b.getUUID(), 25, "") == Resultado.HECHO && saldo(a) == 275 && saldo(b) == 25, "en creativo no se puede hacer un Bizum");
        } finally {
            a.setGameMode(GameType.SURVIVAL);
        }
        comprobar(avisoAlAbrir(h, a, pos) == null && retirar(a, pos, 5).resultado() == Resultado.HECHO, "al volver a supervivencia el cajero no funciona");
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    /** El cajero tiene su propio tope: cinco acciones por segundo y jugador. A la sexta contesta «más despacio» y luego calla. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroConSuPropioTope(GameTestHelper h) {
        ServerPlayer a = jugador(h, "tope_ana", false), b = jugador(h, "tope_beto", false);
        BlockPos pos = cajero(h, a, b);
        conSaldo(a, 100);
        conSaldo(b, 100);
        comprobar(Cajero.MAX_POR_SEGUNDO == 5, "el tope del cajero no es de 5 por segundo");
        Cajero.reiniciarTopes();
        List<EnvioCajero> enviado = capturarCajero(() -> {
            for (int i = 0; i < Cajero.MAX_POR_SEGUNDO; i++) comprobar(Cajero.despachar(a, "retirar", retirada(pos, 1)), "no atiende la acción " + (i + 1));
            for (int i = 0; i < 20; i++) comprobar(!Cajero.despachar(a, "retirar", retirada(pos, 1)), "atiende más de " + Cajero.MAX_POR_SEGUNDO + " acciones en un segundo");
            comprobar(Cajero.despachar(b, "retirar", retirada(pos, 1)), "el tope de un jugador frena a otro");
        });
        comprobar(saldo(a) == 100 - Cajero.MAX_POR_SEGUNDO && saldo(b) == 99, "pasado el tope se sigue moviendo dinero: " + saldo(a));
        int respuestas = 0, deprisa = 0;
        for (EnvioCajero e : enviado) {
            if (!e.para().equals(a.getUUID()) || !e.tipo().equals("resultado")) continue;
            respuestas++;
            if (Resultado.deNumero(e.datos().readVarInt()) == Resultado.DEPRISA) deprisa++;
        }
        comprobar(deprisa == 1 && respuestas == Cajero.MAX_POR_SEGUNDO + 1, "pasado el tope contesta " + deprisa + " veces «más despacio» (de " + respuestas + " respuestas)");
        Cajero.reiniciarTopes();
        comprobar(Cajero.despachar(a, "retirar", retirada(pos, 1)) && saldo(a) == 100 - Cajero.MAX_POR_SEGUNDO - 1, "al segundo siguiente no vuelve a atender");
        Cajero.reiniciarTopes();
        conSaldo(a, 0);
        conSaldo(b, 0);
        h.succeed();
    }

    /** El cajero gira bien con las estructuras y los editores de mundo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cajeroGiraConLasEstructuras(GameTestHelper h) {
        BlockState norte = Cajero.BLOQUE.defaultBlockState(), este = norte.setValue(HorizontalDirectionalBlock.FACING, Direction.EAST);
        comprobar(norte.rotate(Rotation.NONE).getValue(HorizontalDirectionalBlock.FACING) == Direction.NORTH
                && norte.rotate(Rotation.CLOCKWISE_90).getValue(HorizontalDirectionalBlock.FACING) == Direction.EAST
                && norte.rotate(Rotation.CLOCKWISE_180).getValue(HorizontalDirectionalBlock.FACING) == Direction.SOUTH
                && norte.rotate(Rotation.COUNTERCLOCKWISE_90).getValue(HorizontalDirectionalBlock.FACING) == Direction.WEST, "el cajero no gira con la estructura");
        comprobar(norte.mirror(Mirror.LEFT_RIGHT).getValue(HorizontalDirectionalBlock.FACING) == Direction.SOUTH
                && norte.mirror(Mirror.FRONT_BACK).getValue(HorizontalDirectionalBlock.FACING) == Direction.NORTH
                && este.mirror(Mirror.FRONT_BACK).getValue(HorizontalDirectionalBlock.FACING) == Direction.WEST
                && este.mirror(Mirror.LEFT_RIGHT).getValue(HorizontalDirectionalBlock.FACING) == Direction.EAST, "el cajero no se refleja con la estructura");
        h.succeed();
    }
}
