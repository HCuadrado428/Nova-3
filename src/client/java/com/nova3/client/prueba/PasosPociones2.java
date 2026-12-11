package com.nova3.client.prueba;

import com.nova3.client.pociones.BorracheraCliente;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.VocesPociones;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

import static com.nova3.client.prueba.PruebaCI.comprobar;
import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la segunda tanda de pociones (las de voz) en la prueba en el juego (capturas 480 a 499): los iconos, las
 * botellas, el chat escrito con cada voz (enviado de verdad desde el cliente: pasa por el decorador del servidor y el
 * texto firmado no se toca) y la cámara de la borrachera (con «Efectos de distorsión» a 0, quieta). El audio de Simple
 * Voice Chat no se puede probar aquí: no hay micro ni chat de voz en la CI.
 */
final class PasosPociones2 {

    private PasosPociones2() {}

    private static final int ALTURA = 200;
    private static volatile BlockPos origen = BlockPos.ZERO;
    private static final String FRASE = "Hola, qué tal estás hoy";
    /** Lo que ha visto el servidor de cada mensaje: «firmado → decorado». */
    private static final List<String> OIDO = new ArrayList<>();
    private static boolean escuchando;
    private static int hiposAntes;

    private static final List<PocionNova> VOZ = List.of(Pociones.HELIO, Pociones.ARDILLA, Pociones.TARTAMUDEO, Pociones.VENTILADOR,
            Pociones.BORRACHERA, Pociones.ROBOT, Pociones.ECO, Pociones.RISA);

    private static void ordenar(ServerPlayer sp, String orden) {
        sp.server.getCommands().performPrefixedCommand(sp.createCommandSourceStack(), orden);
    }

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        ServerMessageEvents.CHAT_MESSAGE.register((mensaje, quien, tipo) -> {
            if (!escuchando) return;
            synchronized (OIDO) {
                OIDO.add(mensaje.signedContent() + " → " + mensaje.decoratedContent().getString());
            }
        });
        sin("pociones2_preparar", 30, () -> {
            mc.setScreen(null);
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.gui.getChat().clearMessages(false);
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                BlockPos o = new BlockPos(sp.getBlockX() + 160, ALTURA, sp.getBlockZ());
                origen = o;
                ordenar(sp, "nova3 pocion quitar @s");
                sp.setGameMode(GameType.SURVIVAL);
                sp.getInventory().clearContent();
                l.setDayTime(6000L);
                for (int x = -8; x <= 8; x++)
                    for (int z = -4; z <= 12; z++) {
                        l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState());
                        for (int y = 0; y < 6; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                // una fila de colores y un poste delante: se ve bien si la cámara se ladea
                Block[] colores = {Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL, Blocks.CYAN_WOOL,
                        Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL};
                for (int i = 0; i < colores.length; i++)
                    for (int y = 0; y < 3; y++) l.setBlockAndUpdate(o.offset(-6 + i * 2, y, 10), colores[i].defaultBlockState());
                for (int y = 0; y < 4; y++) l.setBlockAndUpdate(o.offset(0, y, 6), Blocks.OAK_LOG.defaultBlockState());
                sp.teleportTo(l, o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 0.0F, 5.0F);
            });
        });

        // ---------------------------------------------------------------- iconos y botellas
        paso("480_iconos_voz", 20, () -> {
            enServidor(sp -> {
                for (PocionNova p : VOZ) ordenar(sp, "nova3 pocion dar @s " + p.id + " 300");
            });
            mc.setScreen(new InventoryScreen(mc.player));
        });
        sin("iconos_voz_comprobar", 2, () -> {
            for (PocionNova p : VOZ) comprobar("no tiene " + p, mc.player.hasEffect(p.efecto));
        });
        paso("481_botellas_voz", 20, () -> enServidor(sp -> {
            ordenar(sp, "nova3 pocion quitar @s");
            int i = 0;
            for (PocionNova p : VOZ) {
                sp.getInventory().setItem(9 + i, PotionUtils.setPotion(new ItemStack(Items.POTION), p.normal()));
                sp.getInventory().setItem(18 + i, PotionUtils.setPotion(new ItemStack(Items.SPLASH_POTION), p.larga()));
                if (p.fuerte() != null) sp.getInventory().setItem(27 + i, PotionUtils.setPotion(new ItemStack(Items.LINGERING_POTION), p.fuerte()));
                i++;
            }
        }));

        // ---------------------------------------------------------------- el chat con cada voz
        sin("chat_voz_preparar", 4, () -> {
            mc.setScreen(null);
            mc.gui.getChat().clearMessages(false);
            synchronized (OIDO) {
                OIDO.clear();
            }
            escuchando = true;
            enServidor(sp -> {
                sp.getInventory().clearContent();
                sp.removeAllEffects();
            });
        });
        for (PocionNova p : VOZ) {
            String id = p.id;
            // sin comandos: así en el chat solo salen los mensajes
            sin("chat_" + id + "_poner", 4, () -> enServidor(sp -> {
                sp.removeAllEffects();
                sp.addEffect(new MobEffectInstance(p.efecto, 6000, 0, false, false, true));
            }));
            sin("chat_" + id + "_decir", 6, () -> mc.player.connection.sendChat(FRASE));
        }
        paso("482_chat_voces", 10, () -> mc.setScreen(new ChatScreen("")));
        sin("chat_voz_comprobar", 2, () -> {
            escuchando = false;
            List<String> oido;
            synchronized (OIDO) {
                oido = new ArrayList<>(OIDO);
            }
            comprobar("el servidor no ha oído los 8 mensajes: " + oido, oido.size() == VOZ.size());
            for (String m : oido) {
                comprobar("se ha tocado el texto firmado: " + m, m.startsWith(FRASE + " → "));
                comprobar("el chat no ha cambiado con una voz: " + m, !m.equals(FRASE + " → " + FRASE));
            }
        });

        // ---------------------------------------------------------------- borrachera: cámara e hipo
        sin("borrachera_preparar", 4, () -> {
            mc.setScreen(null);
            mc.gui.getChat().clearMessages(false);
            mc.options.hideGui = true;
            BorracheraCliente.fotogramas = 0;
            BorracheraCliente.ladeoMax = 0.0F;
            hiposAntes = VocesPociones.hipos;
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                BlockPos o = origen;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 0.0F, 5.0F);
                // sin partículas, que taparían la cámara
                sp.addEffect(new MobEffectInstance(Pociones.BORRACHERA.efecto, 6000, 1, false, false, true));
            });
        });
        paso("483_borrachera_camara", 120, () -> {});
        sin("borrachera_comprobar", 2, () -> {
            comprobar("la borrachera no mueve la cámara: " + BorracheraCliente.fotogramas + " fotogramas, " + BorracheraCliente.ladeoMax + "°",
                    BorracheraCliente.fotogramas > 10 && BorracheraCliente.ladeoMax > 1.0F);
            comprobar("en 6 segundos de borrachera fuerte no hay hipo", VocesPociones.hipos > hiposAntes);
            // accesibilidad: con «Efectos de distorsión» a 0, quieta
            mc.options.screenEffectScale().set(0.0D);
            BorracheraCliente.fotogramas = 0;
            BorracheraCliente.ladeoMax = 0.0F;
        });
        paso("484_borrachera_sin_distorsion", 20, () -> {});
        sin("borrachera_sin_distorsion_comprobar", 2, () -> {
            float ladeo = BorracheraCliente.ladeoMax;
            mc.options.screenEffectScale().set(1.0D);
            comprobar("con «Efectos de distorsión» a 0 la cámara se mueve: " + ladeo + "°", ladeo == 0.0F);
        });
        sin("pociones2_fin", 10, () -> {
            mc.setScreen(null);
            mc.options.hideGui = false;
            mc.options.screenEffectScale().set(1.0D);
            mc.gui.getChat().clearMessages(false);
            enServidor(sp -> {
                ordenar(sp, "nova3 pocion quitar @s");
                sp.getInventory().clearContent();
                sp.setGameMode(GameType.CREATIVE);
            });
        });
    }
}
