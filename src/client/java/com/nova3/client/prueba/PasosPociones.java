package com.nova3.client.prueba;

import com.mojang.authlib.GameProfile;
import com.nova3.client.pociones.EcoCliente;
import com.nova3.client.pociones.EspejismoCliente;
import com.nova3.client.pociones.TamanoCliente;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;

import org.joml.Matrix4f;

import java.util.Optional;
import java.util.UUID;

import static com.nova3.client.prueba.PruebaCI.comprobar;
import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de las pociones en la prueba en el juego (capturas 330 a 369): gigante y enano vistos por otro, en
 * tercera y en primera persona, el gigante que va al nether y vuelve, el enano pegado a una pared con mucho campo de
 * visión; el espejismo; la ecolocalización (la pantalla y la palmada); la burbuja; los pies de
 * hielo; los iconos de los efectos; las botellas y el soporte de pociones con una receta.
 *
 * <p>Los «otros jugadores» son jugadores de mentira que solo existen en este cliente: su estado se les pone a mano,
 * igual que lo pondría el paquete del servidor (los datos sincronizados del juego). Lo de uno mismo y el cerdo gigante,
 * en cambio, sí lo decide el servidor integrado.
 */
final class PasosPociones {

    private PasosPociones() {}

    private static final int ALTURA = 200;
    private static final int ID = 900330;
    private static volatile BlockPos origen = BlockPos.ZERO;

    private static void ordenar(ServerPlayer sp, String orden) {
        sp.server.getCommands().performPrefixedCommand(sp.createCommandSourceStack(), orden);
    }

    /** Lleva al jugador a un sitio del escenario (relativo al origen), mirando hacia ahí. */
    private static void ir(ServerPlayer sp, double x, double z, float giro, float inclinacion) {
        BlockPos o = origen;
        sp.teleportTo(sp.serverLevel(), o.getX() + x, ALTURA, o.getZ() + z, giro, inclinacion);
    }

    /** Un jugador de mentira (solo en este cliente) en ese sitio del escenario, mirando hacia ese lado. */
    private static RemotePlayer otro(int n, String nombre, double x, double z, float giro, int pasos) {
        Minecraft mc = Minecraft.getInstance();
        RemotePlayer r = new RemotePlayer(mc.level, new GameProfile(UUID.nameUUIDFromBytes(("pociones_" + nombre).getBytes()), nombre));
        r.setId(ID + n);
        BlockPos o = origen;
        r.absMoveTo(o.getX() + x, ALTURA, o.getZ() + z, giro, 0.0F);
        r.setYHeadRot(giro);
        r.setYBodyRot(giro);
        mc.level.addPlayer(ID + n, r);
        // lo mismo que pondría el servidor
        r.getEntityData().set(EstadoPociones.ESTADO, EstadoPociones.juntar(0, pasos));
        return r;
    }

    private static void quitarOtros() {
        Minecraft mc = Minecraft.getInstance();
        for (int n = 0; n < 10; n++)
            if (mc.level.getEntity(ID + n) != null) mc.level.removeEntity(ID + n, Entity.RemovalReason.DISCARDED);
    }

    private static void marcar(RemotePlayer r, PocionNova p) {
        int e = r.getEntityData().get(EstadoPociones.ESTADO);
        r.getEntityData().set(EstadoPociones.ESTADO, e | 1 << (8 + p.marca()));
    }

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("pociones_preparar", 30, () -> {
            mc.setScreen(null);
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                BlockPos o = new BlockPos(sp.getBlockX() + 40, ALTURA, sp.getBlockZ());
                origen = o;
                sp.removeAllEffects();
                sp.setGameMode(GameType.CREATIVE);
                sp.getInventory().clearContent();
                for (int x = -10; x <= 10; x++)
                    for (int z = -10; z <= 14; z++) {
                        l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                        for (int y = 0; y < 10; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                // unas columnas de colores al fondo, para ver la escala
                for (int i = 0; i < 5; i++)
                    for (int y = 0; y < 4; y++)
                        l.setBlockAndUpdate(o.offset(-4 + i * 2, y, 10), (i % 2 == 0 ? Blocks.LIGHT_BLUE_WOOL : Blocks.ORANGE_WOOL).defaultBlockState());
                ir(sp, 0.5D, 0.5D, 0.0F, 10.0F);
            });
        });

        // ---------------------------------------------------------------- gigante y enano, vistos por otro
        paso("330_tamanos_vistos_por_otro", 30, () -> {
            mc.options.hideGui = true;
            otro(0, "Gigante", -1.5D, 6.0D, 180.0F, 1);
            otro(1, "Normal", 0.5D, 6.0D, 180.0F, 0);
            otro(2, "Enana", 2.0D, 6.0D, 180.0F, -1);
            // y un cerdo gigante de verdad: lo decide el servidor y llega por los datos sincronizados
            enServidor(sp -> {
                Pig p = EntityType.PIG.create(sp.serverLevel());
                BlockPos o = origen;
                p.moveTo(o.getX() + 4.0D, ALTURA, o.getZ() + 7.0D, 200.0F, 0.0F);
                p.setNoAi(true);
                p.addEffect(new MobEffectInstance(Pociones.GIGANTE.efecto, 6000));
                sp.serverLevel().addFreshEntity(p);
                ir(sp, 0.5D, 0.5D, 0.0F, 8.0F);
            });
        });
        sin("tamanos_comprobar", 2, () -> {
            Entity cerdo = null;
            for (Entity e : mc.level.entitiesForRendering())
                if (e instanceof Pig) cerdo = e;
            comprobar("el cerdo gigante no llega gigante al cliente: " + (cerdo == null ? "no está" : cerdo.getBbHeight()),
                    cerdo != null && Math.abs(cerdo.getBbHeight() - 1.8F) < 0.01F);
        });
        // uno mismo gigante, con una normal y una enana al lado, en tercera persona de frente
        paso("331_gigante_tercera", 40, () -> {
            mc.gui.getChat().clearMessages(false);
            quitarOtros();
            otro(1, "Normal", 2.0D, 1.5D, 180.0F, 0);
            otro(2, "Enana", 3.2D, 1.5D, 180.0F, -1);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion dar @s gigante 600");
                ir(sp, 0.5D, 0.5D, 15.0F, 5.0F);
            });
        });
        paso("332_gigante_primera", 25, () -> {
            comprobar("el gigante no mide el doble: " + mc.player.getBbHeight(), Math.abs(mc.player.getBbHeight() - 3.6F) < 0.01F);
            comprobar("los ojos del gigante no están arriba: " + mc.player.getEyeHeight(), mc.player.getEyeHeight() > 3.0F);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            quitarOtros();
            otro(1, "Normal", 0.0D, 3.5D, 180.0F, 0);
            otro(2, "Enana", 1.4D, 3.5D, 180.0F, -1);
            enServidor(sp -> ir(sp, 0.5D, 0.5D, 0.0F, 35.0F));
        });
        // en creativo el alcance ya es 5: el gigante no pasa de lo que acepta el servidor para bloques
        sin("alcance_gigante", 2, () -> comprobar("el alcance del gigante pasa de lo que acepta el servidor: " + mc.gameMode.getPickRange(),
                mc.gameMode.getPickRange() >= 4.99F && mc.gameMode.getPickRange() <= TamanoCliente.MAX_BLOQUES + 0.2F));
        // al cambiar de dimensión sigue siendo gigante (en el servidor y en el cliente)
        sin("gigante_al_nether", 40, () -> enServidor(sp -> {
            ServerLevel nether = sp.server.getLevel(Level.NETHER);
            if (nether != null) sp.teleportTo(nether, origen.getX() + 0.5D, 140.0D, origen.getZ() + 0.5D, 0.0F, 0.0F);
        }));
        sin("gigante_en_el_nether", 2, () -> {
            comprobar("no llega al nether", mc.level.dimension() == Level.NETHER);
            comprobar("en el nether no es gigante: " + mc.player.getBbHeight(), Math.abs(mc.player.getBbHeight() - 3.6F) < 0.01F);
            enServidor(sp -> comprobar("en el nether el servidor no lo ve gigante: " + sp.getBbHeight(), Math.abs(sp.getBbHeight() - 3.6F) < 0.01F));
        });
        sin("gigante_vuelve", 40, () -> enServidor(sp -> sp.teleportTo(sp.server.overworld(), origen.getX() + 0.5D, ALTURA, origen.getZ() + 0.5D, 0.0F, 35.0F)));
        sin("gigante_de_vuelta", 2, () -> {
            comprobar("no vuelve al mundo normal", mc.level.dimension() == Level.OVERWORLD);
            comprobar("al volver no es gigante: " + mc.player.getBbHeight(), Math.abs(mc.player.getBbHeight() - 3.6F) < 0.01F);
        });
        paso("333_enano_tercera", 40, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            quitarOtros();
            otro(1, "Normal", 1.6D, 1.0D, 180.0F, 0);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s gigante");
                ordenar(sp, "nova3 pocion dar @s enano 600");
                ir(sp, 0.5D, 0.5D, 20.0F, 10.0F);
            });
        });
        paso("334_enano_primera", 25, () -> {
            comprobar("el enano no mide la mitad: " + mc.player.getBbHeight(), Math.abs(mc.player.getBbHeight() - 0.9F) < 0.01F);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            quitarOtros();
            otro(1, "Normal", 0.5D, 2.5D, 180.0F, 0);
            otro(2, "Gigante", -1.5D, 4.0D, 160.0F, 1);
            enServidor(sp -> ir(sp, 0.5D, 0.5D, 0.0F, -15.0F));
        });

        // enano ×⅓ pegado a una pared, con el campo de visión al máximo: no se ve a través
        sin("enano_pared_preparar", 30, () -> {
            quitarOtros();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.fov().set(110);
            enServidor(sp -> {
                BlockPos o = origen;
                for (int x = -3; x <= 3; x++)
                    for (int y = 0; y < 4; y++) sp.serverLevel().setBlockAndUpdate(o.offset(x, y, 2), Blocks.STONE.defaultBlockState());
                ordenar(sp, "nova3 pocion quitar @s");
                ordenar(sp, "nova3 pocion dar @s enano 600 2");
                // la caja mide 0,2 de ancho: pegado a la pared (que empieza en z = 2), mirando en diagonal hacia ella
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 1.895D, 35.0F, 10.0F);
            });
        });
        paso("346_enano_pared_fov", 10, () -> {
            comprobar("el enano fuerte no mide un tercio: " + mc.player.getBbHeight(), Math.abs(mc.player.getBbHeight() - 0.6F) < 0.01F);
            Matrix4f p = mc.gameRenderer.getProjectionMatrix(110.0D);
            float cerca = p.m32() / (p.m22() - 1.0F);
            comprobar("el plano cercano no encoge con el enano: " + cerca, cerca < 0.02F);
        });
        sin("enano_pared_fin", 5, () -> {
            mc.options.fov().set(70);
            enServidor(sp -> {
                BlockPos o = origen;
                for (int x = -3; x <= 3; x++)
                    for (int y = 0; y < 4; y++) sp.serverLevel().setBlockAndUpdate(o.offset(x, y, 2), Blocks.AIR.defaultBlockState());
                ordenar(sp, "nova3 pocion quitar @s");
            });
        });

        // ---------------------------------------------------------------- espejismo
        paso("335_espejismo", 30, () -> {
            mc.gui.getChat().clearMessages(false);
            quitarOtros();
            mc.options.hideGui = false;
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ir(sp, 0.5D, 0.5D, 0.0F, 5.0F);
            });
            // Beto se ha bebido un espejismo y le ha tocado parecerse a mí; Cris es Cris
            RemotePlayer beto = otro(1, "Beto", -0.7D, 3.5D, 180.0F, 0);
            otro(2, "Cris", 1.7D, 3.5D, 180.0F, 0);
            beto.getEntityData().set(EstadoPociones.ESPEJO, Optional.of(mc.player.getUUID()));
            marcar(beto, Pociones.ESPEJISMO);
        });
        sin("espejismo_comprobar", 2, () -> {
            RemotePlayer beto = (RemotePlayer) mc.level.getEntity(ID + 1);
            comprobar("el espejismo no se aplica", beto != null && EspejismoCliente.imitado(beto) != null
                    && beto.getSkinTextureLocation().equals(mc.player.getSkinTextureLocation()));
        });

        // ---------------------------------------------------------------- ecolocalización
        paso("336_eco_pantalla", 14, () -> {
            quitarOtros();
            otro(1, "Beto", 2.0D, 4.0D, 200.0F, 0);
            enServidor(sp -> {
                BlockPos o = origen;
                for (int y = 0; y < 3; y++) {
                    sp.serverLevel().setBlockAndUpdate(o.offset(-2, y, 5), Blocks.STONE.defaultBlockState());
                    sp.serverLevel().setBlockAndUpdate(o.offset(3, y, 7), Blocks.STONE.defaultBlockState());
                }
                ordenar(sp, "nova3 pocion dar @s ecolocalizacion 120");
                ir(sp, 0.5D, 0.5D, 0.0F, 12.0F);
            });
        });
        sin("eco_sonidos", 8, () -> {
            mc.gui.getChat().clearMessages(false);
            comprobar("no tengo ecolocalización", EcoCliente.activo());
            BlockPos o = origen;
            // unos sonidos (en la CI no hay audio: se lanzan las ondas como las lanzaría el sonido)
            EcoCliente.onda(o.getX() + 2.0D, ALTURA + 1.0D, o.getZ() + 4.0D, false);
            EcoCliente.onda(o.getX() - 2.0D, ALTURA + 0.5D, o.getZ() + 6.0D, false);
        });
        paso("337_eco_sonidos", 1, () -> {
        });
        final int[] antes = new int[1];
        sin("eco_agacharse", 10, () -> {
            antes[0] = EcoCliente.ondasLanzadas;
            mc.options.keyShift.setDown(true);
        });
        paso("338_eco_palmada", 4, () -> {
            mc.options.keyShift.setDown(false);
            comprobar("al agacharse no llega la palmada del servidor", EcoCliente.ondasLanzadas > antes[0]);
        });
        sin("eco_aristas", 2, () -> comprobar("la onda no enseña nada: " + EcoCliente.bloquesVistos(), EcoCliente.bloquesVistos() > 20));

        // ---------------------------------------------------------------- burbuja
        paso("339_burbuja", 50, () -> {
            mc.gui.getChat().clearMessages(false);
            quitarOtros();
            RemotePlayer cris = otro(1, "Cris", 2.2D, 2.0D, 180.0F, 0);
            marcar(cris, Pociones.BURBUJA);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ordenar(sp, "nova3 pocion dar @s burbuja 60");
                ir(sp, 0.5D, 0.5D, 25.0F, 10.0F);
            });
        });
        sin("burbuja_comprobar", 2, () -> {
            comprobar("la burbuja no sube", mc.player.getY() > ALTURA + 0.5D);
            comprobar("no me veo la burbuja", EstadoPociones.tiene(mc.player, Pociones.BURBUJA));
        });

        // ---------------------------------------------------------------- pies de hielo
        sin("hielo_preparar", 20, () -> {
            quitarOtros();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                BlockPos o = origen;
                for (int x = -4; x <= 4; x++)
                    for (int z = 2; z <= 12; z++) sp.serverLevel().setBlockAndUpdate(o.offset(x, -1, z), Blocks.WATER.defaultBlockState());
                ordenar(sp, "nova3 pocion dar @s pies_de_hielo 120");
                ir(sp, 0.5D, 0.5D, 0.0F, 30.0F);
            });
        });
        for (int i = 1; i <= 4; i++) {
            double z = 0.5D + i * 2;
            sin("hielo_andar_" + i, 12, () -> enServidor(sp -> ir(sp, 0.5D, z, 0.0F, 30.0F)));
        }
        paso("340_pies_de_hielo", 10, () -> enServidor(sp -> {
            Minecraft.getInstance().execute(() -> Minecraft.getInstance().gui.getChat().clearMessages(false));
            int hielo = 0;
            BlockPos o = origen;
            for (int x = -4; x <= 4; x++)
                for (int z = 2; z <= 12; z++)
                    if (sp.serverLevel().getBlockState(o.offset(x, -1, z)).is(Blocks.FROSTED_ICE)) hielo++;
            comprobar("con pies de hielo no se hiela el agua: " + hielo, hielo > 10);
            ir(sp, 0.5D, 1.5D, 0.0F, 35.0F);
        }));

        // ---------------------------------------------------------------- iconos, botellas y soporte
        sin("iconos_supervivencia", 10, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            // en supervivencia, para que el inventario enseñe los efectos con su nombre y las botellas
            enServidor(sp -> sp.setGameMode(GameType.SURVIVAL));
        });
        paso("341_iconos_efectos", 20, () -> {
            mc.gui.getChat().clearMessages(false);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                for (String p : new String[]{"rebote", "luna", "cupido", "enemigo", "niebla_viviente", "pies_de_hielo", "sed_de_sangre", "espejismo"})
                    ordenar(sp, "nova3 pocion dar @s " + p + " 300");
                ir(sp, 0.5D, -3.5D, 180.0F, 10.0F);
            });
            mc.setScreen(new InventoryScreen(mc.player));
        });
        paso("342_iconos_efectos_2", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            // gigante y enano a la vez se anulan: tamaño normal
            for (String p : new String[]{"gigante", "enano", "ecolocalizacion", "burbuja"}) ordenar(sp, "nova3 pocion dar @s " + p + " 300");
        }));
        paso("343_botellas", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            int i = 0;
            for (PocionNova p : Pociones.todas()) {
                Item[] tipos = {Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION};
                sp.getInventory().setItem(9 + i, PotionUtils.setPotion(new ItemStack(tipos[0]), p.normal()));
                sp.getInventory().setItem(9 + 12 + i, PotionUtils.setPotion(new ItemStack(tipos[i % 2 + 1]), p.normal()));
                i++;
            }
            sp.getInventory().setItem(0, PotionUtils.setPotion(new ItemStack(Items.TIPPED_ARROW, 16), Pociones.CUPIDO.normal()));
        }));
        sin("soporte_preparar", 20, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                BlockPos o = origen, sitio = o.offset(0, 0, -6);
                sp.serverLevel().setBlockAndUpdate(sitio, Blocks.BREWING_STAND.defaultBlockState());
                if (sp.serverLevel().getBlockEntity(sitio) instanceof BrewingStandBlockEntity s) {
                    for (int k = 0; k < 3; k++) s.setItem(k, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.AWKWARD));
                    s.setItem(3, new ItemStack(Items.PINK_PETALS));
                    s.setItem(4, new ItemStack(Items.BLAZE_POWDER, 8));
                    sp.openMenu(s);
                }
            });
        });
        paso("344_soporte_receta", 10, () -> {
        });
        sin("soporte_destilar", 420, () -> {
        });
        paso("345_soporte_cupido", 10, () -> enServidor(sp -> {
            BlockPos sitio = origen.offset(0, 0, -6);
            boolean bien = sp.serverLevel().getBlockEntity(sitio) instanceof BrewingStandBlockEntity s
                    && PotionUtils.getPotion(s.getItem(0)) == Pociones.CUPIDO.normal();
            comprobar("el soporte no da cupido con pétalos rosas", bien);
        }));
        sin("pociones_fin", 10, () -> {
            mc.setScreen(null);
            quitarOtros();
            mc.options.hideGui = false;
            mc.options.keyShift.setDown(false);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                sp.getInventory().clearContent();
                sp.setGameMode(GameType.CREATIVE);
                for (Entity e : sp.serverLevel().getEntitiesOfClass(Pig.class, sp.getBoundingBox().inflate(30.0D))) e.discard();
            });
        });
    }
}
