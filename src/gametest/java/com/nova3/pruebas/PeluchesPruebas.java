package com.nova3.pruebas;

import com.nova3.Nova3;
import com.nova3.peluches.PelucheEventos;
import com.nova3.peluches.PeluchePersonaBlock;
import com.nova3.peluches.PelucheVueloEntity;
import com.nova3.peluches.Peluches;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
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

    // ---- lanzarlo ----

    /** El centro de la zona de la prueba, en coordenadas del mundo. */
    private static Vec3 centro(GameTestHelper h, int altura) {
        return Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, altura, 4)));
    }

    /** Un suelo de piedra de 3×3 en el centro, a la altura 1. */
    private static void suelo(GameTestHelper h) {
        for (int x = 3; x <= 5; x++)
            for (int z = 3; z <= 5; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
    }

    /** Suelta en el centro, a esa altura, un peluche en vuelo que cae recto. */
    private static PelucheVueloEntity soltar(GameTestHelper h, String nombre, int altura) {
        PelucheVueloEntity e = new PelucheVueloEntity(Peluches.VUELO, h.getLevel());
        e.setItem(new ItemStack(Peluches.OBJETOS.get(nombre)));
        Vec3 c = centro(h, altura);
        e.setPos(c.x, c.y, c.z);
        e.setDeltaMovement(0.0D, -0.3D, 0.0D);
        h.getLevel().addFreshEntity(e);
        return e;
    }

    /** De un montón de tres se lanza uno, y lo que vuela es ese peluche. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void lanzarCreaElPelucheEnVuelo(GameTestHelper h) {
        Player jugador = h.makeMockPlayer();
        Vec3 c = centro(h, 3);
        jugador.setPos(c.x, c.y, c.z);
        jugador.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Peluches.OBJETOS.get("kyo"), 3));
        Peluches.OBJETOS.get("kyo").use(h.getLevel(), jugador, InteractionHand.MAIN_HAND);

        List<PelucheVueloEntity> volando = h.getLevel().getEntitiesOfClass(PelucheVueloEntity.class,
                new AABB(h.absolutePos(new BlockPos(4, 3, 4))).inflate(6.0D));
        comprobar(volando.size() == 1, "hay " + volando.size() + " peluches en vuelo, no 1");
        ItemStack lanzado = volando.get(0).getItem();
        comprobar(lanzado.is(Peluches.OBJETOS.get("kyo")) && lanzado.getCount() == 1, "lo que vuela es " + lanzado);
        int quedan = jugador.getItemInHand(InteractionHand.MAIN_HAND).getCount();
        comprobar(quedan == 2, "en la mano quedan " + quedan + ", no 2");
        volando.get(0).discard();
        h.succeed();
    }

    /** Al quedarse quieto vuelve a ser un objeto, y es el mismo peluche que se lanzó. */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
    public void alCaerVuelveASerElMismo(GameTestHelper h) {
        suelo(h);
        soltar(h, "yayi", 4);
        h.succeedWhen(() -> {
            h.assertEntityNotPresent(Peluches.VUELO);
            h.assertItemEntityPresent(Peluches.OBJETOS.get("yayi"), new BlockPos(4, 2, 4), 3.0D);
        });
    }

    /** Si el mundo se guarda con el peluche en el aire, al volver sigue siendo el mismo. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void seGuardaEnPlenoVuelo(GameTestHelper h) {
        PelucheVueloEntity antes = new PelucheVueloEntity(Peluches.VUELO, h.getLevel());
        antes.setItem(new ItemStack(Peluches.OBJETOS.get("cloud")));
        CompoundTag guardado = new CompoundTag();
        antes.saveWithoutId(guardado);

        PelucheVueloEntity despues = new PelucheVueloEntity(Peluches.VUELO, h.getLevel());
        despues.load(guardado);
        comprobar(despues.getItem().is(Peluches.OBJETOS.get("cloud")), "al cargar es " + despues.getItem());
        h.succeed();
    }

    /**
     * Si le cae encima a alguien no le hace daño, y tampoco se queda rebotando y chillando sobre su cabeza: tras unos
     * pocos botes acaba en el suelo como objeto.
     */
    @GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 150)
    public void caerSobreAlguienNiHaceDanoNiSeQuedaChillando(GameTestHelper h) {
        suelo(h);
        Cow vaca = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(4, 2, 4));
        soltar(h, "doug", 5);
        h.succeedWhen(() -> {
            h.assertEntityNotPresent(Peluches.VUELO);
            h.assertItemEntityPresent(Peluches.OBJETOS.get("doug"), new BlockPos(4, 2, 4), 3.0D);
            comprobar(vaca.isAlive() && vaca.getHealth() == vaca.getMaxHealth(),
                    "la vaca tiene " + vaca.getHealth() + " de vida de " + vaca.getMaxHealth());
        });
    }

    // ---- fantasmas ----

    /** Para espantar a los fantasmas vale llevarlo en cualquier sitio: inventario, cabeza o mano secundaria. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void llevaPelucheMiraTodoElCuerpo(GameTestHelper h) {
        ItemStack peluche = new ItemStack(Peluches.OBJETOS.get("nova"));

        Player vacio = h.makeMockPlayer();
        comprobar(!Peluches.llevaPeluche(vacio), "sin nada encima dice que lleva peluche");

        Player conManzana = h.makeMockPlayer();
        conManzana.getInventory().setItem(5, new ItemStack(Items.APPLE));
        comprobar(!Peluches.llevaPeluche(conManzana), "una manzana no es un peluche");

        Player enInventario = h.makeMockPlayer();
        enInventario.getInventory().setItem(20, peluche.copy());
        comprobar(Peluches.llevaPeluche(enInventario), "no lo ve en el inventario");

        Player enCabeza = h.makeMockPlayer();
        enCabeza.setItemSlot(EquipmentSlot.HEAD, peluche.copy());
        comprobar(Peluches.llevaPeluche(enCabeza), "no lo ve en la cabeza");

        Player enOtraMano = h.makeMockPlayer();
        enOtraMano.setItemInHand(InteractionHand.OFF_HAND, peluche.copy());
        comprobar(Peluches.llevaPeluche(enOtraMano), "no lo ve en la mano secundaria");

        comprobar(Peluches.esPeluche(peluche) && !Peluches.esPeluche(ItemStack.EMPTY)
                && !Peluches.esPeluche(new ItemStack(Items.APPLE)), "esPeluche se equivoca");
        h.succeed();
    }

    /** Lo que de verdad espanta a los fantasmas: con un peluche encima, el tiempo sin dormir vuelve a cero. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void conPelucheSeOlvidaElSueno(GameTestHelper h) {
        ServerPlayer jugador = FakePlayer.get(h.getLevel());
        Stat<?> sinDormir = Stats.CUSTOM.get(Stats.TIME_SINCE_REST);
        try {
            jugador.getStats().setValue(jugador, sinDormir, 80000);
            PelucheEventos.tranquilizar(jugador);
            comprobar(jugador.getStats().getValue(sinDormir) == 80000, "sin peluche no tiene que cambiar nada");

            jugador.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Peluches.OBJETOS.get("nikki")));
            PelucheEventos.tranquilizar(jugador);
            int despues = jugador.getStats().getValue(sinDormir);
            comprobar(despues == 0, "con el peluche en la mano secundaria el tiempo sin dormir es " + despues);
        } finally {
            // el jugador de pega se comparte entre pruebas: se deja como estaba
            jugador.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            jugador.getStats().setValue(jugador, sinDormir, 0);
        }
        h.succeed();
    }
}
