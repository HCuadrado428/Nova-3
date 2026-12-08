package com.nova3.pociones.voz;

import java.util.Random;

/**
 * Lo que las pociones de voz le hacen al chat escrito (Java puro). Se aplica en el servidor, en el decorador del chat
 * ({@code VocesPociones}), en el mismo orden que la voz ({@link TipoVoz}):
 * <ul>
 *   <li>tartamudeo: «ho-ho-hola, ¿q-q-qué tal?»;</li>
 *   <li>borrachera: letras bailadas, eses arrastradas, vocales largas y algún «*hic*»;</li>
 *   <li>ardilla: todo seguido y deprisa, «¡HolaQuéTal!!»;</li>
 *   <li>helio: vocales estiradas y en minúsculas, con «~»;</li>
 *   <li>robot: en mayúsculas, palabra a palabra, con «*BIP*»;</li>
 *   <li>ventilador: entrecortado, «hOlA qUé TaL»;</li>
 *   <li>risa: algún «jaja» entre palabras y «jajaja» al final;</li>
 *   <li>eco: la última palabra se repite, «...tal... tal».</li>
 * </ul>
 * Como en la voz, como mucho {@link CadenaVoz#MAX_EFECTOS} a la vez. Lo que sale nunca pasa de {@link #MAX_LARGO} caracteres.
 */
public final class ChatVoz {

    private ChatVoz() {}

    public static final int MAX_LARGO = 512;
    private static final String VOCALES = "aeiouáéíóúüAEIOUÁÉÍÓÚÜ";

    /** El texto como lo diría alguien con esas voces. Sin voces, igual. */
    public static String transformar(String texto, int clave, Random r) {
        if (clave == 0 || texto == null || texto.isEmpty()) return texto;
        clave = CadenaVoz.recortar(clave);
        String t = texto;
        if (TipoVoz.TARTAMUDEO.en(clave)) t = tartamudear(t, TipoVoz.TARTAMUDEO.fuerteEn(clave), r);
        if (TipoVoz.BORRACHERA.en(clave)) t = farfullar(t, TipoVoz.BORRACHERA.fuerteEn(clave), r);
        if (TipoVoz.ARDILLA.en(clave)) t = ardilla(t);
        if (TipoVoz.HELIO.en(clave)) t = helio(t, TipoVoz.HELIO.fuerteEn(clave), r);
        if (TipoVoz.ROBOT.en(clave)) t = robot(t);
        if (TipoVoz.VENTILADOR.en(clave)) t = ventilador(t);
        if (TipoVoz.RISA.en(clave)) t = reir(t, TipoVoz.RISA.fuerteEn(clave), r);
        if (TipoVoz.ECO.en(clave)) t = eco(t);
        return t.length() > MAX_LARGO ? t.substring(0, MAX_LARGO) : t;
    }

    private static boolean vocal(char c) {
        return VOCALES.indexOf(c) >= 0;
    }

    /** Recorre el texto palabra a palabra (letras seguidas); lo demás se copia tal cual. */
    private interface PorPalabra {
        void palabra(StringBuilder sale, String palabra);
    }

    private static String palabras(String t, PorPalabra f) {
        StringBuilder sale = new StringBuilder(t.length() * 2);
        int i = 0, n = t.length();
        while (i < n) {
            char c = t.charAt(i);
            if (!Character.isLetter(c)) {
                sale.append(c);
                i++;
                continue;
            }
            int j = i;
            while (j < n && Character.isLetter(t.charAt(j))) j++;
            f.palabra(sale, t.substring(i, j));
            i = j;
        }
        return sale.toString();
    }

    static String tartamudear(String t, boolean fuerte, Random r) {
        float prob = fuerte ? 0.6F : 0.35F;
        return palabras(t, (sale, p) -> {
            if (p.length() >= 2 && r.nextFloat() < prob) {
                String silaba = silaba(p);
                if (silaba.length() > 3 || r.nextFloat() < 0.4F) silaba = p.substring(0, 1);
                int veces = 1 + r.nextInt(fuerte ? 3 : 2);
                for (int k = 0; k < veces; k++) sale.append(silaba).append('-');
            }
            sale.append(p);
        });
    }

    /** La primera sílaba, a ojo: hasta la primera vocal (con las vocales seguidas). */
    static String silaba(String p) {
        int i = 0, n = p.length();
        while (i < n && !vocal(p.charAt(i))) i++;
        while (i < n && vocal(p.charAt(i))) i++;
        return i >= n ? p.substring(0, Math.min(2, n)) : p.substring(0, i);
    }

    static String farfullar(String t, boolean fuerte, Random r) {
        float k = fuerte ? 1.0F : 0.6F;
        int[] cuenta = {0};
        String s = palabras(t, (sale, p) -> {
            cuenta[0]++;
            if (r.nextFloat() < 0.5F * k) p = p.replaceFirst("s", "sh").replaceFirst("S", "Sh");
            if (p.length() >= 4 && r.nextFloat() < 0.55F * k) {
                int a = 1 + r.nextInt(p.length() - 2);
                char[] cs = p.toCharArray();
                char x = cs[a];
                cs[a] = cs[a + 1];
                cs[a + 1] = x;
                p = new String(cs);
            }
            if (r.nextFloat() < 0.35F * k) {
                int ult = -1;
                for (int q = 0; q < p.length(); q++)
                    if (vocal(p.charAt(q))) ult = q;
                if (ult >= 0) p = p.substring(0, ult + 1) + String.valueOf(p.charAt(ult)).repeat(1 + r.nextInt(2)) + p.substring(ult + 1);
            }
            sale.append(p);
            if (cuenta[0] % 4 == 0 && r.nextFloat() < 0.4F * k) sale.append(" *hic*");
        });
        return r.nextFloat() < 0.5F * k || !s.contains("*hic*") ? s + " *hic*" : s;
    }

    static String ardilla(String t) {
        StringBuilder sale = new StringBuilder();
        boolean mayus = true;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) {
                mayus = true;
                continue;
            }
            if (Character.isLetter(c)) {
                sale.append(mayus ? Character.toUpperCase(c) : Character.toLowerCase(c));
                mayus = false;
            } else sale.append(c);
        }
        return sale.append("!!").toString();
    }

    static String helio(String t, boolean fuerte, Random r) {
        String s = palabras(t.toLowerCase(java.util.Locale.ROOT), (sale, p) -> {
            int ult = -1;
            for (int q = 0; q < p.length(); q++)
                if (vocal(p.charAt(q))) ult = q;
            if (ult >= 0 && (fuerte || r.nextFloat() < 0.6F))
                p = p.substring(0, ult + 1) + String.valueOf(p.charAt(ult)).repeat(fuerte ? 2 : 1) + p.substring(ult + 1);
            sale.append(p);
        });
        return s + "~";
    }

    static String robot(String t) {
        StringBuilder sale = new StringBuilder();
        String limpio = t.toUpperCase(java.util.Locale.ROOT);
        for (String p : limpio.split("[^\\p{L}\\p{N}]+")) {
            if (p.isEmpty()) continue;
            sale.append(p).append(". ");
        }
        return sale.append("*BIP*").toString();
    }

    static String ventilador(String t) {
        StringBuilder sale = new StringBuilder(t.length());
        boolean arriba = false;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetter(c)) {
                sale.append(arriba ? Character.toUpperCase(c) : Character.toLowerCase(c));
                arriba = !arriba;
            } else sale.append(c);
        }
        return sale.toString();
    }

    static String reir(String t, boolean fuerte, Random r) {
        float prob = fuerte ? 0.35F : 0.15F;
        String s = palabras(t, (sale, p) -> {
            sale.append(p);
            if (r.nextFloat() < prob) sale.append(" jaja");
        });
        return s + " " + "ja".repeat(3 + r.nextInt(fuerte ? 4 : 2));
    }

    static String eco(String t) {
        String ultima = null;
        String[] trozos = t.split("[^\\p{L}\\p{N}*]+");
        for (int i = trozos.length - 1; i >= 0; i--)
            if (!trozos[i].isEmpty()) {
                ultima = trozos[i];
                break;
            }
        if (ultima == null) return t;
        String bajo = ultima.toLowerCase(java.util.Locale.ROOT);
        return t + "... " + bajo + "... " + bajo;
    }
}
