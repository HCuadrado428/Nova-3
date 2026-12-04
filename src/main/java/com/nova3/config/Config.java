package com.nova3.config;

import com.nova3.Nova3;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * La configuración del servidor: {@code config/nova3-servidor.toml}.
 *
 * <p>Es un archivo de líneas {@code clave = valor}, con un comentario en español encima de cada una. Cada sistema
 * define sus opciones al registrarse ({@link #definirBool}, {@link #definirEntero}, {@link #definirTexto}) y las lee con
 * {@link #bool}, {@link #entero} y {@link #texto}. Reglas:
 * <ul>
 *   <li>si falta una opción, se añade con su valor por defecto y lo demás no se toca;</li>
 *   <li>un valor ilegible o fuera de rango vuelve al valor por defecto (y se avisa en el registro);</li>
 *   <li>las claves que esta versión no conoce se conservan al final del archivo;</li>
 *   <li>las opciones de texto se escriben entre comillas, para que el archivo sea TOML válido, y al leer valen con
 *       comillas (dobles o simples) o sin ellas: un archivo de antes, sin comillas, se lee igual y se deja ya bien escrito.</li>
 * </ul>
 * El archivo solo se reescribe cuando hace falta repararlo o completarlo.
 */
public final class Config {

    /** La del servidor. Se carga al arrancar el servidor (también el de un mundo de un jugador). */
    public static final Config SERVIDOR = new Config();

    /** Lo máximo que mide una opción de texto. */
    public static final int MAX_TEXTO = 1024;

    private record Opcion(String clave, boolean esBool, Object porDefecto, int min, int max, String comentario) {
        boolean esTexto() {
            return porDefecto instanceof String;
        }
    }

    private final Map<String, Opcion> opciones = new LinkedHashMap<>();
    private final Map<String, Object> valores = new HashMap<>();

    public void definirBool(String clave, boolean porDefecto, String comentario) {
        opciones.put(clave, new Opcion(clave, true, porDefecto, 0, 0, comentario));
        valores.putIfAbsent(clave, porDefecto);
    }

    public void definirEntero(String clave, int porDefecto, int min, int max, String comentario) {
        opciones.put(clave, new Opcion(clave, false, porDefecto, min, max, comentario + " (de " + min + " a " + max + ")"));
        valores.putIfAbsent(clave, porDefecto);
    }

    /** Una opción de texto en una sola línea (una lista separada por comas, por ejemplo). Quien la lee decide qué vale. */
    public void definirTexto(String clave, String porDefecto, String comentario) {
        opciones.put(clave, new Opcion(clave, false, porDefecto, 0, 0, comentario));
        valores.putIfAbsent(clave, porDefecto);
    }

    public String texto(String clave) {
        return valores.get(clave) instanceof String t ? t : "";
    }

    public boolean bool(String clave) {
        return valores.get(clave) instanceof Boolean b && b;
    }

    public int entero(String clave) {
        return valores.get(clave) instanceof Integer i ? i : 0;
    }

    /** Las claves que hay, en el orden en que se definieron. */
    public List<String> claves() {
        return new ArrayList<>(opciones.keySet());
    }

    /** Cambia una opción si la clave existe y el valor vale. No toca el archivo. */
    public boolean fijar(String clave, String texto) {
        Opcion o = opciones.get(clave);
        Object v = o == null ? null : leer(o, texto);
        if (v == null) return false;
        valores.put(clave, v);
        return true;
    }

    /** El valor de ese texto para esa opción, o null si no vale. */
    private static Object leer(Opcion o, String texto) {
        String t = texto.trim();
        if (o.esBool()) return t.equals("true") ? Boolean.TRUE : t.equals("false") ? Boolean.FALSE : null;
        if (o.esTexto()) return t.length() <= MAX_TEXTO && t.indexOf('\n') < 0 && t.indexOf('\r') < 0 ? t : null;
        try {
            int n = Integer.parseInt(t);
            return n >= o.min() && n <= o.max() ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Ese texto como cadena de TOML: entre comillas dobles, con las comillas y las barras de dentro escapadas. */
    private static String entreComillas(String texto) {
        return "\"" + texto.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Lo que hay dentro de una cadena de TOML (comillas dobles, con escapes, o simples, tal cual), o null si ese texto no va entre comillas. */
    private static String sinComillas(String texto) {
        int largo = texto.length();
        if (largo >= 2 && texto.charAt(0) == '\'' && texto.charAt(largo - 1) == '\'') return texto.substring(1, largo - 1);
        if (largo < 2 || texto.charAt(0) != '"' || texto.charAt(largo - 1) != '"') return null;
        StringBuilder b = new StringBuilder();
        for (int i = 1; i < largo - 1; i++) {
            char c = texto.charAt(i);
            // tras una barra, lo que venga va tal cual (una comilla, otra barra)
            if (c == '\\' && i + 1 < largo - 1) c = texto.charAt(++i);
            b.append(c);
        }
        return b.toString();
    }

    /** Lee el archivo (si no existe o le falta algo, lo escribe). Nunca falla: en el peor caso quedan los valores por defecto. */
    public void cargar(Path archivo) {
        Map<String, String> leido = new LinkedHashMap<>();
        boolean reparar = !Files.isRegularFile(archivo);
        if (!reparar) {
            try {
                for (String linea : Files.readAllLines(archivo, StandardCharsets.UTF_8)) {
                    String l = linea.trim();
                    if (l.isEmpty() || l.startsWith("#")) continue;
                    int igual = l.indexOf('=');
                    String clave = igual <= 0 ? "" : l.substring(0, igual).trim();
                    if (clave.isEmpty()) {
                        Nova3.LOG.warn("Configuración: no entiendo la línea «{}» de {}", linea, archivo.getFileName());
                        reparar = true;
                        continue;
                    }
                    leido.put(clave, l.substring(igual + 1).trim());
                }
            } catch (IOException e) {
                Nova3.LOG.error("Configuración: no se puede leer {}, se usan los valores por defecto", archivo, e);
                return;
            }
        }
        for (Opcion o : opciones.values()) {
            String texto = leido.get(o.clave());
            if (texto != null && o.esTexto()) {
                // un texto sin comillas (de una versión anterior) vale, pero el archivo se deja ya como TOML válido
                String suelto = sinComillas(texto);
                if (suelto == null) {
                    suelto = texto;
                    reparar = true;
                }
                texto = suelto;
            }
            Object v = texto == null ? null : leer(o, texto);
            if (v == null) {
                if (texto != null)
                    Nova3.LOG.warn("Configuración: «{} = {}» no vale, se queda en {}", o.clave(), texto, o.porDefecto());
                v = o.porDefecto();
                reparar = true;
            }
            valores.put(o.clave(), v);
        }
        if (reparar) escribir(archivo, leido);
    }

    private void escribir(Path archivo, Map<String, String> leido) {
        List<String> lineas = new ArrayList<>();
        lineas.add("# Nova 3 · configuración del servidor");
        lineas.add("# Cada opción lleva encima qué hace. Si borras una línea, vuelve con su valor por defecto.");
        lineas.add("# Los cambios se aplican al reiniciar el servidor.");
        for (Opcion o : opciones.values()) {
            lineas.add("");
            lineas.add("# " + o.comentario());
            lineas.add(o.clave() + " = " + (o.esTexto() ? entreComillas(String.valueOf(valores.get(o.clave()))) : valores.get(o.clave())));
        }
        List<String> ajenas = new ArrayList<>();
        leido.forEach((clave, valor) -> {
            if (!opciones.containsKey(clave)) ajenas.add(clave + " = " + valor);
        });
        if (!ajenas.isEmpty()) {
            lineas.add("");
            lineas.add("# Opciones que esta versión del mod no conoce (se dejan como están)");
            lineas.addAll(ajenas);
        }
        try {
            if (archivo.getParent() != null) Files.createDirectories(archivo.getParent());
            Files.write(archivo, lineas, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Nova3.LOG.error("Configuración: no se puede escribir {}", archivo, e);
        }
    }
}
