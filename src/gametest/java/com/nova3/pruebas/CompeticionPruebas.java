package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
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
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;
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
        /** A quién va cada uno de {@link #paquetes}. */
        final List<ServerPlayer> destinos = new ArrayList<>();
        final List<String> registro = new ArrayList<>(), banco = new ArrayList<>();
        final Map<UUID, ServerPlayer> conectados = new LinkedHashMap<>();

        /** Los paquetes de esa clase que le han llegado a ese jugador, en orden. */
        <T> List<T> de(ServerPlayer aQuien, Class<T> clase) {
            List<T> l = new ArrayList<>();
            for (int i = 0; i < paquetes.size(); i++)
                if (destinos.get(i) == aQuien && clase.isInstance(paquetes.get(i))) l.add(clase.cast(paquetes.get(i)));
            return l;
        }

        void olvidar() {
            paquetes.clear();
            destinos.clear();
        }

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
        Predicate<ServerPlayer> veLosCofres = Busqueda.veLosCofres;
        LongSupplier hoy = Premio.hoy;
        Mundillo m = new Mundillo();
        for (ServerPlayer j : conectados) m.conectados.put(j.getUUID(), j);
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> m.envios.add(new Envio(j, b.readUtf(), b.readUtf(), b));
        Eventos.salida = (j, p) -> {
            m.paquetes.add(p);
            m.destinos.add(j);
        };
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
            Busqueda.veLosCofres = veLosCofres;
            Premio.hoy = hoy;
            PanelRed.nuevoSegundo();
            Config.SERVIDOR.fijar("eventos.busqueda.espera", "120");
            Config.SERVIDOR.fijar("eventos.carrera.espera", "120");
            Config.SERVIDOR.fijar("eventos.competir.max_objetos", "16");
            Config.SERVIDOR.fijar("eventos.competir.max_dinero", "1000");
            Config.SERVIDOR.fijar("eventos.competir.premios", Premio.PERMITIDOS_BASE);
            Config.SERVIDOR.fijar("eventos.competir.min_participantes_premio", "3");
            Config.SERVIDOR.fijar("eventos.competir.max_dinero_dia", "3000");
            Config.SERVIDOR.fijar("eventos.busqueda.caliente_cada", "60");
            for (ServerPlayer j : conectados) {
                j.getInventory().clearContent();
                j.setHealth(j.getMaxHealth());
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

    /**
     * Apunta un cofre donde está el op (mirando al cielo, para que no apunte a ningún bloque) y dice dónde ha quedado. El
     * bloque no se pone hasta el «¡Ya!».
     */
    private static BlockPos cofre(GameTestHelper h, ServerPlayer op, int x, int z) {
        mover(op, en(h, x, z));
        op.setXRot(-90.0F);
        int antes = DatosCompeticion.de(h.getLevel().getServer()).cofres().size();
        comprobar(despachar(op, "busqueda_poner", buf(b -> {})), "el op no puede poner un cofre");
        List<DatosCompeticion.Cofre> cs = DatosCompeticion.de(h.getLevel().getServer()).cofres();
        comprobar(cs.size() == antes + 1, "no se apunta el cofre");
        BlockPos pos = cs.get(cs.size() - 1).sitio().pos();
        comprobar(!h.getLevel().getBlockState(pos).is(Competiciones.COFRE), "el cofre está en el mundo antes de la búsqueda: " + pos);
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
            comprobar(DatosCompeticion.de(s).cofres().size() == 1 && !h.getLevel().getBlockState(c).is(Competiciones.COFRE),
                    "el cofre se ha ido o ya está en el mundo durante la cuenta");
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
            // Dani se teletransporta (un /tp) y vuelve junto a la meta
            Vec3 lejos = en(h, 1, 60);
            dani.teleportTo(h.getLevel(), lejos.x, lejos.y, lejos.z, 0.0F, 0.0F);
            comprobar("teletransporte".equals(Carrera.EVENTO.fuera(dani.getUUID())), "un /tp no deja fuera: " + Carrera.EVENTO.fuera(dani.getUUID()));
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
            // el bloque se quita del mundo, pero lo preparado se queda para la próxima
            comprobar(!h.getLevel().getBlockState(uno).is(Competiciones.COFRE) && DatosCompeticion.de(s).cofres().size() == 1,
                    "el cofre se queda en el mundo, o se olvida, al parar");
            comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)) && "evento.nova3.competir.espera".equals(m.motivo(op)), "no hay que esperar");
            comprobar(m.registro.stream().anyMatch(l -> l.contains("parada por op_parar")), "no se apunta quién la para");
            // quitar los cofres desde el panel los quita del mundo
            comprobar(despachar(op, "busqueda_quitar", buf(b -> b.writeBoolean(true))) && DatosCompeticion.de(s).cofres().isEmpty(), "no se quitan los cofres");
            // y la carrera, igual
            Config.SERVIDOR.fijar("eventos.carrera.espera", "0");
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza la carrera");
            comprobar(despachar(op, "parar", buf(b -> b.writeUtf(Carrera.ID))) && !Carrera.EVENTO.enMarcha() && !Carrera.EVENTO.conBarra(), "la carrera no se para");
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "sin espera no se vuelve a lanzar");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ arreglos de la revisión

    /** Otro objeto para el mismo jugador: como al volver a entrar o al reaparecer tras morir. */
    private static ServerPlayer otroObjeto(GameTestHelper h, ServerPlayer de, Vec3 donde) {
        ServerPlayer j = new FakePlayer(h.getLevel(), de.getGameProfile()) {};
        mover(j, donde);
        return j;
    }

    private static String clave(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    /**
     * Los marcadores: a quien está encima de la salida no le sale nada delante de los ojos, la luz de la meta va alta, el
     * polvo es pequeño, sale cada 20 tics con pocas alturas, se fuerza solo de lejos, nada a más de 160 bloques y nada a
     * quien ni participa ni es admin.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void marcadoresNoTapanNiPesan(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_marca", 0, 0), ana = jugador(h, "ana_marca", 1, 1), medio = jugador(h, "medio_marca", 1, 60),
                lejos = jugador(h, "lejos_marca", 1, 220), miron = jugador(h, "miron_marca", 2, 2);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, medio, lejos, miron), m -> {
            recorrido(h, op);
            mover(ana, en(h, 1, 1));
            miron.setGameMode(GameType.CREATIVE);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza: " + m.motivo(op));
            comprobar(!Carrera.EVENTO.participa(miron.getUUID()), "participa quien está en creativo");
            m.olvidar();
            tics(s, Carrera.EVENTO, 40);
            List<ClientboundLevelParticlesPacket> deAna = m.de(ana, ClientboundLevelParticlesPacket.class);
            comprobar(!deAna.isEmpty(), "a quien participa no le llegan los marcadores");
            comprobar(deAna.size() <= 2 * (3 * Competicion.ALTURAS + 1), "demasiadas partículas en 40 tics: " + deAna.size());
            double ojos = ana.getEyeY();
            BlockPos salida = DatosCompeticion.de(s).salida().pos(), meta = DatosCompeticion.de(s).meta().pos();
            for (ClientboundLevelParticlesPacket p : deAna) {
                comprobar(!p.isOverrideLimiter(), "se fuerzan partículas a menos de 32 bloques");
                if (p.getParticle() instanceof DustParticleOptions polvo)
                    comprobar(polvo.getScale() >= 1.0F && polvo.getScale() <= 1.2F, "el polvo es de escala " + polvo.getScale());
                boolean encima = Math.abs(p.getX() - (salida.getX() + 0.5D)) < 0.01D && Math.abs(p.getZ() - (salida.getZ() + 0.5D)) < 0.01D;
                if (encima) comprobar(p.getY() + 1.0D <= ojos - 1.5D || p.getY() - 1.0D >= ojos + 2.0D,
                        "a quien está en la salida le sale una partícula a la altura de los ojos: " + p.getY() + " (ojos " + ojos + ")");
                if (p.getParticle() == ParticleTypes.END_ROD) comprobar(p.getY() >= meta.getY() + 2.5D, "la luz de la meta va baja: " + p.getY());
            }
            List<ClientboundLevelParticlesPacket> deMedio = m.de(medio, ClientboundLevelParticlesPacket.class);
            comprobar(!deMedio.isEmpty() && deMedio.stream().allMatch(ClientboundLevelParticlesPacket::isOverrideLimiter),
                    "a 50 bloques no se fuerzan los marcadores");
            comprobar(m.de(lejos, ClientboundLevelParticlesPacket.class).isEmpty(), "llegan marcadores a más de 160 bloques");
            comprobar(m.de(miron, ClientboundLevelParticlesPacket.class).isEmpty(), "llegan marcadores a quien ni participa ni es admin");
            comprobar(!m.de(op, ClientboundLevelParticlesPacket.class).isEmpty(), "el admin no ve los marcadores");
        });
        h.succeed();
    }

    /** Con el inventario casi lleno, lo que no cabe del premio cae a los pies: no se pierde nada. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void premioConInventarioLleno(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "ana_lleno", 4, 4);
        montar(h, Set.of(), List.of(ana), m -> {
            for (int i = 0; i < 36; i++) ana.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
            ana.getInventory().setItem(5, new ItemStack(Items.DIAMOND, 60));
            new Premio(Items.DIAMOND, 16, 0).entregar(ana, "la prueba", 1, "nadie");
            int enElSuelo = 0;
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, ana.getBoundingBox().inflate(4.0D)))
                if (e.getItem().is(Items.DIAMOND)) enElSuelo += e.getItem().getCount();
            comprobar(ana.getInventory().countItem(Items.DIAMOND) == 64 && enElSuelo == 12,
                    "se pierden diamantes: " + ana.getInventory().countItem(Items.DIAMOND) + " dentro y " + enElSuelo + " en el suelo");
        });
        h.succeed();
    }

    /** El dinero de premio solo lo pone un op y con tope diario; un rango con Eventos solo puede dar objetos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void dineroSoloOpYConTope(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_dinero", 0, 0), ayudante = jugador(h, "ayudante_dinero", 0, 1), ana = jugador(h, "ana_dinero", 1, 1),
                beto = jugador(h, "beto_dinero", 2, 1), cris = jugador(h, "cris_dinero", 1, 2);
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin datos = DatosAdmin.de(s);
        Rango r = datos.crear("Ayudante dinero");
        comprobar(r != null && datos.editar(r.id(), "Ayudante dinero", "AY", 12, List.of(Panel.EVENTOS)) && datos.asignar(ayudante.getUUID(), r.id()),
                "no se crea el rango");
        try {
            montar(h, Set.of(op), List.of(op, ayudante, ana, beto, cris), m -> {
                Config.SERVIDOR.fijar("eventos.busqueda.espera", "0");
                BlockPos uno = cofre(h, op, 3, 3), dos = cofre(h, op, 6, 6);
                comprobar(!despachar(ayudante, "lanzar", lanzar(Busqueda.ID, 5, false, new P("", 0, 10))) && !Busqueda.EVENTO.enMarcha()
                        && "evento.nova3.competir.premio_solo_op".equals(m.motivo(ayudante)), "un rango da dinero de premio: " + m.motivo(ayudante));
                comprobar(despachar(ayudante, "lanzar", lanzar(Busqueda.ID, 5, false, new P("minecraft:diamond", 1, 0))) && Busqueda.EVENTO.enMarcha(),
                        "un rango no puede lanzarla con objetos: " + m.motivo(ayudante));
                comprobar(Busqueda.EVENTO.parar(ayudante), "no se para");

                // el tope del día, por quien lanza
                Config.SERVIDOR.fijar("eventos.competir.max_dinero_dia", "150");
                Premio.hoy = () -> 777L;
                comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false, new P("", 0, 100), new P("", 0, 60)))
                        && "evento.nova3.competir.premio_dia".equals(m.motivo(op)), "se pasa del tope del día: " + m.motivo(op));
                long antes = Banco.saldo(s, ana.getUUID());
                comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false, new P("", 0, 100))), "no se lanza con 100: " + m.motivo(op));
                tics(s, Busqueda.EVENTO, Competicion.CUENTA + 1);
                mover(ana, Vec3.atBottomCenterOf(uno).add(1.2D, 0.0D, 0.0D));
                Busqueda.EVENTO.tic(s);
                comprobar(Busqueda.ENCONTRADO.equals(Busqueda.EVENTO.abrir(ana, uno)) && Banco.saldo(s, ana.getUUID()) == antes + 100, "Ana no cobra");
                comprobar(DatosCompeticion.de(s).dineroHoy(op.getUUID()) == 100, "no se apunta lo pagado hoy");
                comprobar(Busqueda.EVENTO.parar(op), "no se para");
                comprobar(!despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false, new P("", 0, 60))) && "evento.nova3.competir.premio_dia".equals(m.motivo(op)),
                        "el tope no cuenta lo ya pagado");
                comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false, new P("", 0, 50))), "no se puede llegar justo al tope: " + m.motivo(op));
                comprobar(Busqueda.EVENTO.parar(op), "no se para");
                Premio.hoy = () -> 778L;
                comprobar(DatosCompeticion.de(s).dineroHoy(op.getUUID()) == 0, "el tope no vuelve a empezar al día siguiente");
                comprobar(h.getLevel().getBlockState(dos).isAir(), "queda un cofre en el mundo");
            });
        } finally {
            datos.borrar(r.id());
        }
        h.succeed();
    }

    /** Con menos participantes que el mínimo se juega sin premios; y quien gana justo al acabar ve su puesto en el título final. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pocosSinPremios(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pocos", 0, 0), ana = jugador(h, "ana_pocos", 1, 1), beto = jugador(h, "beto_pocos", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, beto), m -> {
            Config.SERVIDOR.fijar("eventos.carrera.espera", "0");
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, new P("minecraft:diamond", 2, 0))), "no se lanza con dos: " + m.motivo(op));
            comprobar(m.registro.stream().anyMatch(l -> l.contains("sin premios")), "no se avisa de que va sin premios: " + m.registro);
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            for (int[] p : new int[][]{{1, 4}, {1, 7}, {4, 7}, {7, 7}}) {
                mover(beto, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(Carrera.EVENTO.podio().size() == 1 && beto.getInventory().countItem(Items.DIAMOND) == 0, "con dos hay premio");
            comprobar(Carrera.EVENTO.parar(op), "no se para");

            // con el mínimo en dos, sí; Ana se sale y Beto, al llegar, acaba la carrera: ve su puesto en el título final
            Config.SERVIDOR.fijar("eventos.competir.min_participantes_premio", "2");
            mover(beto, en(h, 1, 1));
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false, new P("minecraft:diamond", 2, 0))), "no se lanza: " + m.motivo(op));
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            ana.setGameMode(GameType.CREATIVE);
            Carrera.EVENTO.tic(s);
            for (int[] p : new int[][]{{1, 4}, {1, 7}, {4, 7}, {7, 7}}) {
                mover(beto, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            comprobar(!Carrera.EVENTO.enMarcha() && beto.getInventory().countItem(Items.DIAMOND) == 2, "con el mínimo no hay premio o no se acaba");
            List<ClientboundSetSubtitleTextPacket> subs = m.de(beto, ClientboundSetSubtitleTextPacket.class);
            comprobar(!subs.isEmpty() && clave(subs.get(subs.size() - 1).getText()).equals("evento.nova3.competir.tu_puesto_tiempo"),
                    "el título final tapa el puesto de quien acaba de ganar");
        });
        h.succeed();
    }

    /**
     * En la búsqueda no juega quien ve los cofres (ops y rangos con Eventos); los cofres no están en el mundo hasta el
     * «¡Ya!» y se quitan al acabar; «quitar cercano» quita también una copia que el admin mira.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void busquedaSinVerLosCofres(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_ver", 0, 0), otroOp = jugador(h, "otro_op_ver", 0, 1), ayudante = jugador(h, "ayudante_ver", 0, 2),
                ana = jugador(h, "ana_ver", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        ServerLevel l = h.getLevel();
        DatosAdmin datos = DatosAdmin.de(s);
        Rango r = datos.crear("Ayudante ver");
        comprobar(r != null && datos.editar(r.id(), "Ayudante ver", "AY", 12, List.of(Panel.EVENTOS)) && datos.asignar(ayudante.getUUID(), r.id()),
                "no se crea el rango");
        try {
            montar(h, Set.of(op, otroOp), List.of(op, otroOp, ayudante, ana), m -> {
                BlockPos uno = cofre(h, op, 3, 3);
                comprobar(Busqueda.EVENTO.marcas(s).size() == 1, "el panel no enseña el cofre apuntado");
                comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)), "no se lanza: " + m.motivo(op));
                comprobar(Busqueda.EVENTO.participa(ana.getUUID()) && !Busqueda.EVENTO.participa(otroOp.getUUID())
                        && !Busqueda.EVENTO.participa(ayudante.getUUID()), "juega quien puede ver los cofres");
                comprobar(!l.getBlockState(uno).is(Competiciones.COFRE), "el cofre está antes del «¡Ya!»");
                m.olvidar();
                tics(s, Busqueda.EVENTO, Competicion.CUENTA - 1);
                comprobar(m.de(ana, ClientboundLevelParticlesPacket.class).isEmpty(), "durante la cuenta se ve dónde está el cofre");
                tics(s, Busqueda.EVENTO, 2);
                comprobar(l.getBlockState(uno).is(Competiciones.COFRE), "el cofre no aparece al «¡Ya!»");
                comprobar(Busqueda.EVENTO.parar(op), "no se para");
                comprobar(!l.getBlockState(uno).is(Competiciones.COFRE) && DatosCompeticion.de(s).cofres().size() == 1,
                        "al acabar el cofre sigue en el mundo o se olvida");

                // una copia (de /clone) que no está apuntada: «quitar cercano» quita la que mira el admin
                BlockPos copia = h.absolutePos(new BlockPos(5, 2, 6));
                l.setBlock(copia, Competiciones.COFRE.defaultBlockState(), 3);
                mover(op, new Vec3(copia.getX() + 0.5D, copia.getY(), copia.getZ() - 1.0D));
                op.setYRot(0.0F);
                op.setXRot(45.0F);
                comprobar(despachar(op, "busqueda_quitar", buf(b -> b.writeBoolean(false))), "no se quita la copia: " + m.motivo(op));
                comprobar(l.getBlockState(copia).isAir() && DatosCompeticion.de(s).cofres().size() == 1, "no se quita la copia, o se quita el apuntado");
            });
        } finally {
            datos.borrar(r.id());
        }
        h.succeed();
    }

    /** El cofre solo lo rompe en creativo quien tiene la sección Eventos: ni en supervivencia ni un creativo cualquiera. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void romperElCofre(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_romper", 0, 0), ana = jugador(h, "ana_romper", 3, 4), cris = jugador(h, "cris_romper", 5, 4);
        ServerLevel l = h.getLevel();
        montar(h, Set.of(op), List.of(op, ana, cris), m -> {
            BlockPos pos = h.absolutePos(new BlockPos(4, 2, 4));
            l.setBlock(pos, Competiciones.COFRE.defaultBlockState(), 3);
            comprobar(!ana.gameMode.destroyBlock(pos) && l.getBlockState(pos).is(Competiciones.COFRE), "en supervivencia se rompe");
            cris.setGameMode(GameType.CREATIVE);
            comprobar(!cris.gameMode.destroyBlock(pos) && l.getBlockState(pos).is(Competiciones.COFRE), "cualquiera en creativo lo rompe");
            op.setGameMode(GameType.SURVIVAL);
            comprobar(!op.gameMode.destroyBlock(pos) && l.getBlockState(pos).is(Competiciones.COFRE), "un admin lo rompe en supervivencia");
            op.setGameMode(GameType.CREATIVE);
            comprobar(op.gameMode.destroyBlock(pos) && l.getBlockState(pos).isAir(), "el admin en creativo no lo puede romper");
        });
        h.succeed();
    }

    /** Teletransportes de verdad: la perla y la fruta coral dejan fuera; ir muy rápido sin teletransporte, no. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void teletransportesDeVerdad(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_tpv", 0, 0), ana = jugador(h, "ana_tpv", 1, 1), beto = jugador(h, "beto_tpv", 1, 1),
                cris = jugador(h, "cris_tpv", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        ServerLevel l = h.getLevel();
        montar(h, Set.of(op), List.of(op, ana, beto, cris), m -> {
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza");
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            // Ana tira una perla corta
            var perla = new ThrownEnderpearl(l, ana) {
                void caer() {
                    onHit(new BlockHitResult(position(), Direction.UP, blockPosition(), false));
                }
            };
            Vec3 cerca = en(h, 1, 3);
            perla.setPos(cerca.x, cerca.y, cerca.z);
            perla.caer();
            comprobar("teletransporte".equals(Carrera.EVENTO.fuera(ana.getUUID())), "la perla no deja fuera: " + Carrera.EVENTO.fuera(ana.getUUID()));
            // Beto come fruta coral
            Items.CHORUS_FRUIT.finishUsingItem(new ItemStack(Items.CHORUS_FRUIT), l, beto);
            comprobar("teletransporte".equals(Carrera.EVENTO.fuera(beto.getUUID())), "la fruta coral no deja fuera: " + Carrera.EVENTO.fuera(beto.getUUID()));
            // Cris va muy rápido (lag, élitros): un salto grande sin teletransporte no cuenta
            mover(cris, en(h, 1, 60));
            Carrera.EVENTO.tic(s);
            comprobar(Carrera.EVENTO.activo(cris.getUUID()), "un salto de 59 bloques sin teletransporte deja fuera: " + Carrera.EVENTO.fuera(cris.getUUID()));
        });
        h.succeed();
    }

    /** «A la salida»: llevar no deja fuera y quien se aleja durante la cuenta vuelve; sin la opción, no juega quien está en otra dimensión. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void carreraALaSalida(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_salida", 0, 0), ana = jugador(h, "ana_salida", 6, 6), beto = jugador(h, "beto_salida", 3, 7),
                cris = jugador(h, "cris_salida", 7, 2);
        MinecraftServer s = h.getLevel().getServer();
        ServerLevel nether = s.getLevel(Level.NETHER);
        ServerPlayer abajo = nether == null ? null
                : FakePlayer.get(nether, new GameProfile(UUID.nameUUIDFromBytes("competir_abajo_salida".getBytes()), "abajo_salida"));
        List<ServerPlayer> todos = new ArrayList<>(List.of(op, ana, beto, cris));
        if (abajo != null) todos.add(abajo);
        montar(h, Set.of(op), todos, m -> {
            Config.SERVIDOR.fijar("eventos.carrera.espera", "0");
            recorrido(h, op);
            Vec3 salida = en(h, 1, 1);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza: " + m.motivo(op));
            comprobar(abajo == null || !Carrera.EVENTO.participa(abajo.getUUID()), "juega quien está en otra dimensión");
            comprobar(Carrera.EVENTO.participa(ana.getUUID()), "no juega Ana");
            comprobar(Carrera.EVENTO.parar(op), "no se para");
            if (abajo != null) m.conectados.remove(abajo.getUUID());

            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, true)), "no se lanza a la salida: " + m.motivo(op));
            for (ServerPlayer j : List.of(ana, beto, cris))
                comprobar(j.position().distanceTo(salida) < 1.0D && Carrera.EVENTO.activo(j.getUUID()),
                        j.getGameProfile().getName() + " no está en la salida o ha quedado fuera: " + Carrera.EVENTO.fuera(j.getUUID()));
            Carrera.EVENTO.tic(s);
            mover(ana, en(h, 6, 1));
            Carrera.EVENTO.tic(s);
            comprobar(ana.position().distanceTo(salida) < 1.0D && Carrera.EVENTO.activo(ana.getUUID()), "quien se aleja en la cuenta no vuelve, o queda fuera");
            tics(s, Carrera.EVENTO, Competicion.CUENTA);
            comprobar(Carrera.EVENTO.fase() == Competicion.Fase.MARCHA && Carrera.EVENTO.activo(ana.getUUID()) && Carrera.EVENTO.progreso(ana.getUUID()) >= 1,
                    "tras la cuenta no sale desde la salida");
        });
        h.succeed();
    }

    /** Volver a entrar no deja fuera; morir (en la carrera) sí; más de un minuto desconectado, también (aunque vuelva). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void reaparecerYVolverAEntrar(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vuelve", 0, 0), ana = jugador(h, "ana_vuelve", 1, 1), beto = jugador(h, "beto_vuelve", 1, 1),
                cris = jugador(h, "cris_vuelve", 1, 1), dani = jugador(h, "dani_vuelve", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, beto, cris, dani), m -> {
            Config.SERVIDOR.fijar("eventos.busqueda.espera", "0");
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza");
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            m.conectados.put(ana.getUUID(), otroObjeto(h, ana, ana.position()));
            Carrera.EVENTO.tic(s);
            comprobar(Carrera.EVENTO.activo(ana.getUUID()), "volver a entrar deja fuera: " + Carrera.EVENTO.fuera(ana.getUUID()));
            beto.setHealth(0.0F);
            m.conectados.put(beto.getUUID(), otroObjeto(h, beto, en(h, 4, 40)));
            Carrera.EVENTO.tic(s);
            comprobar("murio".equals(Carrera.EVENTO.fuera(beto.getUUID())), "morir y reaparecer no deja fuera de la carrera: " + Carrera.EVENTO.fuera(beto.getUUID()));
            // Cris se va menos de un minuto: sigue; Dani, más: queda fuera aunque vuelva
            m.conectados.remove(cris.getUUID());
            m.conectados.remove(dani.getUUID());
            tics(s, Carrera.EVENTO, Competicion.AUSENCIA - 20);
            m.conectados.put(cris.getUUID(), cris);
            tics(s, Carrera.EVENTO, 40);
            comprobar(Carrera.EVENTO.activo(cris.getUUID()), "irse menos de un minuto deja fuera");
            comprobar("desconectado".equals(Carrera.EVENTO.fuera(dani.getUUID())), "irse más de un minuto no deja fuera: " + Carrera.EVENTO.fuera(dani.getUUID()));
            m.conectados.put(dani.getUUID(), dani);
            Carrera.EVENTO.tic(s);
            comprobar(!Carrera.EVENTO.activo(dani.getUUID()), "quien vuelve tras más de un minuto sigue dentro");
            comprobar(Carrera.EVENTO.parar(op), "no se para");

            // en la búsqueda, morir no deja fuera
            BlockPos uno = cofre(h, op, 6, 6);
            beto.setHealth(beto.getMaxHealth());
            m.conectados.put(beto.getUUID(), beto);
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, false)), "no se lanza la búsqueda: " + m.motivo(op));
            tics(s, Busqueda.EVENTO, Competicion.CUENTA + 1);
            beto.setHealth(0.0F);
            m.conectados.put(beto.getUUID(), otroObjeto(h, beto, en(h, 4, 40)));
            Busqueda.EVENTO.tic(s);
            comprobar(Busqueda.EVENTO.activo(beto.getUUID()), "morir deja fuera de la búsqueda: " + Busqueda.EVENTO.fuera(beto.getUUID()));
            comprobar(h.getLevel().getBlockState(uno).is(Competiciones.COFRE), "el cofre no está");
        });
        h.succeed();
    }

    /** Dos llegan a la meta en el mismo tic: gana quien cruzó antes dentro del tic, no quien se mira primero. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void empateEnElMismoTic(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_empate", 0, 0), beto = jugador(h, "beto_empate", 1, 1), ana = jugador(h, "ana_empate", 1, 1),
                cris = jugador(h, "cris_empate", 1, 1);
        MinecraftServer s = h.getLevel().getServer();
        // Beto va antes en la lista: si se mirara en orden, ganaría él
        montar(h, Set.of(op), List.of(op, beto, ana, cris), m -> {
            recorrido(h, op);
            comprobar(despachar(op, "lanzar", lanzar(Carrera.ID, 5, false)), "no se lanza");
            tics(s, Carrera.EVENTO, Competicion.CUENTA + 1);
            for (int[] p : new int[][]{{1, 4}, {1, 7}}) {
                mover(ana, en(h, p[0], p[1]));
                mover(beto, en(h, p[0], p[1]));
                Carrera.EVENTO.tic(s);
            }
            mover(ana, en(h, 3, 7));
            Carrera.EVENTO.tic(s);
            comprobar(Carrera.EVENTO.podio().isEmpty(), "Ana llega antes de tiempo");
            // en el mismo tic: Ana de (3, 7) a (9, 7) cruza la meta a 2/3 del tic; Beto, de (1, 7) a (9, 7), a 3/4
            mover(ana, en(h, 9, 7));
            mover(beto, en(h, 9, 7));
            Carrera.EVENTO.tic(s);
            List<Competicion.Puesto> podio = Carrera.EVENTO.podio();
            comprobar(podio.size() == 2 && podio.get(0).nombre().equals("ana_empate") && podio.get(1).nombre().equals("beto_empate"), "el podio es " + podio);
            comprobar(Carrera.cruce(en(h, 3, 7), en(h, 9, 7), en(h, 7, 7), 3.0D) < Carrera.cruce(en(h, 1, 7), en(h, 9, 7), en(h, 7, 7), 3.0D)
                    && Carrera.cruce(en(h, 1, 1), en(h, 1, 2), en(h, 7, 7), 3.0D) < 0.0D, "el momento del cruce no sale bien");
        });
        h.succeed();
    }

    /** «Caliente / frío»: cada N segundos sale en la barra de acción de cada uno lo cerca que está del cofre. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void calienteFrio(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_calor", 0, 0), ana = jugador(h, "ana_calor", 3, 5), beto = jugador(h, "beto_calor", 1, 60);
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, beto), m -> {
            Config.SERVIDOR.fijar("eventos.busqueda.caliente_cada", "10");
            cofre(h, op, 3, 3);
            comprobar(despachar(op, "lanzar", lanzar(Busqueda.ID, 5, true)), "no se lanza");
            tics(s, Busqueda.EVENTO, Competicion.CUENTA + 199);
            comprobar(m.de(ana, ClientboundSetActionBarTextPacket.class).isEmpty(), "sale antes de tiempo");
            Busqueda.EVENTO.tic(s);
            List<ClientboundSetActionBarTextPacket> deAna = m.de(ana, ClientboundSetActionBarTextPacket.class),
                    deBeto = m.de(beto, ClientboundSetActionBarTextPacket.class);
            comprobar(deAna.size() == 1 && clave(deAna.get(0).getText()).equals("evento.nova3.busqueda.calor.0"), "Ana, al lado, no quema");
            comprobar(deBeto.size() == 1 && clave(deBeto.get(0).getText()).equals("evento.nova3.busqueda.calor.2"), "Beto, a 57 bloques, no está templado");
            comprobar(m.de(op, ClientboundSetActionBarTextPacket.class).isEmpty(), "le sale a quien no juega");
            comprobar(Busqueda.calor(5) == 0 && Busqueda.calor(20) == 1 && Busqueda.calor(50) == 2 && Busqueda.calor(100) == 3 && Busqueda.calor(500) == 4,
                    "las distancias no van bien");
        });
        h.succeed();
    }

    /** Guardar y cargar lo preparado: con versión, lo que no se entiende se conserva y el dinero de otros días se olvida. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void guardarYCargar(GameTestHelper h) {
        LongSupplier hoy = Premio.hoy;
        try {
            Premio.hoy = () -> 500L;
            UUID quien = UUID.nameUUIDFromBytes("competir_guardar".getBytes()), otro = UUID.nameUUIDFromBytes("competir_guardar2".getBytes());
            CompoundTag t = new CompoundTag();
            t.putInt("version", DatosCompeticion.VERSION + 4);
            t.putString("futuro", "algo");
            ListTag cofres = new ListTag();
            CompoundTag c = new CompoundTag();
            c.putString("dim", "minecraft:overworld");
            c.putLong("pos", new BlockPos(10, 64, -3).asLong());
            c.putUUID("puesto", quien);
            c.putInt("hacia", 3);
            cofres.add(c);
            cofres.add(new CompoundTag());
            t.put("cofres", cofres);
            CompoundTag salida = new CompoundTag();
            salida.putString("dim", "minecraft:overworld");
            salida.putLong("pos", new BlockPos(1, 70, 1).asLong());
            t.put("salida", salida);
            CompoundTag meta = salida.copy();
            meta.putLong("pos", new BlockPos(30, 70, 1).asLong());
            t.put("meta", meta);
            ListTag puntos = new ListTag();
            CompoundTag punto = salida.copy();
            punto.putLong("pos", new BlockPos(15, 70, 1).asLong());
            puntos.add(punto);
            t.put("puntos", puntos);
            ListTag dinero = new ListTag();
            for (Object[] d : new Object[][]{{quien, 500L, 70L}, {otro, 499L, 900L}}) {
                CompoundTag e = new CompoundTag();
                e.putUUID("id", (UUID) d[0]);
                e.putLong("dia", (Long) d[1]);
                e.putLong("total", (Long) d[2]);
                dinero.add(e);
            }
            t.put("dinero", dinero);

            DatosCompeticion d = DatosCompeticion.cargar(t);
            comprobar(d.cofres().size() == 1 && d.cofres().get(0).hacia() == Direction.from2DDataValue(3) && d.cofres().get(0).puesto().equals(quien),
                    "el cofre no se carga bien: " + d.cofres());
            comprobar(d.ruta().size() == 3 && d.meta().pos().equals(new BlockPos(30, 70, 1)), "el recorrido no se carga bien");
            comprobar(d.dineroHoy(quien) == 70 && d.dineroHoy(otro) == 0, "el dinero del día no se carga bien");
            CompoundTag guardado = d.save(new CompoundTag());
            comprobar(guardado.getInt("version") == DatosCompeticion.VERSION + 4, "rebaja la versión de unos datos más nuevos");
            comprobar("algo".equals(guardado.getString("futuro")), "se pierde lo que no entiende");
            comprobar(guardado.getList("dinero", 10).size() == 1, "guarda el dinero de otros días");
            DatosCompeticion otraVez = DatosCompeticion.cargar(guardado);
            comprobar(otraVez.cofres().equals(d.cofres()) && otraVez.ruta().equals(d.ruta()) && otraVez.dineroHoy(quien) == 70, "no sale lo mismo al volver a cargar");
            comprobar(DatosCompeticion.cargar(new CompoundTag()).save(new CompoundTag()).getInt("version") == DatosCompeticion.VERSION, "no apunta la versión");
        } finally {
            Premio.hoy = hoy;
        }
        h.succeed();
    }
}
