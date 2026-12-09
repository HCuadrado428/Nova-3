package com.nova3.pociones.voz;

import java.util.Arrays;
import java.util.List;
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
 * Como en la voz, como mucho {@link CadenaVoz#MAX_EFECTOS} a la vez. Lo que sale nunca pasa de {@link #MAX_LARGO} caracteres
 * (y al recortar no se parte un emoji ni ningún otro par sustituto).
 *
 * <p>El texto puede ir en trozos ({@link #transformar(List, int, Random)}): los trozos de texto de un mensaje con
 * estilos, para cambiar solo el texto y dejar cada estilo en su sitio. Cada voz cambia cada trozo por dentro y lo que
 * añade al final (el «~», el «*BIP*», las risas, el eco...) va pegado al último.
 */
public final class ChatVoz {

    private ChatVoz() {}

    public static final int MAX_LARGO = 512;
    private static final String VOCALES = "aeiouáéíóúüAEIOUÁÉÍÓÚÜ";

    /** El texto como lo diría alguien con esas voces. Sin voces, igual. */
    public static String transformar(String texto, int clave, Random r) {
        if (clave == 0 || texto == null || texto.isEmpty()) return texto;
        return transformar(List.of(texto), clave, r).get(0);
    }

    /** Lo mismo, con el texto en trozos: sale un trozo por cada uno que entra (alguno puede quedar vacío). */
    public static List<String> transformar(List<String> trozos, int clave, Random r) {
        if (clave == 0 || trozos == null || trozos.isEmpty()) return trozos;
        clave = CadenaVoz.recortar(clave);
        String[] t = trozos.toArray(new String[0]);
        int u = t.length - 1;
        if (TipoVoz.TARTAMUDEO.en(clave)) {
            boolean fuerte = TipoVoz.TARTAMUDEO.fuerteEn(clave);
            for (int i = 0; i <= u; i++) t[i] = tartamudear(t[i], fuerte, r);
        }
        if (TipoVoz.BORRACHERA.en(clave)) {
            boolean fuerte = TipoVoz.BORRACHERA.fuerteEn(clave);
            int[] cuenta = {0};
            for (int i = 0; i <= u; i++) t[i] = farfullar(t[i], fuerte, r, cuenta);
            if (r.nextFloat() < 0.5F * (fuerte ? 1.0F : 0.6F) || !String.join("", t).contains("*hic*")) t[u] += " *hic*";
        }
        if (TipoVoz.ARDILLA.en(clave)) {
            boolean[] mayus = {true};
            for (int i = 0; i <= u; i++) t[i] = ardilla(t[i], mayus);
            t[u] += "!!";
        }
        if (TipoVoz.HELIO.en(clave)) {
            boolean fuerte = TipoVoz.HELIO.fuerteEn(clave);
            for (int i = 0; i <= u; i++) t[i] = helio(t[i], fuerte, r);
            t[u] += "~";
        }
        if (TipoVoz.ROBOT.en(clave)) {
            for (int i = 0; i <= u; i++) t[i] = robot(t[i]);
            t[u] += "*BIP*";
        }
        if (TipoVoz.VENTILADOR.en(clave)) {
            boolean[] arriba = {false};
            for (int i = 0; i <= u; i++) t[i] = ventilador(t[i], arriba);
        }
        if (TipoVoz.RISA.en(clave)) {
            boolean fuerte = TipoVoz.RISA.fuerteEn(clave);
            for (int i = 0; i <= u; i++) t[i] = reir(t[i], fuerte, r);
            t[u] += " " + "ja".repeat(3 + r.nextInt(fuerte ? 4 : 2));
        }
        if (TipoVoz.ECO.en(clave)) t[u] += eco(String.join("", t));
        recortar(t, MAX_LARGO);
        return Arrays.asList(t);
    }

    /** Deja los trozos en {@code max} caracteres entre todos, sin partir un par sustituto. */
    static void recortar(String[] t, int max) {
        int queda = max;
        for (int i = 0; i < t.length; i++) {
            if (t[i].length() <= queda) {
                queda -= t[i].length();
                continue;
            }
            int corte = queda;
            if (corte > 0 && Character.isHighSurrogate(t[i].charAt(corte - 1))) corte--;
            t[i] = t[i].substring(0, corte);
            queda = 0;
        }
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

    /** Las letras bailadas y los «*hic*» de en medio ({@code cuenta}: palabras que van, entre trozos). */
    static String farfullar(String t, boolean fuerte, Random r, int[] cuenta) {
        float k = fuerte ? 1.0F : 0.6F;
        return palabras(t, (sale, p) -> {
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
    }

    static String ardilla(String t, boolean[] mayus) {
        StringBuilder sale = new StringBuilder();
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) {
                mayus[0] = true;
                continue;
            }
            if (Character.isLetter(c)) {
                sale.append(mayus[0] ? Character.toUpperCase(c) : Character.toLowerCase(c));
                mayus[0] = false;
            } else sale.append(c);
        }
        return sale.toString();
    }

    static String helio(String t, boolean fuerte, Random r) {
        return palabras(t.toLowerCase(java.util.Locale.ROOT), (sale, p) -> {
            int ult = -1;
            for (int q = 0; q < p.length(); q++)
                if (vocal(p.charAt(q))) ult = q;
            if (ult >= 0 && (fuerte || r.nextFloat() < 0.6F))
                p = p.substring(0, ult + 1) + String.valueOf(p.charAt(ult)).repeat(fuerte ? 2 : 1) + p.substring(ult + 1);
            sale.append(p);
        });
    }

    static String robot(String t) {
        StringBuilder sale = new StringBuilder();
        String limpio = t.toUpperCase(java.util.Locale.ROOT);
        for (String p : limpio.split("[^\\p{L}\\p{N}]+")) {
            if (p.isEmpty()) continue;
            sale.append(p).append(". ");
        }
        return sale.toString();
    }

    static String ventilador(String t, boolean[] arriba) {
        StringBuilder sale = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetter(c)) {
                sale.append(arriba[0] ? Character.toUpperCase(c) : Character.toLowerCase(c));
                arriba[0] = !arriba[0];
            } else sale.append(c);
        }
        return sale.toString();
    }

    static String reir(String t, boolean fuerte, Random r) {
        float prob = fuerte ? 0.35F : 0.15F;
        return palabras(t, (sale, p) -> {
            sale.append(p);
            if (r.nextFloat() < prob) sale.append(" jaja");
        });
    }

    /** Lo que el eco añade al final: «... palabra... palabra» con la última palabra (nada si no hay ninguna). */
    static String eco(String t) {
        String ultima = null;
        String[] trozos = t.split("[^\\p{L}\\p{N}*]+");
        for (int i = trozos.length - 1; i >= 0; i--)
            if (!trozos[i].isEmpty()) {
                ultima = trozos[i];
                break;
            }
        if (ultima == null) return "";
        String bajo = ultima.toLowerCase(java.util.Locale.ROOT);
        return "... " + bajo + "... " + bajo;
    }
}
