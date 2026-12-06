package com.nova3.movil.linterna;

import com.nova3.Nova3;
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
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * La app Linterna, que alumbra de verdad: mientras un jugador la tiene encendida (y lleva el móvil), el servidor pone
 * hasta dos bloques de luz invisibles ({@link LuzBlock}): uno fuerte hacia donde da el haz y otro más flojo junto al
 * jugador. Se recolocan unas 5 veces por segundo.
 *
 * <p>Reglas para no dejar basura ni romper nada:
 * <ul>
 *   <li>solo se pone luz en bloques de aire: nunca se sustituye otra cosa;</li>
 *   <li>la luz del haz se queda un bloque antes de lo que toca, para dejar libre el hueco donde se ponen las cosas
 *       (un bloque, fuego, agua); si ahí hay algo (hierba, nieve), se echa un poco más atrás;</li>
 *   <li>se quitan al apagarla, al quedarse sin móvil, al salir, morir, cambiar de dimensión y al parar el servidor;</li>
 *   <li>no hay ningún registro que pueda quedarse viejo: una luz de estas en un chunk que se carga y que no es de
 *       ninguna linterna encendida es un resto de un cierre brusco, y se quita.</li>
 * </ul>
 */
public final class Linterna {

    private Linterna() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("linterna", 20));

    /** El bloque de luz invisible. Se rellena en {@link #registrar()}. */
    public static LuzBlock LUZ;

    private static final String ALCANCE = "movil.linterna.alcance";
    /** Cada cuántos tics se recolocan las luces, y cada cuántos se reintenta quitar las que no se pudo. */
    private static final int CADA = 4, CADA_REPASO = 100;
    private static final int LUZ_HAZ = 15, LUZ_CERCA = 9;
    /** Cuánto se separa la luz del haz de lo que toca, y cuántos bloques más puede retroceder si hay algo en medio. */
    private static final double SEPARACION = 1.01D;
    private static final int RETROCESOS = 4;

    private static final Set<UUID> ENCENDIDAS = new HashSet<>();
    /** Las luces que quiere tener ahora cada jugador, y con qué fuerza. */
    private static final Map<UUID, Map<GlobalPos, Integer>> PUESTAS = new HashMap<>();
    /** Chunks recién cargados en los que hay luces: hay que mirar si alguna es huérfana. */
    private static final Deque<GlobalPos> POR_LIMPIAR = new ArrayDeque<>();
    /** Luces que no se pudieron quitar porque su chunk no estaba disponible: se reintenta de vez en cuando. */
    private static final Set<GlobalPos> PENDIENTES = new HashSet<>();

    public static void registrar() {
        LUZ = Registry.register(BuiltInRegistries.BLOCK, Nova3.id("luz"), new LuzBlock(BlockBehaviour.Properties.of()
                .replaceable().noCollission().noOcclusion().noLootTable().instabreak()
                .pushReaction(PushReaction.DESTROY).lightLevel(s -> s.getValue(LuzBlock.FUERZA))));
        Config.SERVIDOR.definirEntero(ALCANCE, 12, 2, 32, "Linterna del móvil: hasta cuántos bloques llega el haz.");
        MovilRed.alRecibir(APP.id(), "poner", (j, datos) -> cambiar(j, datos.readBoolean()));

        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % CADA == 0)
                for (UUID id : new ArrayList<>(ENCENDIDAS)) {
                    ServerPlayer j = servidor.getPlayerList().getPlayer(id);
                    if (j != null) revisar(j);
                }
            if (!POR_LIMPIAR.isEmpty() || servidor.getTickCount() % CADA_REPASO == 0) limpiarPendientes(servidor);
        });
        ServerChunkEvents.CHUNK_LOAD.register(Linterna::alCargarChunk);
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, servidor) -> cambiar(conexion.player, false));
        ServerLivingEntityEvents.AFTER_DEATH.register((entidad, causa) -> {
            if (entidad instanceof ServerPlayer j) cambiar(j, false);
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((j, antes, ahora) -> revisar(j));
        ServerLifecycleEvents.SERVER_STOPPING.register(Linterna::apagarTodas);
    }

    public static boolean encendida(UUID jugador) {
        return ENCENDIDAS.contains(jugador);
    }

    /** Enciende o apaga la linterna de ese jugador. Sin móvil (o retenido, o muerto, o de espectador) no se enciende. */
    public static void cambiar(ServerPlayer j, boolean encender) {
        boolean antes = encendida(j.getUUID());
        if (encender && puede(j)) {
            ENCENDIDAS.add(j.getUUID());
            iluminar(j);
        } else {
            ENCENDIDAS.remove(j.getUUID());
            quitarLuces(j.server, j.getUUID());
        }
        boolean ahora = encendida(j.getUUID());
        if (antes != ahora || encender != ahora) MovilRed.enviar(j, APP.id(), "estado", b -> b.writeBoolean(ahora));
    }

    private static boolean puede(ServerPlayer j) {
        return Movil.tieneMovil(j) && !MovilRed.retenido.test(j) && j.isAlive() && !j.isSpectator() && !j.hasDisconnected() && Apps.activa(APP.id());
    }

    /** Lo que se hace con cada linterna encendida unas veces por segundo: seguir al jugador o apagarse si ya no toca. */
    public static void revisar(ServerPlayer j) {
        if (!encendida(j.getUUID())) return;
        if (puede(j)) iluminar(j);
        else cambiar(j, false);
    }

    /** Apaga todas las linternas y quita sus luces (al parar el servidor, antes de que se guarde el mundo). */
    public static void apagarTodas(MinecraftServer servidor) {
        for (UUID id : new ArrayList<>(PUESTAS.keySet())) quitarLuces(servidor, id);
        ENCENDIDAS.clear();
        limpiarPendientes(servidor);
        POR_LIMPIAR.clear();
        PENDIENTES.clear();
    }

    /** Dónde va la luz del haz de ese jugador, o null si no hay hueco. */
    private static BlockPos dondeDaElHaz(ServerPlayer j) {
        ServerLevel l = j.serverLevel();
        Vec3 ojos = j.getEyePosition(), direccion = j.getLookAngle();
        Vec3 fin = ojos.add(direccion.scale(Config.SERVIDOR.entero(ALCANCE)));
        BlockHitResult golpe = l.clip(new ClipContext(ojos, fin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, j));
        boolean toca = golpe.getType() == HitResult.Type.BLOCK;
        Vec3 punto = toca ? golpe.getLocation() : fin;
        double recorrido = punto.distanceTo(ojos);
        for (int k = 0; k < RETROCESOS; k++) {
            double atras = (toca ? SEPARACION : 0.0D) + k;
            if (atras >= recorrido) break;
            BlockPos p = BlockPos.containing(punto.subtract(direccion.scale(atras)));
            BlockState s = l.getBlockState(p);
            if (s.isAir() || s.is(LUZ)) return p;
        }
        return null;
    }

    /** Pone las luces de ese jugador donde tocan ahora y quita las que ya no. */
    public static void iluminar(ServerPlayer j) {
        ServerLevel l = j.serverLevel();
        ResourceKey<Level> dimension = l.dimension();
        Map<GlobalPos, Integer> quiero = new LinkedHashMap<>();
        quiero.put(GlobalPos.of(dimension, BlockPos.containing(j.getEyePosition())), LUZ_CERCA);
        BlockPos haz = dondeDaElHaz(j);
        // si el haz da justo donde está el jugador, gana la luz fuerte
        if (haz != null) quiero.put(GlobalPos.of(dimension, haz), LUZ_HAZ);

        Map<GlobalPos, Integer> tengo = PUESTAS.computeIfAbsent(j.getUUID(), u -> new HashMap<>());
        // fuera las que ya no tocan (o las que cambian de fuerza)
        for (GlobalPos p : new ArrayList<>(tengo.keySet()))
            if (!tengo.get(p).equals(quiero.get(p))) {
                tengo.remove(p);
                quitarLuz(j.server, p);
            }
        // y dentro las nuevas, solo donde hay aire. Se mira el mundo cada vez: si algo se llevó la luz, se repone
        quiero.forEach((p, fuerza) -> {
            if (!l.isLoaded(p.pos())) return;
            BlockState s = l.getBlockState(p.pos());
            if (s.isAir()) l.setBlock(p.pos(), LUZ.defaultBlockState().setValue(LuzBlock.FUERZA, fuerza), 2 | 16);
            else if (!s.is(LUZ)) return;
            tengo.put(p, fuerza);
        });
    }

    private static void quitarLuces(MinecraftServer servidor, UUID jugador) {
        Map<GlobalPos, Integer> tengo = PUESTAS.remove(jugador);
        if (tengo == null) return;
        for (GlobalPos p : tengo.keySet()) quitarLuz(servidor, p);
    }

    /** Si alguna linterna encendida quiere una luz en ese sitio. */
    private static boolean esDeAlguien(GlobalPos p) {
        for (Map<GlobalPos, Integer> suyas : PUESTAS.values())
            if (suyas.containsKey(p)) return true;
        return false;
    }

    /**
     * Quita la luz de ese sitio, si la hay y ya no es de nadie. Si su chunk no está disponible ahora mismo, se apunta
     * para reintentarlo (y, en cualquier caso, se quitará cuando el chunk vuelva a cargarse).
     */
    private static void quitarLuz(MinecraftServer servidor, GlobalPos p) {
        if (esDeAlguien(p)) return;
        ServerLevel l = servidor.getLevel(p.dimension());
        if (l == null) return;
        if (l.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(p.pos().getX()), SectionPos.blockToSectionCoord(p.pos().getZ())) == null) {
            PENDIENTES.add(p);
            return;
        }
        PENDIENTES.remove(p);
        if (l.getBlockState(p.pos()).is(LUZ)) l.setBlock(p.pos(), Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    /** Si en ese chunk hay alguna luz de linterna (mirando solo la paleta de cada sección: es barato). */
    public static boolean tieneLuces(LevelChunk chunk) {
        for (LevelChunkSection seccion : chunk.getSections())
            if (!seccion.hasOnlyAir() && seccion.maybeHas(s -> s.is(LUZ))) return true;
        return false;
    }

    /** Al cargarse un chunk: si trae luces de linterna, se apunta para repasarlo al final del tic. */
    public static void alCargarChunk(ServerLevel l, LevelChunk chunk) {
        if (LUZ != null && tieneLuces(chunk)) POR_LIMPIAR.add(GlobalPos.of(l.dimension(), chunk.getPos().getWorldPosition()));
    }

    /** Repasa los chunks apuntados y las luces que no se pudieron quitar en su momento. */
    public static void limpiarPendientes(MinecraftServer servidor) {
        for (int i = POR_LIMPIAR.size(); i > 0; i--) {
            GlobalPos c = POR_LIMPIAR.poll();
            ServerLevel l = servidor.getLevel(c.dimension());
            if (l != null) limpiarChunk(l, new ChunkPos(c.pos()));
        }
        for (GlobalPos p : new ArrayList<>(PENDIENTES)) {
            if (esDeAlguien(p)) PENDIENTES.remove(p);
            else quitarLuz(servidor, p);
        }
    }

    /** Quita las luces de linterna de ese chunk que no son de ninguna linterna encendida. */
    private static void limpiarChunk(ServerLevel l, ChunkPos donde) {
        LevelChunk chunk = l.getChunkSource().getChunkNow(donde.x, donde.z);
        if (chunk == null) return;
        LevelChunkSection[] secciones = chunk.getSections();
        for (int i = 0; i < secciones.length; i++) {
            LevelChunkSection seccion = secciones[i];
            if (seccion.hasOnlyAir() || !seccion.maybeHas(s -> s.is(LUZ))) continue;
            int y0 = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int x = 0; x < 16; x++)
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16; z++) {
                        if (!seccion.getBlockState(x, y, z).is(LUZ)) continue;
                        BlockPos p = new BlockPos(donde.getMinBlockX() + x, y0 + y, donde.getMinBlockZ() + z);
                        if (!esDeAlguien(GlobalPos.of(l.dimension(), p))) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
                    }
        }
    }
}
