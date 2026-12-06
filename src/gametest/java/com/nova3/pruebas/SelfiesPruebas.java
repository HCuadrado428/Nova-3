package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.fotos.PaloSelfie;
import com.nova3.movil.fotos.Selfies;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * El selfie que ven los demás: el servidor reparte «este jugador se está haciendo un selfie (con la mano o con el
 * palo)» solo a quien tiene cerca, a unos pocos como mucho, sin dejarse marear por un cliente que cambia sin parar y sin
 * creerse modos que no existen. Las acciones se piden como un cliente ({@link MovilRed#despachar}) y se mira lo que el
 * servidor manda ({@link MovilRed#salida}); los ticks del servidor se simulan con {@link Selfies#tic}.
 */
public class SelfiesPruebas implements FabricGameTest {

    static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    /** Un jugador de mentira distinto para cada prueba, en esa posición, con móvil o sin él. */
    static ServerPlayer jugador(GameTestHelper h, String nombre, boolean conMovil, double x, double z) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("selfie_" + nombre).getBytes()), nombre));
        j.getInventory().clearContent();
        if (conMovil) j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        Agenda.revisar(j);
        j.setPos(x, 100.0D, z);
        return j;
    }

    private static FriendlyByteBuf modo(int modo) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeByte(modo);
        return b;
    }

    static boolean pedir(ServerPlayer j, int modo) {
        return MovilRed.despachar(j, "camara", "selfie", modo(modo));
    }

    /** Un «se está haciendo un selfie» recibido, leído como lo lee el cliente. */
    record Aviso(UUID para, UUID de, int modo) {}

    /** Lo que manda el servidor mientras se hace eso. Solo cuenta los avisos de selfie (de la app cámara). */
    static List<Aviso> capturar(Runnable que) {
        List<Aviso> enviado = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        MovilRed.salida = (quien, b) -> {
            String app = b.readUtf(), tipo = b.readUtf();
            if (app.equals("camara") && tipo.equals("selfie")) enviado.add(new Aviso(quien.getUUID(), b.readUUID(), b.readByte()));
        };
        try {
            que.run();
        } finally {
            MovilRed.salida = antes;
        }
        return enviado;
    }

    static long para(List<Aviso> avisos, ServerPlayer j) {
        return avisos.stream().filter(a -> a.para().equals(j.getUUID())).count();
    }

    /** Prepara la prueba (quién está «en el mundo») y deja todo como estaba al acabar. */
    static void con(List<ServerPlayer> mundo, Runnable que) {
        Function<ServerPlayer, Collection<ServerPlayer>> antes = Selfies.candidatos;
        Selfies.reiniciar();
        MovilRed.nuevoSegundo();
        Selfies.candidatos = j -> mundo;
        try {
            que.run();
        } finally {
            Selfies.candidatos = antes;
            Selfies.reiniciar();
            MovilRed.nuevoSegundo();
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void soloLoVeQuienEstaCerca(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "cerca_ana", true, 0, 0);
        ana.getInventory().setItem(1, new ItemStack(PaloSelfie.PALO));
        ServerPlayer beto = jugador(h, "cerca_beto", false, 6, 3),
                lejos = jugador(h, "cerca_lejos", true, Selfies.RADIO + 20, 0);
        con(List.of(ana, beto, lejos), () -> {
            comprobar(pedir(ana, Selfies.MANO), "no se atiende el selfie de quien lleva móvil");
            List<Aviso> a = capturar(() -> Selfies.tic(1_000));
            comprobar(para(a, beto) == 1, "a quien está cerca no le llega el selfie: " + a);
            comprobar(a.get(0).de().equals(ana.getUUID()) && a.get(0).modo() == Selfies.MANO, "el aviso no dice quién ni cómo: " + a);
            comprobar(para(a, lejos) == 0, "le llega a quien está lejos");
            comprobar(para(a, ana) == 0, "se lo manda a sí misma");

            // mientras dura se repite de vez en cuando (para quien llega cerca después), y no en cada tick
            comprobar(capturar(() -> Selfies.tic(1_001)).isEmpty(), "se repite en cada tick");
            comprobar(para(capturar(() -> Selfies.tic(1_000 + Selfies.TICS_REPETIR)), beto) == 1, "no se repite mientras dura");

            // con el palo, y al acabar: «ya no», una sola vez
            comprobar(pedir(ana, Selfies.PALO), "no se atiende el cambio a palo");
            List<Aviso> p = capturar(() -> Selfies.tic(2_000));
            comprobar(p.size() == 1 && p.get(0).modo() == Selfies.PALO, "el cambio a palo no llega: " + p);
            comprobar(pedir(ana, Selfies.NADA), "no se atiende el fin del selfie");
            List<Aviso> fin = capturar(() -> Selfies.tic(2_010));
            comprobar(fin.size() == 1 && fin.get(0).modo() == Selfies.NADA, "el fin del selfie no llega: " + fin);
            comprobar(capturar(() -> Selfies.tic(2_010 + 10 * Selfies.TICS_REPETIR)).isEmpty(), "se sigue mandando acabado el selfie");
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void conTopeDeQuienLoRecibe(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "tope_ana", true, 0, 0);
        List<ServerPlayer> mundo = new ArrayList<>(List.of(ana));
        for (int i = 0; i < Selfies.MAX_RECEPTORES + 15; i++) mundo.add(jugador(h, "tope_" + i, false, 1 + i * 0.5D, 2));
        con(mundo, () -> {
            pedir(ana, Selfies.MANO);
            List<Aviso> a = capturar(() -> Selfies.tic(5_000));
            comprobar(a.size() == Selfies.MAX_RECEPTORES, "se reparte a " + a.size() + " y el tope es " + Selfies.MAX_RECEPTORES);
            // los que lo reciben son los más cercanos
            comprobar(para(a, mundo.get(1)) == 1 && para(a, mundo.get(mundo.size() - 1)) == 0, "no se reparte a los más cercanos");
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void noSePuedeAbusar(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "abuso_ana", true, 0, 0);
        ana.getInventory().setItem(1, new ItemStack(PaloSelfie.PALO));
        ServerPlayer sin = jugador(h, "abuso_sin", false, 1, 0),
                beto = jugador(h, "abuso_beto", true, 2, 0);
        con(List.of(ana, sin, beto), () -> {
            // modos que no existen y quien no lleva móvil: nada
            comprobar(!pedir(ana, 7) && !pedir(ana, -1), "se acepta un modo que no existe");
            comprobar(!pedir(sin, Selfies.MANO), "se atiende el selfie de quien no lleva móvil");
            comprobar(!MovilRed.despachar(ana, "camara", "selfie", new FriendlyByteBuf(Unpooled.buffer())), "se atiende un selfie sin datos");
            comprobar(capturar(() -> Selfies.tic(10_000)).isEmpty(), "se reparte algo que no es válido");

            // cambiar sin parar en el mismo tick: como mucho un aviso por receptor cada poco, con lo último que pidió
            MovilRed.nuevoSegundo();
            for (int i = 0; i < 30; i++) pedir(ana, i % 2 == 0 ? Selfies.MANO : Selfies.PALO);
            List<Aviso> a = capturar(() -> {
                for (int t = 0; t < Selfies.TICS_ENTRE_ENVIOS; t++) Selfies.tic(20_000 + t);
            });
            comprobar(para(a, beto) == 1, "con cambios sin parar se reparte " + para(a, beto) + " veces en " + Selfies.TICS_ENTRE_ENVIOS + " ticks");
            comprobar(a.get(0).modo() == Selfies.PALO, "no se reparte lo último que pidió");
            for (int i = 0; i < 30; i++) pedir(ana, i % 2 == 0 ? Selfies.PALO : Selfies.MANO);
            comprobar(capturar(() -> Selfies.tic(20_000 + Selfies.TICS_ENTRE_ENVIOS - 1)).isEmpty(), "no se espera entre dos avisos");
            List<Aviso> b = capturar(() -> Selfies.tic(20_000 + Selfies.TICS_ENTRE_ENVIOS));
            comprobar(para(b, beto) == 1 && b.get(0).modo() == Selfies.MANO, "pasado el rato no llega lo último: " + b);

            // si suelta el móvil, el selfie acaba solo
            ana.getInventory().clearContent();
            List<Aviso> c = capturar(() -> Selfies.tic(30_000));
            comprobar(para(c, beto) == 1 && c.get(0).modo() == Selfies.NADA, "sin móvil el selfie sigue: " + c);
            ana.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        });
        h.succeed();
    }
}
