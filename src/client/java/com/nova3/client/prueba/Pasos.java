package com.nova3.client.prueba;

import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.peluches.PeluchePersonaBlock;
import com.nova3.peluches.PelucheVueloEntity;
import com.nova3.peluches.Peluches;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la prueba en el juego, por sistemas. Cada sistema nuevo añade aquí los suyos: qué prepara y qué
 * capturas saca. Los nombres de las capturas empiezan por un número para que salgan ordenadas.
 */
final class Pasos {

    private Pasos() {}

    /** Dónde se monta el escenario: una plataforma en el aire, lejos del terreno. */
    private static final int ALTURA = 200;

    static void definir() {
        escenario();
        peluches();
        movil();
    }

    /** El origen del escenario: el bloque donde está de pie el jugador. */
    private static BlockPos origen(ServerPlayer sp) {
        return new BlockPos(sp.getBlockX(), ALTURA, sp.getBlockZ());
    }

    /** Coloca al jugador en el origen, mirando al norte y un poco hacia abajo. */
    private static void mirar(ServerPlayer sp, float inclinacion) {
        BlockPos o = origen(sp);
        sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 180.0F, inclinacion);
    }

    private static void escenario() {
        sin("escenario", 20, () -> enServidor(sp -> {
            ServerLevel l = sp.serverLevel();
            sp.setGameMode(GameType.CREATIVE);
            l.setDayTime(6000L);
            l.setWeatherParameters(100000, 0, false, false);
            BlockPos o = origen(sp);
            for (int x = -12; x <= 12; x++)
                for (int z = -12; z <= 12; z++) {
                    l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int y = 0; y < 6; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            mirar(sp, 20.0F);
        }));
    }

    private static void peluches() {
        // delante, los siete mirando al jugador; detrás, el de Nova girado de siete maneras (una por modelo de giro)
        paso("01_peluches", 30, () -> enServidor(sp -> {
            ServerLevel l = sp.serverLevel();
            BlockPos o = origen(sp);
            for (int i = 0; i < Peluches.NOMBRES.length; i++) {
                PeluchePersonaBlock b = Peluches.BLOQUES.get(Peluches.NOMBRES[i]);
                l.setBlockAndUpdate(o.offset(i - 3, 0, -3), b.defaultBlockState().setValue(PeluchePersonaBlock.ROTACION, 8));
                l.setBlockAndUpdate(o.offset(i - 3, 0, -5), Blocks.QUARTZ_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(o.offset(i - 3, 1, -5), Peluches.BLOQUES.get("nova").defaultBlockState()
                        .setValue(PeluchePersonaBlock.ROTACION, 8 + i));
            }
            mirar(sp, 22.0F);
        }));

        paso("02_peluche_gorro", 30, () -> {
            enServidor(sp -> sp.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Peluches.OBJETOS.get("kyo"))));
            Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });

        paso("03_peluche_lanzado", 10, () -> {
            Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                sp.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                BlockPos o = origen(sp);
                // quieto en el aire, para que dé tiempo a verlo
                PelucheVueloEntity e = new PelucheVueloEntity(Peluches.VUELO, sp.serverLevel());
                e.setItem(new ItemStack(Peluches.OBJETOS.get("yayi")));
                e.setPos(o.getX() + 0.5D, ALTURA + 1.2D, o.getZ() - 1.5D);
                e.setNoGravity(true);
                sp.serverLevel().addFreshEntity(e);
                mirar(sp, 5.0F);
            });
        });

        paso("04_peluches_inventario", 20, () -> {
            enServidor(sp -> {
                sp.serverLevel().getEntitiesOfClass(PelucheVueloEntity.class, sp.getBoundingBox().inflate(16.0D))
                        .forEach(PelucheVueloEntity::discard);
                for (int i = 0; i < Peluches.NOMBRES.length; i++)
                    sp.getInventory().setItem(i, new ItemStack(Peluches.OBJETOS.get(Peluches.NOMBRES[i])));
            });
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new InventoryScreen(mc.player));
        });

        sin("cerrar_inventario", 5, () -> Minecraft.getInstance().setScreen(null));
    }

    // ------------------------------------------------------------------ el móvil

    private static ItemStack movilDeColor(net.minecraft.world.item.DyeColor tinte) {
        ItemStack m = new ItemStack(Movil.MOVIL);
        if (tinte != null) m.getOrCreateTag().putInt(MovilItem.COLOR, MovilItem.colorDeTinte(tinte));
        return m;
    }

    /** Abre el móvil directamente en esa app, como si se tocara su icono en el inicio. */
    private static void abrirApp(String id) {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        com.nova3.client.movil.MovilScreen movil = (com.nova3.client.movil.MovilScreen) Minecraft.getInstance().screen;
        com.nova3.client.movil.AppCliente app = com.nova3.client.movil.AppsCliente.activas().stream()
                .filter(a -> a.app().id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("la app " + id + " no está entre las activas"));
        movil.abrir(app.abrir().get());
    }

    private static void movil() {
        // en la mano y en la barra: el modelo y los colores de la carcasa
        paso("10_movil_en_la_mano", 20, () -> enServidor(sp -> {
            sp.getInventory().clearContent();
            sp.getInventory().setItem(0, movilDeColor(null));
            sp.getInventory().setItem(1, movilDeColor(net.minecraft.world.item.DyeColor.RED));
            sp.getInventory().setItem(2, movilDeColor(net.minecraft.world.item.DyeColor.LIGHT_BLUE));
            sp.getInventory().setItem(3, movilDeColor(net.minecraft.world.item.DyeColor.WHITE));
            sp.getInventory().selected = 0;
            mirar(sp, 0.0F);
        }));

        paso("11_movil_inicio", 10, () -> {
            PruebaCI.comprobar("el servidor no ha mandado las apps activas", MovilCliente.APPS_ACTIVAS.size() >= 3);
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });

        paso("12_movil_reloj", 10, () -> abrirApp("reloj"));
        // la alarma se pide como lo haría un clic y vuelve guardada del servidor
        paso("13_movil_reloj_alarma", 15, () -> MovilCliente.accion("reloj", "alarma", b -> b.writeVarInt(7 * 60 + 30)));

        paso("14_movil_ajustes", 10, () -> {
            PruebaCI.comprobar("la alarma no ha vuelto del servidor", MovilCliente.datos("reloj").getInt("alarma") == 450);
            abrirApp("ajustes");
        });
        paso("15_movil_ajustes_fondo", 15, () -> MovilCliente.accion("ajustes", "fondo", b -> b.writeVarInt(2)));

        paso("16_movil_inicio_otro_fondo", 10, () -> {
            PruebaCI.comprobar("el fondo no ha vuelto del servidor", MovilCliente.datos("ajustes").getInt("fondo") == 2);
            MovilCliente.abrir(MovilItem.colorDeTinte(net.minecraft.world.item.DyeColor.RED));
        });

        // la linterna, de noche: primero a oscuras, luego encendida desde la app, y la app con el botón encendido
        paso("17_linterna_apagada", 30, () -> {
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                sp.serverLevel().setDayTime(18000L);
                mirar(sp, 22.0F);
            });
        });
        paso("18_linterna_encendida", 30, () -> MovilCliente.accion("linterna", "poner", b -> b.writeBoolean(true)));
        paso("19_movil_linterna", 10, () -> {
            PruebaCI.comprobar("el servidor no ha dicho que la linterna está encendida", com.nova3.client.movil.apps.VistaLinterna.encendida);
            abrirApp("linterna");
        });
        sin("apagar_linterna", 15, () -> MovilCliente.accion("linterna", "poner", b -> b.writeBoolean(false)));
        sin("linterna_apagada", 5, () -> {
            PruebaCI.comprobar("la linterna no se ha apagado", !com.nova3.client.movil.apps.VistaLinterna.encendida);
            enServidor(sp -> {
                // se miran los bloques de verdad (la paleta de un chunk puede recordar un bloque que ya no está)
                long luces = BlockPos.betweenClosedStream(sp.blockPosition().offset(-16, -4, -16), sp.blockPosition().offset(16, 6, 16))
                        .filter(p -> sp.serverLevel().getBlockState(p).is(com.nova3.movil.linterna.Linterna.LUZ)).count();
                PruebaCI.comprobar("quedan " + luces + " luces de la linterna en el mundo", luces == 0);
                sp.serverLevel().setDayTime(6000L);
            });
        });

        sin("cerrar_movil", 5, () -> Minecraft.getInstance().setScreen(null));
    }
}
