package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.Album;
import com.hcuadrado.vinilos.Biblioteca;
import com.hcuadrado.vinilos.Vinilos;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/** Portadas de la carpeta de cada disco, cargadas la primera vez que se ven. */
final class Portadas {
    private static final int LADO = 128;
    private static final Map<String, Optional<Identifier>> CACHE = new HashMap<>();
    private static int version = -1;
    private static int contador;

    private Portadas() {}

    static Optional<Identifier> de(Album a) {
        if (version != Biblioteca.version()) {
            version = Biblioteca.version();
            CACHE.values().forEach(o -> o.ifPresent(MinecraftClient.getInstance().getTextureManager()::destroyTexture));
            CACHE.clear();
        }
        return CACHE.computeIfAbsent(a.id(), k -> cargar(a));
    }

    private static Optional<Identifier> cargar(Album a) {
        if (a.portada() == null) return Optional.empty();
        try {
            BufferedImage o = ImageIO.read(a.portada().toFile());
            if (o == null) throw new java.io.IOException("Formato de imagen no compatible");
            int l = Math.min(o.getWidth(), o.getHeight());
            int ox = (o.getWidth() - l) / 2, oy = (o.getHeight() - l) / 2;
            // Reducir a mitades evita que una foto grande salga con ruido
            BufferedImage r = copia(o.getSubimage(ox, oy, l, l), l);
            while (l / 2 >= LADO) r = copia(r, l /= 2);
            r = copia(r, LADO);
            NativeImage n = new NativeImage(LADO, LADO, false);
            for (int y = 0; y < LADO; y++) {
                for (int x = 0; x < LADO; x++) {
                    int c = r.getRGB(x, y);
                    n.setColor(x, y, 0xFF000000 | (c & 0xFF) << 16 | c & 0xFF00 | c >> 16 & 0xFF); // ABGR
                }
            }
            Identifier id = Vinilos.id("portada/" + contador++);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(n));
            return Optional.of(id);
        } catch (Exception e) {
            Vinilos.LOG.warn("No se pudo leer la portada {}: {}", a.portada(), e.toString());
            return Optional.empty();
        }
    }

    private static BufferedImage copia(BufferedImage o, int lado) {
        BufferedImage r = new BufferedImage(lado, lado, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(o, 0, 0, lado, lado, null);
        g.dispose();
        return r;
    }
}
