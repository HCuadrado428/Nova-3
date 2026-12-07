package com.nova3.movil.llamadas;

/**
 * Lo poco que el servidor mira de un fotograma de videollamada sin descomprimirlo (cada uno se reenvía tal cual, y
 * descomprimirlos todos costaría demasiado): que tenga forma de JPEG y lo que mide. Java puro.
 */
public final class Jpeg {

    private Jpeg() {}

    /**
     * Lo que mide ese JPEG ({@code {ancho, alto}}), leído de su cabecera, o null si no empieza y acaba como un JPEG o
     * su cabecera no se entiende.
     */
    public static int[] medida(byte[] d) {
        if (d == null || d.length < 4) return null;
        if ((d[0] & 0xFF) != 0xFF || (d[1] & 0xFF) != 0xD8) return null;
        if ((d[d.length - 2] & 0xFF) != 0xFF || (d[d.length - 1] & 0xFF) != 0xD9) return null;
        int i = 2;
        while (i + 4 <= d.length) {
            if ((d[i] & 0xFF) != 0xFF) return null;
            int marca = d[i + 1] & 0xFF;
            // relleno entre marcas
            if (marca == 0xFF) {
                i++;
                continue;
            }
            // marcas sin longitud
            if (marca == 0x01 || (marca >= 0xD0 && marca <= 0xD7)) {
                i += 2;
                continue;
            }
            if (marca == 0xD9 || marca == 0xDA) return null;
            int largo = ((d[i + 2] & 0xFF) << 8) | (d[i + 3] & 0xFF);
            if (largo < 2 || i + 2 + largo > d.length) return null;
            boolean sof = marca >= 0xC0 && marca <= 0xCF && marca != 0xC4 && marca != 0xC8 && marca != 0xCC;
            if (sof) {
                if (largo < 7) return null;
                int alto = ((d[i + 5] & 0xFF) << 8) | (d[i + 6] & 0xFF);
                int ancho = ((d[i + 7] & 0xFF) << 8) | (d[i + 8] & 0xFF);
                return ancho > 0 && alto > 0 ? new int[]{ancho, alto} : null;
            }
            i += 2 + largo;
        }
        return null;
    }
}
