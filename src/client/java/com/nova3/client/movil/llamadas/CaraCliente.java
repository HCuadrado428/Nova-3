package com.nova3.client.movil.llamadas;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.movil.llamadas.Cara;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * La cámara de delante de una videollamada: al otro se le dibuja en mi móvil, con su piel, como un selfie (cabeza y
 * hombros, de frente) y con el color de su cielo detrás. Por la red solo llega su {@link Cara} unas veces por segundo:
 * nítido, sin vídeo y sin tirones. Si su jugador está cargado en mi mundo se dibuja esa entidad (con lo que lleva
 * puesto y sus animaciones); si no, un maniquí con su piel y lo que lleva en la cabeza.
 */
public final class CaraCliente {

    private CaraCliente() {}

    /** Los maniquíes de quien no está cargado en mi mundo, por persona. */
    private static final Map<UUID, RemotePlayer> MANIQUIES = new HashMap<>();
    private static ClientLevel mundoManiquies;

    /** La entidad que se dibuja de esa persona: la suya si está cargada; si no, su maniquí. */
    static LivingEntity entidad(UUID id, String nombre) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        if (mc.player != null && mc.player.getUUID().equals(id)) return mc.player;
        Player cargado = mc.level.getPlayerByUUID(id);
        if (cargado instanceof AbstractClientPlayer) return cargado;
        if (mundoManiquies != mc.level) {
            MANIQUIES.clear();
            mundoManiquies = mc.level;
        }
        return MANIQUIES.computeIfAbsent(id, u -> new RemotePlayer(mc.level, new GameProfile(u, nombre)));
    }

    /** El fondo: el color de su cielo arriba, más claro abajo (como el horizonte). */
    static void fondo(GuiGraphics g, int x, int y, int w, int h, int cielo) {
        int arriba = cielo == 0 ? 0xFF2A3A4C : 0xFF000000 | cielo;
        int abajo = mezclar(arriba, 0xFFE8EEF2, 0.45F);
        g.fillGradient(x, y, x + w, y + h, arriba, abajo);
    }

    static int mezclar(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int gr = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | bl;
    }

    /**
     * Dibuja a esa persona encuadrada como un selfie en ese rectángulo (coordenadas del móvil). Quien llama ya ha
     * puesto el recorte: el modelo se sale del rectángulo. Con {@code cara} null (soy yo), sin girar nada: como esté.
     */
    static void dibujar(GuiGraphics g, UUID id, String nombre, Cara cara, int x, int y, int w, int h) {
        LivingEntity e = entidad(id, nombre);
        fondo(g, x, y, w, h, cara == null ? 0 : cara.cielo());
        if (e != null) modelo(g, e, cara, x, y, w, h);
    }

    private static void modelo(GuiGraphics g, LivingEntity e, Cara cara, int x, int y, int w, int h) {
        // lo que se cambia para dibujarla, y se deja como estaba
        float cuerpo = e.yBodyRot, cuerpoO = e.yBodyRotO, giro = e.getYRot(), giroO = e.yRotO, inclinacion = e.getXRot(), inclinacionO = e.xRotO,
                cabeza = e.yHeadRot, cabezaO = e.yHeadRotO;
        boolean maniqui = e instanceof RemotePlayer r && MANIQUIES.containsValue(r);
        ItemStack cascoAntes = maniqui ? e.getItemBySlot(EquipmentSlot.HEAD) : null;
        float relativo = cara == null ? Mth.wrapDegrees(cabeza - cuerpo) : cara.giro();
        float arriba = cara == null ? inclinacion : cara.inclinacion();
        // hablando, la cabeza se mueve un poco (como al hablar mirando al móvil)
        if (cara != null && cara.habla()) arriba += Mth.sin((System.currentTimeMillis() % 100000L) / 70F) * 3F;
        // como un selfie: de frente, la cabeza un poco más girada de lo que está (se ve mejor el gesto)
        e.yBodyRot = 180F;
        e.yBodyRotO = 180F;
        e.setYRot(180F + relativo);
        e.yRotO = e.getYRot();
        e.yHeadRot = 180F + Mth.clamp(relativo, -60F, 60F);
        e.yHeadRotO = e.yHeadRot;
        e.setXRot(Mth.clamp(arriba, -40F, 40F));
        e.xRotO = e.getXRot();
        if (maniqui && cara != null) e.setItemSlot(EquipmentSlot.HEAD, cara.casco());
        try {
            // cabeza y hombros, la cara un poco por encima del centro; en un recuadro pequeño (mi imagen), más cerca
            float cerca = h < 80 ? 0.9F : 0.5F;
            int escala = Math.max(8, Math.round(h * cerca));
            int pies = y + Math.round(h * (h < 80 ? 0.46F : 0.42F) + 1.6F * escala);
            Quaternionf pose = new Quaternionf().rotateZ((float) Math.PI);
            Quaternionf camara = new Quaternionf().rotateX((float) Math.toRadians(-4));
            pose.mul(camara);
            g.pose().pushPose();
            g.pose().translate(0, 0, 100);
            InventoryScreen.renderEntityInInventory(g, x + w / 2, pies, escala, pose, camara, e);
            g.pose().popPose();
        } finally {
            e.yBodyRot = cuerpo;
            e.yBodyRotO = cuerpoO;
            e.setYRot(giro);
            e.yRotO = giroO;
            e.setXRot(inclinacion);
            e.xRotO = inclinacionO;
            e.yHeadRot = cabeza;
            e.yHeadRotO = cabezaO;
            if (maniqui) e.setItemSlot(EquipmentSlot.HEAD, cascoAntes);
        }
        // lo que venga después (botones, letras) no puede quedar detrás del modelo
        g.flush();
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    static void olvidar() {
        MANIQUIES.clear();
    }
}
