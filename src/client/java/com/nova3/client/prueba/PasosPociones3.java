package com.nova3.client.prueba;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.Etiquetas;
import com.mojang.blaze3d.platform.NativeImage;
import com.nova3.client.pociones.ControlesCliente;
import com.nova3.client.pociones.HuellasCliente;
import com.nova3.client.pociones.MiedoCliente;
import com.nova3.client.pociones.PantallaCliente;
import com.nova3.client.pociones.TermicaCliente;
import com.nova3.client.pociones.VistaPociones;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.Rarezas;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static com.nova3.client.prueba.PruebaCI.comprobar;
import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la tercera tanda de pociones en la prueba en el juego (capturas 430 a 449): el fantasma visto por otro (de
 * frente, comprobado en los píxeles de la pantalla, y de reojo; su nombre, escondido salvo para admins), el camaleón quieto y andando, las huellas, el imán, la visión térmica a través de una pared (sin
 * revelar a quien está en vanish), los efectos de pantalla (sepia, blanco y negro, ciego al color, estática, miedo,
 * mareo con su cámara y su zigzag, sedante y dormido), los controles cambiados, los iconos y las botellas.
 *
 * <p>Los «otros jugadores» son jugadores de mentira que solo existen en este cliente: su estado se les pone a mano, igual
 * que lo pondría el servidor. Lo de uno mismo sí lo decide el servidor integrado (con el comando de las pociones).
 */
final class PasosPociones3 {

    private PasosPociones3() {}

    private static final int ALTURA = 200;
    private static final int ID = 900430;
    private static volatile BlockPos origen = BlockPos.ZERO;
    /** Lo que se hace en cada tic del cliente (mover a los de mentira), o null. */
    private static volatile Runnable mover;
    private static int reloj;
    private static double antesX, antesZ, desvio;
    /** Fantasma de frente: el centro de la pantalla con él escondido y sin esconder. */
    private static int[] conFantasma, sinEsconder;

    private static void ordenar(ServerPlayer sp, String orden) {
        sp.server.getCommands().performPrefixedCommand(sp.createCommandSourceStack(), orden);
    }

    private static void ir(ServerPlayer sp, double x, double z, float giro, float inclinacion) {
        BlockPos o = origen;
        sp.teleportTo(sp.serverLevel(), o.getX() + x, ALTURA, o.getZ() + z, giro, inclinacion);
    }

    private static RemotePlayer otro(int n, String nombre, double x, double z, float giro) {
        Minecraft mc = Minecraft.getInstance();
        RemotePlayer r = new RemotePlayer(mc.level, new GameProfile(UUID.nameUUIDFromBytes(("pociones3_" + nombre).getBytes()), nombre));
        r.setId(ID + n);
        colocar(r, x, z, giro);
        mc.level.addPlayer(ID + n, r);
        return r;
    }

    private static void colocar(RemotePlayer r, double x, double z, float giro) {
        BlockPos o = origen;
        r.absMoveTo(o.getX() + x, ALTURA, o.getZ() + z, giro, 0.0F);
        r.setYHeadRot(giro);
        r.setYBodyRot(giro);
        r.setOnGround(true);
    }

    private static RemotePlayer de(int n) {
        Entity e = Minecraft.getInstance().level.getEntity(ID + n);
        return e instanceof RemotePlayer r ? r : null;
    }

    private static void marcar(RemotePlayer r, PocionNova p) {
        int e = r.getEntityData().get(EstadoPociones.ESTADO);
        r.getEntityData().set(EstadoPociones.ESTADO, e | 1 << (8 + p.marca()));
    }

    private static void quitarOtros() {
        Minecraft mc = Minecraft.getInstance();
        mover = null;
        for (int n = 0; n < 10; n++)
            if (mc.level.getEntity(ID + n) != null) mc.level.removeEntity(ID + n, Entity.RemovalReason.DISCARDED);
    }

    private static void suelo(ServerLevel l, int dx, int dz, Block b) {
        l.setBlockAndUpdate(origen.offset(dx, -1, dz), b.defaultBlockState());
    }

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        ClientTickEvents.END_CLIENT_TICK.register(m -> {
            Runnable r = mover;
            if (r != null && m.level != null && !m.isPaused()) {
                reloj++;
                r.run();
            }
        });
        sin("pociones3_preparar", 30, () -> {
            mc.setScreen(null);
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                BlockPos o = new BlockPos(sp.getBlockX() + 80, ALTURA, sp.getBlockZ());
                origen = o;
                ordenar(sp, "nova3 pocion quitar @s");
                sp.setGameMode(GameType.CREATIVE);
                sp.getInventory().clearContent();
                l.setDayTime(6000L);
                for (int x = -12; x <= 12; x++)
                    for (int z = -8; z <= 16; z++) {
                        l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                        for (int y = 0; y < 10; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                // colores al fondo, para ver los efectos de pantalla
                Block[] colores = {Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL, Blocks.GREEN_WOOL,
                        Blocks.CYAN_WOOL, Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL, Blocks.MAGENTA_WOOL};
                for (int i = 0; i < colores.length; i++)
                    for (int y = 0; y < 3; y++) l.setBlockAndUpdate(o.offset(-8 + i * 2, y, 14), colores[i].defaultBlockState());
                for (int x = -12; x <= 12; x++) l.setBlockAndUpdate(o.offset(x, 0, 15), Blocks.OAK_LEAVES.defaultBlockState());
                ir(sp, 0.5D, 0.5D, 0.0F, 8.0F);
            });
        });

        // ---------------------------------------------------------------- fantasma
        paso("430_fantasma_de_frente", 20, () -> {
            RemotePlayer f = otro(0, "Fanta", 0.5D, 5.0D, 180.0F);
            marcar(f, Pociones.FANTASMA);
            otro(1, "Normal", 2.6D, 5.0D, 180.0F);
        });
        sin("fantasma_de_frente_comprobar", 2, () -> {
            comprobar("al fantasma se le ve de frente: " + VistaPociones.alfa(de(0), 1.0F), VistaPociones.alfa(de(0), 1.0F) == 0.0F);
            // el nombre: escondido para los demás, no para los admins que ven el vanish
            boolean admin = Etiquetas.clienteVeVanish;
            try {
                Etiquetas.clienteVeVanish = false;
                comprobar("al fantasma de frente se le ve el nombre", !nombreVisible(de(0)));
                comprobar("al jugador normal no se le ve el nombre (la prueba no vale)", nombreVisible(de(1)));
                Etiquetas.clienteVeVanish = true;
                comprobar("un admin no ve el nombre del fantasma", nombreVisible(de(0)));
            } finally {
                Etiquetas.clienteVeVanish = admin;
            }
            // lo que de verdad hay en la pantalla: se compara con lo mismo sin fantasma (y con él sin esconder)
            conFantasma = centro();
            int e = de(0).getEntityData().get(EstadoPociones.ESTADO);
            de(0).getEntityData().set(EstadoPociones.ESTADO, e & ~(1 << (8 + Pociones.FANTASMA.marca())));
        });
        sin("fantasma_sin_esconder", 2, () -> {
            sinEsconder = centro();
            Minecraft.getInstance().level.removeEntity(ID, Entity.RemovalReason.DISCARDED);
        });
        sin("fantasma_fondo", 4, () -> {
            int[] fondo = centro();
            double escondido = distintos(conFantasma, fondo), visible = distintos(sinEsconder, fondo);
            comprobar("sin esconder, el jugador no se ve en el centro (la prueba no vale): " + visible, visible > 0.06D);
            comprobar("al fantasma de frente se le ve en la pantalla: " + escondido, escondido < 0.01D);
            marcar(otro(0, "Fanta", 0.5D, 5.0D, 180.0F), Pociones.FANTASMA);
        });
        // girando la cabeza ~48°: el fantasma cae en el borde izquierdo de la pantalla
        paso("431_fantasma_de_reojo", 20, () -> enServidor(sp -> ir(sp, 0.5D, 0.5D, 48.0F, 8.0F)));
        sin("fantasma_de_reojo_comprobar", 2, () ->
                comprobar("al fantasma no se le ve de reojo", VistaPociones.alfa(de(0), 1.0F) == 1.0F));

        // ---------------------------------------------------------------- camaleón
        paso("432_camaleon_quieto", 40, () -> {
            quitarOtros();
            enServidor(sp -> ir(sp, 0.5D, 0.5D, 0.0F, 8.0F));
            RemotePlayer c = otro(2, "Cami", -0.8D, 4.5D, 180.0F);
            marcar(c, Pociones.CAMALEON);
            otro(1, "Normal", 2.0D, 4.5D, 180.0F);
        });
        sin("camaleon_quieto_comprobar", 2, () ->
                comprobar("el camaleón quieto se ve mucho: " + VistaPociones.camaleonAhora(de(2)), VistaPociones.camaleonAhora(de(2)) < 0.2F));
        paso("433_camaleon_andando", 14, () -> {
            reloj = 0;
            mover = () -> {
                RemotePlayer c = de(2);
                if (c != null) colocar(c, -3.0D + (reloj % 40) * 0.22D, 4.5D, 270.0F);
            };
        });
        sin("camaleon_andando_comprobar", 2, () -> {
            comprobar("el camaleón andando no se ve más: " + VistaPociones.camaleonAhora(de(2)), VistaPociones.camaleonAhora(de(2)) > 0.7F);
            mover = null;
        });

        // ---------------------------------------------------------------- huellas
        sin("huellas_andar", 60, () -> {
            quitarOtros();
            RemotePlayer h = otro(3, "Hue", 0.5D, 11.0D, 180.0F);
            marcar(h, Pociones.HUELLAS);
            reloj = 0;
            // viene hacia la cámara haciendo eses; la cámara, en el aire y mirando hacia abajo
            mover = () -> {
                RemotePlayer r = de(3);
                if (r == null) return;
                double x = 0.5D + Math.sin(reloj * 0.12D) * 1.4D, z = 11.0D - reloj * 0.16D;
                double dx = x - (r.getX() - origen.getX()), dz = z - (r.getZ() - origen.getZ());
                colocar(r, x, z, (float) Math.toDegrees(Math.atan2(-dx, dz)));
            };
            enServidor(sp -> {
                sp.getAbilities().flying = true;
                sp.onUpdateAbilities();
                BlockPos o = origen;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA + 4.0D, o.getZ() - 2.0D, 0.0F, 52.0F);
            });
        });
        paso("434_huellas", 5, () -> mover = null);
        sin("huellas_comprobar", 2, () ->
                comprobar("no hay huellas: " + HuellasCliente.pisadas(), HuellasCliente.pisadas() > 10));

        // ---------------------------------------------------------------- imán
        sin("iman_preparar", 10, () -> {
            quitarOtros();
            enServidor(sp -> {
                sp.getAbilities().flying = false;
                sp.onUpdateAbilities();
                ordenar(sp, "nova3 pocion dar @s iman 60");
                ir(sp, 0.5D, 0.5D, 0.0F, 25.0F);
            });
        });
        paso("435_iman", 6, () -> enServidor(sp -> {
            BlockPos o = origen;
            Item[] cosas = {Items.DIAMOND, Items.APPLE, Items.IRON_INGOT, Items.EMERALD, Items.GOLD_INGOT, Items.REDSTONE};
            for (int i = 0; i < cosas.length; i++) {
                ItemEntity it = new ItemEntity(sp.serverLevel(), o.getX() - 2.5D + i, ALTURA + 0.2D, o.getZ() + 5.5D, new ItemStack(cosas[i]));
                it.setNoPickUpDelay();
                it.setDeltaMovement(0.0D, 0.0D, 0.0D);
                sp.serverLevel().addFreshEntity(it);
            }
        }));
        sin("iman_comprobar", 2, () -> enServidor(sp -> {
            BlockPos o = origen;
            List<ItemEntity> l = sp.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(o).inflate(10.0D));
            int cerca = 0;
            for (ItemEntity it : l) if (it.getZ() < o.getZ() + 5.0D) cerca++;
            comprobar("el imán no atrae los objetos: " + cerca + " de " + l.size(), l.isEmpty() || cerca >= l.size() / 2);
            for (ItemEntity it : l) it.discard();
            ordenar(sp, "nova3 pocion quitar @s");
        }));

        // ---------------------------------------------------------------- visión térmica a través de una pared
        sin("termica_preparar", 20, () -> {
            Etiquetas.clienteVeVanish = false;
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                BlockPos o = origen;
                for (int x = -5; x <= 5; x++)
                    for (int y = 0; y < 5; y++) l.setBlockAndUpdate(o.offset(x, y, 3), Blocks.STONE_BRICKS.defaultBlockState());
                Pig p = EntityType.PIG.create(l);
                p.moveTo(o.getX() + 2.5D, ALTURA, o.getZ() + 6.5D, 160.0F, 0.0F);
                p.setNoAi(true);
                l.addFreshEntity(p);
                ordenar(sp, "nova3 pocion dar @s vision_termica 60");
                ir(sp, 0.5D, -2.5D, 0.0F, 5.0F);
            });
            otro(4, "Tras", -1.5D, 7.0D, 180.0F);
            RemotePlayer oculto = otro(5, "Oculto", 0.5D, 9.0D, 180.0F);
            Etiquetas.CLIENTE_VANISH.add(oculto.getUUID());
        });
        paso("436_termica_pared", 10, () -> Etiquetas.clienteVeVanish = false);
        sin("termica_comprobar", 2, () -> {
            Etiquetas.clienteVeVanish = false;
            comprobar("la térmica no ve a través de la pared: " + TermicaCliente.vistas(), TermicaCliente.vistas() >= 2);
            comprobar("la térmica revela a quien está en vanish", !TermicaCliente.brilla(de(5)) && TermicaCliente.brilla(de(4)));
            comprobar("el shader de la térmica no se carga", PantallaCliente.cargado("vision_termica"));
            Etiquetas.CLIENTE_VANISH.remove(de(5).getUUID());
            // el jugador de la prueba es op: él sí ve a los que están en vanish
            Etiquetas.clienteVeVanish = true;
            quitarOtros();
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                for (int x = -5; x <= 5; x++)
                    for (int y = 0; y < 5; y++) l.setBlockAndUpdate(origen.offset(x, y, 3), Blocks.AIR.defaultBlockState());
                for (Pig p : l.getEntitiesOfClass(Pig.class, new AABB(origen).inflate(20.0D))) p.discard();
                ordenar(sp, "nova3 pocion quitar @s");
                ir(sp, 0.5D, 0.5D, 0.0F, 3.0F);
            });
        });

        // ---------------------------------------------------------------- pantalla
        pantalla("437_sepia", "sepia 60", "sepia");
        pantalla("438_blanco_y_negro", "sepia 60 2", "sepia");
        pantalla("439_ciego_al_color", "ciego_al_color 60", "ciego_al_color");
        pantalla("440_estatica", "estatica 60", "estatica");
        paso("441_miedo", 30, () -> {
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ordenar(sp, "nova3 pocion dar @s miedo 60 2");
            });
        });
        sin("miedo_falso", 4, () -> {
            BlockPos o = origen;
            MiedoCliente.aparecerEn(o.getX() + 4.5D, ALTURA, o.getZ() + 9.0D, EntityType.ZOMBIE);
        });
        paso("442_miedo_mob_falso", 4, () -> {
        });
        sin("miedo_comprobar", 2, () -> {
            comprobar("el shader del miedo no se carga", PantallaCliente.cargado("miedo"));
            comprobar("no hay mob falso", MiedoCliente.falso() != null);
            // el servidor no sabe nada del mob falso
            enServidor(sp -> comprobar("el mob falso existe en el servidor",
                    sp.serverLevel().getEntitiesOfClass(Zombie.class, new AABB(origen).inflate(30.0D)).isEmpty()));
        });
        paso("443_mareo", 30, () -> {
            ControlesCliente.fotogramasMareo = 0;
            ControlesCliente.giroMareoMax = 0.0F;
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ordenar(sp, "nova3 pocion dar @s mareo 60 2");
            });
        });
        sin("mareo_andar", 24, () -> {
            comprobar("el mareo no mueve la cámara: " + ControlesCliente.fotogramasMareo + " fotogramas, " + ControlesCliente.giroMareoMax + "°",
                    ControlesCliente.fotogramasMareo > 0 && ControlesCliente.giroMareoMax > 1.0F);
            antesX = mc.player.getX();
            antesZ = mc.player.getZ();
            desvio = 0.0D;
            mover = () -> desvio = Math.max(desvio, Math.abs(Minecraft.getInstance().player.getX() - antesX));
            mc.options.keyUp.setDown(true);
        });
        sin("mareo_andar_comprobar", 4, () -> {
            mc.options.keyUp.setDown(false);
            mover = null;
            comprobar("con mareo no se anda: " + (mc.player.getZ() - antesZ), mc.player.getZ() > antesZ + 1.0D);
            comprobar("con mareo se anda recto: " + desvio, desvio > 0.15D);
            enServidor(sp -> ir(sp, 0.5D, 0.5D, 0.0F, 3.0F));
        });
        paso("444_sedante", 24, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            ordenar(sp, "nova3 pocion dar @s sedante 60");
        }));
        paso("445_sedante_dormido", 45, () -> {
            mc.options.hideGui = false;
            mc.gui.getChat().clearMessages(false);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ordenar(sp, "nova3 pocion dar @s sedante 60 2");
            });
        });
        sin("dormido_comprobar", 2, () -> {
            comprobar("dormido no está tumbado: " + mc.player.getPose(), mc.player.getPose() == Pose.SLEEPING && Rarezas.dormido(mc.player));
            comprobar("dormido cuenta como la cama", !mc.player.isSleeping());
            enServidor(sp -> comprobar("en el servidor no está dormido: " + sp.getPose(), sp.getPose() == Pose.SLEEPING && !sp.isSleeping()));
        });
        paso("446_dormido_visto_por_otro", 30, () -> {
            mc.options.hideGui = true;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                ir(sp, 0.5D, 0.5D, 0.0F, 30.0F);
            });
            RemotePlayer d = otro(6, "Dormilon", 0.5D, 3.5D, 90.0F);
            // lo mismo que pondría el servidor: la marca y la postura (que el cliente no le cambia mientras duerme)
            marcar(d, Pociones.SEDANTE);
            d.setPose(Pose.SLEEPING);
        });
        sin("dormido_otro_comprobar", 2, () -> {
            comprobar("el otro dormido no está tumbado: " + de(6).getPose(), de(6).getPose() == Pose.SLEEPING);
            quitarOtros();
        });

        // ---------------------------------------------------------------- controles cambiados (sin captura: se mira que anda al revés)
        sin("controles_preparar", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion dar @s controles_cambiados 30");
            ir(sp, 0.5D, 0.5D, 0.0F, 3.0F);
        }));
        sin("controles_andar", 12, () -> {
            antesZ = mc.player.getZ();
            mc.options.keyUp.setDown(true);
        });
        sin("controles_comprobar", 2, () -> {
            mc.options.keyUp.setDown(false);
            comprobar("con controles cambiados, «delante» no va hacia atrás: " + (mc.player.getZ() - antesZ), mc.player.getZ() < antesZ - 0.3D);
            enServidor(sp -> ordenar(sp, "nova3 pocion quitar @s"));
        });

        // ---------------------------------------------------------------- iconos y botellas
        sin("iconos3_supervivencia", 10, () -> {
            mc.options.hideGui = false;
            mc.gui.getChat().clearMessages(false);
            enServidor(sp -> sp.setGameMode(GameType.SURVIVAL));
        });
        paso("447_iconos_rarezas", 20, () -> {
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                for (String p : new String[]{"fantasma", "miedo", "estatica", "sedante", "mareo", "controles_cambiados"})
                    ordenar(sp, "nova3 pocion dar @s " + p + " 300");
                ir(sp, 0.5D, -5.0D, 180.0F, 10.0F);
            });
            mc.setScreen(new InventoryScreen(mc.player));
        });
        paso("448_iconos_rol_y_pantalla", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            for (String p : new String[]{"camaleon", "huellas", "iman", "sepia", "vision_termica", "ciego_al_color"})
                ordenar(sp, "nova3 pocion dar @s " + p + " 300");
        }));
        paso("449_botellas", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            int i = 0;
            for (PocionNova p : List.of(Pociones.FANTASMA, Pociones.MIEDO, Pociones.ESTATICA, Pociones.SEDANTE, Pociones.MAREO,
                    Pociones.CONTROLES_CAMBIADOS, Pociones.CAMALEON, Pociones.HUELLAS, Pociones.IMAN, Pociones.SEPIA,
                    Pociones.VISION_TERMICA, Pociones.CIEGO_AL_COLOR)) {
                sp.getInventory().setItem(9 + i, PotionUtils.setPotion(new ItemStack(Items.POTION), p.normal()));
                sp.getInventory().setItem(9 + 12 + i, PotionUtils.setPotion(new ItemStack(i % 2 == 0 ? Items.SPLASH_POTION : Items.LINGERING_POTION), p.normal()));
                i++;
            }
            sp.getInventory().setItem(0, PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), Pociones.CONTROLES_CAMBIADOS.normal()));
            sp.getInventory().setItem(1, PotionUtils.setPotion(new ItemStack(Items.POTION), Pociones.SEPIA.fuerte()));
        }));
        sin("pociones3_fin", 10, () -> {
            mc.setScreen(null);
            quitarOtros();
            Etiquetas.clienteVeVanish = true;
            comprobar("algún shader de las pociones tiene errores: " + PantallaCliente.fallos(), PantallaCliente.fallos().isEmpty());
            mc.options.hideGui = false;
            mc.options.keyUp.setDown(false);
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                sp.getInventory().clearContent();
                sp.setGameMode(GameType.CREATIVE);
            });
        });
    }

    /** Si el juego le dibujaría el nombre encima a esa criatura (con el HUD a la vista). */
    private static boolean nombreVisible(LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        boolean sinHud = mc.options.hideGui;
        try {
            mc.options.hideGui = false;
            Method m = LivingEntityRenderer.class.getDeclaredMethod("shouldShowName", LivingEntity.class);
            m.setAccessible(true);
            return (Boolean) m.invoke(mc.getEntityRenderDispatcher().getRenderer(e), e);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("no se puede preguntar si se ve el nombre: " + ex);
        } finally {
            mc.options.hideGui = sinHud;
        }
    }

    /** Los píxeles del centro de la pantalla (donde está el fantasma de frente), del último fotograma. */
    private static int[] centro() {
        Minecraft mc = Minecraft.getInstance();
        try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int w = img.getWidth(), h = img.getHeight();
            int x0 = w / 2 - w / 20, x1 = w / 2 + w / 20, y0 = h / 2 - h / 5, y1 = h / 2 + h / 7;
            int[] px = new int[(x1 - x0) * (y1 - y0)];
            int i = 0;
            for (int y = y0; y < y1; y++)
                for (int x = x0; x < x1; x++) px[i++] = img.getPixelRGBA(x, y);
            return px;
        }
    }

    /** La parte de los píxeles que cambian de verdad de una imagen a otra (de 0 a 1). */
    private static double distintos(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = b[i];
            int d = Math.abs((x & 0xFF) - (y & 0xFF)) + Math.abs((x >> 8 & 0xFF) - (y >> 8 & 0xFF)) + Math.abs((x >> 16 & 0xFF) - (y >> 16 & 0xFF));
            if (d > 40) n++;
        }
        return n / (double) a.length;
    }

    /** Un efecto de pantalla: se lo da al jugador, mirando a los colores del fondo, y mira que su shader se carga. */
    private static void pantalla(String captura, String orden, String shader) {
        paso(captura, 30, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            ordenar(sp, "nova3 pocion dar @s " + orden);
            ir(sp, 0.5D, 0.5D, 0.0F, 3.0F);
        }));
        sin(captura + "_comprobar", 2, () -> comprobar("el shader " + shader + " no se carga: " + PantallaCliente.fallos(),
                PantallaCliente.cargado(shader)));
    }
}
