package com.nova3.pruebas;

import com.nova3.Nova3;
import com.nova3.peluches.PeluchePersonaBlock;
import com.nova3.peluches.Peluches;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Los peluches del staff: lo que hacen al apretarlos, abrazarlos, romperlos y llevarlos. */
public class PeluchesPruebas implements FabricGameTest {

    /** Dónde queda el peluche dentro de la zona de la prueba (encima de un suelo de piedra). */
    private static final BlockPos SITIO = new BlockPos(1, 2, 1);

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    /** Pone un peluche con ese cansancio encima de un bloque de piedra. */
    private static BlockPos poner(GameTestHelper h, String nombre, int cansancio) {
        h.setBlock(SITIO.below(), Blocks.STONE);
        h.setBlock(SITIO, Peluches.BLOQUES.get(nombre).defaultBlockState()
                .setValue(PeluchePersonaBlock.CANSANCIO, cansancio));
        return SITIO;
    }

    /** Clic derecho de ese jugador sobre el bloque, como en el juego. */
    private static void usar(GameTestHelper h, BlockPos pos, Player jugador) {
        BlockPos real = h.absolutePos(pos);
        BlockState estado = h.getLevel().getBlockState(real);
        estado.use(h.getLevel(), jugador, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(real), Direction.NORTH, real, false));
    }

    private static int cansancio(GameTestHelper h, BlockPos pos) {
        return h.getBlockState(pos).getValue(PeluchePersonaBlock.CANSANCIO);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void apretarCansa(GameTestHelper h) {
        BlockPos pos = poner(h, "nova", 0);
        usar(h, pos, h.makeMockPlayer());
        comprobar(cansancio(h, pos) == 1, "tras un apretón el cansancio es " + cansancio(h, pos) + ", no 1");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void noPasaDeTres(GameTestHelper h) {
        BlockPos pos = poner(h, "doug", 0);
        Player jugador = h.makeMockPlayer();
        for (int i = 0; i < 6; i++) usar(h, pos, jugador);
        comprobar(cansancio(h, pos) == 3, "tras seis apretones el cansancio es " + cansancio(h, pos) + ", no 3");
        h.succeed();
    }

    /** Agotado y en paz, vuelve a 0 él solo: no se queda grave para siempre. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 700)
    public void agotadoSeRecuperaDelTodo(GameTestHelper h) {
        BlockPos pos = poner(h, "aaron", 3);
        usar(h, pos, h.makeMockPlayer());
        h.succeedWhen(() -> comprobar(cansancio(h, pos) == 0, "sigue cansado: " + cansancio(h, pos)));
    }

    /** Un peluche cansado que aparece ya así (lo empuja un pistón, lo pone un comando) también descansa. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 300)
    public void cansadoDescansaAunqueNadieLoToque(GameTestHelper h) {
        BlockPos pos = poner(h, "nikki", 1);
        h.succeedWhen(() -> comprobar(cansancio(h, pos) == 0, "sigue cansado: " + cansancio(h, pos)));
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void abrazoDescansaYCura(GameTestHelper h) {
        BlockPos pos = poner(h, "yayi", 2);
        Player jugador = h.makeMockPlayer();
        jugador.setShiftKeyDown(true);
        usar(h, pos, jugador);
        comprobar(cansancio(h, pos) == 0, "tras el abrazo el cansancio es " + cansancio(h, pos) + ", no 0");
        MobEffectInstance efecto = jugador.getEffect(MobEffects.REGENERATION);
        comprobar(efecto != null, "el abrazo no da regeneración");
        comprobar(efecto.getAmplifier() == 0 && efecto.getDuration() <= 100,
                "regeneración de nivel " + efecto.getAmplifier() + " y " + efecto.getDuration() + " tics");
        h.succeed();
    }

    /** Roto (aunque esté cansado) devuelve ese mismo peluche. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void alRomperloSuelta(GameTestHelper h) {
        BlockPos pos = poner(h, "kyo", 2);
        h.getLevel().destroyBlock(h.absolutePos(pos), true);
        h.assertItemEntityPresent(Peluches.OBJETOS.get("kyo"), pos, 2.0D);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void seLlevaDeGorro(GameTestHelper h) {
        for (String n : Peluches.NOMBRES) {
            Equipable e = Equipable.get(new ItemStack(Peluches.OBJETOS.get(n)));
            comprobar(e != null && e.getEquipmentSlot() == EquipmentSlot.HEAD, "el peluche de " + n + " no va en la cabeza");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void estanLosSiete(GameTestHelper h) {
        List<String> orden = List.of("doug", "nikki", "aaron", "nova", "yayi", "cloud", "kyo");
        comprobar(List.of(Peluches.NOMBRES).equals(orden), "NOMBRES no es " + orden);
        comprobar(List.copyOf(Peluches.BLOQUES.keySet()).equals(orden), "BLOQUES: " + Peluches.BLOQUES.keySet());
        comprobar(List.copyOf(Peluches.OBJETOS.keySet()).equals(orden), "OBJETOS: " + Peluches.OBJETOS.keySet());
        for (String n : orden) {
            comprobar(BuiltInRegistries.BLOCK.getKey(Peluches.BLOQUES.get(n)).equals(Nova3.id("peluche_" + n)),
                    "el bloque de " + n + " no está registrado como nova3:peluche_" + n);
            comprobar(BuiltInRegistries.ITEM.getKey(Peluches.OBJETOS.get(n)).equals(Nova3.id("peluche_" + n)),
                    "el objeto de " + n + " no está registrado como nova3:peluche_" + n);
        }
        h.succeed();
    }
}
