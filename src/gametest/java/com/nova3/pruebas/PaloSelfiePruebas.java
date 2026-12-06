package com.nova3.pruebas;

import com.nova3.movil.fotos.PaloSelfie;
import com.nova3.movil.fotos.Selfies;
import com.nova3.pruebas.SelfiesPruebas.Aviso;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

import static com.nova3.pruebas.SelfiesPruebas.capturar;
import static com.nova3.pruebas.SelfiesPruebas.comprobar;
import static com.nova3.pruebas.SelfiesPruebas.con;
import static com.nova3.pruebas.SelfiesPruebas.jugador;
import static com.nova3.pruebas.SelfiesPruebas.para;
import static com.nova3.pruebas.SelfiesPruebas.pedir;

/**
 * El palo selfie: se fabrica, y sin él no hay selfie con palo para los demás. El servidor no reparte la pose del palo
 * de quien no lo lleva encima (la cambia por la de la mano) y, si lo suelta en mitad del selfie, pasa a la mano.
 */
public class PaloSelfiePruebas implements FabricGameTest {

    @GameTest(template = EMPTY_STRUCTURE)
    public void laRecetaDaElPalo(GameTestHelper h) {
        ItemStack r = MovilPruebas.fabricar(h, new ItemStack(Items.IRON_NUGGET), ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK), new ItemStack(Items.STRING), ItemStack.EMPTY);
        comprobar(r.is(PaloSelfie.PALO), "la receta del palo selfie da " + r);
        ItemStack sinHilo = MovilPruebas.fabricar(h, new ItemStack(Items.IRON_NUGGET), ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY,
                new ItemStack(Items.STICK), ItemStack.EMPTY, ItemStack.EMPTY);
        comprobar(!sinHilo.is(PaloSelfie.PALO), "sale un palo selfie sin el hilo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sinPaloNoSeRepartePalo(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "palo_ana", true, 0, 0), beto = jugador(h, "palo_beto", false, 2, 0);
        con(List.of(ana, beto), () -> {
            // sin palo: se atiende, pero los demás la ven con la mano
            comprobar(pedir(ana, Selfies.PALO), "no se atiende el selfie de quien lleva móvil");
            List<Aviso> a = capturar(() -> Selfies.tic(1_000));
            comprobar(para(a, beto) == 1 && a.get(0).modo() == Selfies.MANO, "sin palo se reparte la pose del palo: " + a);
            comprobar(capturar(() -> Selfies.tic(1_000 + 3 * Selfies.TICS_REPETIR)).stream().noneMatch(x -> x.modo() == Selfies.PALO),
                    "sin palo se repite la pose del palo");

            // con el palo en el inventario, sí
            ana.getInventory().setItem(5, new ItemStack(PaloSelfie.PALO));
            comprobar(pedir(ana, Selfies.PALO), "no se atiende el cambio a palo");
            List<Aviso> b = capturar(() -> Selfies.tic(2_000));
            comprobar(para(b, beto) == 1 && b.get(0).modo() == Selfies.PALO, "con palo no se reparte el palo: " + b);

            // y en la otra mano también vale
            ana.getInventory().setItem(5, ItemStack.EMPTY);
            ana.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(PaloSelfie.PALO));
            comprobar(PaloSelfie.lleva(ana), "el palo en la otra mano no cuenta");
            comprobar(capturar(() -> Selfies.tic(2_000 + Selfies.TICS_REPETIR)).stream().allMatch(x -> x.modo() == Selfies.PALO),
                    "con el palo en la otra mano deja de repartirse el palo");
            ana.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void alSoltarElPaloVuelveALaMano(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "suelta_ana", true, 0, 0), beto = jugador(h, "suelta_beto", false, 2, 0);
        ana.getInventory().setItem(3, new ItemStack(PaloSelfie.PALO));
        con(List.of(ana, beto), () -> {
            pedir(ana, Selfies.PALO);
            List<Aviso> a = capturar(() -> Selfies.tic(1_000));
            comprobar(para(a, beto) == 1 && a.get(0).modo() == Selfies.PALO, "con palo no se reparte el palo: " + a);

            // lo suelta: al momento, con la mano (sin esperar a que se repita), y el palo no vuelve
            ana.getInventory().setItem(3, ItemStack.EMPTY);
            List<Aviso> b = capturar(() -> Selfies.tic(1_000 + Selfies.TICS_ENTRE_ENVIOS));
            comprobar(para(b, beto) == 1 && b.get(0).modo() == Selfies.MANO, "al soltar el palo no pasa a la mano: " + b);
            List<Aviso> c = capturar(() -> {
                for (int t = 1; t <= 3 * Selfies.TICS_REPETIR; t++) Selfies.tic(1_000 + Selfies.TICS_ENTRE_ENVIOS + t);
            });
            comprobar(!c.isEmpty() && c.stream().allMatch(x -> x.modo() == Selfies.MANO), "soltado el palo, se sigue repartiendo el palo: " + c);
        });
        h.succeed();
    }
}
