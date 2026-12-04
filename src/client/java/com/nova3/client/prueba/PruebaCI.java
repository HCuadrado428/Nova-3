package com.nova3.client.prueba;

import com.nova3.Nova3;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Prueba automática dentro del juego, para GitHub Actions. NUNCA se activa jugando: solo con {@code -Dnova3.prueba=true}.
 *
 * <p>La partida la crea MC-Runtime-Test (el juego de verdad, sin monitor). Ya dentro del mundo, esto recorre una lista
 * de pasos, saca una captura después de cada uno a {@code screenshots/} y apunta en {@code prueba_nova3.txt} cuál ha
 * fallado. La CI deja capturas y registro en la rama {@code prueba-<rama>}, para poder mirar lo visual sin tener el
 * juego delante. Mientras dura, mantiene la edad del jugador por debajo de 100 tics para que MC-Runtime-Test no cierre
 * el juego antes de tiempo.
 *
 * <p>Los pasos de cada sistema están en {@link Pasos}.
 */
public final class PruebaCI {

    private PruebaCI() {}

    public static final boolean ACTIVA = Boolean.getBoolean("nova3.prueba");

    private record Paso(String nombre, int espera, Runnable accion, boolean captura) {}

    private static final List<Paso> PASOS = new ArrayList<>();
    private static final List<String> RESUMEN = new ArrayList<>();
    private static int paso = -1, espera, ticsEnMundo, fallos;
    /** Fotogramas dibujados: con gráficos por software puede haber muy pocos por tic. */
    private static int fotogramas, fotogramasPaso;
    private static boolean terminada;

    /** Un paso con captura: se hace la acción, se esperan esos tics y se guarda {@code <nombre>.png}. */
    public static void paso(String nombre, int espera, Runnable accion) {
        PASOS.add(new Paso(nombre, espera, accion, true));
    }

    /** Un paso sin captura (preparar algo, esperar). */
    public static void sin(String nombre, int espera, Runnable accion) {
        PASOS.add(new Paso(nombre, espera, accion, false));
    }

    /** Hace algo en el servidor (el del propio juego) con el jugador de la prueba. Los fallos cuentan. */
    public static void enServidor(Consumer<ServerPlayer> que) {
        Minecraft mc = Minecraft.getInstance();
        MinecraftServer srv = mc.getSingleplayerServer();
        UUID id = mc.player.getUUID();
        srv.execute(() -> {
            ServerPlayer sp = srv.getPlayerList().getPlayer(id);
            if (sp == null) return;
            try {
                que.accept(sp);
            } catch (Throwable t) {
                Nova3.LOG.error("[PruebaCI] fallo en el servidor", t);
                synchronized (RESUMEN) {
                    fallos++;
                    RESUMEN.add("FALLO (servidor): " + t);
                }
            }
        });
    }

    /** Apunta algo en el resumen (y falla la prueba si no se cumple). */
    public static void comprobar(String que, boolean bien) {
        if (!bien) throw new IllegalStateException(que);
    }

    public static void registrar() {
        if (!ACTIVA) return;
        Nova3.LOG.info("[PruebaCI] prueba en el juego activada");
        Pasos.definir();
        WorldRenderEvents.END.register(c -> fotogramas++);
        ClientTickEvents.END_CLIENT_TICK.register(PruebaCI::tic);
    }

    private static void tic(Minecraft mc) {
        if (terminada || mc.player == null || mc.level == null) return;
        // sin avisos del tutorial ni de recetas tapando las capturas
        mc.getToasts().clear();
        mc.getTutorial().setStep(TutorialSteps.NONE);
        // que MC-Runtime-Test no dé la prueba por acabada mientras sigue esto
        if (mc.player.tickCount > 60) mc.player.tickCount = 60;
        if (++ticsEnMundo < 40) return;
        if (paso < 0) {
            paso = 0;
            RESUMEN.add("Prueba en el juego (Nova 3)");
        }
        if (espera > 0) {
            espera--;
            return;
        }
        // cada paso necesita al menos 4 fotogramas dibujados antes de su captura
        if (fotogramas - fotogramasPaso < 4) return;
        if (paso > 0) {
            Paso antes = PASOS.get(paso - 1);
            if (antes.captura()) capturar(antes.nombre());
        }
        if (paso >= PASOS.size()) {
            terminar(mc);
            return;
        }
        Paso p = PASOS.get(paso++);
        try {
            p.accion().run();
            synchronized (RESUMEN) {
                RESUMEN.add("OK    " + p.nombre());
            }
        } catch (Throwable t) {
            synchronized (RESUMEN) {
                fallos++;
                RESUMEN.add("FALLO " + p.nombre() + ": " + t);
            }
            Nova3.LOG.error("[PruebaCI] falló el paso {}", p.nombre(), t);
        }
        espera = p.espera();
        fotogramasPaso = fotogramas;
    }

    private static void capturar(String nombre) {
        Minecraft mc = Minecraft.getInstance();
        try {
            Screenshot.grab(mc.gameDirectory, nombre + ".png", mc.getMainRenderTarget(), c -> {});
        } catch (Throwable t) {
            synchronized (RESUMEN) {
                fallos++;
                RESUMEN.add("FALLO captura " + nombre + ": " + t);
            }
        }
    }

    private static void terminar(Minecraft mc) {
        terminada = true;
        List<String> lineas;
        synchronized (RESUMEN) {
            RESUMEN.add(fallos == 0 ? "TODO BIEN" : fallos + " PASOS FALLARON");
            lineas = new ArrayList<>(RESUMEN);
        }
        try {
            Files.write(new File(mc.gameDirectory, "prueba_nova3.txt").toPath(), lineas);
        } catch (Exception ex) {
            Nova3.LOG.error("[PruebaCI] no se pudo escribir el resumen", ex);
        }
        Nova3.LOG.info("[PruebaCI] terminada: {}", String.join(" | ", lineas));
        // a partir de aquí MC-Runtime-Test cierra el juego
        mc.player.tickCount = 200;
    }
}
