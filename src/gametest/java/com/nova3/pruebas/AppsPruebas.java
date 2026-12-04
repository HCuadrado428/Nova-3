package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.movil.Movil;
import com.nova3.movil.apps.Ajustes;
import com.nova3.movil.apps.Reloj;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.linterna.Linterna;
import com.nova3.movil.linterna.LucesGuardadas;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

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
     * La luz del haz tiene que caer en el bloque de aire de delante del muro, a la altura de los ojos.
     */
    private static ServerPlayer frenteAlMuro(GameTestHelper h, String nombre, int z) {
        for (int y = 1; y <= 5; y++)
            for (int k = 0; k <= 6; k++) h.setBlock(new BlockPos(6, y, k), Blocks.STONE);
        ServerPlayer j = jugador(h, nombre);
        BlockPos pies = h.absolutePos(new BlockPos(1, 2, z));
        // mirando hacia +x (guiñada -90), sin inclinar la cabeza
        j.moveTo(pies.getX() + 0.5D, pies.getY(), pies.getZ() + 0.5D, -90.0F, 0.0F);
        return j;
    }

    private static int luz(GameTestHelper h, BlockPos pos) {
        BlockState s = h.getBlockState(pos);
        return s.is(Blocks.LIGHT) ? s.getValue(LightBlock.LEVEL) : -1;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaPoneLuzDondeMiraYLaQuitaAlApagar(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna", 1);
        BlockPos haz = new BlockPos(5, 3, 1), cerca = new BlockPos(1, 3, 1);
        try {
            comprobar(MovilRed.despachar(j, "linterna", "poner", booleano(true)), "no acepta encender");
            comprobar(Linterna.encendida(j.getUUID()), "no queda encendida");
            comprobar(luz(h, haz) == 15, "no hay luz fuerte delante del muro (hay " + h.getBlockState(haz) + ")");
            comprobar(luz(h, cerca) > 0, "no hay luz junto al jugador");
            LucesGuardadas guardadas = LucesGuardadas.de(j.server);
            comprobar(guardadas.contiene(h.getLevel().dimension(), h.absolutePos(haz)), "la luz no está apuntada en el registro");

            Linterna.cambiar(j, false);
            comprobar(!Linterna.encendida(j.getUUID()), "no se apaga");
            comprobar(h.getBlockState(haz).isAir() && h.getBlockState(cerca).isAir(), "al apagar quedan luces puestas");
            comprobar(!guardadas.contiene(h.getLevel().dimension(), h.absolutePos(haz)), "al apagar la luz sigue apuntada");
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
            BlockPos pies = h.absolutePos(new BlockPos(1, 2, 4));
            j.moveTo(pies.getX() + 0.5D, pies.getY(), pies.getZ() + 0.5D, -90.0F, 0.0F);
            Linterna.revisar(j);
            comprobar(luz(h, new BlockPos(5, 3, 4)) == 15, "la luz no ha ido donde mira ahora");
            comprobar(h.getBlockState(new BlockPos(5, 3, 1)).isAir(), "la luz de antes sigue puesta");
            comprobar(h.getBlockState(new BlockPos(1, 3, 1)).isAir(), "la luz de junto al jugador de antes sigue puesta");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /** Nunca sustituye nada que no sea aire, ni toca una luz que no puso ella. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void linternaNoRompeNada(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_cuidado", 1);
        BlockPos haz = new BlockPos(5, 3, 1);
        try {
            h.setBlock(haz, Blocks.COBWEB);
            Linterna.cambiar(j, true);
            comprobar(h.getBlockState(haz).is(Blocks.COBWEB), "ha sustituido una telaraña por luz");
            Linterna.cambiar(j, false);
            comprobar(h.getBlockState(haz).is(Blocks.COBWEB), "al apagar se ha llevado la telaraña");

            // una luz que ya estaba ahí (de un constructor): ni se cambia ni se quita
            h.setBlock(haz, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 7));
            Linterna.cambiar(j, true);
            comprobar(luz(h, haz) == 7, "ha cambiado una luz ajena");
            Linterna.cambiar(j, false);
            comprobar(luz(h, haz) == 7, "ha quitado una luz ajena");
        } finally {
            Linterna.cambiar(j, false);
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
            comprobar(h.getBlockState(new BlockPos(5, 3, 1)).isAir(), "quedan luces puestas");

            Linterna.cambiar(j, true);
            comprobar(!Linterna.encendida(j.getUUID()), "se puede encender sin móvil");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }

    /** Si el servidor se cerró de golpe con luces puestas, se quitan cuando vuelve a cargarse su chunk. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void lucesHuerfanasSeLimpianAlCargar(GameTestHelper h) {
        ServerPlayer j = frenteAlMuro(h, "linterna_huerfanas", 1);
        BlockPos huerfana = new BlockPos(2, 4, 5), viva = new BlockPos(5, 3, 1);
        LucesGuardadas guardadas = LucesGuardadas.de(j.server);
        try {
            // como si quedara de un cierre brusco: está en el mundo y en el registro, pero no es de nadie
            h.setBlock(huerfana, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 15));
            guardadas.apuntar(h.getLevel().dimension(), h.absolutePos(huerfana));
            Linterna.cambiar(j, true);

            Linterna.limpiarChunk(h.getLevel(), new ChunkPos(h.absolutePos(huerfana)));
            Linterna.limpiarChunk(h.getLevel(), new ChunkPos(h.absolutePos(viva)));
            comprobar(h.getBlockState(huerfana).isAir(), "la luz huérfana sigue ahí");
            comprobar(!guardadas.contiene(h.getLevel().dimension(), h.absolutePos(huerfana)), "la luz huérfana sigue apuntada");
            comprobar(luz(h, viva) == 15, "se ha llevado la luz de una linterna encendida");
        } finally {
            Linterna.cambiar(j, false);
        }
        h.succeed();
    }
}
