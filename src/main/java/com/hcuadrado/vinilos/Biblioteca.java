package com.hcuadrado.vinilos;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hcuadrado.vinilos.audio.Duracion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Lee los discos de la carpeta {@code vinilos}. No depende de clases de Minecraft. */
public final class Biblioteca {
    private static final Logger LOG = LoggerFactory.getLogger("vinilos");
    private static final List<String> POR_DEFECTO = List.of("material_defectuoso", "yo_minoria_absoluta");
    private static final Pattern NUMERO = Pattern.compile("^(?:\\d{1,2}-)?(\\d{1,3})(?!\\d)[\\s._\\-)]*(.*)$");

    private static volatile Map<String, Album> albumes = Map.of();
    private static volatile int version;

    private Biblioteca() {}

    public static Collection<Album> todos() {
        return albumes.values();
    }

    public static Album buscar(String id) {
        return id == null ? null : albumes.get(id);
    }

    /** Cambia con cada recarga, para que el cliente sepa cuándo tirar las portadas antiguas. */
    public static int version() {
        return version;
    }

    public static void cargar(Path raiz) {
        Map<String, Album> nuevos = new LinkedHashMap<>();
        try {
            if (Files.notExists(raiz)) crearCarpetaInicial(raiz);
            List<Path> carpetas;
            try (Stream<Path> s = Files.list(raiz)) {
                carpetas = s.filter(Files::isDirectory)
                        .filter(p -> !p.getFileName().toString().startsWith(".")).sorted().toList();
            }
            for (Path carpeta : carpetas) {
                try {
                    Album a = leerAlbum(carpeta);
                    if (!a.canciones().isEmpty()) nuevos.put(a.id(), a);
                } catch (Exception e) {
                    LOG.error("No se pudo leer el disco {}", carpeta, e);
                }
            }
        } catch (IOException e) {
            LOG.error("No se pudo leer la carpeta {}", raiz, e);
        }
        albumes = Collections.unmodifiableMap(nuevos);
        version++;
        LOG.info("Vinilos: {} discos, {} canciones con audio", nuevos.size(),
                nuevos.values().stream().mapToInt(Album::conAudio).sum());
    }

    private static void crearCarpetaInicial(Path raiz) throws IOException {
        Files.createDirectories(raiz);
        copiar("LEEME.txt", raiz.resolve("LEEME.txt"));
        for (String id : POR_DEFECTO) {
            Files.createDirectories(raiz.resolve(id));
            copiar(id + "/disco.json", raiz.resolve(id).resolve("disco.json"));
        }
    }

    private static void copiar(String recurso, Path destino) throws IOException {
        try (InputStream in = Biblioteca.class.getResourceAsStream("/vinilos_por_defecto/" + recurso)) {
            if (in == null) throw new IOException("Falta el recurso " + recurso);
            Files.copy(in, destino);
        }
    }

    static Album leerAlbum(Path carpeta) throws IOException {
        String id = carpeta.getFileName().toString();
        String titulo = id;
        String artista = "";
        int guion = id.indexOf(" - ");
        if (guion > 0) {
            artista = id.substring(0, guion).trim();
            titulo = id.substring(guion + 3).trim();
        }
        int color = colorPara(id);
        List<String> titulos = new ArrayList<>();

        Path json = carpeta.resolve("disco.json");
        if (Files.exists(json)) {
            String texto = Files.readString(json, StandardCharsets.UTF_8);
            if (texto.startsWith("\uFEFF")) texto = texto.substring(1); // el Bloc de notas puede añadir BOM
            JsonObject o = new Gson().fromJson(texto, JsonObject.class);
            if (o != null) {
                titulo = cadena(o, "titulo", titulo);
                artista = cadena(o, "artista", artista);
                String c = cadena(o, "color", null);
                if (c != null) {
                    try {
                        color = Integer.parseInt(c.replace("#", "").trim(), 16) & 0xFFFFFF;
                    } catch (NumberFormatException e) {
                        LOG.warn("Color no válido en {}: {}", json, c);
                    }
                }
                if (o.get("canciones") instanceof JsonArray lista) {
                    for (JsonElement e : lista) titulos.add(e.getAsString());
                }
            }
        }

        List<Path> audios = new ArrayList<>();
        Path portada = null;
        List<Path> archivos;
        try (Stream<Path> s = Files.list(carpeta)) {
            archivos = s.filter(Files::isRegularFile).sorted().toList();
        }
        for (Path p : archivos) {
            String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (Duracion.esAudio(n)) {
                audios.add(p);
            } else if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")) {
                if (portada == null || n.startsWith("portada.")) portada = p;
            }
        }
        return new Album(id, titulo, artista, color, portada, emparejar(titulos, audios));
    }

    /** Une títulos y archivos: primero por nombre exacto, luego por número y al final por parecido. */
    private static List<Cancion> emparejar(List<String> titulos, List<Path> audios) {
        List<Path> libres = new ArrayList<>(audios);
        libres.sort((a, b) -> {
            int c = Integer.compare(orden(a), orden(b));
            return c != 0 ? c : a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString());
        });
        Path[] elegido = new Path[titulos.size()];
        for (int ronda = 0; ronda < 3; ronda++) {
            for (int i = 0; i < elegido.length; i++) {
                if (elegido[i] != null) continue;
                String t = normalizar(titulos.get(i));
                for (Path p : libres) {
                    String n = normalizar(sinNumero(p));
                    boolean vale = switch (ronda) {
                        case 0 -> !t.isEmpty() && n.equals(t);
                        case 1 -> numero(p) == i + 1;
                        default -> !t.isEmpty() && n.contains(t);
                    };
                    if (vale) {
                        elegido[i] = p;
                        libres.remove(p);
                        break;
                    }
                }
            }
        }
        List<Cancion> res = new ArrayList<>();
        for (int i = 0; i < elegido.length; i++) res.add(crear(titulos.get(i), elegido[i]));
        for (Path p : libres) res.add(crear(sinNumero(p), p));
        return List.copyOf(res);
    }

    private static Cancion crear(String titulo, Path archivo) {
        if (archivo == null) return new Cancion(titulo, null, 0);
        try {
            return new Cancion(titulo, archivo, Duracion.segundos(archivo));
        } catch (Exception e) {
            LOG.warn("No se pudo leer el audio {}: {}", archivo, e.toString());
            return new Cancion(titulo, null, 0);
        }
    }

    private static String base(Path p) {
        String n = p.getFileName().toString();
        return n.substring(0, n.lastIndexOf('.'));
    }

    private static int numero(Path p) {
        Matcher m = NUMERO.matcher(base(p));
        return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    }

    private static int orden(Path p) {
        int n = numero(p);
        return n < 0 ? Integer.MAX_VALUE : n;
    }

    private static String sinNumero(Path p) {
        Matcher m = NUMERO.matcher(base(p));
        return m.matches() && !m.group(2).isBlank() ? m.group(2).trim() : base(p);
    }

    private static String normalizar(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String cadena(JsonObject o, String clave, String defecto) {
        JsonElement e = o.get(clave);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : defecto;
    }

    private static int colorPara(String id) {
        int[] colores = {0xC9503F, 0xD99A3D, 0x6FA84F, 0x3F8FA8, 0x5B63C0, 0x9C57B0, 0xC4618C, 0xB8B8B8};
        return colores[Math.floorMod(id.hashCode(), colores.length)];
    }
}
