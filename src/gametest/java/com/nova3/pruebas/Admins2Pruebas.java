package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.admin.Creativo;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.LimiteCreativo;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Vanish;
import com.nova3.admin.eventos.Aviso;
import com.nova3.admin.eventos.CuentaAtras;
import com.nova3.admin.eventos.Eventos;
import com.nova3.admin.eventos.Pinata;
import com.nova3.config.Config;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageSources;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** Admins 2: el creativo por rango, los eventos del panel y los arreglos del vanish y de los rangos (la parte del servidor). */
public class Admins2Pruebas implements FabricGameTest {

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto para cada prueba, colocado dentro de la zona de la prueba. No es op ni tiene rango. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("admins2_" + nombre).getBytes()), nombre));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1)));
        j.setPos(c.x, c.y, c.z);
        return j;
    }

    /** Lo que el servidor ha mandado a un cliente por la red del panel. */
    private record Envio(ServerPlayer aQuien, String seccion, String tipo, FriendlyByteBuf datos) {}

    /** Lo que hay montado para una prueba: quién es op, qué jugadores «están conectados» y lo que se va mandando. */
    private static final class Mundillo {
        final List<Envio> envios = new ArrayList<>();
        final List<Packet<?>> paquetes = new ArrayList<>();
        final Map<UUID, ServerPlayer> conectados = new HashMap<>();

        /** El último envío de ese tipo a ese jugador, o null. */
        Envio ultimo(ServerPlayer aQuien, String seccion, String tipo) {
            for (int i = envios.size() - 1; i >= 0; i--) {
                Envio e = envios.get(i);
                if (e.aQuien() == aQuien && e.seccion().equals(seccion) && e.tipo().equals(tipo)) return e;
            }
            return null;
        }

        List<String> titulos() {
            List<String> l = new ArrayList<>();
            for (Packet<?> p : paquetes)
                if (p instanceof ClientboundSetTitleTextPacket t) l.add(t.getText().getString());
            return l;
        }
    }

    /**
     * Hace la prueba con esos jugadores como op y esos otros como «conectados», y lo deja todo como estaba: quién es op,
     * por dónde sale cada cosa, los rangos creados, la configuración de los eventos y los eventos en marcha.
     */
    private static void montar(GameTestHelper h, Set<ServerPlayer> ops, List<ServerPlayer> conectados, Consumer<Mundillo> prueba) {
        MinecraftServer s = h.getLevel().getServer();
        Predicate<ServerPlayer> esOp = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salida = PanelRed.salida;
        Vanish.Listado listado = Vanish.salidaListado;
        Consumer<ServerPlayer> tab = Etiquetas.salidaTab;
        BiConsumer<ServerPlayer, Packet<?>> salidaEventos = Eventos.salida;
        BiFunction<MinecraftServer, UUID, ServerPlayer> buscar = Eventos.buscar;
        Function<MinecraftServer, List<ServerPlayer>> publico = Eventos.conectados;
        DatosAdmin datos = DatosAdmin.de(s);
        Set<String> habia = new HashSet<>();
        datos.rangos().forEach(r -> habia.add(r.id()));
        Mundillo m = new Mundillo();
        for (ServerPlayer j : conectados) m.conectados.put(j.getUUID(), j);
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> m.envios.add(new Envio(j, b.readUtf(), b.readUtf(), b));
        Vanish.salidaListado = (aQuien, de, visible) -> {};
        Etiquetas.salidaTab = j -> {};
        Eventos.salida = (j, p) -> m.paquetes.add(p);
        Eventos.buscar = (servidor, id) -> m.conectados.get(id);
        Eventos.conectados = servidor -> List.copyOf(m.conectados.values());
        try {
            prueba.accept(m);
        } finally {
            Pinata.EVENTO.alCerrar(s);
            CuentaAtras.EVENTO.alCerrar(s);
            Eventos.porId(Aviso.ID).alCerrar(s);
            Panel.esOp = esOp;
            PanelRed.salida = salida;
            Vanish.salidaListado = listado;
            Etiquetas.salidaTab = tab;
            Eventos.salida = salidaEventos;
            Eventos.buscar = buscar;
            Eventos.conectados = publico;
            Config.SERVIDOR.fijar("eventos.pinata.segundos", "60");
            Config.SERVIDOR.fijar("eventos.pinata.chuches_por_segundo", "4");
            Config.SERVIDOR.fijar("eventos.pinata.chuches_total", "80");
            Config.SERVIDOR.fijar("eventos.pinata.chuches", Pinata.CHUCHES_BASE);
            Config.SERVIDOR.fijar("eventos.pinata.espera", "120");
            for (ServerPlayer j : conectados) {
                datos.vanish(j.getUUID(), false);
                datos.asignar(j.getUUID(), "");
                j.removeAllEffects();
                j.getInventory().clearContent();
                if (j.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) j.setGameMode(GameType.SURVIVAL);
            }
            for (Rango r : new ArrayList<>(datos.rangos()))
                if (!habia.contains(r.id())) datos.borrar(r.id());
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(1, 2, 1))).inflate(8.0D)))
                e.discard();
        }
    }

    private static Rango rango(GameTestHelper h, String nombre, String etiqueta, String... secciones) {
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        Rango r = d.crear(nombre);
        comprobar(r != null, "no se puede crear el rango " + nombre);
        comprobar(d.editar(r.id(), nombre, etiqueta, 12, List.of(secciones)), "no se puede editar el rango " + nombre);
        return d.rango(r.id());
    }

    private static LimiteCreativo limite(Set<String> pestanas, String... objetos) {
        return new LimiteCreativo(pestanas, Set.of(objetos));
    }

    // ------------------------------------------------------------------ arreglos de la primera entrega

    /** Un nombre o una etiqueta hechos de huecos o de caracteres invisibles no valen. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void textosInvisiblesNoValen(GameTestHelper h) {
        for (String malo : new String[]{"​", "​‍", "ㅤㅤ", "⠀", "    ", "ᅟᅠ", "Ad​min", "﻿Jefe", "́"})
            comprobar(Rangos.limpiar(malo, 24, false) == null && Rangos.limpiar(malo, 24, true) == null, "vale el texto invisible «" + malo + "»");
        comprobar("Jefe".equals(Rangos.limpiar("ㅤJefe⠀ ", 24, false)), "no quita los huecos de alrededor: «" + Rangos.limpiar("ㅤJefe⠀ ", 24, false) + "»");
        comprobar("".equals(Rangos.limpiar("   ", 24, true)), "una etiqueta vacía ya no vale");
        comprobar("Año Ñu".equals(Rangos.limpiar(" Año Ñu ", 24, false)), "no admite letras normales");
        comprobar("[★]".equals(Rangos.limpiar("[★]", 16, true)), "no admite símbolos que sí se ven");

        DatosAdmin d = new DatosAdmin();
        comprobar(d.crear("ㅤ") == null && d.crear("​​") == null, "crea un rango con un nombre que no se ve");
        Rango r = d.crear("Bueno");
        comprobar(!d.editar(r.id(), "Bueno", "⠀", 12, List.of()), "admite una etiqueta que no se ve");
        comprobar(!d.editar(r.id(), " ", "[B]", 12, List.of()), "admite un nombre hecho de espacios raros");
        comprobar(d.rango(r.id()).equals(r), "un intento fallido ha cambiado el rango");
        h.succeed();
    }

    /** Quién tiene cada rango, esté conectado o no, y quitarle el rango a quien no está. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void miembrosAunqueNoEsten(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_miembros"), curioso = jugador(h, "curioso_m");
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        UUID ana = UUID.nameUUIDFromBytes("admins2_ana_ausente".getBytes()), luis = UUID.nameUUIDFromBytes("admins2_luis_ausente".getBytes());
        montar(h, Set.of(op), List.of(op, curioso), m -> {
            try {
                Rango r = rango(h, "Constructores", "[C]");
                comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", buf(b -> {
                    b.writeUUID(ana);
                    b.writeUtf(r.id());
                })), "no deja dar un rango a quien no está");
                comprobar(d.asignar(luis, r.id()), "no asigna");
                d.recordar(ana, "Ana");
                d.recordar(UUID.randomUUID(), "Nadie");
                comprobar(d.cuantos(r.id()) == 2 && "Ana".equals(d.nombreDe(ana)), "no cuenta bien quién tiene el rango");

                // la lista se pide (por páginas) y solo le llega al op
                comprobar(!PanelRed.despachar(curioso, Panel.RANGOS, "pedir_miembros", buf(b -> {
                    b.writeUtf(r.id());
                    b.writeVarInt(0);
                })), "cualquiera puede pedir quién tiene un rango");
                comprobar(PanelRed.despachar(op, Panel.RANGOS, "pedir_miembros", buf(b -> {
                    b.writeUtf(r.id());
                    b.writeVarInt(0);
                })), "el op no puede pedir quién tiene un rango");
                Envio e = m.ultimo(op, Panel.RANGOS, "miembros");
                comprobar(e != null && e.datos().readUtf().equals(r.id()) && e.datos().readVarInt() == 0 && e.datos().readVarInt() == 2, "la página que llega no cuadra");
                comprobar(e.datos().readVarInt() == 2, "no llegan los dos");
                List<String> nombres = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    UUID id = e.datos().readUUID();
                    String nombre = e.datos().readUtf();
                    comprobar(!e.datos().readBoolean(), "sale como conectado quien no está");
                    comprobar(id.equals(ana) || id.equals(luis), "sale alguien que no tiene el rango");
                    nombres.add(nombre);
                }
                comprobar(nombres.contains("Ana") && nombres.contains(luis.toString().substring(0, 8)), "los nombres que llegan son " + nombres);
                comprobar(!PanelRed.despachar(op, Panel.RANGOS, "pedir_miembros", buf(b -> {
                    b.writeUtf("no_existe");
                    b.writeVarInt(0);
                })), "da la lista de un rango que no existe");
                // una página que no existe llega vacía
                comprobar(PanelRed.despachar(op, Panel.RANGOS, "pedir_miembros", buf(b -> {
                    b.writeUtf(r.id());
                    b.writeVarInt(7);
                })), "no deja pedir una página lejana");
                e = m.ultimo(op, Panel.RANGOS, "miembros");
                e.datos().readUtf();
                comprobar(e.datos().readVarInt() == 7 && e.datos().readVarInt() == 2 && e.datos().readVarInt() == 0, "una página lejana no llega vacía");

                // los nombres se guardan con los datos
                DatosAdmin otra = DatosAdmin.cargar(d.save(new CompoundTag()));
                comprobar("Ana".equals(otra.nombreDe(ana)) && otra.miembros(r.id()).size() == 2, "al guardar se pierde quién tiene el rango o cómo se llama");

                // y se le quita el rango sin que esté
                comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", buf(b -> {
                    b.writeUUID(ana);
                    b.writeUtf("");
                })), "no deja quitar el rango a quien no está");
                comprobar(d.rangoDe(ana) == null && d.nombreDe(ana) == null && d.cuantos(r.id()) == 1, "sigue teniendo el rango");
            } finally {
                d.asignar(ana, "");
                d.asignar(luis, "");
            }
        });
        h.succeed();
    }

    /** Quien entra en vanish va oculto en el mismo paquete con el que el juego lo presenta, y sin la marca en el nombre. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishDesdeElPrimerPaquete(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_paquete"), fantasma = jugador(h, "fantasma_p"), normal = jugador(h, "normal_p");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, fantasma, normal), m -> {
            Rango r = rango(h, "Vigilante", "[V]", Panel.VANISH);
            d.asignar(fantasma.getUUID(), r.id());
            ClientboundPlayerInfoUpdatePacket alEntrar = ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(normal, fantasma));
            comprobar(Vanish.paraQuien(normal, alEntrar) == alEntrar, "sin nadie en vanish se toca el paquete");

            comprobar(Vanish.poner(fantasma, true), "no entra en vanish");
            alEntrar = ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(normal, fantasma));
            comprobar(alEntrar.entries().get(1).listed() && alEntrar.entries().get(1).displayName().getString().contains("(vanish)"),
                    "el paquete del juego ya no trae al fantasma listado y marcado");
            // a quien no puede verle: no listado y sin marca, en ese mismo paquete; lo demás, igual
            ClientboundPlayerInfoUpdatePacket suyo = Vanish.paraQuien(normal, alEntrar);
            comprobar(suyo != alEntrar && suyo.actions().equals(alEntrar.actions()) && suyo.entries().size() == 2, "el paquete arreglado no cuadra");
            ClientboundPlayerInfoUpdatePacket.Entry delNormal = suyo.entries().get(0), delFantasma = suyo.entries().get(1);
            comprobar(delNormal.equals(alEntrar.entries().get(0)) && delNormal.listed(), "se toca la entrada de quien no está en vanish");
            comprobar(delFantasma.profileId().equals(fantasma.getUUID()) && !delFantasma.listed(), "el fantasma le llega listado");
            comprobar(delFantasma.displayName() == null || !delFantasma.displayName().getString().contains("vanish"),
                    "el nombre del tabulador le llega con la marca: " + delFantasma.displayName());
            comprobar(delFantasma.profile() == alEntrar.entries().get(1).profile() && delFantasma.gameMode() == alEntrar.entries().get(1).gameMode(),
                    "se pierde la piel o el modo de juego");
            // el original no se ha tocado: a los demás les llega como era
            comprobar(alEntrar.entries().get(1).listed(), "se ha cambiado el paquete de todos");
            comprobar(Vanish.paraQuien(op, alEntrar) == alEntrar, "al op se le oculta");
            comprobar(Vanish.paraQuien(fantasma, alEntrar) == alEntrar, "se le oculta a sí mismo");

            // el nombre del tabulador: con marca para quien le ve, sin ella (pero con su etiqueta) para quien no
            comprobar(Etiquetas.nombreTab(fantasma).getString().equals("[V] fantasma_p (vanish)"), "el nombre con marca es " + Etiquetas.nombreTab(fantasma).getString());
            comprobar(Etiquetas.nombreTab(fantasma, false).getString().equals("[V] fantasma_p"), "el nombre sin marca es " + Etiquetas.nombreTab(fantasma, false).getString());
            ClientboundPlayerInfoUpdatePacket nombre = new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, fantasma);
            ClientboundPlayerInfoUpdatePacket nombreSuyo = Vanish.paraQuien(normal, nombre);
            comprobar(nombreSuyo != nombre && nombreSuyo.actions().equals(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME)),
                    "el cambio de nombre le llega tal cual a quien no puede verle");
            comprobar(nombreSuyo.entries().get(0).displayName() == null || !nombreSuyo.entries().get(0).displayName().getString().contains("vanish"),
                    "el cambio de nombre lleva la marca");
            // lo que no habla ni del listado ni del nombre no se toca
            ClientboundPlayerInfoUpdatePacket latencia = new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY, fantasma);
            comprobar(Vanish.paraQuien(normal, latencia) == latencia, "se toca un paquete que no es del listado");

            comprobar(Vanish.poner(fantasma, false), "no sale del vanish");
            comprobar(Vanish.paraQuien(normal, alEntrar) == alEntrar, "al salir del vanish se sigue ocultando");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ creativo por rango

    private static ItemStack cofreCon(ItemStack dentro) {
        ItemStack cofre = new ItemStack(Items.CHEST);
        ListTag cosas = new ListTag();
        CompoundTag una = dentro.save(new CompoundTag());
        una.putByte("Slot", (byte) 0);
        cosas.add(una);
        CompoundTag bloque = new CompoundTag();
        bloque.put("Items", cosas);
        cofre.getOrCreateTag().put("BlockEntityTag", bloque);
        return cofre;
    }

    /** Quién tiene límite y qué objetos pasan: el id, lo que llevan dentro y los huevos trucados. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoQuePasaYQueNo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo"), obrero = jugador(h, "obrero"), libre = jugador(h, "libre");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, obrero, libre), m -> {
            Rango limitado = rango(h, "Constructor", "[C]"), sinLista = rango(h, "Ayudante", "");
            LimiteCreativo l = limite(Set.of("minecraft:building_blocks"), "minecraft:stone", "minecraft:oak_planks", "minecraft:chest", "minecraft:pig_spawn_egg");
            comprobar(d.limitar(limitado.id(), l), "no deja poner el límite");
            d.asignar(obrero.getUUID(), limitado.id());
            d.asignar(libre.getUUID(), sinLista.id());
            d.asignar(op.getUUID(), limitado.id());

            comprobar(Creativo.limiteDe(obrero) != null, "el rango con lista no limita");
            comprobar(Creativo.limiteDe(libre) == null, "un rango sin lista limita");
            comprobar(Creativo.limiteDe(op) == null, "un op tiene límite");
            comprobar(Creativo.limiteDe(jugador(h, "sin_rango_c")) == null, "quien no tiene rango tiene límite");

            comprobar(Creativo.permitido(l, new ItemStack(Items.STONE, 64)) && Creativo.permitido(l, ItemStack.EMPTY), "no deja lo que está en la lista");
            comprobar(!Creativo.permitido(l, new ItemStack(Items.DIAMOND_BLOCK)) && !Creativo.permitido(l, new ItemStack(Items.COMMAND_BLOCK)), "deja lo que no está");
            comprobar(Creativo.permitido(l, new ItemStack(Items.CHEST)) && Creativo.permitido(l, cofreCon(new ItemStack(Items.STONE, 3))), "no deja un cofre con cosas permitidas");
            comprobar(!Creativo.permitido(l, cofreCon(new ItemStack(Items.DIAMOND_BLOCK, 64))), "un cofre permitido sirve para sacar diamante");
            comprobar(!Creativo.permitido(l, cofreCon(cofreCon(new ItemStack(Items.NETHERITE_BLOCK)))), "un cofre dentro de un cofre cuela lo que sea");
            ItemStack huevo = new ItemStack(Items.PIG_SPAWN_EGG);
            comprobar(Creativo.permitido(l, huevo), "no deja un huevo permitido");
            CompoundTag bicho = new CompoundTag();
            bicho.putString("id", "minecraft:wither");
            huevo.getOrCreateTag().put("EntityTag", bicho);
            comprobar(!Creativo.permitido(l, huevo), "un huevo de cerdo trucado puede sacar otra criatura");

            // el interruptor de la configuración lo apaga todo
            Config.SERVIDOR.fijar("creativo.por_rango.activo", "false");
            try {
                comprobar(Creativo.limiteDe(obrero) == null, "apagado en la configuración sigue limitando");
            } finally {
                Config.SERVIDOR.fijar("creativo.por_rango.activo", "true");
            }

            // al quitar la lista, deja de limitar; y editar el rango no la borra
            comprobar(d.editar(limitado.id(), "Constructor", "[C]", 3, List.of()) && d.rango(limitado.id()).creativo().equals(l), "editar el rango borra su límite");
            comprobar(d.limitar(limitado.id(), null) && Creativo.limiteDe(obrero) == null, "sin lista sigue limitando");
            comprobar(!d.limitar("no_existe", l), "limita un rango que no existe");
        });
        h.succeed();
    }

    /** Lo que un cliente en creativo dice que coge: lo que no está en su lista no pasa, y lo que ya era suyo no se pierde ni se multiplica. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoElServidorDecide(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo2"), obrero = jugador(h, "obrero2");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, obrero), m -> {
            Rango r = rango(h, "Constructor", "[C]");
            d.limitar(r.id(), limite(Set.of(), "minecraft:stone", "minecraft:chest"));
            d.asignar(obrero.getUUID(), r.id());
            ItemStack diamante = new ItemStack(Items.DIAMOND, 3), piedra = new ItemStack(Items.STONE, 64);

            // en supervivencia el juego ya ignora esos avisos: aquí no se decide nada
            comprobar(Creativo.dejarPoner(obrero, 36, diamante), "se mete donde el juego ya no hace caso");
            obrero.setGameMode(GameType.CREATIVE);
            comprobar(Creativo.dejarPoner(obrero, 36, piedra), "no deja coger lo que su rango permite");
            comprobar(!Creativo.dejarPoner(obrero, 36, diamante), "deja coger diamante sin estar en su lista");
            comprobar(!Creativo.dejarPoner(obrero, -1, diamante), "deja tirar al suelo diamante sacado de la nada");
            comprobar(!Creativo.dejarPoner(obrero, 37, new ItemStack(Items.COMMAND_BLOCK)), "deja coger un bloque de comandos");
            // copiar con Ctrl + clic central lo que hay dentro de un cofre del mundo
            ItemStack copia = new ItemStack(Items.CHEST);
            CompoundTag donde = new CompoundTag();
            donde.putInt("x", 0);
            donde.putInt("y", 64);
            donde.putInt("z", 0);
            copia.getOrCreateTag().put("BlockEntityTag", donde);
            comprobar(!Creativo.dejarPoner(obrero, 36, copia), "deja copiar el contenido de un cofre del mundo");
            // el op, con el mismo rango, puede con todo
            d.asignar(op.getUUID(), r.id());
            op.setGameMode(GameType.CREATIVE);
            comprobar(Creativo.dejarPoner(op, 36, diamante) && Creativo.dejarPoner(op, 36, copia), "limita a un op");

            // lo que ya era suyo: tiene 3 diamantes en la primera casilla de la barra (la ranura 36)
            obrero.getInventory().setItem(0, diamante.copy());
            comprobar(Creativo.dejarPoner(obrero, 36, diamante.copy()), "no deja dejar lo suyo donde estaba");
            comprobar(!Creativo.dejarPoner(obrero, 36, new ItemStack(Items.DIAMOND, 4)), "deja añadir uno más a lo suyo");
            // lo coge con el ratón (la ranura se vacía) y lo deja en otra
            comprobar(Creativo.dejarPoner(obrero, 36, ItemStack.EMPTY), "no deja vaciar una ranura");
            obrero.getInventory().setItem(0, ItemStack.EMPTY);
            ItemStack trucado = diamante.copy();
            trucado.getOrCreateTag().putInt("truco", 1);
            comprobar(!Creativo.dejarPoner(obrero, 20, trucado), "deja recolocarlo cambiado");
            comprobar(Creativo.dejarPoner(obrero, 20, new ItemStack(Items.DIAMOND, 2)), "no deja recolocar parte de lo que era suyo");
            comprobar(!Creativo.dejarPoner(obrero, 21, new ItemStack(Items.DIAMOND, 2)), "deja recolocar más de lo que tenía");
            comprobar(Creativo.dejarPoner(obrero, -1, new ItemStack(Items.DIAMOND, 1)), "no deja tirar el que le quedaba");
            comprobar(!Creativo.dejarPoner(obrero, 22, new ItemStack(Items.DIAMOND, 1)), "lo que era suyo se multiplica");

            // un aviso que el juego va a ignorar (más de 64) no da derecho a nada
            obrero.getInventory().setItem(1, new ItemStack(Items.EMERALD, 5));
            comprobar(Creativo.dejarPoner(obrero, 37, new ItemStack(Items.STONE, 100)), "se mete en un aviso que el juego ignora");
            comprobar(!Creativo.dejarPoner(obrero, 23, new ItemStack(Items.EMERALD, 5)), "un aviso ignorado sirve para duplicar");
            // cambiar lo suyo por algo permitido: lo suyo queda apuntado y lo puede recolocar una vez
            comprobar(Creativo.dejarPoner(obrero, 37, piedra), "no deja poner piedra encima de lo suyo");
            obrero.getInventory().setItem(1, piedra.copy());
            comprobar(Creativo.dejarPoner(obrero, 23, new ItemStack(Items.EMERALD, 5)) && !Creativo.dejarPoner(obrero, 24, new ItemStack(Items.EMERALD, 1)),
                    "lo que tenía debajo se pierde o se multiplica");

            // clonar con el clic central lo que hay en un contenedor
            obrero.getInventory().setItem(2, new ItemStack(Items.DIAMOND_BLOCK));
            obrero.getInventory().setItem(3, new ItemStack(Items.STONE));
            int contenedor = obrero.containerMenu.containerId;
            comprobar(!Creativo.dejarClonar(obrero, contenedor, ClickType.CLONE, 38, 2), "deja clonar un bloque de diamante");
            comprobar(Creativo.dejarClonar(obrero, contenedor, ClickType.CLONE, 39, 2), "no deja clonar piedra");
            comprobar(Creativo.dejarClonar(obrero, contenedor, ClickType.PICKUP, 38, 0), "se mete en un clic normal");
            comprobar(Creativo.dejarClonar(obrero, contenedor, ClickType.CLONE, 9999, 2) && Creativo.dejarClonar(obrero, contenedor, ClickType.CLONE, -999, 2),
                    "falla con una ranura que no existe");
            comprobar(Creativo.dejarClonar(op, op.containerMenu.containerId, ClickType.CLONE, 38, 2), "limita el clonar a un op");
        });
        h.succeed();
    }

    /** El límite por la red: solo el op lo pone, se valida y cada cliente recibe lo suyo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoPorLaRed(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo3"), obrero = jugador(h, "obrero3");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, obrero), m -> {
            Rango r = rango(h, "Constructor", "[C]", Panel.MUNDO);
            d.asignar(obrero.getUUID(), r.id());
            long[] bits = Creativo.bits(List.of(Items.STONE, Items.OAK_PLANKS, Items.AIR));
            Consumer<FriendlyByteBuf> pedir = b -> {
                b.writeUtf(r.id());
                b.writeBoolean(true);
                b.writeCollection(List.of("minecraft:building_blocks"), FriendlyByteBuf::writeUtf);
                b.writeLongArray(bits);
            };
            comprobar(!PanelRed.despachar(obrero, Panel.RANGOS, "creativo", buf(pedir)) && d.rango(r.id()).creativo() == null, "cualquiera se cambia su límite");
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(pedir)), "el op no puede poner el límite");
            LimiteCreativo l = d.rango(r.id()).creativo();
            comprobar(l != null && l.pestanas().equals(Set.of("minecraft:building_blocks")) && l.objetos().equals(Set.of("minecraft:stone", "minecraft:oak_planks")),
                    "el límite guardado es " + l);
            comprobar(Creativo.objetos(Creativo.bits(l)).equals(Set.of(Items.STONE, Items.OAK_PLANKS)), "los bits no vuelven a ser los mismos objetos");

            // lo que no vale: bits de objetos que no existen, pestañas con nombres raros o de más
            long[] deMas = new long[4096];
            deMas[4095] = 1L;
            comprobar(Creativo.deBits(Set.of(), deMas) == null, "admite objetos que no existen");
            comprobar(Creativo.deBits(Set.of("esto no es un id"), bits) == null && Creativo.deBits(Set.of("sin_dos_puntos"), bits) == null, "admite pestañas con nombres raros");
            Set<String> muchas = new HashSet<>();
            for (int i = 0; i <= Creativo.MAX_PESTANAS; i++) muchas.add("mod:pestana_" + i);
            comprobar(Creativo.deBits(muchas, bits) == null, "admite pestañas sin tope");
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> {
                b.writeUtf(r.id());
                b.writeBoolean(true);
                b.writeCollection(List.of("mal id"), FriendlyByteBuf::writeUtf);
                b.writeLongArray(bits);
            })) && d.rango(r.id()).creativo().equals(l), "un límite que no vale cambia el que había");
            Set<String> demasiados = new HashSet<>();
            for (int i = 0; i <= Creativo.MAX_OBJETOS; i++) demasiados.add("mod:objeto_" + i);
            comprobar(!d.limitar(r.id(), new LimiteCreativo(Set.of(), demasiados)), "admite listas sin tope");

            // el op pide la lista entera de un rango; los demás no pueden
            comprobar(!PanelRed.despachar(obrero, Panel.RANGOS, "pedir_creativo", buf(b -> b.writeUtf(r.id()))), "cualquiera puede pedir la lista de un rango");
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "pedir_creativo", buf(b -> b.writeUtf(r.id()))), "el op no puede pedir la lista");
            Envio e = m.ultimo(op, Panel.RANGOS, "creativo");
            comprobar(e != null && e.datos().readUtf().equals(r.id()) && e.datos().readBoolean() && e.datos().readInt() == l.firma(), "la lista que llega no es la del rango");
            comprobar(e.datos().readList(FriendlyByteBuf::readUtf).equals(List.of("minecraft:building_blocks")), "no llegan las pestañas marcadas");
            comprobar(Creativo.objetos(e.datos().readLongArray()).equals(Set.of(Items.STONE, Items.OAK_PLANKS)), "no llegan los objetos");

            // a cada cliente, lo suyo: al limitado, sus bits; al op, que no tiene límite, y el resumen de los rangos
            m.envios.clear();
            Panel.alEntrar(op);
            Panel.alEntrar(obrero);
            Panel.sincronizar(List.of(op, obrero));
            Envio suyo = m.ultimo(obrero, Panel.BASE, "creativo"), delOp = m.ultimo(op, Panel.BASE, "creativo");
            comprobar(suyo != null && suyo.datos().readBoolean() && Creativo.objetos(suyo.datos().readLongArray()).equals(Set.of(Items.STONE, Items.OAK_PLANKS)),
                    "al jugador limitado no le llega su lista");
            comprobar(delOp != null && !delOp.datos().readBoolean(), "al op le llega un límite");
            Envio resumen = m.ultimo(op, Panel.BASE, "datos");
            comprobar(resumen != null, "al op no le llegan los rangos");
            FriendlyByteBuf b = resumen.datos();
            boolean visto = false;
            int rangos = b.readVarInt();
            for (int i = 0; i < rangos; i++) {
                String id = b.readUtf();
                b.readUtf();
                b.readUtf();
                b.readByte();
                b.readList(FriendlyByteBuf::readUtf);
                int miembros = b.readVarInt();
                boolean limitado = b.readBoolean();
                int pestanas = b.readVarInt(), objetos = b.readVarInt(), firma = b.readInt();
                if (!id.equals(r.id())) continue;
                visto = true;
                comprobar(miembros == 1 && limitado && pestanas == 1 && objetos == 2 && firma == l.firma(), "el resumen del rango no cuadra");
            }
            comprobar(visto, "el rango no sale en el resumen");
            m.envios.clear();
            Panel.sincronizar(List.of(op, obrero));
            comprobar(m.envios.isEmpty(), "repite lo que ya ha mandado: " + m.envios.size());

            // quitar el límite
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(x -> {
                x.writeUtf(r.id());
                x.writeBoolean(false);
            })) && d.rango(r.id()).creativo() == null, "no deja quitar el límite");

            // y va y vuelve del archivo, con lo que no entendemos de otros mods incluido
            DatosAdmin otra = new DatosAdmin();
            Rango a = otra.crear("Con límite"), sin = otra.crear("Sin límite");
            LimiteCreativo guardado = limite(Set.of("minecraft:natural_blocks"), "minecraft:dirt", "otromod:cosa_que_no_existe");
            comprobar(otra.limitar(a.id(), guardado), "no admite un objeto de un mod que no está");
            DatosAdmin leida = DatosAdmin.cargar(otra.save(new CompoundTag()));
            comprobar(guardado.equals(leida.rango(a.id()).creativo()) && leida.rango(sin.id()).creativo() == null, "el límite no vuelve igual del archivo");
        });
        h.succeed();
    }

    /**
     * No es una prueba de Nova 3 sino una pregunta al juego, y por eso nunca falla: ¿puede un servidor dedicado
     * calcular el contenido de las pestañas del creativo? La respuesta queda en el registro. (El mod no depende de
     * ella: el servidor guarda la lista de objetos ya resuelta por el panel.)
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pestanasEnElServidor(GameTestHelper h) {
        try {
            CreativeModeTabs.tryRebuildTabContents(h.getLevel().enabledFeatures(), false, h.getLevel().registryAccess());
            int pestanas = 0, objetos = 0;
            for (CreativeModeTab t : CreativeModeTabs.allTabs()) {
                if (t.getDisplayItems().isEmpty()) continue;
                pestanas++;
                objetos += t.getDisplayItems().size();
            }
            Nova3.LOG.info("[Admins2Pruebas] pestañas del creativo en el servidor: SE PUEDEN construir ({} pestañas, {} objetos)", pestanas, objetos);
        } catch (Throwable t) {
            Nova3.LOG.info("[Admins2Pruebas] pestañas del creativo en el servidor: NO se pueden construir: {}", t.toString());
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ eventos

    private static FriendlyByteBuf lanzarPinata(ServerPlayer aQuien) {
        return buf(b -> {
            b.writeUtf(Pinata.ID);
            b.writeUUID(aQuien.getUUID());
        });
    }

    private static FriendlyByteBuf parar(String evento) {
        return buf(b -> b.writeUtf(evento));
    }

    private static String motivo(Mundillo m, ServerPlayer aQuien) {
        Envio e = m.ultimo(aQuien, Panel.EVENTOS, "resultado");
        if (e == null) return null;
        // sobre una copia: así se puede preguntar más de una vez
        FriendlyByteBuf copia = new FriendlyByteBuf(e.datos().copy());
        copia.readUtf();
        return copia.readUtf();
    }

    private static int chuchesCerca(GameTestHelper h) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(1, 2, 1))).inflate(8.0D)).size();
    }

    /** Quién puede lanzar eventos y a quién se puede convertir en piñata. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataQuienYAQuien(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pinata"), animador = jugador(h, "animador"), curioso = jugador(h, "curioso_p"),
                victima = jugador(h, "victima"), fantasma = jugador(h, "fantasma_pi"), ausente = jugador(h, "ausente_pi");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, animador, curioso, victima, fantasma), m -> {
            Rango eventos = rango(h, "Animador", "", Panel.EVENTOS), vigilante = rango(h, "Vigilante", "", Panel.VANISH);
            d.asignar(animador.getUUID(), eventos.id());
            d.asignar(fantasma.getUUID(), vigilante.id());
            comprobar(Vanish.poner(fantasma, true), "no entra en vanish");

            comprobar(Panel.secciones(animador).equals(List.of(Panel.EVENTOS)), "el rango no da la sección de eventos: " + Panel.secciones(animador));
            comprobar(!PanelRed.despachar(curioso, Panel.EVENTOS, "lanzar", lanzarPinata(victima)) && !Pinata.EVENTO.enMarcha(), "cualquiera lanza una piñata");
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(fantasma)) && !Pinata.EVENTO.enMarcha(), "convierte en piñata a alguien en vanish");
            comprobar("evento.nova3.pinata.no_esta".equals(motivo(m, animador)), "el motivo que llega es " + motivo(m, animador));
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", lanzarPinata(fantasma)), "un op convierte en piñata a alguien en vanish");
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(ausente)) && !Pinata.EVENTO.enMarcha(), "convierte en piñata a alguien que no está");
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", buf(b -> b.writeUtf("no_existe"))), "lanza un evento que no existe");
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", buf(b -> b.writeUtf(Pinata.ID))), "lanza una piñata sin decir a quién");
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "parar", parar(Pinata.ID)), "para una piñata que no hay");

            comprobar(PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(victima)), "con la sección no puede lanzar la piñata");
            comprobar("".equals(motivo(m, animador)), "al lanzarla bien llega un motivo: " + motivo(m, animador));
            comprobar(Pinata.EVENTO.enMarcha() && victima.getUUID().equals(Pinata.EVENTO.objetivo()) && Pinata.EVENTO.quedan() == 60 * 20, "la piñata no está en marcha un minuto");
            comprobar(victima.hasEffect(MobEffects.GLOWING), "la piñata no brilla");
            // solo una a la vez
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", lanzarPinata(curioso)) && victima.getUUID().equals(Pinata.EVENTO.objetivo()), "deja lanzar dos piñatas");
            comprobar("evento.nova3.pinata.ya_hay".equals(motivo(m, op)), "el motivo que llega es " + motivo(m, op));

            // lo que ve el panel
            FriendlyByteBuf estado = buf(Eventos::escribirEstado);
            int cuantos = estado.readVarInt();
            boolean vista = false;
            for (int i = 0; i < cuantos; i++) {
                String id = estado.readUtf();
                boolean activo = estado.readBoolean();
                FriendlyByteBuf suyo = new FriendlyByteBuf(Unpooled.wrappedBuffer(estado.readByteArray()));
                if (!id.equals(Pinata.ID)) continue;
                vista = true;
                comprobar(activo && suyo.readBoolean() && suyo.readVarInt() == 60 && suyo.readVarInt() == 80 && suyo.readVarInt() == 0, "el estado de la piñata no cuadra");
                comprobar(suyo.readUUID().equals(victima.getUUID()) && suyo.readUtf().equals("victima") && suyo.readVarInt() == 1200 && suyo.readVarInt() == 0,
                        "el estado no dice quién es la piñata");
            }
            comprobar(vista && cuantos >= 3, "en el estado no salen los eventos: " + cuantos);

            // se para desde el panel, y deja de brillar
            comprobar(!PanelRed.despachar(curioso, Panel.EVENTOS, "parar", parar(Pinata.ID)) && Pinata.EVENTO.enMarcha(), "cualquiera para la piñata");
            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "parar", parar(Pinata.ID)) && !Pinata.EVENTO.enMarcha(), "no se puede parar");
            comprobar(!victima.hasEffect(MobEffects.GLOWING), "sigue brillando después de parar");

            // con el evento apagado en la configuración no se lanza
            Config.SERVIDOR.fijar("eventos.pinata.activo", "false");
            try {
                comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", lanzarPinata(victima)) && !Pinata.EVENTO.enMarcha(), "se lanza un evento apagado");
            } finally {
                Config.SERVIDOR.fijar("eventos.pinata.activo", "true");
            }
        });
        h.succeed();
    }

    /** Los golpes de otro jugador: sueltan chuches con tope y no hacen daño. Lo demás (una caída, pegarse a sí misma) le duele como siempre. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataGolpesYTopes(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pinata2"), victima = jugador(h, "victima2"), pegon = jugador(h, "pegon"), otro = jugador(h, "otro_p2");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, victima, pegon, otro), m -> {
            DamageSource golpe = h.getLevel().damageSources().playerAttack(pegon), caida = h.getLevel().damageSources().fall(),
                    propio = h.getLevel().damageSources().playerAttack(victima);
            DamageSource vacio = new DamageSource(h.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, new ResourceLocation("out_of_world"))));
            comprobar(Pinata.EVENTO.permitirDano(victima, golpe), "sin piñata se cancela el daño");

            Config.SERVIDOR.fijar("eventos.pinata.chuches_por_segundo", "2");
            // la espera entre piñatas tiene su propia prueba
            Config.SERVIDOR.fijar("eventos.pinata.espera", "0");
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza");
            comprobar(Pinata.EVENTO.permitirDano(otro, golpe), "se cancela el daño a quien no es la piñata");
            int antes = chuchesCerca(h);
            comprobar(!Pinata.EVENTO.permitirDano(victima, golpe), "el golpe le hace daño a la piñata");
            comprobar(Pinata.EVENTO.soltadas() == 1 && chuchesCerca(h) == antes + 1, "un golpe no suelta una chuche: " + Pinata.EVENTO.soltadas());
            comprobar(Pinata.EVENTO.permitirDano(victima, caida) && Pinata.EVENTO.permitirDano(victima, propio) && Pinata.EVENTO.soltadas() == 1,
                    "una caída o pegarse a sí misma no le hace daño, o suelta chuches");
            comprobar(Pinata.EVENTO.permitirDano(victima, vacio), "ni el vacío puede con la piñata");
            // la piñata no puede pegar a otros jugadores; los demás, entre ellos, sí
            comprobar(!Pinata.EVENTO.permitirDano(otro, propio) && Pinata.EVENTO.permitirDano(otro, golpe) && Pinata.EVENTO.soltadas() == 1,
                    "la piñata puede hacer daño a otro jugador, o los demás ya no pueden pegarse");
            // tope por segundo: dos
            for (int i = 0; i < 10; i++) Pinata.EVENTO.permitirDano(victima, golpe);
            comprobar(Pinata.EVENTO.soltadas() == 2, "con tope de 2 por segundo ha soltado " + Pinata.EVENTO.soltadas());
            for (int i = 0; i < 20; i++) Pinata.EVENTO.tic(s);
            for (int i = 0; i < 10; i++) Pinata.EVENTO.permitirDano(victima, golpe);
            comprobar(Pinata.EVENTO.soltadas() == 4, "al segundo siguiente lleva " + Pinata.EVENTO.soltadas());
            comprobar(Pinata.EVENTO.parar(op), "no se para");

            // tope total: al llegar, se vacía y se acaba
            Config.SERVIDOR.fijar("eventos.pinata.chuches_por_segundo", "20");
            Config.SERVIDOR.fijar("eventos.pinata.chuches_total", "5");
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza otra vez");
            for (int i = 0; i < 12; i++) Pinata.EVENTO.permitirDano(victima, golpe);
            comprobar(Pinata.EVENTO.soltadas() == 5 && !Pinata.EVENTO.enMarcha(), "con tope de 5 ha soltado " + Pinata.EVENTO.soltadas());
            comprobar(Pinata.EVENTO.permitirDano(victima, golpe), "acabada la piñata sigue sin recibir daño");

            // las chuches salen de la lista de la configuración
            Config.SERVIDOR.fijar("eventos.pinata.chuches", "minecraft:cookie");
            Config.SERVIDOR.fijar("eventos.pinata.chuches_total", "80");
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(1, 2, 1))).inflate(8.0D))) e.discard();
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza la tercera");
            for (int i = 0; i < 6; i++) Pinata.EVENTO.permitirDano(victima, golpe);
            for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(new BlockPos(1, 2, 1))).inflate(8.0D)))
                comprobar(e.isRemoved() || e.getItem().is(Items.COOKIE), "suelta algo que no está en la lista: " + e.getItem());
        });
        h.succeed();
    }

    /** La piñata se acaba sola: por tiempo, si el jugador se va o si entra en vanish. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataSeAcabaSola(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pinata3"), victima = jugador(h, "victima3");
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        montar(h, Set.of(op), List.of(op, victima), m -> {
            Config.SERVIDOR.fijar("eventos.pinata.segundos", "10");
            Config.SERVIDOR.fijar("eventos.pinata.espera", "0");
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza");
            for (int i = 0; i < 199; i++) Pinata.EVENTO.tic(s);
            comprobar(Pinata.EVENTO.enMarcha() && victima.hasEffect(MobEffects.GLOWING), "se acaba antes de tiempo");
            Pinata.EVENTO.tic(s);
            comprobar(!Pinata.EVENTO.enMarcha() && !victima.hasEffect(MobEffects.GLOWING), "no se acaba a los 10 segundos");

            // se va del servidor
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza otra vez");
            m.conectados.remove(victima.getUUID());
            Pinata.EVENTO.tic(s);
            comprobar(!Pinata.EVENTO.enMarcha(), "sigue en marcha sin el jugador");
            m.conectados.put(victima.getUUID(), victima);

            // entra en vanish siendo piñata
            Rango r = rango(h, "Vigilante", "", Panel.VANISH);
            d.asignar(victima.getUUID(), r.id());
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza la tercera");
            comprobar(Vanish.poner(victima, true), "no entra en vanish");
            Pinata.EVENTO.tic(s);
            comprobar(!Pinata.EVENTO.enMarcha(), "sigue siendo piñata en vanish");
        });
        h.succeed();
    }

    /** La lista de chuches de la configuración: lo que no vale se salta, y si no queda nada, la de siempre. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataListaDeChuches(GameTestHelper h) {
        List<Pinata.Chuche> l = Pinata.leerChuches(" minecraft:cookie*3 , minecraft:cake, noexiste:nada*2, minecraft:apple*0, minecraft:melon_slice*101, minecraft:air ,, mal id*2");
        comprobar(l.equals(List.of(new Pinata.Chuche(Items.COOKIE, 3), new Pinata.Chuche(Items.CAKE, 1))), "la lista leída es " + l);
        comprobar(!Pinata.leerChuches("").isEmpty() && Pinata.leerChuches("nada que valga").equals(Pinata.leerChuches(Pinata.CHUCHES_BASE)), "sin nada válido no usa la de siempre");
        comprobar(Pinata.leerChuches(Pinata.CHUCHES_BASE).size() == 7, "la lista de siempre no se lee entera");
        comprobar(Config.SERVIDOR.texto("eventos.pinata.chuches").equals(Pinata.CHUCHES_BASE), "la configuración no trae la lista");
        comprobar(Config.SERVIDOR.fijar("eventos.pinata.chuches", "minecraft:cookie") && Config.SERVIDOR.texto("eventos.pinata.chuches").equals("minecraft:cookie"),
                "no se puede cambiar una opción de texto");
        comprobar(!Config.SERVIDOR.fijar("eventos.pinata.chuches", "x".repeat(Config.MAX_TEXTO + 1)), "admite un texto larguísimo");
        Config.SERVIDOR.fijar("eventos.pinata.chuches", Pinata.CHUCHES_BASE);
        h.succeed();
    }

    /** «Aviso a todos»: texto corto y validado, a todos los conectados, y sin ráfagas. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void avisoATodos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_aviso"), publico = jugador(h, "publico"), curioso = jugador(h, "curioso_a");
        montar(h, Set.of(op), List.of(op, publico, curioso), m -> {
            for (String malo : new String[]{"", "   ", "ㅤ", "con§color", "con\nsalto", "x".repeat(Aviso.MAX_TEXTO + 1)}) {
                comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                    b.writeUtf(Aviso.ID);
                    b.writeUtf(malo);
                })), "manda el aviso «" + malo + "»");
            }
            comprobar(m.paquetes.isEmpty(), "un aviso que no vale manda algo");
            comprobar(!PanelRed.despachar(curioso, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(Aviso.ID);
                b.writeUtf("Hola");
            })) && m.paquetes.isEmpty(), "cualquiera manda avisos");

            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(Aviso.ID);
                b.writeUtf("  Evento en la plaza  ");
            })), "el op no puede mandar un aviso");
            // largo: va de subtítulo, bajo un título fijo; a los tres conectados
            comprobar(m.titulos().size() == 3 && !m.titulos().get(0).contains("Evento en la plaza"), "los títulos que salen son " + m.titulos());
            boolean debajo = false;
            for (Packet<?> p : m.paquetes)
                if (p instanceof net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket sub) debajo |= sub.getText().getString().equals("Evento en la plaza");
            comprobar(debajo, "el texto largo no sale de subtítulo");
            // seguido, no
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(Aviso.ID);
                b.writeUtf("Otro");
            })) && "evento.nova3.aviso.espera".equals(motivo(m, op)), "deja mandar avisos en ráfaga");

            // corto: va de título
            Eventos.porId(Aviso.ID).alCerrar(h.getLevel().getServer());
            m.paquetes.clear();
            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(Aviso.ID);
                b.writeUtf("¡A la plaza!");
            })), "no manda un aviso corto");
            comprobar(m.titulos().size() == 3 && m.titulos().get(0).equals("¡A la plaza!"), "el aviso corto no sale de título: " + m.titulos());
        });
        h.succeed();
    }

    /** «Cuenta atrás»: segundos con tope, los últimos en grande, y se puede parar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void cuentaAtras(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_cuenta"), publico = jugador(h, "publico_c"), curioso = jugador(h, "curioso_c");
        MinecraftServer s = h.getLevel().getServer();
        montar(h, Set.of(op), List.of(op, publico), m -> {
            for (int malo : new int[]{-5, 0, CuentaAtras.MINIMO - 1, CuentaAtras.maximo() + 1, Integer.MAX_VALUE})
                comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                    b.writeUtf(CuentaAtras.ID);
                    b.writeVarInt(malo);
                })) && !CuentaAtras.EVENTO.enMarcha(), "lanza una cuenta atrás de " + malo + " segundos");
            comprobar(!PanelRed.despachar(curioso, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(CuentaAtras.ID);
                b.writeVarInt(10);
            })) && !CuentaAtras.EVENTO.enMarcha(), "cualquiera lanza una cuenta atrás");

            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(CuentaAtras.ID);
                b.writeVarInt(3);
            })) && CuentaAtras.EVENTO.quedan() == 60, "no lanza una cuenta atrás de 3 segundos");
            for (int i = 0; i < 59; i++) CuentaAtras.EVENTO.tic(s);
            comprobar(CuentaAtras.EVENTO.enMarcha(), "se acaba antes de tiempo");
            CuentaAtras.EVENTO.tic(s);
            comprobar(!CuentaAtras.EVENTO.enMarcha(), "no se acaba a los 3 segundos");
            // a cada uno de los dos: «2», «1» y el final
            List<String> titulos = m.titulos();
            comprobar(titulos.size() == 6 && titulos.get(0).equals("2") && titulos.get(2).equals("1") && !titulos.get(4).matches("[0-9]+"), "los títulos que salen son " + titulos);

            // seguidas no: como con el aviso, hay que esperar un poco entre una y la siguiente
            comprobar(CuentaAtras.EVENTO.lanzar(op, buf(b -> b.writeVarInt(30))) == null && CuentaAtras.EVENTO.quedan() == 600, "acabada una, no deja lanzar otra");
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", buf(b -> {
                b.writeUtf(CuentaAtras.ID);
                b.writeVarInt(5);
            })) && CuentaAtras.EVENTO.quedan() == 600 && "evento.nova3.cuenta.espera".equals(motivo(m, op)), "deja lanzar cuentas atrás en ráfaga: " + motivo(m, op));
            // pasada la espera, lanzar otra sustituye a la que había, y se puede parar
            for (int i = 0; i < CuentaAtras.ESPERA; i++) CuentaAtras.EVENTO.tic(s);
            comprobar(CuentaAtras.EVENTO.lanzar(op, buf(b -> b.writeVarInt(10))) == null && CuentaAtras.EVENTO.quedan() == 200, "lanzar otra no sustituye a la anterior");
            comprobar(!PanelRed.despachar(curioso, Panel.EVENTOS, "parar", parar(CuentaAtras.ID)) && CuentaAtras.EVENTO.enMarcha(), "cualquiera la para");
            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "parar", parar(CuentaAtras.ID)) && !CuentaAtras.EVENTO.enMarcha(), "no se puede parar");
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "parar", parar(CuentaAtras.ID)), "para lo que ya está parado");
        });
        h.succeed();
    }


    // ------------------------------------------------------------------ la revisión: la piñata no da ventaja

    /** Un jugador de mentira al que sí se le puede hacer daño (los de Fabric son invulnerables a todo). */
    private static final class Vulnerable extends FakePlayer {
        Vulnerable(ServerLevel mundo, GameProfile perfil) {
            super(mundo, perfil);
        }

        @Override
        public boolean isInvulnerableTo(DamageSource fuente) {
            return false;
        }
    }

    private static ServerPlayer vulnerable(GameTestHelper h, String nombre) {
        ServerPlayer j = new Vulnerable(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("admins2_" + nombre).getBytes()), nombre));
        Vec3 c = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(1, 2, 1)));
        j.setPos(c.x, c.y, c.z);
        // quien acaba de entrar no recibe daño durante unos segundos, y a estos jugadores nadie les hace pasar el tiempo
        try {
            java.lang.reflect.Field f = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
            f.setAccessible(true);
            f.setInt(j, 0);
        } catch (ReflectiveOperationException e) {
            throw new GameTestAssertException("no se puede preparar a un jugador que reciba daño: " + e);
        }
        j.setHealth(20.0F);
        return j;
    }

    /** Lo que el panel ve de ese evento, o null si no sale. */
    private static FriendlyByteBuf estadoDe(String evento) {
        FriendlyByteBuf estado = buf(Eventos::escribirEstado);
        int cuantos = estado.readVarInt();
        for (int i = 0; i < cuantos; i++) {
            String id = estado.readUtf();
            estado.readBoolean();
            byte[] suyo = estado.readByteArray();
            if (id.equals(evento)) return new FriendlyByteBuf(Unpooled.wrappedBuffer(suyo));
        }
        return null;
    }

    /**
     * Con daño de verdad: a la piñata solo se le anula el golpe de otro jugador (directo o con flecha), que suelta
     * una chuche; una caída, la magia o pegarse a sí misma le bajan la vida como siempre. Y mientras lo es, no puede
     * hacer daño a otros jugadores.
     */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataConDanoDeVerdad(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pinata5"), pegon = jugador(h, "pegon5"), fantasma = jugador(h, "fantasma5");
        ServerPlayer victima = vulnerable(h, "victima5"), otro = vulnerable(h, "otro5");
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        boolean pvp = s.isPvpAllowed();
        montar(h, Set.of(op), List.of(op, pegon, fantasma, victima, otro), m -> {
            try {
                s.setPvpAllowed(true);
                DamageSources f = h.getLevel().damageSources();
                // sin piñata, un golpe de jugador hace daño: estos jugadores sienten los golpes
                comprobar(victima.hurt(f.playerAttack(pegon), 2.0F) && victima.getHealth() == 18.0F, "sin piñata, un golpe no hace daño: " + victima.getHealth());
                victima.setHealth(20.0F);
                victima.invulnerableTime = 0;

                comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null, "no se lanza");
                int antes = chuchesCerca(h);
                // el golpe de otro jugador: no baja la vida y cae una chuche
                comprobar(!victima.hurt(f.playerAttack(pegon), 6.0F) && victima.getHealth() == 20.0F, "el golpe de otro jugador le hace daño a la piñata: " + victima.getHealth());
                comprobar(Pinata.EVENTO.soltadas() == 1 && chuchesCerca(h) == antes + 1, "un golpe de verdad no suelta una chuche: " + Pinata.EVENTO.soltadas());
                // con una flecha suya, igual
                comprobar(!victima.hurt(f.arrow(new Arrow(h.getLevel(), pegon), pegon), 6.0F) && victima.getHealth() == 20.0F && Pinata.EVENTO.soltadas() == 2,
                        "la flecha de otro jugador le hace daño o no suelta chuche: " + victima.getHealth() + ", " + Pinata.EVENTO.soltadas());
                // y aunque el servidor tenga el PvP apagado: la piñata es para pegarle
                s.setPvpAllowed(false);
                comprobar(!victima.hurt(f.playerAttack(pegon), 6.0F) && Pinata.EVENTO.soltadas() == 3, "con el PvP apagado la piñata no suelta chuches: " + Pinata.EVENTO.soltadas());
                s.setPvpAllowed(true);

                // el resto de daños, como siempre: una caída, la magia, pegarse a sí misma
                victima.invulnerableTime = 0;
                comprobar(victima.hurt(f.fall(), 4.0F) && victima.getHealth() == 16.0F, "una caída no le hace daño a la piñata: " + victima.getHealth());
                victima.invulnerableTime = 0;
                comprobar(victima.hurt(f.magic(), 3.0F) && victima.getHealth() == 13.0F, "la magia no le hace daño a la piñata: " + victima.getHealth());
                victima.invulnerableTime = 0;
                comprobar(victima.hurt(f.playerAttack(victima), 2.0F) && victima.getHealth() == 11.0F && Pinata.EVENTO.soltadas() == 3,
                        "pegarse a sí misma no le hace daño, o suelta chuches: " + victima.getHealth());

                // los golpes de alguien en vanish no sueltan nada (delatarían dónde está) ni hacen daño
                Rango vigilante = rango(h, "Vigilante", "", Panel.VANISH);
                d.asignar(fantasma.getUUID(), vigilante.id());
                comprobar(Vanish.poner(fantasma, true), "no entra en vanish");
                int chuches = chuchesCerca(h);
                victima.invulnerableTime = 0;
                comprobar(!victima.hurt(f.playerAttack(fantasma), 6.0F) && victima.getHealth() == 11.0F && Pinata.EVENTO.soltadas() == 3 && chuchesCerca(h) == chuches,
                        "un golpe desde el vanish hace daño o suelta chuches: " + victima.getHealth() + ", " + Pinata.EVENTO.soltadas());

                // la piñata no puede hacer daño a otros jugadores, ni con flechas
                comprobar(!otro.hurt(f.playerAttack(victima), 5.0F) && otro.getHealth() == 20.0F, "la piñata le hace daño a otro jugador: " + otro.getHealth());
                comprobar(!otro.hurt(f.arrow(new Arrow(h.getLevel(), victima), victima), 5.0F) && otro.getHealth() == 20.0F, "la piñata le hace daño a otro jugador con una flecha");
                // entre los demás todo sigue igual
                comprobar(otro.hurt(f.playerAttack(pegon), 3.0F) && otro.getHealth() == 17.0F, "con una piñata en marcha los demás no pueden pegarse: " + otro.getHealth());

                // al acabar, todo vuelve a ser como siempre
                comprobar(Pinata.EVENTO.parar(op), "no se para");
                otro.invulnerableTime = 0;
                comprobar(otro.hurt(f.playerAttack(victima), 2.0F) && otro.getHealth() == 15.0F, "acabada la piñata, sigue sin poder pegar: " + otro.getHealth());
                victima.invulnerableTime = 0;
                comprobar(victima.hurt(f.playerAttack(pegon), 2.0F) && victima.getHealth() == 9.0F, "acabada la piñata, sigue sin recibir golpes: " + victima.getHealth());
            } finally {
                s.setPvpAllowed(pvp);
            }
        });
        h.succeed();
    }

    /** Entre piñata y piñata hay una espera (que el panel ve), nadie que no sea op se elige a sí mismo, y no se quita un brillo que ya tenía. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void pinataEsperaQuienYBrillo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_pinata6"), animador = jugador(h, "animador6"), victima = jugador(h, "victima6");
        MinecraftServer s = h.getLevel().getServer();
        DatosAdmin d = DatosAdmin.de(s);
        montar(h, Set.of(op), List.of(op, animador, victima), m -> {
            Rango eventos = rango(h, "Animador", "", Panel.EVENTOS);
            d.asignar(animador.getUUID(), eventos.id());
            comprobar(Config.SERVIDOR.entero("eventos.pinata.espera") == 120, "la espera entre piñatas no es de 120 s por defecto");

            // quien no es op no puede elegirse a sí mismo; un op, sí
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(animador)) && !Pinata.EVENTO.enMarcha(), "alguien que no es op se convierte a sí mismo en piñata");
            comprobar("evento.nova3.pinata.tu_no".equals(motivo(m, animador)), "el motivo que llega es " + motivo(m, animador));
            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "lanzar", lanzarPinata(op)) && op.getUUID().equals(Pinata.EVENTO.objetivo()), "un op no puede elegirse a sí mismo");
            comprobar(Pinata.EVENTO.espera() == 0, "hay espera con una piñata en marcha");
            comprobar(PanelRed.despachar(op, Panel.EVENTOS, "parar", parar(Pinata.ID)), "no se para");

            // desde que acaba, hay que esperar: ni el op lanza otra, y el panel sabe cuánto falta
            comprobar(Pinata.EVENTO.espera() == 120 * 20, "al acabar una piñata no empieza la espera: " + Pinata.EVENTO.espera());
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(victima)) && !Pinata.EVENTO.enMarcha(), "se lanza otra piñata sin esperar");
            comprobar("evento.nova3.pinata.espera".equals(motivo(m, animador)), "el motivo que llega es " + motivo(m, animador));
            comprobar(!PanelRed.despachar(op, Panel.EVENTOS, "lanzar", lanzarPinata(victima)) && !Pinata.EVENTO.enMarcha(), "un op se salta la espera");
            FriendlyByteBuf estado = estadoDe(Pinata.ID);
            comprobar(estado != null && !estado.readBoolean() && estado.readVarInt() == 60 && estado.readVarInt() == 80 && estado.readVarInt() == 120 * 20,
                    "el panel no ve cuánto falta para la siguiente piñata");
            int firma = Pinata.EVENTO.firma();
            for (int i = 0; i < 120 * 20 - 1; i++) Pinata.EVENTO.tic(s);
            comprobar(Pinata.EVENTO.espera() == 1 && Pinata.EVENTO.firma() != firma, "la espera no baja con el tiempo, o el panel no se entera: " + Pinata.EVENTO.espera());
            comprobar(!PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(victima)), "se lanza un tic antes de tiempo");
            Pinata.EVENTO.tic(s);
            comprobar(Pinata.EVENTO.espera() == 0 && PanelRed.despachar(animador, Panel.EVENTOS, "lanzar", lanzarPinata(victima)) && Pinata.EVENTO.enMarcha(),
                    "pasada la espera no se puede lanzar otra");

            // la espera se cambia en la configuración; con 0 no hay
            Config.SERVIDOR.fijar("eventos.pinata.espera", "0");
            comprobar(Pinata.EVENTO.parar(op) && Pinata.EVENTO.espera() == 0, "con la espera a 0 hay espera");

            // si ya brillaba por otra cosa, al acabar sigue brillando
            victima.addEffect(new MobEffectInstance(MobEffects.GLOWING, 6000, 0));
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null && Pinata.EVENTO.parar(op), "no se lanza o no se para");
            comprobar(victima.hasEffect(MobEffects.GLOWING), "al acabar la piñata se le quita un brillo que ya tenía");
            victima.removeAllEffects();
            // y si el brillo era de la piñata, se le quita
            comprobar(Pinata.EVENTO.lanzar(op, victima.getUUID()) == null && victima.hasEffect(MobEffects.GLOWING), "la piñata no brilla");
            comprobar(Pinata.EVENTO.parar(op) && !victima.hasEffect(MobEffects.GLOWING), "al acabar la piñata sigue brillando");
        });
        h.succeed();
    }

    // ------------------------------------------------------------------ la revisión: el creativo mira los datos y lo que se usa

    private static ItemStack pila(Item objeto, String datos) {
        ItemStack p = new ItemStack(objeto);
        try {
            p.setTag(TagParser.parseTag(datos));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new GameTestAssertException("datos de prueba mal escritos: " + datos);
        }
        return p;
    }

    /** Para quien tiene límite, un objeto de su lista solo pasa si sus datos son inocuos: lista blanca de claves. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoMiraLosDatos(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo8"), obrero = jugador(h, "obrero8");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        LimiteCreativo l = limite(Set.of(), "minecraft:stone", "minecraft:chest", "minecraft:shulker_box", "minecraft:potion", "minecraft:splash_potion",
                "minecraft:tipped_arrow", "minecraft:enchanted_book", "minecraft:diamond_sword", "minecraft:firework_rocket", "minecraft:goat_horn",
                "minecraft:painting", "minecraft:white_banner", "minecraft:suspicious_stew", "minecraft:light", "minecraft:pig_spawn_egg", "minecraft:beehive",
                "minecraft:player_head", "minecraft:spawner", "minecraft:armor_stand", "minecraft:item_frame");
        // lo normal del creativo (lo que traen sus pestañas, lo que queda al usar o renombrar algo) sigue pasando
        Object[][] pasan = {
                {Items.STONE, "{}"},
                {Items.DIAMOND_SWORD, "{Damage:5}"},
                {Items.STONE, "{display:{Name:'{\"text\":\"Piedra de Ana\"}',Lore:['\"una\"','\"dos\"']}}"},
                {Items.DIAMOND_SWORD, "{RepairCost:1,display:{Name:'{\"text\":\"Filo\"}'}}"},
                {Items.POTION, "{Potion:'minecraft:healing'}"},
                {Items.SPLASH_POTION, "{Potion:'minecraft:strong_harming'}"},
                {Items.TIPPED_ARROW, "{Potion:'minecraft:poison'}"},
                {Items.ENCHANTED_BOOK, "{StoredEnchantments:[{id:'minecraft:sharpness',lvl:5s}]}"},
                {Items.ENCHANTED_BOOK, "{StoredEnchantments:[{id:'minecraft:mending',lvl:1s}]}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:5s},{id:'minecraft:unbreaking',lvl:3s}],Damage:0}"},
                {Items.FIREWORK_ROCKET, "{Fireworks:{Flight:3b}}"},
                {Items.GOAT_HORN, "{instrument:'minecraft:ponder_goat_horn'}"},
                {Items.PAINTING, "{EntityTag:{variant:'minecraft:kebab'}}"},
                {Items.WHITE_BANNER, "{BlockEntityTag:{Patterns:[{Pattern:'mr',Color:9},{Pattern:'bs',Color:8}]},HideFlags:32,"
                        + "display:{Name:'{\"color\":\"gold\",\"translate\":\"block.minecraft.ominous_banner\"}'}}"},
                {Items.SUSPICIOUS_STEW, "{Effects:[{EffectId:15,EffectDuration:160}]}"},
                {Items.LIGHT, "{BlockStateTag:{level:'7'}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{id:'minecraft:shulker_box',Items:[{Slot:0b,id:'minecraft:stone',Count:64b},"
                        + "{Slot:1b,id:'minecraft:potion',Count:1b,tag:{Potion:'minecraft:swiftness'}}]}}"},
        };
        // lo que da ventaja o no se sabe qué es, nunca
        Object[][] noPasan = {
                {Items.CHEST, "{BlockEntityTag:{LootTable:'minecraft:chests/end_city_treasure'}}"},
                {Items.CHEST, "{BlockEntityTag:{LootTable:'minecraft:chests/end_city_treasure',LootTableSeed:1L}}"},
                {Items.CHEST, "{BlockEntityTag:{Items:[],Lock:'llave'}}"},
                {Items.DIAMOND_SWORD, "{AttributeModifiers:[{AttributeName:'generic.attack_damage',Name:'x',Amount:1000d,Operation:0,UUID:[I;1,2,3,4],Slot:'mainhand'}]}"},
                {Items.PIG_SPAWN_EGG, "{EntityTag:{id:'minecraft:wither'}}"},
                {Items.ARMOR_STAND, "{EntityTag:{Invisible:1b}}"},
                {Items.ITEM_FRAME, "{EntityTag:{Invisible:1b}}"},
                {Items.PAINTING, "{EntityTag:{variant:'minecraft:kebab',Invulnerable:1b}}"},
                {Items.PAINTING, "{EntityTag:{variant:'otromod:no_existe'}}"},
                {Items.POTION, "{CustomPotionEffects:[{Id:6,Amplifier:120b,Duration:10}]}"},
                {Items.POTION, "{Potion:'minecraft:healing',CustomPotionEffects:[{Id:6,Amplifier:120b,Duration:10}]}"},
                {Items.POTION, "{Potion:'otromod:inventada'}"},
                {Items.POTION, "{Potion:'minecraft:healing',CustomPotionColor:255}"},
                {Items.BEEHIVE, "{BlockEntityTag:{Bees:[{MinOccupationTicks:0,TicksInHive:0,EntityData:{id:'minecraft:wither'}}]}}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:6s}]}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:255s}]}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:0s}]}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'otromod:inventado',lvl:1s}]}"},
                {Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:1s,otra:1}]}"},
                {Items.ENCHANTED_BOOK, "{StoredEnchantments:[{id:'minecraft:mending',lvl:2s}]}"},
                {Items.DIAMOND_SWORD, "{Unbreakable:1b}"},
                {Items.STONE, "{truco:1}"},
                {Items.STONE, "{CanPlaceOn:['minecraft:bedrock']}"},
                {Items.FIREWORK_ROCKET, "{Fireworks:{Flight:3b,Explosions:[{Type:1b,Colors:[I;255]}]}}"},
                {Items.FIREWORK_ROCKET, "{Fireworks:{Flight:100b}}"},
                {Items.SPAWNER, "{BlockEntityTag:{SpawnData:{entity:{id:'minecraft:wither'}}}}"},
                {Items.PLAYER_HEAD, "{SkullOwner:'Notch'}"},
                {Items.GOAT_HORN, "{instrument:'otromod:inventado'}"},
                {Items.STONE, "{instrument:'minecraft:ponder_goat_horn'}"},
                {Items.SUSPICIOUS_STEW, "{Effects:[{EffectId:7,EffectDuration:100000}]}"},
                {Items.LIGHT, "{BlockStateTag:{level:'7',waterlogged:'true'}}"},
                {Items.STONE, "{BlockStateTag:{level:'7'}}"},
                {Items.STONE, "{display:{Name:'" + "x".repeat(5000) + "'}}"},
                {Items.STONE, "{display:{Name:'\"a\"',otra:1}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{Items:[{Slot:0b,id:'minecraft:diamond_block',Count:64b}]}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{Items:[{Slot:0b,id:'minecraft:potion',Count:1b,tag:{CustomPotionEffects:[{Id:6,Amplifier:120b,Duration:10}]}}]}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{Items:[{Slot:0b,id:'minecraft:stone',Count:64b,otra:1}]}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{Items:[{Slot:0b,id:'minecraft:stone',Count:100b}]}}"},
                {Items.SHULKER_BOX, "{BlockEntityTag:{Items:[{Slot:0b,id:'minecraft:chest',Count:1b,tag:{BlockEntityTag:{LootTable:'minecraft:chests/end_city_treasure'}}}]}}"},
        };
        for (Object[] caso : pasan)
            comprobar(Creativo.permitido(l, pila((Item) caso[0], (String) caso[1])), "no deja algo normal del creativo: " + caso[0] + caso[1]);
        for (Object[] caso : noPasan) {
            String datos = (String) caso[1];
            comprobar(!Creativo.permitido(l, pila((Item) caso[0], datos)), "deja pasar: " + caso[0] + (datos.length() > 200 ? datos.substring(0, 200) + "…" : datos));
        }
        // sin estar en la lista no pasa ni lo más inocente
        comprobar(!Creativo.permitido(l, pila(Items.LINGERING_POTION, "{Potion:'minecraft:healing'}")), "deja una variante de algo que no está en la lista");

        // y es lo que decide de verdad cuando un cliente en creativo dice que coge algo
        montar(h, Set.of(op), List.of(op, obrero), m -> {
            Rango r = rango(h, "Constructor", "[C]");
            d.limitar(r.id(), l);
            d.asignar(obrero.getUUID(), r.id());
            d.asignar(op.getUUID(), r.id());
            obrero.setGameMode(GameType.CREATIVE);
            op.setGameMode(GameType.CREATIVE);
            ItemStack botin = pila(Items.CHEST, "{BlockEntityTag:{LootTable:'minecraft:chests/end_city_treasure'}}");
            comprobar(Creativo.dejarPoner(obrero, 36, pila(Items.POTION, "{Potion:'minecraft:healing'}")), "no deja coger una poción del creativo");
            comprobar(!Creativo.dejarPoner(obrero, 36, botin), "deja coger un cofre con el botín de una ciudad del End");
            comprobar(!Creativo.dejarPoner(obrero, -1, pila(Items.DIAMOND_SWORD, "{Enchantments:[{id:'minecraft:sharpness',lvl:255s}]}")), "deja tirar una espada con filo 255");
            comprobar(Creativo.dejarPoner(op, 36, botin), "mira los datos de lo que coge un op");
        });
        h.succeed();
    }

    /** Con límite, en creativo no se usa ni se coloca lo que no está en la lista: se colocaría sin gastarse. Y el cliente vuelve a ver lo que hay. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoNoUsaLoQueNoPuedeCoger(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo7"), obrero = jugador(h, "obrero7");
        ServerLevel l = h.getLevel();
        DatosAdmin d = DatosAdmin.de(l.getServer());
        h.setBlock(new BlockPos(4, 1, 4), Blocks.STONE);
        BlockPos suelo = h.absolutePos(new BlockPos(4, 1, 4)), encima = suelo.above();
        BlockHitResult golpe = new BlockHitResult(Vec3.atCenterOf(suelo).add(0.0D, 0.5D, 0.0D), Direction.UP, suelo, false);
        BiConsumer<ServerPlayer, Packet<?>> salida = Creativo.salida;
        BiConsumer<ServerPlayer, String> aviso = Creativo.aviso;
        List<Packet<?>> paquetes = new ArrayList<>();
        List<String> avisos = new ArrayList<>();
        montar(h, Set.of(op), List.of(op, obrero), m -> {
            Creativo.salida = (j, p) -> paquetes.add(p);
            Creativo.aviso = (j, clave) -> avisos.add(clave);
            try {
                Rango r = rango(h, "Constructor", "[C]");
                d.limitar(r.id(), limite(Set.of(), "minecraft:stone", "minecraft:chest"));
                d.asignar(obrero.getUUID(), r.id());
                d.asignar(op.getUUID(), r.id());

                // en supervivencia, su bloque de esmeralda se coloca y se gasta, como siempre
                obrero.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD_BLOCK, 2));
                InteractionResult res = obrero.gameMode.useItemOn(obrero, l, obrero.getMainHandItem(), InteractionHand.MAIN_HAND, golpe);
                comprobar(res.consumesAction() && l.getBlockState(encima).is(Blocks.EMERALD_BLOCK) && obrero.getMainHandItem().getCount() == 1,
                        "en supervivencia no puede colocar su bloque: " + res);
                comprobar(Creativo.dejarUsar(obrero, InteractionHand.MAIN_HAND, suelo, Direction.UP) && avisos.isEmpty(), "se mete en lo que hace en supervivencia");
                l.setBlockAndUpdate(encima, Blocks.AIR.defaultBlockState());

                // en creativo no: se colocaría sin gastarse, las veces que quisiera
                obrero.setGameMode(GameType.CREATIVE);
                res = obrero.gameMode.useItemOn(obrero, l, obrero.getMainHandItem(), InteractionHand.MAIN_HAND, golpe);
                comprobar(!res.consumesAction() && l.getBlockState(encima).isAir() && obrero.getMainHandItem().getCount() == 1,
                        "en creativo coloca sin gastar un bloque que no está en su lista: " + res);
                comprobar(avisos.equals(List.of("panel.nova3.creativo.no_usar")), "no le dice por qué no puede: " + avisos);
                boolean vuelve = false;
                for (Packet<?> p : paquetes) vuelve |= p instanceof ClientboundBlockUpdatePacket b && b.getPos().equals(encima);
                comprobar(vuelve, "no le devuelve a su cliente el bloque que hay de verdad (se le quedaría uno fantasma)");
                // usarlo al aire, tampoco
                obrero.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EGG, 5));
                comprobar(!Creativo.dejarUsar(obrero, InteractionHand.MAIN_HAND, null, null), "deja usar al aire lo que no está en su lista");
                res = obrero.gameMode.useItem(obrero, l, obrero.getMainHandItem(), InteractionHand.MAIN_HAND);
                comprobar(!res.consumesAction() && obrero.getMainHandItem().getCount() == 5, "en creativo lanza huevos que no están en su lista: " + res);
                // cada mano cuenta por lo que lleva
                obrero.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                obrero.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND_BLOCK));
                comprobar(Creativo.dejarUsar(obrero, InteractionHand.MAIN_HAND, suelo, Direction.UP) && !Creativo.dejarUsar(obrero, InteractionHand.OFF_HAND, suelo, Direction.UP),
                        "no mira lo que lleva en cada mano");
                obrero.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);

                // lo de su lista sí se coloca
                obrero.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE));
                res = obrero.gameMode.useItemOn(obrero, l, obrero.getMainHandItem(), InteractionHand.MAIN_HAND, golpe);
                comprobar(res.consumesAction() && l.getBlockState(encima).is(Blocks.STONE), "en creativo no coloca lo que su rango permite: " + res);
                l.setBlockAndUpdate(encima, Blocks.AIR.defaultBlockState());
                // pero algo de su lista con datos que no pasan, no
                obrero.setItemInHand(InteractionHand.MAIN_HAND, pila(Items.CHEST, "{BlockEntityTag:{LootTable:'minecraft:chests/end_city_treasure'}}"));
                res = obrero.gameMode.useItemOn(obrero, l, obrero.getMainHandItem(), InteractionHand.MAIN_HAND, golpe);
                comprobar(!res.consumesAction() && l.getBlockState(encima).isAir(), "coloca un cofre con el botín de una ciudad del End");

                // el op no tiene límite
                op.setGameMode(GameType.CREATIVE);
                op.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD_BLOCK));
                comprobar(Creativo.dejarUsar(op, InteractionHand.MAIN_HAND, suelo, Direction.UP), "limita lo que usa un op");

                // copiar con Ctrl + clic central lo que hay dentro de un cofre del mundo: no, y con su propio mensaje
                avisos.clear();
                obrero.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                comprobar(!Creativo.dejarPoner(obrero, 36, pila(Items.CHEST, "{BlockEntityTag:{x:0,y:64,z:0}}")), "deja copiar el contenido de un cofre del mundo");
                comprobar(avisos.equals(List.of("panel.nova3.creativo.no_copiar")), "al copiar un cofre con Ctrl no le dice lo que pasa: " + avisos);
                comprobar(!Creativo.dejarPoner(obrero, 36, new ItemStack(Items.DIAMOND_BLOCK)) && avisos.contains("panel.nova3.creativo.no_permitido"),
                        "lo que no está en su lista ya no tiene el mensaje de siempre: " + avisos);
            } finally {
                Creativo.salida = salida;
                Creativo.aviso = aviso;
                l.setBlockAndUpdate(encima, Blocks.AIR.defaultBlockState());
            }
        });
        h.succeed();
    }

    /** Lo que el panel contestó la última vez que se guardó el creativo de ese rango: "" si se guardó, el motivo si no, o null si no contestó. */
    private static String respuestaCreativo(Mundillo m, ServerPlayer aQuien, String rango) {
        Envio e = m.ultimo(aQuien, Panel.RANGOS, "creativo_guardado");
        if (e == null) return null;
        FriendlyByteBuf copia = new FriendlyByteBuf(e.datos().copy());
        String suyo = copia.readUtf();
        return suyo.equals(rango) ? copia.readUtf() : "es de otro rango: " + suyo;
    }

    /** Al guardar el límite del creativo el servidor contesta siempre: que sí, o por qué no (también si el paquete es enorme o trae demasiados objetos). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void creativoSiempreContesta(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_creativo9"), curioso = jugador(h, "curioso9");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        montar(h, Set.of(op), List.of(op, curioso), m -> {
            Rango r = rango(h, "Constructor", "[C]");
            long[] bits = Creativo.bits(List.of(Items.STONE));
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> {
                b.writeUtf(r.id());
                b.writeBoolean(true);
                b.writeCollection(List.of("minecraft:building_blocks"), FriendlyByteBuf::writeUtf);
                b.writeLongArray(bits);
            })) && "".equals(respuestaCreativo(m, op, r.id())), "al guardar bien no contesta que se ha guardado: " + respuestaCreativo(m, op, r.id()));
            LimiteCreativo guardado = d.rango(r.id()).creativo();
            comprobar(guardado != null, "no se ha guardado");

            // una pestaña con un nombre que no vale
            m.envios.clear();
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> {
                b.writeUtf(r.id());
                b.writeBoolean(true);
                b.writeCollection(List.of("mal id"), FriendlyByteBuf::writeUtf);
                b.writeLongArray(bits);
            })) && "panel.nova3.creativo.error.pestanas".equals(respuestaCreativo(m, op, r.id())), "con una pestaña rara contesta: " + respuestaCreativo(m, op, r.id()));
            // demasiados objetos
            long[] muchos = new long[200];
            java.util.Arrays.fill(muchos, -1L);
            m.envios.clear();
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> {
                b.writeUtf(r.id());
                b.writeBoolean(true);
                b.writeCollection(List.<String>of(), FriendlyByteBuf::writeUtf);
                b.writeLongArray(muchos);
            })) && "panel.nova3.creativo.error.objetos".equals(respuestaCreativo(m, op, r.id())), "con demasiados objetos contesta: " + respuestaCreativo(m, op, r.id()));
            // un rango que no existe
            m.envios.clear();
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> {
                b.writeUtf("no_existe");
                b.writeBoolean(false);
            })) && "panel.nova3.creativo.error.rango".equals(respuestaCreativo(m, op, "no_existe")), "con un rango que no existe contesta: " + respuestaCreativo(m, op, "no_existe"));
            // datos cortados
            m.envios.clear();
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> b.writeUtf(r.id())))
                    && "panel.nova3.creativo.error.datos".equals(respuestaCreativo(m, op, r.id())), "con datos cortados contesta: " + respuestaCreativo(m, op, r.id()));
            // un paquete demasiado grande: no se llega ni a leer, pero se contesta
            m.envios.clear();
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "creativo", buf(b -> b.writeBytes(new byte[PanelRed.MAX_BYTES + 1])))
                    && "panel.nova3.creativo.error.grande".equals(respuestaCreativo(m, op, "")), "con un paquete enorme contesta: " + respuestaCreativo(m, op, ""));
            // a quien no puede tocar los rangos no se le contesta nada
            m.envios.clear();
            comprobar(!PanelRed.despachar(curioso, Panel.RANGOS, "creativo", buf(b -> b.writeBytes(new byte[PanelRed.MAX_BYTES + 1])))
                    && !PanelRed.despachar(curioso, Panel.RANGOS, "creativo", buf(b -> b.writeUtf(r.id()))) && m.envios.isEmpty(), "contesta a quien no puede usar la sección");
            comprobar(guardado.equals(d.rango(r.id()).creativo()), "un guardado que no vale cambia el límite que había");
        });
        h.succeed();
    }
}
