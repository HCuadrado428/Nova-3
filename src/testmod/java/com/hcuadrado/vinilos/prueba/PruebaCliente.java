package com.hcuadrado.vinilos.prueba;

import com.hcuadrado.vinilos.*;
import com.hcuadrado.vinilos.client.FlujoMono;
import com.hcuadrado.vinilos.client.SonidoVinilo;
import com.hcuadrado.vinilos.client.TocadiscosScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.Difficulty;
import net.minecraft.world.GameMode;
import net.minecraft.world.GameRules;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Juega solo: crea un mundo, pone un disco, escucha, saca capturas y mata creepers. */
public class PruebaCliente implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        Thread t = new Thread(this::correr, "prueba");
        t.setDaemon(true);
        t.start();
    }

    private void correr() {
        int codigo = 0;
        try {
            if ("espectador".equals(System.getProperty("vinilos.prueba"))) espectador();
            else prueba();
            System.out.println("PRUEBA OK");
        } catch (Throwable e) {
            System.out.println("PRUEBA FALLIDA");
            e.printStackTrace(System.out);
            try { foto("error"); } catch (Throwable x) { /* da igual */ }
            codigo = 1;
        }
        Runtime.getRuntime().halt(codigo);
    }

    private void prueba() throws Exception {
        esperar("menú principal", 300, () -> MinecraftClient.getInstance() != null && cliente().getOverlay() == null && cliente().currentScreen != null);
        Album mezcla = Biblioteca.buscar("prueba");
        exigir(mezcla != null && mezcla.conAudio() == 4, "el disco de prueba tiene 4 canciones con audio");

        for (Cancion c : mezcla.canciones()) {
            exigir(Math.abs(segundos(c, 0) - c.segundos()) < 0.15, "se decodifica entera: " + c.archivo());
            exigir(Math.abs(segundos(c, 1) - (c.segundos() - 1)) < 0.15, "se puede empezar por la mitad: " + c.archivo());
        }

        enCliente(() -> cliente().createIntegratedServerLoader().createAndStart("prueba",
                new LevelInfo("prueba", GameMode.SURVIVAL, false, Difficulty.EASY, true, new GameRules(), DataConfiguration.SAFE_MODE),
                new GeneratorOptions(42, false, false), WorldPresets::createDemoOptions));
        esperar("entrar al mundo", 300, () -> cliente().player != null && cliente().world != null && cliente().currentScreen == null);
        Thread.sleep(3000);

        BlockPos suelo = new BlockPos(0, 200, 0);
        BlockPos pos = suelo.add(0, 1, 0);
        enServidor(() -> {
            ServerPlayerEntity p = jugador();
            ServerWorld w = p.getServerWorld();
            w.setTimeOfDay(6000);
            w.getGameRules().get(GameRules.DO_DAYLIGHT_CYCLE).set(false, w.getServer());
            w.getGameRules().get(GameRules.DO_MOB_SPAWNING).set(false, w.getServer());
            for (BlockPos b : BlockPos.iterate(suelo.add(-6, 0, -6), suelo.add(6, 0, 6))) w.setBlockState(b, Blocks.OAK_PLANKS.getDefaultState());
            w.setBlockState(pos.add(1, 0, 0), Blocks.JUKEBOX.getDefaultState());
            w.setBlockState(pos, Vinilos.TOCADISCOS.getDefaultState().with(TocadiscosBlock.FACING, Direction.SOUTH));
            p.teleport(w, 0.5, 201, 2.6, 180, 38);
            p.setStackInHand(Hand.MAIN_HAND, ViniloItem.de(mezcla));
            for (Album a : Biblioteca.todos()) if (a != mezcla) p.getInventory().insertStack(ViniloItem.de(a));
            p.getInventory().insertStack(new ItemStack(Vinilos.TOCADISCOS));
            p.getInventory().insertStack(new ItemStack(net.minecraft.item.Items.MUSIC_DISC_CAT));
        });
        esperar("ver el tocadiscos", 60, () -> cliente().world.getBlockEntity(pos) instanceof TocadiscosBlockEntity);
        esperar("vinilo en la mano", 20, () -> cliente().player.getMainHandStack().isOf(Vinilos.VINILO));
        Thread.sleep(4000);
        foto("1_mundo_sin_disco");

        usar(pos);
        esperar("pantalla abierta y disco puesto", 20, () -> cliente().currentScreen instanceof TocadiscosScreen && !tocadiscos(pos).disco().isEmpty());
        exigir(cliente().player.getMainHandStack().isEmpty(), "el disco sale de la mano en supervivencia");
        pulsar(120, 54); // Escuchar entero
        esperar("suena la 1", 10, () -> tocadiscos(pos).cancion() == 0 && suena(pos));
        Thread.sleep(700);
        foto("2_pantalla_sonando");
        for (int i = 1; i < 4; i++) {
            int n = i;
            esperar("pasa sola a la " + (n + 1), 15, () -> tocadiscos(pos).cancion() == n && suena(pos));
        }
        esperar("se para al terminar el disco", 15, () -> !tocadiscos(pos).sonando());

        pulsar(60, 72 + 12 * 2 + 5); // tercera canción de la lista
        esperar("suena solo la 3", 10, () -> tocadiscos(pos).cancion() == 2 && suena(pos));
        esperar("y luego se para", 15, () -> !tocadiscos(pos).sonando());

        pulsar(120, 54);
        esperar("vuelve a sonar", 10, () -> tocadiscos(pos).cancion() == 0 && suena(pos));
        pulsar(200, 184); // Siguiente
        esperar("siguiente", 10, () -> tocadiscos(pos).cancion() == 1 && suena(pos));
        pulsar(40, 184); // Anterior
        esperar("anterior", 10, () -> tocadiscos(pos).cancion() == 0 && suena(pos));
        enCliente(() -> cliente().setScreen(null));
        Thread.sleep(600);
        foto("3_mundo_sonando");

        usar(pos);
        esperar("pantalla otra vez", 10, () -> cliente().currentScreen instanceof TocadiscosScreen);
        Object sonando = tocadiscos(pos).sonido;
        pulsar(207, 54); // Sacar
        esperar("disco devuelto", 10, () -> tocadiscos(pos).disco().isEmpty()
                && cliente().player.getInventory().containsAny(s -> mezcla.id().equals(ViniloItem.idAlbum(s))));
        esperar("silencio", 5, () -> !cliente().getSoundManager().isPlaying((SonidoVinilo) sonando));
        esperar("la pantalla se cierra", 5, () -> cliente().currentScreen == null);

        // Los dos discos de Extremoduro, todavía sin audio
        enServidor(() -> jugador().setStackInHand(Hand.MAIN_HAND, ViniloItem.de(Biblioteca.buscar("yo_minoria_absoluta"))));
        esperar("vinilo sin audio en la mano", 10, () -> "yo_minoria_absoluta".equals(ViniloItem.idAlbum(cliente().player.getMainHandStack())));
        usar(pos);
        esperar("pantalla del disco sin audio", 10, () -> cliente().currentScreen instanceof TocadiscosScreen && !tocadiscos(pos).disco().isEmpty());
        Thread.sleep(500);
        foto("4_pantalla_sin_audio");
        enCliente(() -> cliente().setScreen(new InventoryScreen(cliente().player)));
        Thread.sleep(500);
        foto("5_inventario");
        enCliente(() -> cliente().setScreen(null));

        // Creepers
        int[] n = new int[3];
        enServidor(() -> {
            ServerPlayerEntity p = jugador();
            ServerWorld w = p.getServerWorld();
            var esqueleto = EntityType.SKELETON.create(w);
            n[0] = matar(w, 20, c -> c.damage(w.getDamageSources().mobAttack(esqueleto), 1000));
            n[1] = matar(w, 1000, c -> c.damage(w.getDamageSources().playerAttack(p), 1000));
            n[2] = matar(w, 50, c -> c.damage(w.getDamageSources().lava(), 1000));
        });
        System.out.println("Vinilos de creeper: esqueleto " + n[0] + "/20, jugador " + n[1] + "/1000, lava " + n[2] + "/50");
        exigir(n[0] == 20, "por esqueleto, siempre");
        exigir(n[1] > 20 && n[1] < 90, "por jugador, alrededor del 5 %");
        exigir(n[2] == 0, "por lava, nunca");

        // Romper el bloque devuelve tocadiscos y disco
        enServidor(() -> {
            ServerWorld w = jugador().getServerWorld();
            w.breakBlock(pos, true);
            List<ItemStack> s = w.getEntitiesByType(EntityType.ITEM, e -> e.squaredDistanceTo(pos.toCenterPos()) < 9).stream().map(ItemEntity::getStack).toList();
            exigir(s.stream().anyMatch(i -> i.isOf(Vinilos.VINILO)), "al romperlo cae el disco");
            exigir(s.stream().anyMatch(i -> i.isOf(Vinilos.TOCADISCOS.asItem())), "al romperlo cae el tocadiscos");
            exigir(w.getRecipeManager().get(Vinilos.id("tocadiscos")).isPresent(), "existe la receta");
        });
    }

    /** Se conecta a un servidor dedicado, donde el flujo de GitHub coloca un tocadiscos ya sonando. */
    private void espectador() throws Exception {
        esperar("menú principal", 300, () -> cliente() != null && cliente().getOverlay() == null && cliente().currentScreen != null);
        enCliente(() -> net.minecraft.client.gui.screen.ConnectScreen.connect(cliente().currentScreen, cliente(),
                net.minecraft.client.network.ServerAddress.parse("localhost:25565"),
                new net.minecraft.client.network.ServerInfo("prueba", "localhost:25565", false), false));
        esperar("entrar al servidor", 120, () -> cliente().player != null && cliente().currentScreen == null);
        exigir(cliente().getServer() == null, "es un servidor dedicado");
        exigir(cliente().player.isSpectator(), "soy espectador");
        System.out.println("ESPECTADOR DENTRO");
        BlockPos pos = new BlockPos(0, 100, 0);
        esperar("el espectador oye la canción 2", 90, () -> tocadiscos(pos).cancion() == 1 && suena(pos));
        esperar("el servidor pasa solo a la 3 y se oye", 20, () -> tocadiscos(pos).cancion() == 2 && suena(pos));
        foto("6_espectador");
        usar(pos);
        Thread.sleep(1000);
        exigir(!(cliente().currentScreen instanceof TocadiscosScreen), "el espectador no abre la pantalla");
        exigir(tocadiscos(pos).sonando(), "ni interrumpe la música");
    }

    private int matar(ServerWorld w, int veces, java.util.function.Consumer<CreeperEntity> golpe) {
        int total = 0;
        BlockPos sitio = new BlockPos(4, 203, -4);
        for (int i = 0; i < veces; i++) {
            CreeperEntity c = EntityType.CREEPER.create(w);
            c.refreshPositionAndAngles(sitio, 0, 0);
            golpe.accept(c);
            c.discard();
            for (ItemEntity e : w.getEntitiesByType(EntityType.ITEM, e -> e.squaredDistanceTo(sitio.toCenterPos()) < 9)) {
                if (e.getStack().isOf(Vinilos.VINILO)) total++;
                e.discard();
            }
        }
        return total;
    }

    private static double segundos(Cancion c, double desde) throws Exception {
        long bytes = 0;
        try (FlujoMono f = FlujoMono.abrir(c.archivo(), desde)) {
            for (ByteBuffer b; (b = f.getBuffer(8192)) != null; ) bytes += b.remaining();
            return bytes / 2.0 / f.getFormat().getSampleRate();
        }
    }

    private static MinecraftClient cliente() {
        return MinecraftClient.getInstance();
    }

    private ServerPlayerEntity jugador() {
        return cliente().getServer().getPlayerManager().getPlayerList().get(0);
    }

    private TocadiscosBlockEntity tocadiscos(BlockPos p) {
        return (TocadiscosBlockEntity) cliente().world.getBlockEntity(p);
    }

    private boolean suena(BlockPos p) {
        return tocadiscos(p).sonido instanceof SonidoVinilo s && cliente().getSoundManager().isPlaying(s);
    }

    private void usar(BlockPos p) throws Exception {
        enCliente(() -> cliente().interactionManager.interactBlock(cliente().player, Hand.MAIN_HAND,
                new BlockHitResult(p.toCenterPos(), Direction.UP, p, false)));
    }

    /** Clic en coordenadas relativas al panel de la pantalla. */
    private void pulsar(int x, int y) throws Exception {
        Thread.sleep(300);
        boolean[] ok = {false};
        for (int i = 0; i < 50 && !ok[0]; i++) {
            enCliente(() -> {
                var s = cliente().currentScreen;
                ok[0] = s.mouseClicked((s.width - 248) / 2 + x, (s.height - 202) / 2 + y, 0);
            });
            Thread.sleep(50);
        }
        exigir(ok[0], "clic en " + x + "," + y);
    }

    private void foto(String nombre) throws Exception {
        enCliente(() -> ScreenshotRecorder.saveScreenshot(cliente().runDirectory, nombre + ".png", cliente().getFramebuffer(), t -> {}));
        Thread.sleep(700);
    }

    private interface Tarea { void run() throws Exception; }

    private void enCliente(Tarea t) throws Exception {
        en(cliente()::execute, t);
    }

    private void enServidor(Tarea t) throws Exception {
        en(cliente().getServer()::execute, t);
    }

    private void en(java.util.function.Consumer<Runnable> hilo, Tarea t) throws Exception {
        var f = new java.util.concurrent.CompletableFuture<Void>();
        hilo.accept(() -> {
            try { t.run(); f.complete(null); } catch (Throwable e) { f.completeExceptionally(e); }
        });
        f.get(300, java.util.concurrent.TimeUnit.SECONDS);
    }

    private static void exigir(boolean ok, String que) {
        if (!ok) throw new AssertionError("No se cumple: " + que);
        System.out.println("  bien: " + que);
    }

    private void esperar(String que, int segundos, BooleanSupplier c) throws Exception {
        long fin = System.currentTimeMillis() + segundos * 1000L;
        while (System.currentTimeMillis() < fin) {
            try {
                if (c.getAsBoolean()) { System.out.println("  bien: " + que); return; }
            } catch (NullPointerException | ClassCastException e) { /* aún no está listo */ }
            Thread.sleep(50);
        }
        throw new AssertionError("Tiempo agotado: " + que);
    }
}
