package com.nova3.movil.linterna;

import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * La app Linterna, que alumbra de verdad: mientras un jugador la tiene encendida (y lleva el móvil), el servidor pone
 * hasta dos bloques de luz invisibles ({@code minecraft:light}): uno fuerte donde da el haz y otro más flojo junto al
 * jugador. Se recolocan unas 5 veces por segundo.
 *
 * <p>Reglas para no dejar basura ni romper nada:
 * <ul>
 *   <li>solo se pone luz en bloques de aire: nunca se sustituye otra cosa (tampoco una luz que ya hubiera);</li>
 *   <li>cada luz puesta se apunta en {@link LucesGuardadas} y solo se quita lo que está apuntado y sigue siendo luz;</li>
 *   <li>se quitan al apagarla, al quedarse sin móvil, al salir, morir, cambiar de dimensión y al parar el servidor;</li>
 *   <li>si alguna quedó puesta por un cierre brusco, se quita en cuanto vuelve a cargarse su chunk.</li>
 * </ul>
 */
public final class Linterna {

    private Linterna() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("linterna", 20));

    private static final String ALCANCE = "movil.linterna.alcance";
    /** Cada cuántos tics se recolocan las luces. */
    private static final int CADA = 4;
    private static final int LUZ_HAZ = 15, LUZ_CERCA = 9;

    private static final Set<UUID> ENCENDIDAS = new HashSet<>();
    /** Las luces que tiene puestas ahora cada jugador, y con qué fuerza. */
    private static final Map<UUID, Map<GlobalPos, Integer>> PUESTAS = new HashMap<>();
    /** Chunks recién cargados en los que hay que mirar si quedó alguna luz huérfana. */
    private static final Deque<GlobalPos> POR_LIMPIAR = new ArrayDeque<>();

    public static void registrar() {
        Config.SERVIDOR.definirEntero(ALCANCE, 12, 2, 32, "Linterna del móvil: hasta cuántos bloques llega el haz.");
        MovilRed.alRecibir(APP.id(), "poner", (j, datos) -> cambiar(j, datos.readBoolean()));

        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % CADA == 0)
                for (UUID id : new ArrayList<>(ENCENDIDAS)) {
                    ServerPlayer j = servidor.getPlayerList().getPlayer(id);
                    if (j != null) revisar(j);
                }
            // los chunks que se cargaron durante el tic se limpian ahora, ya cargados del todo
            for (int i = POR_LIMPIAR.size(); i > 0; i--) {
                GlobalPos c = POR_LIMPIAR.poll();
                ServerLevel l = servidor.getLevel(c.dimension());
                if (l != null) limpiarChunk(l, new ChunkPos(c.pos()));
            }
        });
        ServerChunkEvents.CHUNK_LOAD.register((l, chunk) -> {
            ChunkPos c = chunk.getPos();
            if (hayHuerfanasEn(l, c)) POR_LIMPIAR.add(GlobalPos.of(l.dimension(), c.getWorldPosition()));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, servidor) -> cambiar(conexion.player, false));
        ServerLivingEntityEvents.AFTER_DEATH.register((entidad, causa) -> {
            if (entidad instanceof ServerPlayer j) cambiar(j, false);
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((j, antes, ahora) -> {
            if (encendida(j.getUUID())) revisar(j);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(servidor -> {
            for (UUID id : new ArrayList<>(PUESTAS.keySet())) quitarLuces(servidor, id);
            ENCENDIDAS.clear();
            POR_LIMPIAR.clear();
        });
    }

    public static boolean encendida(UUID jugador) {
        return ENCENDIDAS.contains(jugador);
    }

    /** Enciende o apaga la linterna de ese jugador. Sin móvil no se enciende. */
    public static void cambiar(ServerPlayer j, boolean encender) {
        boolean antes = encendida(j.getUUID());
        if (encender && Movil.tieneMovil(j) && j.isAlive()) {
            ENCENDIDAS.add(j.getUUID());
            iluminar(j);
        } else {
            ENCENDIDAS.remove(j.getUUID());
            quitarLuces(j.server, j.getUUID());
        }
        boolean ahora = encendida(j.getUUID());
        if (antes != ahora || encender != ahora) MovilRed.enviar(j, APP.id(), "estado", b -> b.writeBoolean(ahora));
    }

    /** Lo que se hace con cada linterna encendida unas veces por segundo: seguir al jugador o apagarse si ya no toca. */
    public static void revisar(ServerPlayer j) {
        if (!encendida(j.getUUID())) return;
        if (!Movil.tieneMovil(j) || !j.isAlive() || j.isSpectator() || !Apps.activa(APP.id())) cambiar(j, false);
        else iluminar(j);
    }

    /** Pone las luces de ese jugador donde tocan ahora y quita las que ya no. */
    public static void iluminar(ServerPlayer j) {
        ServerLevel l = j.serverLevel();
        ResourceKey<Level> dimension = l.dimension();
        Vec3 ojos = j.getEyePosition();
        Vec3 fin = ojos.add(j.getLookAngle().scale(Config.SERVIDOR.entero(ALCANCE)));
        BlockHitResult golpe = l.clip(new ClipContext(ojos, fin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, j));
        // el haz alumbra el hueco de delante de lo que toca; si no toca nada, el final del haz
        BlockPos haz = golpe.getType() == HitResult.Type.BLOCK
                ? golpe.getBlockPos().relative(golpe.getDirection())
                : BlockPos.containing(fin);
        Map<GlobalPos, Integer> quiero = new LinkedHashMap<>();
        quiero.put(GlobalPos.of(dimension, BlockPos.containing(ojos)), LUZ_CERCA);
        // si el haz da justo donde está el jugador, gana la luz fuerte
        quiero.put(GlobalPos.of(dimension, haz), LUZ_HAZ);

        MinecraftServer servidor = j.server;
        LucesGuardadas guardadas = LucesGuardadas.de(servidor);
        Map<GlobalPos, Integer> tengo = PUESTAS.computeIfAbsent(j.getUUID(), u -> new HashMap<>());
        // fuera las que ya no tocan (o las que cambian de fuerza)
        for (GlobalPos p : new ArrayList<>(tengo.keySet()))
            if (!tengo.get(p).equals(quiero.get(p))) {
                quitarLuz(servidor, guardadas, p);
                tengo.remove(p);
            }
        // y dentro las nuevas, solo donde hay aire
        quiero.forEach((p, fuerza) -> {
            if (tengo.containsKey(p) || !l.isLoaded(p.pos()) || !l.getBlockState(p.pos()).isAir()) return;
            // apuntada antes de ponerla: si algo falla entre medias, sobra una entrada, nunca una luz
            guardadas.apuntar(dimension, p.pos());
            l.setBlock(p.pos(), Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, fuerza), 2 | 16);
            tengo.put(p, fuerza);
        });
    }

    private static void quitarLuces(MinecraftServer servidor, UUID jugador) {
        Map<GlobalPos, Integer> tengo = PUESTAS.remove(jugador);
        if (tengo == null) return;
        LucesGuardadas guardadas = LucesGuardadas.de(servidor);
        for (GlobalPos p : tengo.keySet()) quitarLuz(servidor, guardadas, p);
    }

    /** Quita una luz nuestra (si sigue siendo luz) y la borra del registro. */
    private static void quitarLuz(MinecraftServer servidor, LucesGuardadas guardadas, GlobalPos p) {
        ServerLevel l = servidor.getLevel(p.dimension());
        if (l == null) return;
        // si su chunk no está cargado, se queda apuntada y se quitará cuando se cargue
        if (!l.isLoaded(p.pos())) return;
        BlockState s = l.getBlockState(p.pos());
        if (s.is(Blocks.LIGHT)) l.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), 2 | 16);
        guardadas.quitar(p.dimension(), p.pos());
    }

    /** Las luces que alguien tiene encendidas ahora mismo en esa dimensión. */
    private static Set<BlockPos> vivas(ResourceKey<Level> dimension) {
        Set<BlockPos> vivas = new HashSet<>();
        for (Map<GlobalPos, Integer> suyas : PUESTAS.values())
            for (GlobalPos p : suyas.keySet())
                if (p.dimension().equals(dimension)) vivas.add(p.pos());
        return vivas;
    }

    private static boolean hayHuerfanasEn(ServerLevel l, ChunkPos chunk) {
        Set<BlockPos> apuntadas = LucesGuardadas.de(l.getServer()).de(l.dimension());
        if (apuntadas.isEmpty()) return false;
        Set<BlockPos> vivas = vivas(l.dimension());
        for (BlockPos p : apuntadas)
            if (new ChunkPos(p).equals(chunk) && !vivas.contains(p)) return true;
        return false;
    }

    /** Quita las luces apuntadas en ese chunk que ya no son de nadie (quedaron de un cierre brusco). */
    public static void limpiarChunk(ServerLevel l, ChunkPos chunk) {
        LucesGuardadas guardadas = LucesGuardadas.de(l.getServer());
        Set<BlockPos> vivas = vivas(l.dimension());
        List<BlockPos> huerfanas = new ArrayList<>();
        for (BlockPos p : guardadas.de(l.dimension()))
            if (new ChunkPos(p).equals(chunk) && !vivas.contains(p)) huerfanas.add(p);
        for (BlockPos p : huerfanas) quitarLuz(l.getServer(), guardadas, GlobalPos.of(l.dimension(), p));
    }
}
