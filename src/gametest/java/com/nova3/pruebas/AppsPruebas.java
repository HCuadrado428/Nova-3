package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.movil.Movil;
import com.nova3.movil.apps.Ajustes;
import com.nova3.movil.apps.Reloj;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.linterna.Linterna;
import com.nova3.movil.linterna.LuzBlock;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Las apps de la base del móvil: reloj, ajustes y linterna (la parte del servidor). */
public class AppsPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    /** Un jugador de mentira distinto para cada prueba, con un móvil en el inventario. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(nombre.getBytes()), nombre));
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        return j;
    }

    private static FriendlyByteBuf entero(int n) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(n);
        return b;
    }

    private static FriendlyByteBuf booleano(boolean v) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeBoolean(v);
        return b;
    }

    // ---- reloj ----

    /** Cada app tiene su sitio en la pantalla de inicio: dos con el mismo orden saldrían en un orden cualquiera. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void appsConOrdenDistinto(GameTestHelper h) {
        java.util.Map<Integer, String> vistos = new java.util.HashMap<>();
        for (com.nova3.movil.AppMovil app : com.nova3.movil.Apps.todas()) {
            String otra = vistos.put(app.orden(), app.id());
            comprobar(otra == null, "las apps " + otra + " y " + app.id() + " tienen el mismo orden (" + app.orden() + ")");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void horaDelJuego(GameTestHelper h) {
        comprobar(Reloj.minutoDelDia(0L) == 360, "el día de Minecraft empieza a las 6:00, sale el minuto " + Reloj.minutoDelDia(0L));
        comprobar(Reloj.minutoDelDia(6000L) == 720, "el mediodía es a las 12:00");
        comprobar(Reloj.minutoDelDia(18000L) == 0, "la medianoche es a las 0:00");
        comprobar(Reloj.minutoDelDia(24000L * 3 + 1000L) == 420, "no cuenta bien los días siguientes");
        comprobar(Reloj.hora(425).equals("07:05"), "la hora sale como " + Reloj.hora(425));
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void alarmaSeGuardaYSuena(GameTestHelper h) {
        ServerPlayer j = jugador(h, "alarma");
        comprobar(Reloj.alarma(j) == -1, "sin tocar nada ya hay alarma: " + Reloj.alarma(j));
        comprobar(MovilRed.despachar(j, "reloj", "alarma", entero(450)), "no acepta una alarma buena");
        comprobar(Reloj.alarma(j) == 450, "la alarma guardada es " + Reloj.alarma(j));
        comprobar(DatosMovil.de(j.server).app(j.getUUID(), "reloj").getInt("alarma") == 450, "no está en los datos guardados");

        comprobar(!Reloj.sonarSiToca(j, 449), "suena un minuto antes");
        comprobar(Reloj.sonarSiToca(j, 450), "no suena a su hora");
        j.getInventory().clearContent();
        comprobar(!Reloj.sonarSiToca(j, 450), "suena aunque no lleve el móvil");

        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        MovilRed.despachar(j, "reloj", "alarma", entero(-1));
        comprobar(Reloj.alarma(j) == -1 && !Reloj.sonarSiToca(j, 450), "no se puede quitar la alarma");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void alarmaFueraDeRangoSeIgnora(GameTestHelper h) {
        ServerPlayer j = jugador(h, "alarma_rara");
        MovilRed.despachar(j, "reloj", "alarma", entero(300));
        for (int malo : new int[]{-2, 1440, 99999, Integer.MIN_VALUE}) {
            MovilRed.despachar(j, "reloj", "alarma", entero(malo));
            comprobar(Reloj.alarma(j) == 300, "acepta la alarma " + malo);
        }
        h.succeed();
    }

    // ---- ajustes ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void fondoSeGuardaYFueraDeRangoSeIgnora(GameTestHelper h) {
        ServerPlayer j = jugador(h, "fondo");
        comprobar(Ajustes.fondo(j) == 0, "el fondo de fábrica es " + Ajustes.fondo(j));
        comprobar(MovilRed.despachar(j, "ajustes", "fondo", entero(2)) && Ajustes.fondo(j) == 2, "no guarda el fondo");
        for (int malo : new int[]{-1, Ajustes.FONDOS, 500}) {
            MovilRed.despachar(j, "ajustes", "fondo", entero(malo));
            comprobar(Ajustes.fondo(j) == 2, "acepta el fondo " + malo);
        }
        h.succeed();
    }

    // ---- linterna ----

    /**
     * Monta el sitio de las pruebas de linterna: un muro de piedra a 5 bloques y el jugador mirándolo de frente.
     * La luz del haz cae un bloque antes de llegar al muro (el hueco pegado al muro se deja libre para poder poner
     * cosas en él), a la altura de los ojos.
     */
    private static ServerPlayer frenteAlMuro(GameTestHelper h, String nombre, int z) {
        for (int y = 1; y <= 5; y++)
            for (int k = 0; k <= 6; k++) h.setBlock(new BlockPos(6, y, k), Blocks.STONE);
        ServerPlayer j = jugador(h, nombre);
        mover(h, j, z);
        return j;
    }

    /** Pone al jugador de pie en (1, 2, z), mirando hacia +x (guiñada -90), sin inclinar la cabeza. */
    private static void mover(GameTestHelper h, ServerPlayer j, int z) {
        BlockPos pies = h.absolutePos(new BlockPos(1, 2, z));
        j.moveTo(pies.getX() + 0.5D, pies.getY(), pies.getZ() + 0.5D, -90.0F, 0.0F);
    }

    /** La fuerza de la luz de linterna que hay en ese bloque, o -1 si no hay. */
    private static int luz(GameTestHelper h, BlockPos pos) {
        BlockState s = h.getBlockState(pos);
        return s.is(Linterna.LUZ) ? s.getValue(LuzBlock.FUERZA) : -1;
    }

    private static final BlockPos HAZ = new BlockPos(4, 3, 1), PEGADO_AL_MURO = new BlockPos(5, 3, 1), CERCA = new BlockPos(1, 3, 1);

    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaPoneLuzDondeMiraYLaQuitaAlApagar(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna", 1);
        try {
            comprobar(MovilRed.despachar(j, "linterna", "poner", booleano(true)), "no acepta encender");
            comprobar(Linterna.encendida(j.getUUID()), "no queda encendida");
            comprobar(luz(h, HAZ) == 15, "no hay luz fuerte delante del muro (hay " + h.getBlockState(HAZ) + ")");
            comprobar(luz(h, CERCA) > 0, "no hay luz junto al jugador");
            comprobar(h.getBlockState(PEGADO_AL_MURO).isAir(), "ocupa el hueco pegado al muro, donde se ponen las cosas");

            Linterna.cambiar(j, false);
            comprobar(!Linterna.encendida(j.getUUID()), "no se apaga");
            comprobar(h.getBlockState(HAZ).isAir() && h.getBlockState(CERCA).isAir(), "al apagar quedan luces puestas");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaSigueAlJugador(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_anda", 1);
        try {
            Linterna.cambiar(j, true);
            mover(h, j, 4);
            Linterna.revisar(j);
            comprobar(luz(h, new BlockPos(4, 3, 4)) == 15, "la luz no ha ido donde mira ahora");
            comprobar(h.getBlockState(HAZ).isAir(), "la luz de antes sigue puesta");
            comprobar(h.getBlockState(CERCA).isAir(), "la luz de junto al jugador de antes sigue puesta");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /** Nunca sustituye nada que no sea aire: si donde tocaba hay algo, alumbra desde un poco más atrás. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaNoRompeNada(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_cuidado", 1);
        try {
            h.setBlock(HAZ, Blocks.COBWEB);
            Linterna.cambiar(j, true);
            comprobar(h.getBlockState(HAZ).is(Blocks.COBWEB), "ha sustituido una telaraña por luz");
            comprobar(luz(h, new BlockPos(3, 3, 1)) == 15, "con el sitio ocupado no alumbra desde un bloque más atrás");
            Linterna.cambiar(j, false);
            comprobar(h.getBlockState(HAZ).is(Blocks.COBWEB), "al apagar se ha llevado la telaraña");

            // una luz de constructor (minecraft:light) que ya estaba ahí: ni se cambia ni se quita
            h.setBlock(HAZ, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 7));
            Linterna.cambiar(j, true);
            Linterna.cambiar(j, false);
            BlockState s = h.getBlockState(HAZ);
            comprobar(s.is(Blocks.LIGHT) && s.getValue(LightBlock.LEVEL) == 7, "ha tocado una luz de constructor: " + s);
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /** Con la linterna encendida se puede echar agua donde alumbra, y al mover la luz el agua sigue ahí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaNoSeLlevaElAgua(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_agua", 1);
        try {
            Linterna.cambiar(j, true);
            comprobar(h.getBlockState(HAZ).canBeReplaced(Fluids.WATER), "el agua no puede ocupar el sitio de la luz");
            h.setBlock(HAZ, Blocks.WATER);
            mover(h, j, 4);
            Linterna.revisar(j);
            Linterna.cambiar(j, false);
            comprobar(h.getBlockState(HAZ).is(Blocks.WATER), "la linterna se ha llevado el agua: " + h.getBlockState(HAZ));
        } finally {
            Linterna.cambiar(j, false);
            h.setBlock(HAZ, Blocks.AIR);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaSinMovilSeApaga(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_sin_movil", 1);
        try {
            Linterna.cambiar(j, true);
            j.getInventory().clearContent();
            Linterna.revisar(j);
            comprobar(!Linterna.encendida(j.getUUID()), "sigue encendida sin móvil");
            comprobar(h.getBlockState(HAZ).isAir(), "quedan luces puestas");

            Linterna.cambiar(j, true);
            comprobar(!Linterna.encendida(j.getUUID()), "se puede encender sin móvil");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /** Al morir y al salir del servidor se apaga y no queda ninguna luz (por los mismos avisos que usa el juego). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaSeApagaAlMorirYAlSalir(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_eventos", 1);
        try {
            Linterna.cambiar(j, true);
            ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(j, j.damageSources().generic());
            comprobar(!Linterna.encendida(j.getUUID()) && h.getBlockState(HAZ).isAir(), "al morir sigue encendida o deja luces");

            Linterna.cambiar(j, true);
            comprobar(luz(h, HAZ) == 15, "no vuelve a encenderse");
            ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(j.connection, j.server);
            comprobar(!Linterna.encendida(j.getUUID()) && h.getBlockState(HAZ).isAir(), "al salir sigue encendida o deja luces");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaSeApagaAlPararElServidor(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_parada", 1);
        try {
            Linterna.cambiar(j, true);
            Linterna.apagarTodas(j.server);
            comprobar(!Linterna.encendida(j.getUUID()), "sigue encendida");
            comprobar(h.getBlockState(HAZ).isAir() && h.getBlockState(CERCA).isAir(), "quedan luces puestas");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /**
     * Tras un cierre brusco el mundo se queda con luces que no son de nadie (y nada más: no hay ningún registro que
     * se haya salvado). Al cargarse su chunk se detectan y se quitan; las de una linterna encendida no se tocan.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void lucesHuerfanasSeLimpianAlCargar(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_huerfanas", 1);
        BlockPos huerfana = new BlockPos(2, 4, 5);
        try {
            h.setBlock(huerfana, Linterna.LUZ.defaultBlockState().setValue(LuzBlock.FUERZA, 15));
            Linterna.cambiar(j, true);

            for (BlockPos p : new BlockPos[]{huerfana, HAZ}) {
                LevelChunk chunk = h.getLevel().getChunkAt(h.absolutePos(p));
                comprobar(Linterna.tieneLuces(chunk), "no detecta que en el chunk hay luces de linterna");
                Linterna.alCargarChunk(h.getLevel(), chunk);
            }
            Linterna.limpiarPendientes(j.server);
            comprobar(h.getBlockState(huerfana).isAir(), "la luz huérfana sigue ahí");
            comprobar(luz(h, HAZ) == 15, "se ha llevado la luz de una linterna encendida");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    // ---- lo que no debe poder hacer un cliente trucado ----

    /** Un cliente que manda acciones sin parar no puede marear al servidor: pasado el tope, se ignoran hasta el segundo siguiente. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void redTieneTope(GameTestHelper h) {
        UUID pesado = UUID.randomUUID(), tranquilo = UUID.randomUUID();
        for (int i = 0; i < MovilRed.MAX_POR_SEGUNDO; i++)
            comprobar(MovilRed.dentroDelTope(pesado), "corta antes del tope (en la acción " + i + ")");
        comprobar(!MovilRed.dentroDelTope(pesado), "no corta al pasar del tope");
        comprobar(MovilRed.dentroDelTope(tranquilo), "el tope de uno le cuenta a otro");
        MovilRed.nuevoSegundo();
        comprobar(MovilRed.dentroDelTope(pesado), "al segundo siguiente sigue cortado");
        MovilRed.nuevoSegundo();
        h.succeed();
    }

    /** Al entrar se manda al jugador qué apps hay y lo que tenía guardado: es lo que hace que le siga de un PC a otro. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void alEntrarSeMandanLosDatos(GameTestHelper h) {
        ServerPlayer j = jugador(h, "entrada");
        Reloj.ponerAlarma(j, 615);
        List<String> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        MovilRed.salida = (quien, buf) -> {
            String app = buf.readUtf(), tipo = buf.readUtf();
            if (tipo.equals("apps")) enviado.add(app + "/apps:" + buf.readList(FriendlyByteBuf::readUtf));
            else if (tipo.equals("datos")) enviado.add(app + "/datos:" + buf.readUtf() + buf.readNbt());
        };
        try {
            Movil.sincronizar(j);
        } finally {
            MovilRed.salida = antes;
        }
        comprobar(!enviado.isEmpty() && enviado.get(0).startsWith("base/apps:") && enviado.get(0).contains("reloj")
                && enviado.get(0).contains("linterna") && enviado.get(0).contains("ajustes"), "no manda primero las apps activas: " + enviado);
        comprobar(enviado.contains("base/datos:reloj{alarma:615}"), "no manda la alarma guardada: " + enviado);
        h.succeed();
    }
}
