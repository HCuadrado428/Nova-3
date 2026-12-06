package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.moderar.DatosModeracion;
import com.nova3.admin.moderar.MenuSoloLectura;
import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.banco.Banco;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chat;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.chats.Mensaje;
import com.nova3.movil.fotos.DatosFotos;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.minegram.DatosMinegram;
import com.nova3.movil.minegram.Minegram;
import com.nova3.movil.red.MovilRed;
import com.nova3.movil.fotos.Selfies;
import com.nova3.movil.linterna.Linterna;
import com.nova3.movil.mapa.DatosMapa;
import com.nova3.movil.mapa.Ubicacion;
import com.nova3.movil.red.Bajadas;
import com.nova3.movil.red.Subidas;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.ServerboundEditBookPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.phys.AABB;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/**
 * Admins 3: la moderación desde el panel. Para cada acción: que sin permiso no se hace nada, que con permiso se hace y
 * que queda en el registro. Y lo que tiene que aguantar un cliente trucado: el congelado, de verdad quieto; el
 * inventario, de verdad de solo lectura.
 */
public class ModeracionPruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (condicion) return;
        // en el registro también: lo que falla dentro de un runAfterDelay no sale con su mensaje en el resumen
        com.nova3.Nova3.LOG.error("Prueba de moderación: {}", mensaje);
        throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto para cada prueba, «conectado» para el servidor y dentro de la zona de la prueba. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("moderacion_" + nombre).getBytes()), nombre));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1)));
        j.setPos(c.x, c.y, c.z);
        j.getInventory().clearContent();
        j.getEnderChestInventory().clearContent();
        j.setGameMode(GameType.SURVIVAL);
        Agenda.revisar(j);
        return j;
    }

    private record Envio(ServerPlayer aQuien, String seccion, String tipo, FriendlyByteBuf datos) {}

    /** Lo que se va mandando durante una prueba. */
    private static final class Mundillo {
        final List<Envio> panel = new ArrayList<>();
        final List<Envio> movil = new ArrayList<>();
        final List<String> lineas = new ArrayList<>();
        long reloj = 1_000_000_000L;

        Envio ultimo(ServerPlayer aQuien, String seccion, String tipo) {
            for (int i = panel.size() - 1; i >= 0; i--) {
                Envio e = panel.get(i);
                if (e.aQuien() == aQuien && e.seccion().equals(seccion) && e.tipo().equals(tipo)) return e;
            }
            return null;
        }

        String aviso(ServerPlayer aQuien, String seccion) {
            Envio e = ultimo(aQuien, seccion, "aviso");
            return e == null ? null : e.datos().readUtf();
        }

        boolean lineaCon(String... trozos) {
            for (String l : lineas) {
                boolean todos = true;
                for (String t : trozos) todos &= l.contains(t);
                if (todos) return true;
            }
            return false;
        }
    }

    /**
     * Hace la prueba con esos jugadores como op, y lo deja todo como estaba: quién es op, por dónde sale cada cosa, la
     * hora, los rangos creados y los castigos de los jugadores de la prueba.
     */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> todos, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salidaPanel = PanelRed.salida, salidaMovil = MovilRed.salida;
        Consumer<String> registro = Moderacion.registro, registroBanco = Banco.registro;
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
        Moderacion.registro = m.lineas::add;
        Banco.registro = m.lineas::add;
        Moderacion.ahora = () -> m.reloj;
        Chats.reiniciarTopes();
        Minegram.reiniciarTopes();
        PanelRed.nuevoSegundo();
        try {
            prueba.accept(m);
        } finally {
            Panel.esOp = esOp;
            PanelRed.salida = salidaPanel;
            MovilRed.salida = salidaMovil;
            Moderacion.registro = registro;
            Banco.registro = registroBanco;
            Moderacion.ahora = ahora;
            Moderacion.opDesconectado = opFuera;
            DatosModeracion dm = DatosModeracion.de(s);
            for (ServerPlayer j : todos) {
                DatosModeracion.Castigo c = dm.castigo(j.getUUID());
                if (c != null) {
                    c.congelado = false;
                    c.silencioHasta = 0;
                    c.sinMovilHasta = 0;
                }
                datos.asignar(j.getUUID(), "");
                j.getInventory().clearContent();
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

    /** Las líneas del registro de moderación que ha dejado ese autor con ese tipo. */
    private static List<DatosModeracion.Entrada> apuntadas(GameTestHelper h, ServerPlayer autor, String tipo) {
        return DatosModeracion.de(h.getLevel().getServer()).pagina(e -> autor.getUUID().equals(e.autor()) && e.tipo().equals(tipo), Long.MAX_VALUE, 1000);
    }

    private static boolean pedir(ServerPlayer j, String seccion, String accion, Consumer<FriendlyByteBuf> escribir) {
        PanelRed.nuevoSegundo();
        return PanelRed.despachar(j, seccion, accion, buf(escribir));
    }

    // ------------------------------------------------------------------ permisos

    /** Sin op y sin rango, ninguna acción de moderación hace nada ni deja nada apuntado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sinPermisoNoSeHaceNada(GameTestHelper h) {
        ServerPlayer listo = jugador(h, "listo"), victima = jugador(h, "victima");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(), List.of(listo, victima), m -> {
            victima.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 5));
            String M = Moderacion.MODERAR, V = Moderacion.MOVILES;
            UUID id = victima.getUUID();
            comprobar(!pedir(listo, M, "congelar", b -> { b.writeUUID(id); b.writeBoolean(true); }), "congela sin permiso");
            comprobar(!pedir(listo, M, "silenciar", b -> { b.writeUUID(id); b.writeVarInt(4); }), "silencia sin permiso");
            comprobar(!pedir(listo, M, "ver", b -> { b.writeUUID(id); b.writeBoolean(false); }), "ve el inventario sin permiso");
            comprobar(!pedir(listo, M, "quitar", b -> { b.writeUUID(id); b.writeVarInt(0); b.writeVarInt(0); b.writeUtf("minecraft:diamond"); b.writeVarInt(5); }), "quita sin permiso");
            comprobar(!pedir(listo, M, "traer", b -> b.writeUUID(id)), "trae sin permiso");
            comprobar(!pedir(listo, M, "pedir_historial", b -> { b.writeUUID(id); b.writeLong(Long.MAX_VALUE); }), "ve el historial sin permiso");
            comprobar(!pedir(listo, V, "leer_chat", b -> { b.writeUUID(id); b.writeVarInt(1); b.writeLong(Long.MAX_VALUE); }), "lee chats sin permiso");
            comprobar(!pedir(listo, V, "ajustar", b -> { b.writeUUID(listo.getUUID()); b.writeLong(1000); b.writeUtf("porque sí"); }), "se ajusta el saldo sin permiso");
            comprobar(!pedir(listo, V, "quitar_movil", b -> { b.writeUUID(id); b.writeVarInt(4); }), "quita el móvil sin permiso");
            comprobar(!pedir(listo, V, "pedir_lecturas", b -> b.writeLong(Long.MAX_VALUE)), "ve las lecturas sin permiso");
            comprobar(!Moderacion.congelado(victima) && !Moderacion.silenciado(victima) && !Moderacion.sinMovil(victima), "algún castigo se ha puesto");
            comprobar(victima.getInventory().getItem(0).getCount() == 5, "le han quitado algo");
            comprobar(Banco.saldo(s, listo.getUUID()) == 0, "el saldo ha cambiado");
            comprobar(m.panel.isEmpty() && m.lineas.isEmpty(), "sin permiso se ha contestado o apuntado algo");
            comprobar(DatosModeracion.de(s).pagina(e -> listo.getUUID().equals(e.autor()), Long.MAX_VALUE, 10).isEmpty(), "queda apuntado algo suyo");
        });
        h.succeed();
    }

    /** Con un rango que da «Moderar»: modera a los demás, pero no a un op, ni la sección Móvil, ni quita objetos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void rangoModerarNoPuedeConUnOp(GameTestHelper h) {
        ServerPlayer moderador = jugador(h, "moderador"), op = jugador(h, "el_op"), normal = jugador(h, "normal");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(moderador, op, normal), m -> {
            Rango r = rango(h, "Moderadores", Moderacion.MODERAR);
            d.asignar(moderador.getUUID(), r.id());
            String M = Moderacion.MODERAR;
            pedir(moderador, M, "congelar", b -> { b.writeUUID(op.getUUID()); b.writeBoolean(true); });
            comprobar(!Moderacion.congelado(op), "un no-op congela a un op");
            comprobar("panel.nova3.moderar.no_puedes".equals(m.aviso(moderador, M)), "no se le dice que no puede");
            pedir(moderador, M, "silenciar", b -> { b.writeUUID(op.getUUID()); b.writeVarInt(0); });
            comprobar(!Moderacion.silenciado(op), "un no-op silencia a un op");
            pedir(moderador, M, "ver", b -> { b.writeUUID(op.getUUID()); b.writeBoolean(false); });
            comprobar(apuntadas(h, moderador, "ver_inventario").isEmpty(), "un no-op mira el inventario de un op");
            pedir(moderador, M, "traer", b -> b.writeUUID(op.getUUID()));
            comprobar(apuntadas(h, moderador, "traer").isEmpty(), "un no-op trae a un op");
            // a sí mismo tampoco
            pedir(moderador, M, "congelar", b -> { b.writeUUID(moderador.getUUID()); b.writeBoolean(true); });
            comprobar(!Moderacion.congelado(moderador), "se congela a sí mismo");

            // a un jugador normal, sí
            comprobar(pedir(moderador, M, "congelar", b -> { b.writeUUID(normal.getUUID()); b.writeBoolean(true); }), "no deja congelar con el rango");
            comprobar(Moderacion.congelado(normal), "el rango no congela a un jugador normal");
            comprobar(apuntadas(h, moderador, "congelar").size() == 1 && m.lineaCon("[Moderación]", "moderador", "congelar", "normal"), "el congelado no queda apuntado");
            // pero el que está congelado no se descongela él solo, aunque tenga el rango
            d.asignar(normal.getUUID(), r.id());
            pedir(normal, M, "congelar", b -> { b.writeUUID(normal.getUUID()); b.writeBoolean(false); });
            comprobar(Moderacion.congelado(normal), "un congelado se descongela a sí mismo");

            // quitar objetos y la sección Móvil son solo de op
            normal.getInventory().setItem(3, new ItemStack(Items.EMERALD, 2));
            pedir(moderador, M, "quitar", b -> { b.writeUUID(normal.getUUID()); b.writeVarInt(Moderar.INVENTARIO); b.writeVarInt(3); b.writeUtf("minecraft:emerald"); b.writeVarInt(2); });
            comprobar(normal.getInventory().getItem(3).getCount() == 2, "un no-op quita objetos");
            comprobar(!pedir(moderador, Moderacion.MOVILES, "pedir_chats", b -> { b.writeUUID(normal.getUUID()); b.writeVarInt(0); }), "un rango da la sección Móvil");
            comprobar(!d.editar(r.id(), "Moderadores", "", 12, List.of(Moderacion.MODERAR, Moderacion.MOVILES)), "un rango puede dar la sección Móvil");

            // y un op no castiga a otro op
            ServerPlayer otroOp = moderador;
            Panel.esOp = p -> p == op || p == otroOp;
            pedir(op, M, "congelar", b -> { b.writeUUID(otroOp.getUUID()); b.writeBoolean(true); });
            comprobar(!Moderacion.congelado(otroOp), "un op congela a otro op");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ congelar

    /** Un congelado no se mueve, no rompe, no pone, no suelta, no usa comandos que muevan... aunque su cliente lo pida. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void congeladoDeVerdad(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_hielo"), hielo = jugador(h, "hielo");
        montar(h, Set.of(op), List.of(op, hielo), m -> {
            // el control, antes de nada: sin congelar sí pone y rompe (después ya no se puede: al devolverle a su sitio, el
            // juego espera a que su cliente lo confirme y hasta entonces no le deja poner nada)
            BlockPos control = h.absolutePos(new BlockPos(1, 2, 2));
            h.getLevel().setBlockAndUpdate(control, Blocks.STONE.defaultBlockState());
            hielo.setGameMode(GameType.CREATIVE);
            hielo.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_PLANKS, 4));
            hielo.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(control).add(0, 0.5D, 0), Direction.UP, control, false), 1));
            comprobar(h.getLevel().getBlockState(control.above()).is(Blocks.OAK_PLANKS), "sin congelar no pone bloques: la prueba de poner no sirve");
            hielo.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, control, Direction.UP, 2));
            comprobar(h.getLevel().getBlockState(control).isAir(), "sin congelar no rompe bloques: la prueba de romper no sirve");
            hielo.setGameMode(GameType.SURVIVAL);
            hielo.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

            // (sin congelar no se puede probar el movimiento con un jugador de mentira: el juego no lo tiene en el mapa de
            // chunks y falla al moverlo; congelado, el paquete se tira antes de llegar ahí)
            comprobar(Moderar.congelar(op, hielo.getUUID(), true), "no se congela");
            comprobar(Moderacion.congelado(hielo), "no consta como congelado");
            double x = hielo.getX(), y = hielo.getY(), z = hielo.getZ();
            hielo.connection.handleMovePlayer(new ServerboundMovePlayerPacket.Pos(x + 3.0D, y + 1.0D, z, false));
            hielo.connection.handleMovePlayer(new ServerboundMovePlayerPacket.PosRot(x - 2.0D, y, z + 2.0D, 90.0F, 0.0F, true));
            comprobar(hielo.getX() == x && hielo.getY() == y && hielo.getZ() == z, "un congelado se mueve");

            // romper (en creativo, que rompe al momento)
            hielo.setGameMode(GameType.CREATIVE);
            BlockPos bloque = h.absolutePos(new BlockPos(2, 2, 1));
            h.getLevel().setBlockAndUpdate(bloque, Blocks.STONE.defaultBlockState());
            hielo.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, bloque, Direction.UP, 1));
            comprobar(h.getLevel().getBlockState(bloque).is(Blocks.STONE), "un congelado rompe bloques");
            // poner
            hielo.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_PLANKS, 4));
            BlockPos encima = bloque.above();
            hielo.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(bloque).add(0, 0.5D, 0), Direction.UP, bloque, false), 2));
            comprobar(h.getLevel().getBlockState(encima).isAir(), "un congelado pone bloques");
            // soltar
            hielo.setGameMode(GameType.SURVIVAL);
            hielo.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS, BlockPos.ZERO, Direction.DOWN, 0));
            comprobar(hielo.getMainHandItem().getCount() == 4, "un congelado suelta objetos");
            // comandos: los que mueven, no; hablar, sí
            comprobar(!Moderacion.permitirComando(hielo, "tp ~ ~10 ~"), "un congelado usa /tp");
            comprobar(!Moderacion.permitirComando(hielo, "/minecraft:spreadplayers 0 0 1 10 false @s"), "un congelado usa /spreadplayers");
            comprobar(!Moderacion.permitirComando(hielo, "home"), "un congelado usa un comando de otro mod");
            comprobar(Moderacion.permitirComando(hielo, "msg op_hielo perdón"), "un congelado no puede hablar por privado");
            comprobar(m.lineaCon("[Moderación]", "op_hielo", "congelar", "hielo"), "no queda en el registro del servidor");
            comprobar(apuntadas(h, op, "congelar").size() == 1, "no queda en el archivo de moderación");

            // descongelado, vuelve a poder (el control de que soltar sí funciona)
            comprobar(Moderar.congelar(op, hielo.getUUID(), false), "no se descongela");
            hielo.connection.handlePlayerAction(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ALL_ITEMS, BlockPos.ZERO, Direction.DOWN, 0));
            comprobar(hielo.getMainHandItem().isEmpty(), "descongelado no puede soltar: la prueba de soltar no sirve");
            comprobar(Moderacion.permitirComando(hielo, "tp ~ ~10 ~"), "descongelado no le deja usar comandos");
            comprobar(apuntadas(h, op, "descongelar").size() == 1, "descongelar no queda apuntado");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ silenciar

    /** Silenciado: ni chats del móvil, ni comentarios, ni /msg; caduca solo y se puede quitar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void silenciadoYCaduca(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_calla"), bocas = jugador(h, "bocas"), amiga = jugador(h, "amiga_bocas");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, bocas, amiga), m -> {
            bocas.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            amiga.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            Agenda.revisar(bocas);
            Agenda.revisar(amiga);
            Chat c = Chats.abrirPrivado(bocas, amiga.getUUID());
            comprobar(c != null && Chats.enviar(bocas, c.id, "hola"), "sin silenciar no puede escribir: la prueba no sirve");
            DatosMinegram.Publicacion p = DatosMinegram.de(s).nueva(amiga.getUUID(), "ab01ab01ab01ab01", 10, 10, "foto", 1L);

            comprobar(pedir(op, Moderacion.MODERAR, "silenciar", b -> { b.writeUUID(bocas.getUUID()); b.writeVarInt(0); }), "no deja silenciar");
            comprobar(Moderacion.silenciado(bocas), "no queda silenciado");
            Chats.reiniciarTopes();
            comprobar(!Chats.enviar(bocas, c.id, "no me callo"), "un silenciado escribe en los chats del móvil");
            Minegram.reiniciarTopes();
            comprobar(Minegram.comentar(bocas, p.n, "comento igual") == null, "un silenciado comenta en Minegram");
            comprobar(!Moderacion.permitirComando(bocas, "msg amiga_bocas hola"), "un silenciado usa /msg");
            comprobar(!Moderacion.permitirComando(bocas, "minecraft:me se aburre"), "un silenciado usa /me");
            comprobar(Moderacion.permitirComando(bocas, "list"), "un silenciado no puede usar /list");
            comprobar(m.lineaCon("silenciar", "bocas", "5 min"), "el silencio no queda apuntado con su duración");

            // a los 6 minutos se le ha pasado
            m.reloj += 6 * 60_000L;
            comprobar(!Moderacion.silenciado(bocas), "el silencio no caduca");
            Chats.reiniciarTopes();
            comprobar(Chats.enviar(bocas, c.id, "ya puedo"), "tras caducar sigue sin poder escribir");

            // hasta que se quite: no caduca, pero se quita
            pedir(op, Moderacion.MODERAR, "silenciar", b -> { b.writeUUID(bocas.getUUID()); b.writeVarInt(4); });
            m.reloj += 400L * 24 * 3600_000L;
            comprobar(Moderacion.silenciado(bocas), "el silencio «hasta quitarlo» caduca");
            pedir(op, Moderacion.MODERAR, "silenciar", b -> { b.writeUUID(bocas.getUUID()); b.writeVarInt(-1); });
            comprobar(!Moderacion.silenciado(bocas), "no se quita el silencio");
            comprobar(apuntadas(h, op, "quitar_silencio").size() == 1, "quitar el silencio no queda apuntado");
            comprobar(!pedir(op, Moderacion.MODERAR, "silenciar", b -> { b.writeUUID(bocas.getUUID()); b.writeVarInt(9); }), "acepta una duración que no existe");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ inventario

    /** El menú del inventario de otro no deja sacar ni meter nada, por mucho clic que llegue. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void inventarioDeSoloLectura(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_mira"), mirado = jugador(h, "mirado");
        montar(h, Set.of(op), List.of(op, mirado), m -> {
            mirado.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 7));
            mirado.getInventory().setItem(39, new ItemStack(Items.IRON_HELMET));
            mirado.getEnderChestInventory().setItem(4, new ItemStack(Items.GOLD_INGOT, 3));
            op.getInventory().setItem(0, new ItemStack(Items.DIRT, 64));

            MenuSoloLectura menu = new MenuSoloLectura(1, op.getInventory(), mirado, false);
            comprobar(menu.getSlot(27).getItem().is(Items.DIAMOND) && menu.getSlot(36).getItem().is(Items.IRON_HELMET), "el menú no enseña el inventario en su sitio");
            menu.clicked(27, 0, ClickType.PICKUP, op);
            menu.clicked(27, 0, ClickType.QUICK_MOVE, op);
            menu.clicked(27, 1, ClickType.SWAP, op);
            menu.clicked(27, 1, ClickType.THROW, op);
            menu.clicked(36, 0, ClickType.CLONE, op);
            menu.quickMoveStack(op, 27);
            // y aunque algo le hablara directamente a la casilla
            menu.getSlot(27).set(ItemStack.EMPTY);
            menu.getSlot(28).set(new ItemStack(Items.DIRT));
            menu.getSlot(36).remove(1);
            comprobar(mirado.getInventory().getItem(0).getCount() == 7 && mirado.getInventory().getItem(39).is(Items.IRON_HELMET), "se le ha cambiado el inventario");
            comprobar(mirado.getInventory().getItem(1).isEmpty(), "se le ha metido algo");
            comprobar(menu.getCarried().isEmpty() && op.getInventory().getItem(0).getCount() == 64, "el admin se ha llevado algo");
            comprobar(menu.stillValid(op), "el menú no vale para un op");

            MenuSoloLectura ender = new MenuSoloLectura(2, op.getInventory(), mirado, true);
            ender.clicked(4, 0, ClickType.PICKUP, op);
            comprobar(ender.getSlot(4).getItem().is(Items.GOLD_INGOT) && mirado.getEnderChestInventory().getItem(4).getCount() == 3, "el cofre de ender no es de solo lectura");

            // abrirlo desde el panel queda apuntado
            comprobar(pedir(op, Moderacion.MODERAR, "ver", b -> { b.writeUUID(mirado.getUUID()); b.writeBoolean(true); }), "no deja ver el cofre de ender");
            comprobar(apuntadas(h, op, "ver_ender").size() == 1, "mirar el cofre de ender no queda apuntado");
        });
        h.succeed();
    }

    /** Quitar un objeto: solo un op, solo si sigue ahí lo que vio, va a su inventario y queda apuntado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarObjeto(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_quita"), pillado = jugador(h, "pillado");
        montar(h, Set.of(op), List.of(op, pillado), m -> {
            pillado.getInventory().setItem(5, new ItemStack(Items.TNT, 10));
            pillado.getEnderChestInventory().setItem(2, new ItemStack(Items.NETHERITE_INGOT, 1));
            String M = Moderacion.MODERAR;
            comprobar(pedir(op, M, "pedir_inventario", b -> b.writeUUID(pillado.getUUID())), "no deja pedir el inventario");
            Envio e = m.ultimo(op, M, "inventario");
            comprobar(e != null && e.datos().readUUID().equals(pillado.getUUID()) && e.datos().readBoolean() && e.datos().readVarInt() == 2, "el inventario que llega no cuadra");

            // con otra cantidad (ha cambiado desde que lo vio), no
            pedir(op, M, "quitar", b -> { b.writeUUID(pillado.getUUID()); b.writeVarInt(Moderar.INVENTARIO); b.writeVarInt(5); b.writeUtf("minecraft:tnt"); b.writeVarInt(9); });
            comprobar(pillado.getInventory().getItem(5).getCount() == 10 && "panel.nova3.moderar.ha_cambiado".equals(m.aviso(op, M)), "quita algo distinto de lo que vio");
            comprobar(!pedir(op, M, "quitar", b -> { b.writeUUID(pillado.getUUID()); b.writeVarInt(Moderar.INVENTARIO); b.writeVarInt(99); b.writeUtf("minecraft:tnt"); b.writeVarInt(10); }), "acepta un hueco que no existe");
            comprobar(!pedir(op, M, "quitar", b -> { b.writeUUID(pillado.getUUID()); b.writeVarInt(7); b.writeVarInt(1); b.writeUtf("minecraft:tnt"); b.writeVarInt(10); }), "acepta una zona que no existe");

            comprobar(pedir(op, M, "quitar", b -> { b.writeUUID(pillado.getUUID()); b.writeVarInt(Moderar.INVENTARIO); b.writeVarInt(5); b.writeUtf("minecraft:tnt"); b.writeVarInt(10); }), "no deja quitar");
            comprobar(pillado.getInventory().getItem(5).isEmpty(), "no se le quita");
            comprobar(op.getInventory().countItem(Items.TNT) == 10, "lo quitado no llega al inventario del op");
            pedir(op, M, "quitar", b -> { b.writeUUID(pillado.getUUID()); b.writeVarInt(Moderar.ENDER); b.writeVarInt(2); b.writeUtf("minecraft:netherite_ingot"); b.writeVarInt(1); });
            comprobar(pillado.getEnderChestInventory().getItem(2).isEmpty() && op.getInventory().countItem(Items.NETHERITE_INGOT) == 1, "no se quita del cofre de ender");
            List<DatosModeracion.Entrada> quitados = apuntadas(h, op, "quitar_objeto");
            comprobar(quitados.size() == 2 && quitados.get(1).detalle().contains("10 x minecraft:tnt"), "lo quitado no queda apuntado: " + quitados);
        });
        h.succeed();
    }

    /** Ir y traer: solo a alguien conectado, y queda apuntado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void irYTraer(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_viaja"), lejos = jugador(h, "lejano");
        montar(h, Set.of(op), List.of(op, lejos), m -> {
            lejos.teleportTo(lejos.getX() + 5.0D, lejos.getY(), lejos.getZ() + 3.0D);
            comprobar(pedir(op, Moderacion.MODERAR, "ir", b -> b.writeUUID(lejos.getUUID())), "no deja ir");
            comprobar(op.position().distanceTo(lejos.position()) < 0.01D, "no le lleva hasta él");
            op.teleportTo(op.getX() - 4.0D, op.getY(), op.getZ());
            comprobar(pedir(op, Moderacion.MODERAR, "traer", b -> b.writeUUID(lejos.getUUID())), "no deja traer");
            comprobar(op.position().distanceTo(lejos.position()) < 0.01D, "no le trae");
            comprobar(apuntadas(h, op, "ir").size() == 1 && apuntadas(h, op, "traer").size() == 1, "ir y traer no quedan apuntados");
            UUID nadie = UUID.nameUUIDFromBytes("moderacion_nadie".getBytes());
            pedir(op, Moderacion.MODERAR, "traer", b -> b.writeUUID(nadie));
            comprobar("panel.nova3.moderar.no_conectado".equals(m.aviso(op, Moderacion.MODERAR)), "no dice que no está conectado");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ chats

    /** Un op lee un chat del que no es: llega por páginas, queda apuntado y nadie del chat se entera. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void leerChatQuedaApuntado(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_lee"), ana = jugador(h, "ana_chat"), beto = jugador(h, "beto_chat");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, ana, beto), m -> {
            ana.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            beto.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            Agenda.revisar(ana);
            Agenda.revisar(beto);
            Chat c = Chats.abrirPrivado(ana, beto.getUUID());
            for (int i = 0; i < 30; i++) {
                Chats.reiniciarTopes();
                comprobar(Chats.enviar(i % 2 == 0 ? ana : beto, c.id, "mensaje " + i), "no se puede preparar el chat");
            }
            long leidoAna = c.miembros.get(ana.getUUID()), leidoBeto = c.miembros.get(beto.getUUID());
            m.movil.clear();

            comprobar(pedir(op, Moderacion.MOVILES, "pedir_chats", b -> { b.writeUUID(ana.getUUID()); b.writeVarInt(0); }), "no deja ver la lista de chats");
            comprobar(pedir(op, Moderacion.MOVILES, "leer_chat", b -> { b.writeUUID(ana.getUUID()); b.writeVarInt(c.id); b.writeLong(Long.MAX_VALUE); }), "no deja leer el chat");
            Envio e = m.ultimo(op, Moderacion.MOVILES, "mensajes");
            comprobar(e != null && e.datos().readUUID().equals(ana.getUUID()) && e.datos().readVarInt() == c.id && e.datos().readBoolean(), "la página no cuadra");
            comprobar(e.datos().readBoolean(), "no dice que hay más");
            List<Mensaje> pagina = e.datos().readList(Mensaje::leer);
            comprobar(pagina.size() == Chats.POR_PAGINA && pagina.get(pagina.size() - 1).texto().equals("mensaje 29"), "la primera página no son los últimos mensajes");
            long antes = pagina.get(0).n();
            pedir(op, Moderacion.MOVILES, "leer_chat", b -> { b.writeUUID(ana.getUUID()); b.writeVarInt(c.id); b.writeLong(antes); });

            List<DatosModeracion.Entrada> lecturas = apuntadas(h, op, "leer_chat");
            comprobar(lecturas.size() == 2 && ana.getUUID().equals(lecturas.get(0).objetivo()) && lecturas.get(1).detalle().contains("chat " + c.id), "las lecturas no quedan apuntadas: " + lecturas);
            comprobar(m.lineaCon("[Moderación]", "op_lee", "leer_chat", "ana_chat"), "la lectura no sale en el registro del servidor");
            // nadie del chat se entera
            comprobar(m.movil.stream().noneMatch(x -> x.aQuien() == ana || x.aQuien() == beto), "a los del chat les llega algo");
            comprobar(c.miembros.get(ana.getUUID()) == leidoAna && c.miembros.get(beto.getUUID()) == leidoBeto, "ha cambiado lo leído de alguien");
            comprobar(!c.es(op.getUUID()), "el op ha entrado en el chat");
            // un chat que no es de esa persona no se lee (ni queda una lectura a nombre de quien no es)
            pedir(op, Moderacion.MOVILES, "leer_chat", b -> { b.writeUUID(op.getUUID()); b.writeVarInt(c.id); b.writeLong(Long.MAX_VALUE); });
            comprobar(apuntadas(h, op, "leer_chat").size() == 2, "lee un chat de quien no es");

            // la puerta de lectura no se puede usar sin dejar registro
            boolean falla = false;
            try {
                Chats.leerSinSerMiembro(s, c.id, Long.MAX_VALUE, null);
            } catch (IllegalArgumentException ex) {
                falla = true;
            }
            comprobar(falla, "se puede leer un chat sin dejar registro");

            // el registro de lecturas lo ve el op
            comprobar(pedir(op, Moderacion.MOVILES, "pedir_lecturas", b -> b.writeLong(Long.MAX_VALUE)), "no deja ver las lecturas");
            Envio l = m.ultimo(op, Moderacion.MOVILES, "lecturas");
            l.datos().readBoolean();
            l.datos().readBoolean();
            comprobar(l.datos().readVarInt() >= 2, "las lecturas no llegan");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ banco

    /** Ajustar un saldo: motivo obligatorio, con tope, en [Banco] con quién lo hizo y en el registro de moderación. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void ajustarSaldo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_banca"), cliente = jugador(h, "cliente_banca");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, cliente), m -> {
            long antes = Banco.saldo(s, cliente.getUUID());
            String V = Moderacion.MOVILES;
            pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(500); b.writeUtf("   "); });
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes && "panel.nova3.moviles.falta_motivo".equals(m.aviso(op, V)), "ajusta sin motivo");
            pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(100_000_000L); b.writeUtf("lotería"); });
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes && "panel.nova3.moviles.tope".equals(m.aviso(op, V)), "ajusta por encima del tope");
            pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(Long.MIN_VALUE); b.writeUtf("desbordar"); });
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes, "ajusta con un número absurdo");

            comprobar(pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(500); b.writeUtf("premio del evento"); }), "no deja ajustar");
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes + 500, "el saldo no sube");
            comprobar(m.lineaCon("[Banco]", "+500", "premio del evento", "op_banca"), "en [Banco] no sale quién lo hizo: " + m.lineas);
            comprobar(m.lineaCon("[Moderación]", "op_banca", "ajustar_saldo", "cliente_banca"), "no sale en el registro de moderación");
            comprobar(apuntadas(h, op, "ajustar_saldo").size() == 1, "no queda en el archivo de moderación");
            // restar más de lo que tiene no deja el saldo en negativo
            pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(-(antes + 501)); b.writeUtf("multa"); });
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes + 500 && "panel.nova3.moviles.no_ajustado".equals(m.aviso(op, V)), "deja el saldo en negativo");
            pedir(op, V, "ajustar", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(-500); b.writeUtf("devolución"); });
            comprobar(Banco.saldo(s, cliente.getUUID()) == antes, "no resta");
            comprobar(pedir(op, V, "pedir_banco", b -> { b.writeUUID(cliente.getUUID()); b.writeLong(Long.MAX_VALUE); }), "no deja ver el banco");
            comprobar(apuntadas(h, op, "ver_banco").size() == 1, "ver el banco de otro no queda apuntado (o se apunta al ajustar)");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ fotos y Minegram

    /** Ver una foto privada de otro queda apuntado; borrarla pide motivo y se lleva su publicación. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void fotosPrivadas(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_fotos"), duena = jugador(h, "duena_fotos"), curioso = jugador(h, "curioso_fotos");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, duena, curioso), m -> {
            DatosFotos d = DatosFotos.de(s);
            DatosFotos.Foto f = d.nueva("f0f0f0f0a1a2a3a4", duena.getUUID(), 5L, 100, 10, 10);
            try {
                comprobar(!Fotos.puedeVer(curioso, f.id), "cualquiera ve una foto privada");
                comprobar(Fotos.puedeVer(op, f.id), "el op no puede ver la foto");
                comprobar(apuntadas(h, op, "ver_foto").size() == 1, "ver una foto privada no queda apuntado");
                comprobar(Fotos.puedeVer(op, f.id) && apuntadas(h, op, "ver_foto").size() == 1, "la misma foto se apunta cada vez que se dibuja");
                m.reloj += Moderacion.DURACIONES[1];
                Fotos.puedeVer(op, f.id);
                comprobar(apuntadas(h, op, "ver_foto").size() == 2, "un rato después no se vuelve a apuntar");
                comprobar(pedir(op, Moderacion.MOVILES, "pedir_fotos", b -> { b.writeUUID(duena.getUUID()); b.writeLong(Long.MAX_VALUE); }), "no deja ver la galería");
                comprobar(apuntadas(h, op, "ver_galeria").size() == 1, "ver la galería no queda apuntado");

                // publicada en Minegram (desde ahora la ve cualquiera con móvil): al borrar la foto se va la publicación
                DatosMinegram.Publicacion p = DatosMinegram.de(s).nueva(duena.getUUID(), f.id, 10, 10, "mi foto", 6L);
                comprobar(!pedir(curioso, Moderacion.MOVILES, "borrar_foto", b -> { b.writeUtf(f.id); b.writeUtf("porque sí"); }), "cualquiera borra fotos");
                pedir(op, Moderacion.MOVILES, "borrar_foto", b -> { b.writeUtf(f.id); b.writeUtf(""); });
                comprobar(d.foto(f.id) != null, "borra sin motivo");
                comprobar(pedir(op, Moderacion.MOVILES, "borrar_foto", b -> { b.writeUtf(f.id); b.writeUtf("contenido no permitido"); }), "no deja borrar");
                comprobar(d.foto(f.id) == null, "la foto no se borra");
                comprobar(DatosMinegram.de(s).publicacion(p.n) == null, "su publicación sigue en Minegram");
                comprobar(apuntadas(h, op, "borrar_foto").size() == 1 && m.lineaCon("borrar_foto", "duena_fotos", "contenido no permitido"), "borrar la foto no queda apuntado");
            } finally {
                if (d.foto(f.id) != null) d.quitar(f);
            }
        });
        h.succeed();
    }

    /** Borrar publicaciones y comentarios de otro: con motivo, y queda apuntado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void moderarMinegram(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_mg"), autora = jugador(h, "autora_mg"), troll = jugador(h, "troll_mg");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, autora, troll), m -> {
            DatosMinegram d = DatosMinegram.de(s);
            DatosMinegram.Publicacion p = d.nueva(autora.getUUID(), "c0c0c0c0c1c2c3c4", 10, 10, "playa", 7L);
            DatosMinegram.Comentario c = d.comentar(p, troll.getUUID(), "feísimo", 8L, 100);
            try {
                comprobar(pedir(op, Moderacion.MOVILES, "pedir_comentarios", b -> { b.writeUUID(troll.getUUID()); b.writeVarInt(0); }), "no deja ver sus comentarios");
                Envio e = m.ultimo(op, Moderacion.MOVILES, "comentarios");
                e.datos().readUUID();
                e.datos().readVarInt();
                comprobar(e.datos().readVarInt() == 1, "no salen sus comentarios");
                comprobar(!pedir(troll, Moderacion.MOVILES, "borrar_comentario", b -> { b.writeVarLong(p.n); b.writeVarLong(c.n); b.writeUtf("x"); }), "cualquiera modera comentarios");
                pedir(op, Moderacion.MOVILES, "borrar_comentario", b -> { b.writeVarLong(p.n); b.writeVarLong(c.n); b.writeUtf("insultos"); });
                comprobar(!p.comentarios.containsKey(c.n), "el comentario no se borra");
                comprobar(apuntadas(h, op, "borrar_comentario").size() == 1 && m.lineaCon("borrar_comentario", "troll_mg", "insultos"), "borrar el comentario no queda apuntado");
                pedir(op, Moderacion.MOVILES, "borrar_publicacion", b -> { b.writeVarLong(p.n); b.writeUtf("spam"); });
                comprobar(d.publicacion(p.n) == null, "la publicación no se borra");
                comprobar(apuntadas(h, op, "borrar_publicacion").size() == 1, "borrar la publicación no queda apuntado");
            } finally {
                if (d.publicacion(p.n) != null) Minegram.borrarPublicacion(s, p.n);
            }
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ quitar el móvil

    /** Sin móvil, ninguna app le responde y su móvil se entera; al devolvérselo, vuelven. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarElMovil(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_movil"), castigado = jugador(h, "castigado");
        montar(h, Set.of(op), List.of(op, castigado), m -> {
            castigado.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            Agenda.revisar(castigado);
            comprobar(MovilRed.despachar(castigado, "agenda", "pedir", buf(b -> {})), "con móvil no le responde: la prueba no sirve");
            comprobar(pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(castigado.getUUID()); b.writeVarInt(2); }), "no deja quitar el móvil");
            comprobar(Moderacion.sinMovil(castigado), "no se le quita");
            comprobar(m.movil.stream().anyMatch(e -> e.aQuien() == castigado && e.tipo().equals("castigo") && e.datos().readLong() > 0), "su móvil no se entera");
            comprobar(!MovilRed.despachar(castigado, "agenda", "pedir", buf(b -> {})), "sin móvil le responde una app");
            comprobar(!MovilRed.despachar(castigado, "chats", "agenda", buf(b -> {})), "sin móvil le responde otra app");
            comprobar(apuntadas(h, op, "quitar_movil").size() == 1 && m.lineaCon("quitar_movil", "castigado", "1 h"), "quitar el móvil no queda apuntado");
            m.reloj += 61 * 60_000L;
            comprobar(!Moderacion.sinMovil(castigado), "no caduca");
            pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(castigado.getUUID()); b.writeVarInt(4); });
            pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(castigado.getUUID()); b.writeVarInt(-1); });
            comprobar(MovilRed.despachar(castigado, "agenda", "pedir", buf(b -> {})), "al devolvérselo no le responde");
            comprobar(apuntadas(h, op, "devolver_movil").size() == 1, "devolver el móvil no queda apuntado");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ elegir y el historial

    /** La búsqueda de jugadores y el historial (quien no es op no ve las lecturas). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void buscarEHistorial(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_busca"), moderadora = jugador(h, "moderadora"), zeta = jugador(h, "zetaBuscada");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, moderadora, zeta), m -> {
            Rango r = rango(h, "Moderación", Moderacion.MODERAR);
            DatosAdmin.de(s).asignar(moderadora.getUUID(), r.id());
            Moderar.congelar(op, zeta.getUUID(), true);
            Moderacion.apuntar(s, op, "leer_chat", zeta.getUUID(), "chat 1");

            comprobar(pedir(moderadora, Moderacion.MODERAR, "pedir_jugadores", b -> { b.writeUtf("ZETAbus"); b.writeVarInt(0); }), "no deja buscar");
            Envio e = m.ultimo(moderadora, Moderacion.MODERAR, "jugadores");
            e.datos().readUtf();
            e.datos().readVarInt();
            comprobar(e.datos().readVarInt() == 1 && e.datos().readVarInt() == 1, "la búsqueda no encuentra a quien es");
            comprobar(e.datos().readUUID().equals(zeta.getUUID()) && e.datos().readUtf().equals("zetaBuscada") && e.datos().readBoolean(), "sale otro, o no sale conectado");
            comprobar((e.datos().readVarInt() & Moderar.CONGELADO) != 0, "no sale marcado como congelado");

            pedir(moderadora, Moderacion.MODERAR, "pedir_historial", b -> { b.writeUUID(zeta.getUUID()); b.writeLong(Long.MAX_VALUE); });
            List<String> tipos = tipos(m.ultimo(moderadora, Moderacion.MODERAR, "historial"));
            comprobar(tipos.contains("congelar") && !tipos.contains("leer_chat"), "un no-op ve las lecturas de los op: " + tipos);
            pedir(op, Moderacion.MODERAR, "pedir_historial", b -> { b.writeUUID(zeta.getUUID()); b.writeLong(Long.MAX_VALUE); });
            tipos = tipos(m.ultimo(op, Moderacion.MODERAR, "historial"));
            comprobar(tipos.contains("congelar") && tipos.contains("leer_chat"), "el op no ve todo el historial: " + tipos);
            comprobar(!pedir(moderadora, Moderacion.MODERAR, "pedir_jugadores", b -> { b.writeUtf("x"); b.writeVarInt(-3); }), "acepta una página negativa");
        });
        h.succeed();
    }

    private static List<String> tipos(Envio e) {
        comprobar(e != null, "no llega el historial");
        e.datos().readUUID();
        e.datos().readBoolean();
        e.datos().readBoolean();
        List<String> l = new ArrayList<>();
        int n = e.datos().readVarInt();
        for (int i = 0; i < n; i++) {
            e.datos().readLong();
            e.datos().readLong();
            e.datos().readUtf();
            l.add(e.datos().readUtf());
            e.datos().readUtf();
            e.datos().readUtf();
        }
        return l;
    }

    // ------------------------------------------------------------------ el archivo

    /** El archivo guarda castigos y registro, y conserva lo que no entiende (de una versión más nueva). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void archivoConservaLoDesconocido(GameTestHelper h) {
        DatosModeracion d = new DatosModeracion();
        UUID pepe = UUID.nameUUIDFromBytes("moderacion_pepe".getBytes());
        DatosModeracion.Castigo c = d.castigoDe(pepe);
        c.congelado = true;
        c.silencioHasta = Long.MAX_VALUE;
        d.apuntar(10L, null, "Servidor", "congelar", pepe, "Pepe", "", 100);
        CompoundTag t = d.save(new CompoundTag());
        t.putInt("version", 7);
        t.putString("cosa_nueva", "hola");
        t.getCompound("castigos").getCompound(pepe.toString()).putInt("otro_castigo", 3);
        t.getCompound("castigos").putString("no_es_un_jugador", "x");
        CompoundTag rara = new CompoundTag();
        rara.putString("algo", "de otra versión");
        t.getList("registro", 10).add(rara);

        DatosModeracion leido = DatosModeracion.cargar(t);
        comprobar(leido.castigo(pepe) != null && leido.castigo(pepe).congelado && leido.castigo(pepe).silencioHasta == Long.MAX_VALUE, "no se leen los castigos");
        comprobar(leido.tamano() == 1 && leido.pagina(e -> true, Long.MAX_VALUE, 5).get(0).tipo().equals("congelar"), "no se lee el registro");
        CompoundTag otra = leido.save(new CompoundTag());
        comprobar(otra.getInt("version") == 7 && otra.getString("cosa_nueva").equals("hola"), "se pierde lo de la versión nueva");
        comprobar(otra.getCompound("castigos").getCompound(pepe.toString()).getInt("otro_castigo") == 3, "se pierde lo desconocido de un castigo");
        comprobar(otra.getCompound("castigos").getString("no_es_un_jugador").equals("x"), "se pierde lo que no es de un jugador");
        comprobar(otra.getList("registro", 10).size() == 2, "se pierde una línea del registro que no se entiende");
        // el registro tiene tope
        for (int i = 0; i < 150; i++) leido.apuntar(20L + i, null, "Servidor", "ir", pepe, "Pepe", "", 100);
        comprobar(leido.tamano() == 100, "el registro no respeta su tope");
        h.succeed();
    }

    // ------------------------------------------------------------------ arreglos de la revisión

    /** Cada página que se lee del banco, la galería o la lista de chats de alguien queda apuntada, no solo la primera. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cadaPaginaQuedaApuntada(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_paginas"), mirada = jugador(h, "mirada_paginas");
        montar(h, Set.of(op), List.of(op, mirada), m -> {
            String V = Moderacion.MOVILES;
            UUID id = mirada.getUUID();
            comprobar(pedir(op, V, "pedir_banco", b -> { b.writeUUID(id); b.writeLong(12345L); }), "no deja ver el banco");
            List<DatosModeracion.Entrada> banco = apuntadas(h, op, "ver_banco");
            comprobar(banco.size() == 1 && banco.get(0).detalle().contains("anteriores"), "una página del banco que no es la primera no queda apuntada: " + banco);
            comprobar(pedir(op, V, "pedir_fotos", b -> { b.writeUUID(id); b.writeLong(999L); }), "no deja ver la galería");
            comprobar(apuntadas(h, op, "ver_galeria").size() == 1, "una página de la galería que no es la primera no queda apuntada");
            comprobar(pedir(op, V, "pedir_chats", b -> { b.writeUUID(id); b.writeVarInt(0); }), "no deja ver la lista de chats");
            pedir(op, V, "pedir_chats", b -> { b.writeUUID(id); b.writeVarInt(20); });
            comprobar(apuntadas(h, op, "ver_chats").size() == 2, "la lista de chats de otro no queda apuntada");
            // y sale en el registro de lecturas
            comprobar(pedir(op, V, "pedir_lecturas", b -> b.writeLong(Long.MAX_VALUE)), "no deja ver las lecturas");
            Envio l = m.ultimo(op, V, "lecturas");
            l.datos().readBoolean();
            l.datos().readBoolean();
            int n = l.datos().readVarInt();
            boolean hayChats = false;
            for (int i = 0; i < n; i++) {
                l.datos().readLong();
                l.datos().readLong();
                l.datos().readUtf();
                hayChats |= l.datos().readUtf().equals("ver_chats");
                l.datos().readUtf();
                l.datos().readUtf();
            }
            comprobar(hayChats, "ver la lista de chats no sale en el registro de lecturas");
        });
        h.succeed();
    }

    /** Un admin congelado no hace nada desde el panel (ni «Ir a su lado»), pero sí puede mirar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void adminCongeladoNoSeEscapa(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_hiela_admin"), moderador = jugador(h, "mod_helado"), otro = jugador(h, "otro_lejos");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, moderador, otro), m -> {
            Rango r = rango(h, "Helados", Moderacion.MODERAR);
            DatosAdmin.de(s).asignar(moderador.getUUID(), r.id());
            otro.teleportTo(otro.getX() + 5.0D, otro.getY(), otro.getZ() + 3.0D);
            comprobar(Moderar.congelar(op, moderador.getUUID(), true), "no se congela al moderador");
            Vec3 antes = moderador.position();
            String M = Moderacion.MODERAR;
            comprobar(!pedir(moderador, M, "ir", b -> b.writeUUID(otro.getUUID())), "un congelado usa «Ir a su lado»");
            comprobar(moderador.position().distanceTo(antes) < 0.01D, "un congelado se escapa con «Ir a su lado»");
            comprobar(!Moderar.ir(moderador, otro.getUUID(), false), "ir no mira si quien va está congelado");
            comprobar(!pedir(moderador, M, "congelar", b -> { b.writeUUID(otro.getUUID()); b.writeBoolean(true); }), "un congelado congela a otros");
            comprobar(!Moderacion.congelado(otro), "un congelado ha congelado a otro");
            comprobar(pedir(moderador, M, "pedir_estado", b -> b.writeUUID(otro.getUUID())), "un congelado no puede mirar");
            // descongelado, vuelve a poder (el control)
            comprobar(Moderar.congelar(op, moderador.getUUID(), false), "no se descongela al moderador");
            comprobar(pedir(moderador, M, "ir", b -> b.writeUUID(otro.getUUID())), "descongelado no puede ir");
            comprobar(moderador.position().distanceTo(otro.position()) < 0.01D, "descongelado no va");
        });
        h.succeed();
    }

    /** Un op en creativo con el inventario lleno: lo que quita acaba a sus pies (no desaparece) y el registro lo dice. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarConElInventarioLleno(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_lleno"), pillada = jugador(h, "pillada_lleno");
        montar(h, Set.of(op), List.of(op, pillada), m -> {
            op.setGameMode(GameType.CREATIVE);
            for (int i = 0; i < 36; i++) op.getInventory().setItem(i, new ItemStack(Items.DIRT, 64));
            op.getInventory().setItem(40, new ItemStack(Items.DIRT, 64));
            ItemStack tnt = new ItemStack(Items.TNT, 10);
            tnt.setHoverName(net.minecraft.network.chat.Component.literal("Sorpresa"));
            pillada.getInventory().setItem(4, tnt);
            AABB cerca = op.getBoundingBox().inflate(4.0D);
            try {
                comprobar(pedir(op, Moderacion.MODERAR, "quitar", b -> { b.writeUUID(pillada.getUUID()); b.writeVarInt(Moderar.INVENTARIO); b.writeVarInt(4); b.writeUtf("minecraft:tnt"); b.writeVarInt(10); }), "no deja quitar");
                comprobar(pillada.getInventory().getItem(4).isEmpty(), "no se le quita");
                int enElSuelo = h.getLevel().getEntitiesOfClass(ItemEntity.class, cerca, e -> e.getItem().is(Items.TNT)).stream().mapToInt(e -> e.getItem().getCount()).sum();
                comprobar(enElSuelo == 10, "lo quitado no está a los pies del op (" + enElSuelo + "): ha desaparecido");
                List<DatosModeracion.Entrada> e = apuntadas(h, op, "quitar_objeto");
                comprobar(e.size() == 1 && e.get(0).detalle().contains("a sus pies") && e.get(0).detalle().contains("Sorpresa"), "el registro no dice dónde ha acabado ni qué era: " + e);
            } finally {
                op.setGameMode(GameType.SURVIVAL);
                for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, cerca, x -> x.getItem().is(Items.TNT))) e.discard();
            }
        });
        h.succeed();
    }

    /** Las lecturas van aparte: por muchas acciones que se apunten, una lectura no se borra. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void lasAccionesNoEchanLasLecturas(GameTestHelper h) {
        DatosModeracion d = new DatosModeracion();
        UUID pepa = UUID.nameUUIDFromBytes("moderacion_pepa".getBytes());
        d.apuntar(1L, null, "Op", "leer_chat", pepa, "Pepa", "chat 3", 100, 100);
        for (int i = 0; i < 500; i++) d.apuntar(2L + i, null, "Op", "ir", pepa, "Pepa", "", 100, 100);
        comprobar(!d.pagina(e -> e.tipo().equals("leer_chat"), Long.MAX_VALUE, 5).isEmpty(), "las acciones han echado a la lectura");
        comprobar(d.tamano() == 101 && d.cuantasLecturas() == 1, "las colas no cuadran: " + d.tamano());
        // las dos colas salen juntas, de la más nueva a la más vieja
        d.apuntar(600L, null, "Op", "ver_banco", pepa, "Pepa", "", 100, 100);
        List<DatosModeracion.Entrada> p = d.pagina(e -> true, Long.MAX_VALUE, 3);
        comprobar(p.size() == 3 && p.get(0).tipo().equals("ver_banco") && p.get(0).n() > p.get(1).n() && p.get(1).n() > p.get(2).n(), "la página no va en orden");
        comprobar(d.hayAntes(e -> e.tipo().equals("leer_chat"), p.get(2).n()), "no ve la lectura vieja");
        // las lecturas tienen su propio tope
        for (int i = 0; i < 150; i++) d.apuntar(700L + i, null, "Op", "ver_foto", pepa, "Pepa", "", 100, 120);
        comprobar(d.cuantasLecturas() == 120, "las lecturas no respetan su tope: " + d.cuantasLecturas());
        // y se guardan y se leen cada una en su cola
        DatosModeracion leido = DatosModeracion.cargar(d.save(new CompoundTag()));
        comprobar(leido.cuantasLecturas() == 120 && leido.tamano() == 220, "al leer el archivo no se separan las lecturas");
        h.succeed();
    }

    /** Al quitarle el móvil se apaga lo que tenía encendido, no se vuelve a encender, no le llegan avisos y al devolvérselo le llega todo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void quitarElMovilLoApagaTodo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_apaga"), castigada = jugador(h, "castigada_apaga"), amigo = jugador(h, "amigo_apaga");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, castigada, amigo), m -> {
            castigada.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            amigo.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            Agenda.revisar(castigada);
            Agenda.revisar(amigo);
            UUID id = castigada.getUUID();
            try {
                Linterna.cambiar(castigada, true);
                comprobar(Linterna.encendida(id), "la linterna no se enciende: la prueba no sirve");
                Selfies.cambiar(castigada, Selfies.MANO);
                Selfies.tic(1000L);
                comprobar(Selfies.modo(id) == Selfies.MANO, "el selfie no empieza: la prueba no sirve");
                comprobar(Ubicacion.compartir(castigada, amigo.getUUID(), 15), "no comparte la ubicación: la prueba no sirve");
                comprobar(Bajadas.mandar(castigada, "camara", "prueba", new byte[100]) && Bajadas.enCola(id) > 0, "no se pone una bajada: la prueba no sirve");
                Subidas.reiniciarTopes();
                MovilRed.despachar(castigada, "camara", "subir", buf(b -> { b.writeUtf("foto"); b.writeVarInt(7); b.writeVarInt(50000); b.writeVarInt(Subidas.trozos(50000)); }));
                comprobar(Subidas.aMedias(id) == 1, "no empieza una subida: la prueba no sirve");

                comprobar(pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(id); b.writeVarInt(2); }), "no deja quitar el móvil");
                Selfies.tic(2000L);
                comprobar(!Linterna.encendida(id), "la linterna sigue encendida");
                comprobar(Selfies.modo(id) == Selfies.NADA, "el selfie sigue");
                comprobar(DatosMapa.de(s).compartida(id, amigo.getUUID()) == null, "sigue compartiendo la ubicación");
                comprobar(Bajadas.enCola(id) == 0 && Subidas.aMedias(id) == 0, "siguen las subidas o bajadas a medias");

                // mientras dure, nada vuelve a encenderse aunque se lo pidan por dentro
                Linterna.cambiar(castigada, true);
                comprobar(!Linterna.encendida(id), "la linterna se enciende sin móvil");
                Selfies.cambiar(castigada, Selfies.PALO);
                Selfies.tic(3000L);
                comprobar(Selfies.modo(id) == Selfies.NADA, "el selfie vuelve sin móvil");
                comprobar(!Ubicacion.compartir(castigada, amigo.getUUID(), 15), "comparte la ubicación sin móvil");

                // un mensaje nuevo no le llega (ni el aviso): se queda guardado
                Chat c = Chats.abrirPrivado(amigo, id);
                comprobar(c != null, "no se abre el chat");
                m.movil.clear();
                Chats.reiniciarTopes();
                comprobar(Chats.enviar(amigo, c.id, "¿estás?"), "el amigo no puede escribir");
                comprobar(m.movil.stream().noneMatch(e -> e.aQuien() == castigada), "sin móvil le llega el mensaje (o su aviso)");
                comprobar(c.sinLeer(id) > 0, "el mensaje no queda guardado para luego");

                // al devolvérselo, le llega la lista de chats con lo que no ha leído
                m.movil.clear();
                comprobar(pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(id); b.writeVarInt(-1); }), "no deja devolverlo");
                comprobar(m.movil.stream().anyMatch(e -> e.aQuien() == castigada && e.seccion().equals("chats") && e.tipo().equals("lista")), "al devolvérselo no le llegan sus chats");
                Linterna.cambiar(castigada, true);
                comprobar(Linterna.encendida(id), "devuelto, la linterna no se enciende");
            } finally {
                Linterna.cambiar(castigada, false);
                Ubicacion.pararTodas(s, id);
                Bajadas.olvidar(id);
                Subidas.olvidar(id);
            }
        });
        h.succeed();
    }

    /** No se castiga, ni se ajusta el saldo, a un id que el servidor no conoce; y un op no se ajusta su propio saldo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void nadaParaQuienNoExiste(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_fantasmas");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op), m -> {
            UUID nadie = UUID.nameUUIDFromBytes("moderacion_nadie_existe_jamas".getBytes());
            pedir(op, Moderacion.MODERAR, "congelar", b -> { b.writeUUID(nadie); b.writeBoolean(true); });
            pedir(op, Moderacion.MODERAR, "silenciar", b -> { b.writeUUID(nadie); b.writeVarInt(4); });
            pedir(op, Moderacion.MOVILES, "quitar_movil", b -> { b.writeUUID(nadie); b.writeVarInt(4); });
            pedir(op, Moderacion.MOVILES, "ajustar", b -> { b.writeUUID(nadie); b.writeLong(500); b.writeUtf("regalo"); });
            comprobar(DatosModeracion.de(s).castigo(nadie) == null, "se castiga a alguien que no existe");
            comprobar(Banco.saldo(s, nadie) == 0, "se le da dinero a alguien que no existe");
            comprobar(apuntadas(h, op, "congelar").isEmpty() && apuntadas(h, op, "ajustar_saldo").isEmpty(), "queda apuntado un castigo a nadie");
            long antes = Banco.saldo(s, op.getUUID());
            pedir(op, Moderacion.MOVILES, "ajustar", b -> { b.writeUUID(op.getUUID()); b.writeLong(500); b.writeUtf("me lo merezco"); });
            comprobar(Banco.saldo(s, op.getUUID()) == antes && "panel.nova3.moderar.no_puedes".equals(m.aviso(op, Moderacion.MOVILES)), "un op se ajusta su propio saldo");
        });
        h.succeed();
    }

    /** Un moderador de rango no quita lo que puso un op, pero sí lo que puso otro moderador de rango. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void loQuePusoUnOpLoQuitaUnOp(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pone"), mod1 = jugador(h, "mod_uno"), mod2 = jugador(h, "mod_dos"), a = jugador(h, "pillo_a"), b2 = jugador(h, "pillo_b");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, mod1, mod2, a, b2), m -> {
            Rango r = rango(h, "Mods", Moderacion.MODERAR);
            DatosAdmin.de(s).asignar(mod1.getUUID(), r.id());
            DatosAdmin.de(s).asignar(mod2.getUUID(), r.id());
            String M = Moderacion.MODERAR;
            Moderar.congelar(op, a.getUUID(), true);
            Moderar.silenciar(op, a.getUUID(), 4);
            pedir(mod1, M, "congelar", x -> { x.writeUUID(a.getUUID()); x.writeBoolean(false); });
            pedir(mod1, M, "silenciar", x -> { x.writeUUID(a.getUUID()); x.writeVarInt(-1); });
            comprobar(Moderacion.congelado(a) && Moderacion.silenciado(a), "un moderador de rango quita lo que puso un op");
            pedir(mod1, M, "silenciar", x -> { x.writeUUID(a.getUUID()); x.writeVarInt(0); });
            comprobar(Moderacion.restanteSilencio(s, a.getUUID()) == Long.MAX_VALUE, "un moderador de rango acorta el silencio que puso un op");
            // lo dice el estado, para que su panel lo explique
            pedir(mod1, M, "pedir_estado", x -> x.writeUUID(a.getUUID()));
            Envio e = m.ultimo(mod1, M, "estado");
            e.datos().readUUID();
            e.datos().readUtf();
            e.datos().readBoolean();
            e.datos().readBoolean();
            e.datos().readBoolean();
            e.datos().readLong();
            e.datos().readLong();
            comprobar(e.datos().readBoolean() && e.datos().readBoolean() && !e.datos().readBoolean(), "el estado no dice qué puso un op");
            // lo de otro moderador de rango, sí
            pedir(mod2, M, "congelar", x -> { x.writeUUID(b2.getUUID()); x.writeBoolean(true); });
            pedir(mod1, M, "congelar", x -> { x.writeUUID(b2.getUUID()); x.writeBoolean(false); });
            comprobar(!Moderacion.congelado(b2), "un moderador de rango no quita lo que puso otro");
            // y el op, todo
            comprobar(Moderar.congelar(op, a.getUUID(), false) && Moderar.silenciar(op, a.getUUID(), -1), "el op no quita lo suyo");
        });
        h.succeed();
    }

    /** El historial que ve quien no es op: solo lo de la sección Moderar, nada de la sección Móvil. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void historialSinLoDelMovil(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_hist"), moderadora = jugador(h, "moderadora_hist"), zeta = jugador(h, "zeta_hist");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, moderadora, zeta), m -> {
            Rango r = rango(h, "Historia", Moderacion.MODERAR);
            DatosAdmin.de(s).asignar(moderadora.getUUID(), r.id());
            Moderar.congelar(op, zeta.getUUID(), true);
            Moderacion.apuntar(s, op, "ajustar_saldo", zeta.getUUID(), "-500: multa secreta");
            Moderacion.apuntar(s, op, "borrar_comentario", zeta.getUUID(), "«hola» en la publicación 3: spam");
            Moderacion.apuntar(s, op, "borrar_foto", zeta.getUUID(), "abc: fea");
            Moderacion.apuntar(s, op, "quitar_movil", zeta.getUUID(), "1 h");
            pedir(moderadora, Moderacion.MODERAR, "pedir_historial", b -> { b.writeUUID(zeta.getUUID()); b.writeLong(Long.MAX_VALUE); });
            List<String> tipos = tipos(m.ultimo(moderadora, Moderacion.MODERAR, "historial"));
            comprobar(tipos.equals(List.of("congelar")), "quien no es op ve lo de la sección Móvil: " + tipos);
            pedir(op, Moderacion.MODERAR, "pedir_historial", b -> { b.writeUUID(zeta.getUUID()); b.writeLong(Long.MAX_VALUE); });
            comprobar(tipos(m.ultimo(op, Moderacion.MODERAR, "historial")).size() == 5, "el op no lo ve todo");
        });
        h.succeed();
    }

    /**
     * Congelar le hace soltar lo que usaba; congelado, no cruza portales ni coge con la rueda. (Lo de bajarle de la montura
     * no se puede probar aquí: un jugador de mentira de Fabric no se monta en nada.)
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void congelarDelTodo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_del_todo"), jinete = jugador(h, "jinete");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, jinete), m -> {
            try {
                jinete.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
                jinete.getInventory().setItem(20, new ItemStack(Items.ARROW, 16));
                jinete.startUsingItem(InteractionHand.MAIN_HAND);
                comprobar(jinete.isUsingItem(), "no tensa el arco: la prueba no sirve");
                comprobar(Moderar.congelar(op, jinete.getUUID(), true), "no se congela");
                comprobar(!jinete.isUsingItem(), "congelado sigue tensando el arco");
                // los portales no le llevan a otra dimensión
                ServerLevel nether = s.getLevel(Level.NETHER);
                comprobar(nether == null || jinete.changeDimension(nether) == null, "congelado cruza un portal");
                comprobar(jinete.level() == h.getLevel(), "congelado ha cambiado de dimensión");
                // coger con la rueda (las flechas, del hueco 20 a la barra): no
                jinete.getInventory().selected = 2;
                jinete.connection.handlePickItem(new ServerboundPickItemPacket(20));
                comprobar(jinete.getInventory().getItem(20).is(Items.ARROW), "congelado coge con la rueda");
                comprobar(Moderar.congelar(op, jinete.getUUID(), false), "no se descongela");
                jinete.connection.handlePickItem(new ServerboundPickItemPacket(20));
                comprobar(!jinete.getInventory().getItem(20).is(Items.ARROW), "descongelado no coge con la rueda: la prueba no sirve");
            } finally {
                jinete.stopUsingItem();
            }
        });
        h.succeed();
    }

    /** Ni congelado ni silenciado escribe en un cartel o en un libro; sin castigos, sí (el control). */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 100)
    public void cartelesYLibros(GameTestHelper h) {
        ServerPlayer pintor = jugador(h, "pintor");
        MinecraftServer s = h.getLevel().getServer();
        BlockPos pos = h.absolutePos(new BlockPos(2, 2, 1));
        h.getLevel().setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        h.getLevel().setBlockAndUpdate(pos, Blocks.OAK_SIGN.defaultBlockState());
        comprobar(h.getLevel().getBlockEntity(pos) instanceof SignBlockEntity, "no hay cartel: la prueba no sirve");
        pintor.getInventory().setItem(0, new ItemStack(Items.WRITABLE_BOOK));
        DatosModeracion.Castigo c = DatosModeracion.de(s).castigoDe(pintor.getUUID());
        Runnable escribir = () -> {
            if (h.getLevel().getBlockEntity(pos) instanceof SignBlockEntity cartel) cartel.setAllowedPlayerEditor(pintor.getUUID());
            pintor.connection.handleSignUpdate(new ServerboundSignUpdatePacket(pos, true, "hola", "", "", ""));
            pintor.connection.handleEditBook(new ServerboundEditBookPacket(0, List.of("mi libro"), java.util.Optional.empty()));
        };
        java.util.function.BooleanSupplier escrito = () -> h.getLevel().getBlockEntity(pos) instanceof SignBlockEntity cartel
                && cartel.getFrontText().getMessage(0, false).getString().equals("hola");
        java.util.function.BooleanSupplier libro = () -> pintor.getInventory().getItem(0).hasTag() && pintor.getInventory().getItem(0).getTag().contains("pages");
        c.congelado = true;
        escribir.run();
        h.runAfterDelay(5, () -> {
            try {
                comprobar(!escrito.getAsBoolean(), "un congelado escribe en un cartel");
                comprobar(!libro.getAsBoolean(), "un congelado escribe en un libro");
            } catch (GameTestAssertException e) {
                c.congelado = false;
                throw e;
            }
            c.congelado = false;
            c.silencioHasta = Long.MAX_VALUE;
            escribir.run();
            h.runAfterDelay(5, () -> {
                try {
                    comprobar(!escrito.getAsBoolean(), "un silenciado escribe en un cartel");
                    comprobar(!libro.getAsBoolean(), "un silenciado escribe en un libro");
                } finally {
                    c.silencioHasta = 0;
                }
                escribir.run();
                com.nova3.Nova3.LOG.info("Prueba de moderación: cartel justo después: «{}», editor {}", h.getLevel().getBlockEntity(pos) instanceof SignBlockEntity x
                        ? x.getFrontText().getMessage(0, false).getString() + "» / editor " + x.getPlayerWhoMayEdit() : "sin cartel", pintor.getUUID());
                h.runAfterDelay(5, () -> {
                    com.nova3.Nova3.LOG.info("Prueba de moderación: cartel 5 tics después: «{}», libro {}", h.getLevel().getBlockEntity(pos) instanceof SignBlockEntity x
                            ? x.getFrontText().getMessage(0, false).getString() : "sin cartel", libro.getAsBoolean());
                    comprobar(libro.getAsBoolean(), "sin castigos no escribe en el libro: la prueba no sirve");
                    comprobar(escrito.getAsBoolean(), "sin castigos no escribe en el cartel: la prueba no sirve");
                    h.succeed();
                });
            });
        });
    }

    /** Silenciado: tampoco el pie de una publicación, ni su presentación de Minegram, ni el nombre de un grupo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void silencioEnMinegramYGrupos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_calla_mg"), bocas = jugador(h, "bocas_mg"), amiga = jugador(h, "amiga_mg");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, bocas, amiga), m -> {
            bocas.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            amiga.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            Agenda.revisar(bocas);
            Agenda.revisar(amiga);
            DatosFotos.Foto f = DatosFotos.de(s).nueva("d1d2d3d4e5e6e7e8", bocas.getUUID(), 5L, 100, 10, 10);
            try {
                comprobar(Moderar.silenciar(op, bocas.getUUID(), 4), "no se silencia");
                Minegram.reiniciarTopes();
                comprobar(Minegram.SILENCIO.equals(Minegram.publicar(bocas, f.id, "mirad qué foto")), "un silenciado publica con pie");
                comprobar(!Minegram.ponerBio(bocas, "soy el mejor"), "un silenciado se pone una presentación");
                comprobar(Minegram.ponerBio(bocas, ""), "un silenciado no puede quitar su presentación");
                comprobar(Chats.crearGrupo(bocas, "Grupo ruidoso", List.of(amiga.getUUID())) == null, "un silenciado crea un grupo con nombre");
                Minegram.reiniciarTopes();
                comprobar(Minegram.publicar(bocas, f.id, "") == null, "un silenciado no puede publicar sin pie");
                // sin silencio, el control
                comprobar(Moderar.silenciar(op, bocas.getUUID(), -1), "no se quita el silencio");
                comprobar(Minegram.ponerBio(bocas, "hola"), "sin silencio no se pone la presentación: la prueba no sirve");
                comprobar(Chats.crearGrupo(bocas, "Grupo", List.of(amiga.getUUID())) != null, "sin silencio no crea grupos: la prueba no sirve");
            } finally {
                DatosMinegram.Publicacion p = DatosMinegram.de(s).deFoto(f.id);
                if (p != null) Minegram.borrarPublicacion(s, p.n);
                if (DatosFotos.de(s).foto(f.id) != null) DatosFotos.de(s).quitar(f);
                Minegram.ponerBio(bocas, "");
            }
        });
        h.succeed();
    }

    /** El inventario que se mira es el del jugador de ahora: si reaparece (otro objeto, el mismo id), el del nuevo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void inventarioTrasReaparecer(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_reaparece"), mirado = jugador(h, "reaparece");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, mirado), m -> {
            mirado.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 3));
            MenuSoloLectura menu = new MenuSoloLectura(5, op.getInventory(), mirado, false);
            ServerPlayer nuevo = new ServerPlayer(s, h.getLevel(), mirado.getGameProfile());
            try {
                nuevo.getInventory().setItem(0, new ItemStack(Items.EMERALD, 2));
                Agenda.revisar(nuevo);
                comprobar(menu.getSlot(27).getItem().is(Items.EMERALD), "el menú enseña el inventario del jugador de antes de reaparecer");
                comprobar(menu.stillValid(op), "el menú se cierra al reaparecer");
            } finally {
                Agenda.revisar(mirado);
            }
        });
        h.succeed();
    }

    /** Los comandos, por el camino de verdad (como si los escribiera él): congelado y silenciado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void comandosPorElCaminoDeVerdad(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_comandos"), quieto = jugador(h, "quieto_cmd");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, quieto), m -> {
            net.minecraft.commands.CommandSourceStack fuente = quieto.createCommandSourceStack().withPermission(4);
            try {
                comprobar(s.getCommands().performPrefixedCommand(fuente, "tag @s add prueba_libre") > 0 && quieto.getTags().contains("prueba_libre"),
                        "sin congelar no funciona /tag: la prueba no sirve");
                comprobar(s.getCommands().performPrefixedCommand(quieto.createCommandSourceStack(), "me saluda") > 0, "sin silenciar no funciona /me: la prueba no sirve");
                Moderar.congelar(op, quieto.getUUID(), true);
                s.getCommands().performPrefixedCommand(fuente, "/tag @s add prueba_helada");
                comprobar(!quieto.getTags().contains("prueba_helada"), "un congelado usa /tag por el camino de verdad");
                Moderar.congelar(op, quieto.getUUID(), false);
                Moderar.silenciar(op, quieto.getUUID(), 4);
                comprobar(s.getCommands().performPrefixedCommand(quieto.createCommandSourceStack(), "me saluda") == 0, "un silenciado usa /me por el camino de verdad");
                comprobar(s.getCommands().performPrefixedCommand(fuente, "tag @s add prueba_callada") > 0, "un silenciado no puede usar /tag");
            } finally {
                quieto.getTags().clear();
            }
        });
        h.succeed();
    }

    private static final List<String> CHAT_OIDO = new ArrayList<>();
    private static boolean chatEscuchado;

    /** Un mensaje al chat del juego, por el evento de verdad: silenciado no sale; sin silenciar, sí. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void chatDelJuegoPorElEvento(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_chat_juego"), charla = jugador(h, "charlatan");
        MinecraftServer s = h.getLevel().getServer();
        if (!chatEscuchado) {
            chatEscuchado = true;
            ServerMessageEvents.CHAT_MESSAGE.register((mensaje, quien, tipo) -> CHAT_OIDO.add(quien.getGameProfile().getName() + ": " + mensaje.signedContent()));
        }
        montar(h, Set.of(op), List.of(op, charla), m -> {
            CHAT_OIDO.clear();
            Moderar.silenciar(op, charla.getUUID(), 4);
            s.getPlayerList().broadcastChatMessage(PlayerChatMessage.unsigned(charla.getUUID(), "callado no"), charla, ChatType.bind(ChatType.CHAT, charla));
            comprobar(!CHAT_OIDO.contains("charlatan: callado no"), "un silenciado escribe en el chat del juego");
            Moderar.silenciar(op, charla.getUUID(), -1);
            s.getPlayerList().broadcastChatMessage(PlayerChatMessage.unsigned(charla.getUUID(), "ya hablo"), charla, ChatType.bind(ChatType.CHAT, charla));
            comprobar(CHAT_OIDO.contains("charlatan: ya hablo"), "sin silenciar no sale en el chat: la prueba no sirve");
        });
        h.succeed();
    }
}
