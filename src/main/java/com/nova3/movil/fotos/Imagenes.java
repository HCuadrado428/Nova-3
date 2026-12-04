package com.nova3.movil.fotos;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;

/**
 * Lo que se hace con las imágenes, en el servidor y en el cliente: comprobar que unos bytes son un JPEG de verdad,
 * reescalar con buena calidad y comprimir a JPEG. Todo es Java puro ({@code ImageIO}), sin nada del juego: se puede
 * (y se debe) usar fuera del hilo del juego.
 */
public final class Imagenes {

    private Imagenes() {}

    static {
        // sin archivos temporales: todo en memoria
        ImageIO.setUseCache(false);
    }

    /** Lo más pequeño que puede medir una foto por cada lado. */
    public static final int MIN_LADO = 16;

    /** Unos bytes que no son un JPEG que se pueda usar. */
    public static final class NoVale extends Exception {
        public NoVale(String motivo) {
            super(motivo);
        }
    }

    /**
     * Lee un JPEG comprobando antes, solo con la cabecera, que es un JPEG y que sus medidas están entre
     * {@link #MIN_LADO} y {@code maxLado}: así un archivo pequeño que dice medir 60000×60000 no llega a descomprimirse.
     *
     * @return la imagen (en RGB)
     * @throws NoVale si no es un JPEG, si mide de más o de menos, o si está roto
     */
    public static BufferedImage leerJpeg(byte[] datos, int maxLado) throws NoVale {
        if (datos == null || datos.length < 4 || (datos[0] & 0xFF) != 0xFF || (datos[1] & 0xFF) != 0xD8 || (datos[2] & 0xFF) != 0xFF)
            throw new NoVale("no_jpeg");
        // tiene que acabar donde acaba un JPEG: ni cortado a medias ni con otra cosa pegada detrás
        if ((datos[datos.length - 2] & 0xFF) != 0xFF || (datos[datos.length - 1] & 0xFF) != 0xD9) throw new NoVale("no_jpeg");
        ImageReader lector = null;
        try (ImageInputStream entrada = ImageIO.createImageInputStream(new ByteArrayInputStream(datos))) {
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(entrada);
            while (lectores.hasNext()) {
                ImageReader l = lectores.next();
                if (l.getFormatName().equalsIgnoreCase("jpeg") || l.getFormatName().equalsIgnoreCase("jpg")) {
                    lector = l;
                    break;
                }
            }
            if (lector == null) throw new NoVale("no_jpeg");
            lector.setInput(entrada, true, true);
            // el lector se traga datos dañados con solo un aviso: aquí un aviso es un JPEG roto
            boolean[] aviso = {false};
            lector.addIIOReadWarningListener((origen, texto) -> aviso[0] = true);
            int w = lector.getWidth(0), h = lector.getHeight(0);
            if (w < MIN_LADO || h < MIN_LADO || w > maxLado || h > maxLado) throw new NoVale("medidas");
            BufferedImage leida = lector.read(0);
            if (aviso[0] || leida == null || leida.getWidth() != w || leida.getHeight() != h) throw new NoVale("no_jpeg");
            return rgb(leida);
        } catch (IOException | RuntimeException e) {
            throw new NoVale("no_jpeg");
        } finally {
            if (lector != null) lector.dispose();
        }
    }

    /** La misma imagen en {@code TYPE_INT_RGB} (la que sabe escribir el compresor JPEG). */
    public static BufferedImage rgb(BufferedImage img) {
        if (img.getType() == BufferedImage.TYPE_INT_RGB) return img;
        BufferedImage r = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        int[] px = img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
        r.setRGB(0, 0, img.getWidth(), img.getHeight(), px, 0, img.getWidth());
        return r;
    }

    /** Una imagen RGB con esos píxeles (0xRRGGBB, fila a fila). */
    public static BufferedImage deEnteros(int[] px, int w, int h) {
        BufferedImage r = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        r.setRGB(0, 0, w, h, px, 0, w);
        return r;
    }

    public static int[] enteros(BufferedImage img) {
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** Las medidas que caben en un cuadro de {@code lado}×{@code lado} sin deformar (nunca más grandes que las de antes). */
    public static int[] caben(int w, int h, int lado) {
        if (w <= lado && h <= lado) return new int[]{w, h};
        double f = (double) lado / Math.max(w, h);
        return new int[]{Math.max(1, (int) Math.round(w * f)), Math.max(1, (int) Math.round(h * f))};
    }

    /**
     * Reescala con buena calidad: cada píxel nuevo es la media de los que caen debajo (con su parte de los del borde).
     * Para reducir no deja dientes de sierra ni parpadeos, al contrario que coger el píxel más cercano.
     */
    public static int[] reescalar(int[] px, int w, int h, int nw, int nh) {
        if (nw == w && nh == h) return px.clone();
        // primero en horizontal (w → nw), luego en vertical (h → nh), con sumas en coma flotante por canal
        float[] tmp = new float[nw * h * 3];
        double fx = (double) w / nw;
        for (int x = 0; x < nw; x++) {
            double x0 = x * fx, x1 = x0 + fx;
            int a = (int) Math.floor(x0), b = Math.min(w, (int) Math.ceil(x1));
            for (int y = 0; y < h; y++) {
                double r = 0, g = 0, bl = 0, peso = 0;
                for (int sx = a; sx < b; sx++) {
                    double p = Math.min(x1, sx + 1) - Math.max(x0, sx);
                    if (fx < 1) p = 1;
                    if (p <= 0) continue;
                    int c = px[y * w + Math.min(w - 1, sx)];
                    r += ((c >> 16) & 0xFF) * p;
                    g += ((c >> 8) & 0xFF) * p;
                    bl += (c & 0xFF) * p;
                    peso += p;
                }
                if (peso == 0) {
                    int c = px[y * w + Math.min(w - 1, a)];
                    r = (c >> 16) & 0xFF;
                    g = (c >> 8) & 0xFF;
                    bl = c & 0xFF;
                    peso = 1;
                }
                int k = (y * nw + x) * 3;
                tmp[k] = (float) (r / peso);
                tmp[k + 1] = (float) (g / peso);
                tmp[k + 2] = (float) (bl / peso);
            }
        }
        int[] fuera = new int[nw * nh];
        double fy = (double) h / nh;
        for (int y = 0; y < nh; y++) {
            double y0 = y * fy, y1 = y0 + fy;
            int a = (int) Math.floor(y0), b = Math.min(h, (int) Math.ceil(y1));
            for (int x = 0; x < nw; x++) {
                double r = 0, g = 0, bl = 0, peso = 0;
                for (int sy = a; sy < b; sy++) {
                    double p = Math.min(y1, sy + 1) - Math.max(y0, sy);
                    if (fy < 1) p = 1;
                    if (p <= 0) continue;
                    int k = (Math.min(h - 1, sy) * nw + x) * 3;
                    r += tmp[k] * p;
                    g += tmp[k + 1] * p;
                    bl += tmp[k + 2] * p;
                    peso += p;
                }
                if (peso == 0) {
                    int k = (Math.min(h - 1, a) * nw + x) * 3;
                    r = tmp[k];
                    g = tmp[k + 1];
                    bl = tmp[k + 2];
                    peso = 1;
                }
                fuera[y * nw + x] = (canal(r / peso) << 16) | (canal(g / peso) << 8) | canal(bl / peso);
            }
        }
        return fuera;
    }

    private static int canal(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /** Comprime a JPEG con esa calidad (de 0 a 1). */
    public static byte[] jpeg(BufferedImage img, float calidad) {
        Iterator<ImageWriter> escritores = ImageIO.getImageWritersByFormatName("jpeg");
        if (!escritores.hasNext()) throw new IllegalStateException("No hay compresor JPEG en este Java");
        ImageWriter w = escritores.next();
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(salida)) {
            ImageWriteParam p = w.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(calidad);
            w.setOutput(ios);
            w.write(null, new IIOImage(rgb(img), null, null), p);
        } catch (IOException e) {
            throw new IllegalStateException("No se ha podido comprimir la imagen", e);
        } finally {
            w.dispose();
        }
        return salida.toByteArray();
    }

    /**
     * Comprime a JPEG con la mejor calidad (empezando por {@code calidad}) que quepa en {@code maxBytes}. Si ni con la
     * calidad más baja cabe, devuelve null.
     */
    public static byte[] jpegQueQuepa(BufferedImage img, float calidad, int maxBytes) {
        for (float q = calidad; q >= 0.3F; q -= 0.07F) {
            byte[] b = jpeg(img, q);
            if (b.length <= maxBytes) return b;
        }
        return null;
    }

    /** La miniatura de una imagen: cabe en {@code lado}×{@code lado} y su JPEG ocupa como mucho {@code maxBytes}. */
    public static byte[] miniatura(BufferedImage img, int lado, int maxBytes) {
        int[] m = caben(img.getWidth(), img.getHeight(), lado);
        BufferedImage peq = deEnteros(reescalar(enteros(img), img.getWidth(), img.getHeight(), m[0], m[1]), m[0], m[1]);
        byte[] b = jpegQueQuepa(peq, 0.85F, maxBytes);
        if (b != null) return b;
        // una imagen muy rara (puro ruido): más pequeña
        int[] m2 = caben(m[0], m[1], lado / 2);
        BufferedImage peq2 = deEnteros(reescalar(enteros(peq), m[0], m[1], m2[0], m2[1]), m2[0], m2[1]);
        return jpeg(peq2, 0.5F);
    }
}
