package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.eventos.Eventos;
import com.nova3.admin.eventos.carrera.Busqueda;
import com.nova3.admin.eventos.carrera.Carrera;
import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.admin.eventos.carrera.Competiciones;
import com.nova3.admin.eventos.carrera.DatosCompeticion;
import com.nova3.admin.eventos.carrera.Premio;
import com.nova3.banco.Banco;
import com.nova3.config.Config;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** El evento de búsqueda del tesoro y carrera: permisos, quién gana, teletransportes, el cofre, los premios y parar. */
public class CompeticionPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    private static Vec3 en(GameTestHelper h, int x, int z) {
        return Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(x, 2, z)));
    }

    /** Un jugador de mentira distinto para cada prueba, de pie en ese sitio de la zona de la prueba. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre, int x, int z) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("competir_" + nombre).getBytes()), nombre));
        mover(j, en(h, x, z));
        return j;
    }

    private static void mover(ServerPlayer j, Vec3 a) {
        j.setPos(a.x, a.y, a.z);
    }

    /** Un premio: id del objeto ("" sin objeto), cantidad y dinero. */
    private record P(String id, int cantidad, long dinero) {}

    private static final P NADA = new P("", 0, 0);

    private static FriendlyByteBuf lanzar(String evento, int minutos, boolean opcion, P... premios) {
        return buf(b -> {
            b.writeUtf(evento);
            b.writeVarInt(minutos);
            for (int i = 0; i < 3; i++) {
                P p = i < premios.length ? premios[i] : NADA;
                b.writeUtf(p.id());
                b.writeVarInt(p.cantidad());
                b.writeVarLong(p.dinero());
            }
            b.writeBoolean(opcion);
        });
    }

    private record Envio(ServerPlayer aQuien, String seccion, String tipo, FriendlyByteBuf datos) {}

    private static final class Mundillo {
        final List<Envio> envios = new ArrayList<>();
        final List<Packet<?>> paquetes = new ArrayList<>();
        final List<String> registro = new ArrayList<>(), banco = new ArrayList<>();
        final Map<UUID, ServerPlayer> conectados = new HashMap<>();

        /** El motivo del último «resultado» que le ha llegado a ese jugador del evento ("" si fue bien), o null. */
        String motivo(ServerPlayer aQuien) {
            for (int i = envios.size() - 1; i >= 0; i--) {
                Envio e = envios.get(i);
                if (e.aQuien() != aQuien || !e.tipo().equals("resultado")) continue;
                FriendlyByteBuf c = new FriendlyByteBuf(e.datos().copy());
                c.readUtf();
                return c.readUtf();
            }
            return null;
        }
    }

    private static boolean despachar(ServerPlayer j, String accion, FriendlyByteBuf b) {
        return PanelRed.despachar(j, Panel.EVENTOS, accion, b);
    }

    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> conectados, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salida = PanelRed.salida;
        BiConsumer<ServerPlayer, Packet<?>> salidaEventos = Eventos.salida;
        BiFunction<MinecraftServer, UUID, ServerPlayer> buscar = Eventos.buscar;
        Function<MinecraftServer, List<ServerPlayer>> publico = Eventos.conectados;
        Consumer<String> registro = Competicion.registro, banco = Banco.registro;
        Mundillo m = new Mundillo();
        for (ServerPlayer j : conectados) m.conectados.put(j.getUUID(), j);
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> m.envios.add(new Envio(j, b.readUtf(), b.readUtf(), b));
        Eventos.salida = (j, p) -> m.paquetes.add(p);
        Eventos.buscar = (servidor, id) -> m.conectados.get(id);
        Eventos.conectados = servidor -> List.copyOf(m.conectados.values());
        Competicion.registro = m.registro::add;
        Banco.registro = m.banco::add;
        PanelRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            Busqueda.EVENTO.alCerrar(s);
            Carrera.EVENTO.alCerrar(s);
            DatosCompeticion d = DatosCompeticion.de(s);
            for (DatosCompeticion.Cofre c : d.cofres()) {
                ServerLevel l = s.getLevel(c.sitio().dimension());
                if (l != null) l.removeBlock(c.sitio().pos(), false);
            }
            d.vaciar();
            Panel.esOp = esOp;
            PanelRed.salida = salida;
            Eventos.salida = salidaEventos;
            Eventos.buscar = buscar;
            Eventos.conectados = publico;
            Competicion.registro = registro;
            Banco.registro = banco;
            PanelRed.nuevoSegundo();
            Config.SERVIDOR.fijar("eventos.busqueda.espera", "120");
            Config.SERVIDOR.fijar("eventos.carrera.espera", "120");
            Config.SERVIDOR.fijar("eventos.competir.max_objetos", "16");
            Config.SERVIDOR.fijar("eventos.competir.max_dinero", "1000");
            Config.SERVIDOR.fijar("eventos.competir.premios", Premio.PERMITIDOS_BASE);
            for (ServerPlayer j : conectados) {
                j.getInventory().clearContent();
                if (j.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) j.setGameMode(GameType.SURVIVAL);
            }
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(4, 2, 4))).inflate(12.0D)))
                e.discard();
        }
    }

    /** El recorrido de siempre: salida en (1, 1), un punto en (1, 7) y la meta en (7, 7). Lo marca el op yendo a cada sitio. */
    private static void recorrido(GameTestHelper h, ServerPlayer op) {
        int[][] sitios = {{1, 1, Competicion.SALIDA}, {1, 7, Competicion.PUNTO}, {7, 7, Competicion.META}};
        for (int[] s : sitios) {
            mover(op, en(h, s[0], s[1]));
            comprobar(despachar(op, "carrera_marcar", buf(b -> b.writeVarInt(s[2]))), "el op no puede marcar el recorrido");
        }
        mover(op, en(h, 0, 4));
    }

    private static void tics(MinecraftServer s, Competicion c, int n) {
        for (int i = 0; i < n; i++) c.tic(s);
    }

    /** Pone un cofre donde está el op (mirando al cielo, para que no apunte a ningún bloque) y dice dónde ha quedado. */
    private static BlockPos cofre(GameTestHelper h, ServerPlayer op, int x, int z) {
        mover(op, en(h, x, z));
        op.setXRot(-90.0F);
        int antes = DatosCompeticion.de(h.getLevel().getServer()).cofres().size();
        comprobar(despachar(op, "busqueda_poner", buf(b -> {})), "el op no puede poner un cofre");
        List<DatosCompeticion.Cofre> cs = DatosCompeticion.de(h.getLevel().getServer()).cofres();
        comprobar(cs.size() == antes + 1, "no se apunta el cofre");
        BlockPos pos = cs.get(cs.size() - 1).sitio().pos();
        comprobar(h.getLevel().getBlockState(pos).is(Competiciones.COFRE), "no hay cofre en " + pos);
        mover(op, en(h, 0, 0));
        return pos;
    }

    // ------------------------------------------------------------------ permisos

    /** Sin permiso no se lanza nada, no se pone ningún cofre ni se marca el recorrido. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sinPermisoNoSeHaceNada(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_permiso", 0, 0), curioso = jugador(h, "curioso_c", 2, 2), ana = jugador(h, "ana_c", 3, 3);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, curioso, ana), m -> {
            DatosCompeticion d = DatosCompeticion.de(s);
            comprobar(!despachar(curioso, "busqueda_poner", buf(b -> {})) && d.cofres().isEmpty(), "cualquiera pone un cofre del tesoro");
            comprobar(!h.getLevel().getBlockState(h.absolutePos(new BlockPos(2, 2, 2))).is(Competiciones.COFRE), "ha aparecido un cofre");
            comprobar(!despachar(curioso, "carrera_marcar", buf(b -> b.writeVarInt(Competicion.SALIDA))) && d.ruta().isEmpty(),
                    "cualquiera marca la salida");
            recorrido(h, op);
            BlockPos c = cofre(h, op, 5, 5);
            comprobar(!despachar(curioso, "lanzar", lanzar(Carrera.ID, 5, false)) && !Carrera.EVENTO.enMarcha(), "cualquiera lanza una carrera");
            comprobar(!despachar(curioso, "lanzar", lanzar(Busqueda.ID, 5, false)) && !Busqueda.EVENTO.enMarcha(), "cualquiera lanza una búsqueda");
            comprobar(!despachar(curioso, "busqueda_quitar", buf(b -> b.writeBoolean(true))) && d.cofres().size() == 1, "cualquiera quita los cofres");
            comprobar(!despachar(curioso, "carrera_borrar", buf(b -> {})) && d.ruta().size() == 3, "cualquiera borra el recorrido");
            comprobar(!despachar(curioso, "busqueda_pista", buf(b -> b.writeUtf("Junto a la fuente"))), "cualquiera manda pistas");
            // con permiso sí, y lo que trae se mira
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)) && Busqueda.EVENTO.enMarcha(), "el op no puede lanzar la búsqueda");
            comprobar(!despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)) && "evento.nova3.competir.otra".equals(m.motivo(op)),
                    "se lanzan las dos a la vez: " + m.motivo(op));
            comprobar(!despachar(op, "busqueda_pista", buf(b -> b.writeUtf("§cRojo"))), "vale una pista con colores");
            comprobar(!despachar(op, "busqueda_pista", buf(b -> b.writeUtf("   "))), "vale una pista vacía");
            comprobar(despachar(op, "busqueda_pista", buf(b -> b.writeUtf("Junto a la fuente"))), "el op no puede mandar una pista");
            comprobar(!despachar(op, "busqueda_pista", buf(b -> b.writeUtf("Otra"))), "se mandan pistas sin esperar");
            comprobar(!despachar(op, "busqueda_poner", buf(b -> {})), "se ponen cofres en mitad de la búsqueda");
            comprobar(!despachar(op, "busqueda_quitar", buf(b -> b.writeBoolean(true))), "se quitan los cofres en mitad de la búsqueda");
            comprobar(h.getLevel().getBlockState(c).is(Competiciones.COFRE), "el cofre se ha ido");
            // los números que no valen
            comprobar(Busqueda.EVENTO.parar(op), "no se para");
            Config.SERVIDOR.fijar("eventos.busqueda.espera", "0");
            Busqueda.EVENTO.alCerrar(s);
            comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 0, false)) && "evento.nova3.competir.minutos".equals(m.motivo(op)), "vale 0 minutos");
            comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 100000, false)), "vale una búsqueda eterna");
            comprobar(!despachar(op, "carrera_marcar", buf(b -> b.writeVarInt(7))), "vale un tipo de punto que no existe");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ la carrera

    /** Gana quien pasa por los puntos en orden y llega antes; atajar no sirve. Los premios van a los primeros y quedan apuntados. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void carreraEnOrdenYPremios(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_carrera", 0, 0), ana = jugador(h, "ana_carrera", 1, 1), beto = jugador(h, "beto_carrera", 1, 1),
                cris = jugador(h, "cris_carrera", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, beto, cris), m -> {
            recorrido(h, op);
            long antesAna = Banco.saldo(s, ana.getUUID()), antesBeto = Banco.saldo(s, beto.getUUID());
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, new P("minecraft:diamond", 2, 100), new P("minecraft:emerald", 1, 0))),
                    "no se lanza la carrera: " + m.motivo(op));
            comprobar(Carrera.EVENTO.participa(ana.getUUID()) && Carrera.EVENTO.participa(cris.getUUID()) && !Carrera.EVENTO.participa(op.getUUID()),
                    "no participan los que tienen que participar (quien la lanza, no)");
            comprobar(Carrera.EVENTO.conBarra(), "no hay barra");
            // durante la cuenta del principio no se avanza
            mover(beto, en(h, 1, 4));
            Carrera.EVENTO.tic(s);
            mover(beto, en(h, 1, 1));
            tics(s, Carrera.EVENTO, Competicion.CUENTA);
            comprobar(Carrera.EVENTO.fase() == Competicion.Fase.MARCHA, "no empieza tras la cuenta");
            comprobar(m.paquetes.stream().anyMatch(p -> p instanceof net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket),
                    "no salen títulos");
            Carrera.EVENTO.tic(s);
            comprobar(Carrera.EVENTO.progreso(ana.getUUID()) == 1, "no cuenta la salida: " + Carrera.EVENTO.progreso(ana.getUUID()));

            // Ana ataja a la meta sin pasar por el punto: no le vale
            mover(ana, en(h, 7, 7));
            Carrera.EVENTO.tic(s);
            comprobar(Carrera.EVENTO.progreso(ana.getUUID()) == 1 && Carrera.EVENTO.podio().isEmpty(), "atajando se llega a la meta");
            // Beto hace el recorrido en orden, de tres en tres bloques
            int[][] camino = {{1, 4}, {1, 7}, {4, 7}, {7, 7}};
            for (int[] p : camino) {
                mover(beto, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(Carrera.EVENTO.podio().size() == 1 && Carrera.EVENTO.podio().get(0).nombre().equals("beto_carrera"), "Beto no gana");
            // Ana vuelve atrás, pasa por el punto y llega: segunda
            for (int[] p : new int[][]{{4, 7}, {1, 7}, {4, 7}, {7, 7}}) {
                mover(ana, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(Carrera.EVENTO.podio().size() == 2 && Carrera.EVENTO.podio().get(1).nombre().equals("ana_carrera"), "Ana no es segunda");
            comprobar(Carrera.EVENTO.enMarcha(), "se acaba con Cris todavía corriendo");

            // los premios: los objetos al inventario y el dinero al banco, con quien la lanzó como autor
            comprobar(beto.getInventory().countItem(Items.DIAMOND) == 2 && Banco.saldo(s, beto.getUUID()) == antesBeto + 100, "Beto no tiene su premio");
            comprobar(ana.getInventory().countItem(Items.EMERALD) == 1 && Banco.saldo(s, ana.getUUID()) == antesAna, "Ana no tiene su premio");
            comprobar(m.banco.stream().anyMatch(l -> l.startsWith("[Banco]") && l.contains("Lo ha hecho op_carrera")), "el dinero no queda en el registro del banco: " + m.banco);
            comprobar(m.registro.stream().anyMatch(l -> l.contains("1º puesto") && l.contains("beto_carrera") && l.contains("2 minecraft:diamond")),
                    "el premio no queda en el registro: " + m.registro);
            comprobar(m.registro.stream().anyMatch(l -> l.contains("op_carrera ha lanzado la carrera")), "no se apunta quién la lanza");

            // se acaba al llegar Cris: los tres primeros, en el registro
            for (int[] p : camino) {
                mover(cris, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            Carrera.EVENTO.tic(s);
            comprobar(!Carrera.EVENTO.enMarcha() && !Carrera.EVENTO.conBarra(), "no se acaba con los tres en el podio");
            comprobar(m.registro.stream().anyMatch(l -> l.contains("Podio: 1º beto_carrera") && l.contains("3º cris_carrera")), "el podio no se apunta: " + m.registro);
        });
        h.succeed();
    }

    /** Quien se teletransporta o se pone en creativo queda fuera, aunque luego llegue a la meta. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void teletransporteDescalifica(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_tp", 0, 0), dani = jugador(h, "dani_tp", 1, 1), eva = jugador(h, "eva_tp", 1, 1), fede = jugador(h, "fede_tp", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, dani, eva, fede), m -> {
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, new P("minecraft:diamond", 1, 0))), "no se lanza");
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            // Dani se va lejos de golpe (una perla, un /tp) y vuelve junto a la meta
            mover(dani, en(h, 1, 60));
            Carrera.EVENTO.tic(s);
            comprobar("teletransporte".equals(Carrera.EVENTO.fuera(dani.getUUID())), "un salto de 59 bloques no deja fuera: " + Carrera.EVENTO.fuera(dani.getUUID()));
            for (int[] p : new int[][]{{1, 4}, {1, 7}, {4, 7}, {7, 7}}) {
                mover(dani, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(Carrera.EVENTO.podio().isEmpty() && dani.getInventory().countItem(Items.DIAMOND) == 0, "quien queda fuera gana igual");
            // Eva se pone en creativo
            eva.setGameMode(GameType.CREATIVE);
            Carrera.EVENTO.tic(s);
            comprobar("modo".equals(Carrera.EVENTO.fuera(eva.getUUID())), "en creativo sigue corriendo");
            comprobar(Carrera.EVENTO.enMarcha() && Carrera.EVENTO.activo(fede.getUUID()), "Fede ya no corre");
            // Fede anda normal (menos de diez bloques por tic) y llega
            for (int[] p : new int[][]{{1, 7}, {7, 7}}) {
                mover(fede, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(Carrera.EVENTO.podio().size() == 1 && fede.getInventory().countItem(Items.DIAMOND) == 1, "andar seis bloques por tic deja fuera");
            Carrera.EVENTO.tic(s);
            comprobar(!Carrera.EVENTO.enMarcha(), "no se acaba sin nadie corriendo");
            comprobar(m.registro.stream().anyMatch(l -> l.contains("dani_tp queda fuera")), "no se apunta quién queda fuera");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ el cofre

    /** Cada cofre da su premio una vez, al primero que lo abre de verdad y desde cerca; uno por jugador; quien lo puso no juega. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cofreUnaVezYAlcance(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_cofre", 0, 0), ana = jugador(h, "ana_cofre", 1, 1), beto = jugador(h, "beto_cofre", 1, 1),
                lejos = jugador(h, "lejos_cofre", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        ServerLevel l = h.getLevel();
        montar(h, Set.of(op), List.of(op, ana, beto, lejos), m -> {
            BlockPos uno = cofre(h, op, 3, 3), dos = cofre(h, op, 6, 6);
            comprobar(!Busqueda.ENCONTRADO.equals(Busqueda.EVENTO.abrir(ana, uno)), "sin búsqueda el cofre da premio");
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, true, new P("minecraft:diamond", 1, 0), new P("minecraft:gold_ingot", 3, 0))),
                    "no se lanza la búsqueda: " + m.motivo(op));
            comprobar(!Busqueda.EVENTO.participa(op.getUUID()) && Busqueda.EVENTO.participa(ana.getUUID()), "participa quien puso los cofres");
            comprobar("evento.nova3.busqueda.aun_no".equals(Busqueda.EVENTO.abrir(ana, uno)), "se abre antes del «¡Ya!»");
            tics(s, Busqueda.EVENTO, Competicion.CUENTA + 1);

            // desde lejos (diez bloques), no
            Vec3 c = Vec3.atBottomCenterOf(uno);
            mover(lejos, c.add(10.0D, 0.0D, 0.0D));
            comprobar("evento.nova3.busqueda.lejos".equals(Busqueda.EVENTO.abrir(lejos, uno)), "se abre desde diez bloques");
            // Ana, al lado, lo abre con el clic derecho de verdad (el uso del bloque)
            mover(ana, c.add(1.2D, 0.0D, 0.0D));
            Busqueda.EVENTO.tic(s);
            BlockState estado = l.getBlockState(uno);
            estado.use(l, ana, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(uno), Direction.EAST, uno, false));
            comprobar(Busqueda.EVENTO.haEncontrado(ana.getUUID()) && ana.getInventory().countItem(Items.DIAMOND) == 1, "Ana no se lleva el premio");
            comprobar(l.getBlockState(uno).isAir() && DatosCompeticion.de(s).cofres().size() == 1, "el cofre encontrado sigue ahí");
            // ya no da nada más: ni a Beto, ni otra vez a Ana
            mover(beto, c.add(-1.2D, 0.0D, 0.0D));
            Busqueda.EVENTO.tic(s);
            comprobar(!Busqueda.ENCONTRADO.equals(Busqueda.EVENTO.abrir(beto, uno)) && beto.getInventory().countItem(Items.DIAMOND) == 0
                    && beto.getInventory().countItem(Items.GOLD_INGOT) == 0, "el cofre da premio dos veces");
            comprobar(!Busqueda.ENCONTRADO.equals(Busqueda.EVENTO.abrir(ana, uno)) && ana.getInventory().countItem(Items.DIAMOND) == 1, "Ana cobra dos veces");
            // uno por persona
            Vec3 c2 = Vec3.atBottomCenterOf(dos);
            for (int i = 1; i <= 3; i++) {
                mover(ana, c.add((c2.x - c.x) * i / 3.0D + 1.0D, 0.0D, (c2.z - c.z) * i / 3.0D));
                Busqueda.EVENTO.tic(s);
            }
            comprobar("evento.nova3.busqueda.ya_tienes".equals(Busqueda.EVENTO.abrir(ana, dos)), "Ana se lleva dos cofres");
            for (int i = 1; i <= 3; i++) {
                mover(beto, c.add((c2.x - c.x) * i / 3.0D - 1.0D, 0.0D, (c2.z - c.z) * i / 3.0D));
                Busqueda.EVENTO.tic(s);
            }
            comprobar(Busqueda.ENCONTRADO.equals(Busqueda.EVENTO.abrir(beto, dos)) && beto.getInventory().countItem(Items.GOLD_INGOT) == 3,
                    "Beto no se lleva el segundo premio");
            Busqueda.EVENTO.tic(s);
            comprobar(!Busqueda.EVENTO.enMarcha(), "no se acaba con todos los cofres encontrados");
            List<Competicion.Puesto> podio = Busqueda.EVENTO.podio();
            comprobar(podio.size() == 2 && podio.get(0).nombre().equals("ana_cofre") && podio.get(1).nombre().equals("beto_cofre"), "el podio es " + podio);
        });
        h.succeed();
    }

    /** El cofre no tiene objeto (no se fabrica, no está en el creativo, el clic central no da nada), no suelta nada y no se mueve. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cofreNoSeConsigue(GameTestHelper h) {
        ServerLevel l = h.getLevel();
        comprobar(!BuiltInRegistries.ITEM.containsKey(Nova3.id("cofre_tesoro")), "el cofre tiene objeto");
        comprobar(Competiciones.COFRE.asItem() == Items.AIR, "el cofre se convierte en un objeto");
        BlockPos pos = h.absolutePos(new BlockPos(4, 2, 4));
        BlockState estado = Competiciones.COFRE.defaultBlockState();
        l.setBlock(pos, estado, 3);
        comprobar(Competiciones.COFRE.getCloneItemStack(l, pos, estado).isEmpty(), "el clic central da algo");
        comprobar(estado.getPistonPushReaction() == PushReaction.BLOCK, "los pistones lo mueven");
        comprobar(estado.getDestroySpeed(l, pos) < 0.0F && Competiciones.COFRE.getExplosionResistance() > 1000.0F, "se puede romper en supervivencia o con una explosión");
        comprobar(estado.is(BlockTags.WITHER_IMMUNE) && estado.is(BlockTags.DRAGON_IMMUNE), "el wither o el dragón lo rompen");
        comprobar(Block.getDrops(estado, l, pos, null).isEmpty(), "suelta algo");
        l.destroyBlock(pos, true);
        comprobar(l.getBlockState(pos).isAir(), "no se rompe con un comando");
        comprobar(l.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(3.0D)).isEmpty(), "al romperlo suelta algo");
        h.succeed();
    }

    /** Si se rompe un cofre durante la búsqueda, deja de contar; rotos todos, se acaba. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cofreRotoDejaDeContar(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_roto", 0, 0), ana = jugador(h, "ana_roto", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana), m -> {
            BlockPos uno = cofre(h, op, 3, 3), dos = cofre(h, op, 6, 6);
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)), "no se lanza");
            tics(s, Busqueda.EVENTO, Competicion.CUENTA + 1);
            h.getLevel().destroyBlock(uno, true);
            comprobar(Busqueda.EVENTO.enMarcha() && Busqueda.EVENTO.marcas(s).size() == 1 && DatosCompeticion.de(s).cofres().size() == 1,
                    "el cofre roto sigue contando");
            h.getLevel().destroyBlock(dos, true);
            comprobar(!Busqueda.EVENTO.enMarcha(), "sin cofres sigue la búsqueda");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ premios

    /** Los premios: solo objetos de la lista, con tope de cantidad y de dinero. Lo que no vale no se cambia: no se lanza. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void premiosConTope(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_premios", 0, 0), ana = jugador(h, "ana_premios", 1, 1);
        montar(h, Set.of(op), List.of(op, ana), m -> {
            recorrido(h, op);
            Object[][] malos = {
                    {new P("minecraft:netherite_block", 1, 0), "evento.nova3.competir.premio_objeto"},
                    {new P("minecraft:bedrock", 1, 0), "evento.nova3.competir.premio_objeto"},
                    {new P("nova3:cofre_tesoro", 1, 0), "evento.nova3.competir.premio_objeto"},
                    {new P("no es un id", 1, 0), "evento.nova3.competir.premio_objeto"},
                    {new P("minecraft:diamond", 17, 0), "evento.nova3.competir.premio_cantidad"},
                    {new P("minecraft:diamond", 0, 0), "evento.nova3.competir.premio_cantidad"},
                    {new P("minecraft:diamond", -3, 0), "evento.nova3.competir.premio_cantidad"},
                    {new P("", 5, 0), "evento.nova3.competir.premio_cantidad"},
                    {new P("", 0, 1001), "evento.nova3.competir.premio_dinero"},
                    {new P("", 0, -50), "evento.nova3.competir.premio_dinero"},
            };
            for (Object[] malo : malos) {
                P p = (P) malo[0];
                comprobar(!despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, NADA, p)) && !Carrera.EVENTO.enMarcha(), "vale el premio " + p);
                comprobar(malo[1].equals(m.motivo(op)), "el motivo de " + p + " es " + m.motivo(op));
            }
            // el tope y la lista salen de la configuración
            Config.SERVIDOR.fijar("eventos.competir.max_objetos", "5");
            Config.SERVIDOR.fijar("eventos.competir.premios", "minecraft:cookie, noexiste:nada");
            comprobar(Premio.validar("minecraft:cookie", 6, 0) != null && Premio.validar("minecraft:cookie", 5, 0) == null
                    && Premio.validar("minecraft:diamond", 1, 0) != null, "no se hace caso a la configuración");
            comprobar(Premio.permitidos().equals(List.of(Items.COOKIE)), "la lista es " + Premio.permitidos());
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, new P("minecraft:cookie", 5, 1000))), "no vale un premio en el tope");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ parar

    /** Parar lo deja todo limpio: sin barra, sin participantes, los cofres ya no dan nada y hay que esperar para otra. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pararLoDejaLimpio(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_parar", 0, 0), curioso = jugador(h, "curioso_parar", 2, 2), ana = jugador(h, "ana_parar", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, curioso, ana), m -> {
            BlockPos uno = cofre(h, op, 3, 3);
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false, new P("minecraft:diamond", 1, 50))), "no se lanza");
            tics(s, Busqueda.EVENTO, Competicion.CUENTA + 1);
            comprobar(!despachar(curioso, "parar", buf(b -> b.writeUtf(Busqueda.ID))) && Busqueda.EVENTO.enMarcha(), "cualquiera la para");
            comprobar(despachar(op, "parar", buf(b -> b.writeUtf(Busqueda.ID))), "el op no la para");
            comprobar(!Busqueda.EVENTO.enMarcha() && !Busqueda.EVENTO.conBarra() && !Busqueda.EVENTO.participa(ana.getUUID()), "queda algo en marcha");
            comprobar(Busqueda.EVENTO.espera() > 0, "no hay espera tras pararla");
            mover(ana, Vec3.atBottomCenterOf(uno).add(1.2D, 0.0D, 0.0D));
            comprobar("evento.nova3.busqueda.no_hay".equals(Busqueda.EVENTO.abrir(ana, uno)) && ana.getInventory().countItem(Items.DIAMOND) == 0,
                    "el cofre da premio después de parar");
            // lo preparado se queda para la próxima
            comprobar(h.getLevel().getBlockState(uno).is(Competiciones.COFRE) && DatosCompeticion.de(s).cofres().size() == 1, "el cofre se ha ido al parar");
            comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)) && "evento.nova3.competir.espera".equals(m.motivo(op)), "no hay que esperar");
            comprobar(m.registro.stream().anyMatch(l -> l.contains("parada por op_parar")), "no se apunta quién la para");
            // quitar los cofres desde el panel los quita del mundo
            comprobar(despachar(op, "busqueda_quitar", buf(b -> b.writeBoolean(true))) && h.getLevel().getBlockState(uno).isAir()
                    && DatosCompeticion.de(s).cofres().isEmpty(), "no se quitan los cofres");
            // y la carrera, igual
            Config.SERVIDOR.fijar("eventos.carrera.espera", "0");
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza la carrera");
            comprobar(despachar(op, "parar", buf(b -> b.writeUtf(Carrera.ID))) && !Carrera.EVENTO.enMarcha() && !Carrera.EVENTO.conBarra(), "la carrera no se para");
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "sin espera no se vuelve a lanzar");
        });
        h.succeed();
    }
}
