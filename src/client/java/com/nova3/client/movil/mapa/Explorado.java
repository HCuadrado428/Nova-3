package com.nova3.client.movil.mapa;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.client.movil.ui.RanurasTextura;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * El mapa de lo explorado, en el cliente. No pregunta nada al servidor: mira los chunks que este cliente tiene
 * cargados de verdad y pinta cada columna con el color del mapa del juego ({@link MapColor}) del bloque de arriba, con
 * el mismo relieve que un mapa de papel (más claro si sube respecto a la de su norte, más oscuro si baja; el agua, más
 * oscura cuanto más honda). En el Nether (y en cualquier dimensión con techo) no se mira nunca por encima del techo de
 * roca ni a través de la roca: cada columna empieza a la altura de la cabeza del jugador y solo baja por aire, así que
 * donde hay roca se pinta roca y nunca sale una sala escondida detrás.
 *
 * <p><b>Sin tirones.</b> Cada tic se leen como mucho {@link #COLUMNAS_POR_TIC} columnas (chunks enteros), primero los
 * que aún no se han leído nunca y los más cercanos, y luego, cada vez menos a menudo según lo lejos que estén, los que
 * pueden haber cambiado. Los archivos se leen y escriben en un hilo aparte.
 *
 * <p><b>Regiones.</b> El mundo se parte en regiones de {@link #LADO}×{@link #LADO} bloques; cada una guarda un byte por
 * columna (el color empaquetado del mapa del juego, 0 = sin explorar): 256 KiB. En memoria hay como mucho
 * {@link #MAX_REGIONES} (las que no se usan se guardan y se sueltan) y, de ellas, solo tienen textura las que se están
 * dibujando: una textura que lleva un rato sin dibujarse se libera, y si hay más de {@link #MAX_TEXTURAS} se van las que
 * llevan más sin dibujarse, pero nunca una dibujada en este tic (si no, con muchas en pantalla se soltarían y se
 * volverían a hacer sin parar). Las texturas se cierran al soltarlas y sus nombres se reutilizan ({@link RanurasTextura}).
 *
 * <p>En disco van en la carpeta del juego: {@code nova3/mapa/<servidor o mundo>_<hash>/<dimensión>/r.<x>.<z>.dat} (el
 * hash, del nombre sin limpiar: así no se mezclan dos que solo se diferencian en mayúsculas, acentos o lo que pasa de 80
 * letras).
 */
public final class Explorado {

    private Explorado() {}

    public static final int LADO = 512;
    private static final int CHUNKS = LADO / 16;
    public static final int MAX_REGIONES = 40;
    /**
     * Las texturas que se tienen a la vez, como mucho (si no hay más dibujándose ahora). Con el zoom más lejano (1/8 de
     * píxel por bloque) la vista del mapa (132×186 píxeles) abarca 1056×1488 bloques: hasta 4×4 = 16 regiones a la vez.
     * 32 deja margen para lo que se acaba de ver al mover el mapa y para una vista algo más grande.
     */
    public static final int MAX_TEXTURAS = 32;
    /** Cuántas columnas se leen del mundo, como mucho, en cada tic (y nunca más de {@link #MAX_NANOS} de tiempo). */
    public static final int COLUMNAS_POR_TIC = 768;
    private static final long MAX_NANOS = 1_500_000L;
    /** Cuántas texturas nuevas se crean, y cuántas se suben, como mucho por fotograma. */
    private static final int CREAR_POR_FOTOGRAMA = 2, SUBIR_POR_FOTOGRAMA = 3;
    /** Tics sin dibujarse tras los que una textura se libera. */
    private static final int TICS_SIN_USO = 100;
    private static final int MAGIA = 0x4E334D50, VERSION = 1;

    /** Una región: los colores de sus columnas y, mientras se dibuja, su textura. */
    static final class Region {
        final int rx, rz;
        final byte[] colores;
        /** Cuándo se leyó cada chunk (tic del cliente; 0 = nunca en esta sesión). */
        final long[] leido = new long[CHUNKS * CHUNKS];
        boolean sinGuardar;
        DynamicTexture textura;
        ResourceLocation id;
        boolean subir;
        long dibujada, fotograma;

        Region(int rx, int rz, byte[] colores) {
            this.rx = rx;
            this.rz = rz;
            this.colores = colores;
        }

        void soltarTextura() {
            if (id != null) TEXTURAS.soltar(id, textura);
            id = null;
            textura = null;
        }
    }

    private static final LinkedHashMap<Long, Region> REGIONES = new LinkedHashMap<>(64, 0.75F, true);
    private static final RanurasTextura TEXTURAS = new RanurasTextura("mapa/r");
    /** Las que se están leyendo del disco y las que se sabe que no tienen archivo. */
    private static final Set<Long> LEYENDO = new HashSet<>(), SIN_ARCHIVO = new HashSet<>();
    /** Lo que ha terminado de leer el hilo del disco: {clave, colores (o null), generación}. */
    private static final ConcurrentLinkedQueue<Object[]> LEIDAS = new ConcurrentLinkedQueue<>();
    private static ExecutorService disco = nuevoDisco();
    /** Cambia cada vez que se cambia de servidor o dimensión: lo que llegue de antes se tira. */
    private static int generacion;
    /** Dónde se guarda ahora (servidor + dimensión), o null si no hay mundo. */
    private static Path carpeta;
    private static String dimension;
    private static long tics, ultimoGuardado;
    private static int creadas, subidas, visibles;
    /** Cuenta los fotogramas en los que se ha dibujado el mapa. */
    private static long fotogramas;
    /** Los chunks de alrededor, del más cercano al más lejano. */
    private static List<int[]> espiral;

    private static ExecutorService nuevoDisco() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "Nova3-Mapa");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        });
    }

    private static long clave(int rx, int rz) {
        return ((long) rx << 32) ^ (rz & 0xFFFFFFFFL);
    }

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> tic());
        ClientPlayConnectionEvents.DISCONNECT.register((conexion, mc) -> mc.execute(Explorado::cerrar));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            cerrar();
            disco.shutdown();
            try {
                disco.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    // ------------------------------------------------------------------ carpetas

    private static String limpio(String s) {
        String t = s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
        return t.length() > 80 ? t.substring(0, 80) : t;
    }

    /** El nombre de la carpeta de un servidor o mundo: limpio, y con un trozo del hash del nombre de verdad. */
    public static String nombreCarpeta(String n) {
        String hash;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(n.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            hash = java.util.HexFormat.of().formatHex(h, 0, 4);
        } catch (java.security.NoSuchAlgorithmException e) {
            hash = String.format("%08x", n.hashCode());
        }
        return limpio(n) + "_" + hash;
    }

    /** La carpeta de este servidor (por su dirección) o de este mundo de un jugador (por su carpeta). */
    private static Path carpetaServidor(Minecraft mc) {
        String n;
        if (mc.getSingleplayerServer() != null) {
            Path mundo = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            n = "mundo_" + (mundo.getFileName() == null ? "sin_nombre" : mundo.getFileName().toString());
        } else {
            ServerData s = mc.getCurrentServer();
            n = s != null ? "servidor_" + s.ip : "desconocido";
        }
        return mc.gameDirectory.toPath().resolve("nova3").resolve("mapa").resolve(nombreCarpeta(n));
    }

    private static Path archivo(Path dondeDim, int rx, int rz) {
        return dondeDim.resolve("r." + rx + "." + rz + ".dat");
    }

    // ------------------------------------------------------------------ disco

    private static byte[] leer(Path f) {
        if (!Files.isRegularFile(f)) return null;
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(f)))) {
            if (in.readInt() != MAGIA || in.readInt() > VERSION || in.readInt() != LADO) throw new IOException("no es un mapa de esta versión");
            byte[] colores = new byte[LADO * LADO];
            in.readFully(colores);
            return colores;
        } catch (IOException | RuntimeException e) {
            // se aparta, para no pisarlo al guardar, y se empieza esa región de cero
            try {
                Files.move(f, f.resolveSibling(f.getFileName() + ".roto"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignorado) {
                // da igual: se pisará
            }
            Nova3.LOG.warn("Mapa: no se puede leer {}: {}", f, e.toString());
            return null;
        }
    }

    private static void escribir(Path f, byte[] colores) {
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        try {
            Files.createDirectories(f.getParent());
            try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(tmp)))) {
                out.writeInt(MAGIA);
                out.writeInt(VERSION);
                out.writeInt(LADO);
                out.write(colores);
            }
            try {
                Files.move(tmp, f, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            Nova3.LOG.warn("Mapa: no se puede guardar {}: {}", f, e.toString());
        }
    }

    /** Manda a guardar esa región (una copia: se puede seguir pintando). */
    private static void guardar(Region r) {
        if (!r.sinGuardar || carpeta == null) return;
        r.sinGuardar = false;
        byte[] copia = r.colores.clone();
        Path f = archivo(carpeta, r.rx, r.rz);
        disco.execute(() -> escribir(f, copia));
    }

    private static void guardarTodo() {
        for (Region r : REGIONES.values()) guardar(r);
        ultimoGuardado = tics;
    }

    /** Se acabó este mundo (o esta dimensión): se guarda todo y se suelta. */
    private static void cerrar() {
        guardarTodo();
        for (Region r : REGIONES.values()) r.soltarTextura();
        REGIONES.clear();
        LEYENDO.clear();
        SIN_ARCHIVO.clear();
        LEIDAS.clear();
        generacion++;
        carpeta = null;
        dimension = null;
    }

    // ------------------------------------------------------------------ regiones

    /**
     * La región si está en memoria. Si no, la pide al disco (llegará en unos tics) y devuelve null; con {@code crear},
     * si se sabe que no tiene archivo, la crea vacía.
     */
    static Region region(int rx, int rz, boolean crear) {
        long k = clave(rx, rz);
        Region r = REGIONES.get(k);
        if (r != null || carpeta == null) return r;
        if (SIN_ARCHIVO.contains(k)) {
            if (!crear) return null;
            SIN_ARCHIVO.remove(k);
            return meter(new Region(rx, rz, new byte[LADO * LADO]));
        }
        if (LEYENDO.add(k)) {
            Path f = archivo(carpeta, rx, rz);
            int gen = generacion;
            disco.execute(() -> LEIDAS.add(new Object[]{k, leer(f), gen}));
        }
        return null;
    }

    private static Region meter(Region r) {
        REGIONES.put(clave(r.rx, r.rz), r);
        while (REGIONES.size() > MAX_REGIONES) {
            Iterator<Region> it = REGIONES.values().iterator();
            Region vieja = it.next();
            it.remove();
            guardar(vieja);
            vieja.soltarTextura();
        }
        return r;
    }

    private static void recogerLeidas() {
        Object[] l;
        while ((l = LEIDAS.poll()) != null) {
            if ((int) l[2] != generacion) continue;
            long k = (long) l[0];
            LEYENDO.remove(k);
            int rx = (int) (k >> 32), rz = (int) k;
            if (l[1] == null) SIN_ARCHIVO.add(k);
            else if (!REGIONES.containsKey(k)) meter(new Region(rx, rz, (byte[]) l[1]));
        }
    }

    /** Cuántas regiones hay en memoria y cuántas tienen textura (para la prueba y el registro). */
    public static int[] enMemoria() {
        int t = 0;
        for (Region r : REGIONES.values()) if (r.id != null) t++;
        return new int[]{REGIONES.size(), t};
    }

    // ------------------------------------------------------------------ leer el mundo

    private static List<int[]> espiral(int radio) {
        if (espiral == null || espiral.get(espiral.size() - 1)[2] != radio * radio) {
            List<int[]> l = new ArrayList<>();
            for (int dx = -radio; dx <= radio; dx++)
                for (int dz = -radio; dz <= radio; dz++)
                    if (dx * dx + dz * dz <= radio * radio) l.add(new int[]{dx, dz, dx * dx + dz * dz});
            l.sort((a, b) -> Integer.compare(a[2], b[2]));
            // la última entrada recuerda el radio para el que se hizo
            l.add(new int[]{0, 0, radio * radio});
            espiral = l;
        }
        return espiral;
    }

    /** Cada cuántos tics se vuelve a leer un chunk ya leído, según lo lejos que esté. */
    private static long cada(int d2) {
        return d2 <= 4 ? 60 : d2 <= 36 ? 400 : 1800;
    }

    private static void tic() {
        tics++;
        recogerLeidas();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel l = mc.level;
        if (l == null || mc.player == null) return;
        Path donde = carpetaServidor(mc).resolve(limpio(l.dimension().location().toString()));
        String dim = l.dimension().location().toString();
        if (!donde.equals(carpeta) || !dim.equals(dimension)) {
            cerrar();
            carpeta = donde;
            dimension = dim;
        }
        if (tics - ultimoGuardado > 600) guardarTodo();
        liberarTexturas();

        int pcx = mc.player.chunkPosition().x, pcz = mc.player.chunkPosition().z;
        int radio = Math.max(2, Math.min(16, mc.options.getEffectiveRenderDistance()));
        List<int[]> esp = espiral(radio);
        long inicio = System.nanoTime();
        int columnas = 0;
        // dos pasadas: primero lo que nunca se ha leído (de cerca a lejos), luego lo que toca repasar
        for (int pasada = 0; pasada < 2 && columnas < COLUMNAS_POR_TIC; pasada++) {
            for (int i = 0; i < esp.size() - 1 && columnas < COLUMNAS_POR_TIC; i++) {
                if (System.nanoTime() - inicio > MAX_NANOS) return;
                int[] o = esp.get(i);
                int cx = pcx + o[0], cz = pcz + o[1];
                Region r = region(Math.floorDiv(cx, CHUNKS), Math.floorDiv(cz, CHUNKS), false);
                int j = Math.floorMod(cx, CHUNKS) + Math.floorMod(cz, CHUNKS) * CHUNKS;
                long visto = r == null ? 0 : r.leido[j];
                if (pasada == 0 ? visto != 0 : tics - visto < cada(o[2])) continue;
                if (r == null && LEYENDO.contains(clave(Math.floorDiv(cx, CHUNKS), Math.floorDiv(cz, CHUNKS)))) continue;
                LevelChunk ch = l.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (ch == null || ch.isEmpty()) continue;
                if (r == null) r = region(Math.floorDiv(cx, CHUNKS), Math.floorDiv(cz, CHUNKS), true);
                if (r == null) continue;
                pintar(l, ch, r, mc.player.getBlockY());
                r.leido[j] = tics;
                columnas += 256;
            }
        }
    }

    /**
     * El bloque de arriba de una columna (lo que se ve desde el cielo) y su altura. Con techo (el Nether): se empieza a
     * la altura de la cabeza del jugador (nunca por encima del techo de roca); si ahí hay algo, se pinta eso, y si hay
     * aire se baja, solo por aire, hasta el suelo. Nunca se atraviesa nada: lo que hay detrás de la roca no sale.
     */
    private static int altura(ClientLevel l, LevelChunk ch, int x, int z, int yJugador, BlockPos.MutableBlockPos p) {
        int abajo = l.getMinBuildHeight();
        if (!l.dimensionType().hasCeiling()) return ch.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
        int techo = abajo + l.dimensionType().logicalHeight() - 6;
        int y = Math.min(yJugador + 1, techo);
        p.set(x, y, z);
        while (y > abajo && ch.getBlockState(p).isAir()) p.setY(--y);
        return y;
    }

    private static void pintar(ClientLevel l, LevelChunk ch, Region r, int yJugador) {
        int x0 = ch.getPos().getMinBlockX(), z0 = ch.getPos().getMinBlockZ(), abajo = l.getMinBuildHeight();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] norte = new int[16];
        // la fila de justo al norte es de otro chunk: si no está cargado, se toma la misma altura (sin relieve)
        LevelChunk n = l.getChunkSource().getChunk(ch.getPos().x, ch.getPos().z - 1, ChunkStatus.FULL, false);
        for (int x = 0; x < 16; x++)
            norte[x] = n != null && !n.isEmpty() ? altura(l, n, x0 + x, z0 - 1, yJugador, p) : Integer.MIN_VALUE;
        int ox = Math.floorMod(x0, LADO), oz = Math.floorMod(z0, LADO);
        boolean cambia = false;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int wx = x0 + x, wz = z0 + z;
                int y = altura(l, ch, wx, wz, yJugador, p);
                int hNorte = norte[x] == Integer.MIN_VALUE ? y : norte[x];
                norte[x] = y;
                // bajando hasta algo que tenga color (el cristal, por ejemplo, no tiene)
                p.set(wx, y, wz);
                BlockState st = ch.getBlockState(p);
                MapColor color = st.getMapColor(l, p);
                for (int bajado = 0; color == MapColor.NONE && y > abajo && bajado < 64; bajado++) {
                    p.setY(--y);
                    st = ch.getBlockState(p);
                    color = st.getMapColor(l, p);
                }
                byte empaquetado = 0;
                if (color != MapColor.NONE) {
                    MapColor.Brightness brillo;
                    if (!st.getFluidState().isEmpty()) {
                        int hondo = 0;
                        while (hondo < 10 && p.getY() > abajo && !ch.getBlockState(p).getFluidState().isEmpty()) {
                            p.setY(p.getY() - 1);
                            hondo++;
                        }
                        double d = hondo * 0.1 + ((wx + wz) & 1) * 0.2;
                        brillo = d < 0.5 ? MapColor.Brightness.HIGH : d > 0.9 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                    } else {
                        double d = (y - hNorte) + (((wx + wz) & 1) - 0.5) * 0.4;
                        brillo = d > 0.6 ? MapColor.Brightness.HIGH : d < -0.6 ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                    }
                    empaquetado = color.getPackedId(brillo);
                }
                int i = (oz + z) * LADO + ox + x;
                if (r.colores[i] != empaquetado) {
                    r.colores[i] = empaquetado;
                    cambia = true;
                    if (r.textura != null) r.textura.getPixels().setPixelRGBA(ox + x, oz + z, rgba(empaquetado));
                }
            }
        }
        if (cambia) {
            r.sinGuardar = true;
            r.subir = r.textura != null;
        }
    }

    /** El color (en el orden de las texturas del juego) de un byte del mapa; 0 = transparente. */
    static int rgba(byte empaquetado) {
        int b = empaquetado & 0xFF;
        return b < 4 ? 0 : MapColor.getColorFromPackedId(b);
    }

    /** Si esa columna se ha explorado (solo mira regiones que ya están en memoria). */
    public static boolean explorado(int x, int z) {
        Region r = REGIONES.get(clave(Math.floorDiv(x, LADO), Math.floorDiv(z, LADO)));
        return r != null && (r.colores[Math.floorMod(z, LADO) * LADO + Math.floorMod(x, LADO)] & 0xFF) >= 4;
    }

    /** Cuántas columnas exploradas hay en un cuadrado de ese radio alrededor de (x, z). */
    public static int explorados(int x, int z, int radio) {
        int n = 0;
        for (int i = x - radio; i <= x + radio; i++)
            for (int j = z - radio; j <= z + radio; j++)
                if (explorado(i, j)) n++;
        return n;
    }

    // ------------------------------------------------------------------ dibujar

    /** Si esa región se está dibujando: en este tic o en el último fotograma del mapa (por si van muy despacio). */
    private static boolean dibujadaAhora(Region r) {
        return tics - r.dibujada <= 1 || r.fotograma >= fotogramas - 1;
    }

    private static void liberarTexturas() {
        int conTextura = 0;
        for (Region r : REGIONES.values()) {
            if (r.id == null) continue;
            if (tics - r.dibujada > TICS_SIN_USO) r.soltarTextura();
            else conTextura++;
        }
        // si aun así hay demasiadas, fuera las que llevan más tiempo sin dibujarse (nunca una que se está dibujando)
        while (conTextura > MAX_TEXTURAS) {
            Region vieja = null;
            for (Region r : REGIONES.values())
                if (r.id != null && !dibujadaAhora(r) && (vieja == null || r.dibujada < vieja.dibujada)) vieja = r;
            if (vieja == null) break;
            vieja.soltarTextura();
            conTextura--;
        }
    }

    private static void crearTextura(Region r) {
        NativeImage img = new NativeImage(NativeImage.Format.RGBA, LADO, LADO, false);
        for (int z = 0; z < LADO; z++)
            for (int x = 0; x < LADO; x++) img.setPixelRGBA(x, z, rgba(r.colores[z * LADO + x]));
        r.textura = new DynamicTexture(img);
        r.id = TEXTURAS.registrar(r.textura);
        r.subir = false;
    }

    /** Empieza un fotograma: se reparten de nuevo los cupos de crear y subir texturas. */
    static void nuevoFotograma() {
        creadas = 0;
        subidas = 0;
        visibles = 0;
        fotogramas++;
    }

    /** Cuántas regiones con textura se dibujaron en el último fotograma del mapa (para la prueba). */
    public static int visibles() {
        return visibles;
    }

    /**
     * Dibuja lo explorado en el rectángulo (x0, y0, w, h) de la vista, con el centro en el bloque (cx, cz) y
     * {@code escala} píxeles de la vista por bloque. Quien llama pone el recorte.
     */
    static void dibujar(GuiGraphics g, double cx, double cz, float escala, int x0, int y0, int w, int h) {
        if (carpeta == null) return;
        double bx0 = cx - w / 2.0 / escala, bz0 = cz - h / 2.0 / escala, bx1 = cx + w / 2.0 / escala, bz1 = cz + h / 2.0 / escala;
        int rx0 = Math.floorDiv((int) Math.floor(bx0), LADO), rz0 = Math.floorDiv((int) Math.floor(bz0), LADO);
        int rx1 = Math.floorDiv((int) Math.floor(bx1), LADO), rz1 = Math.floorDiv((int) Math.floor(bz1), LADO);
        RenderSystem.enableBlend();
        for (int rx = rx0; rx <= rx1; rx++)
            for (int rz = rz0; rz <= rz1; rz++) {
                Region r = region(rx, rz, false);
                if (r == null) continue;
                r.dibujada = tics;
                r.fotograma = fotogramas;
                if (r.id == null) {
                    if (creadas >= CREAR_POR_FOTOGRAMA) continue;
                    creadas++;
                    crearTextura(r);
                } else if (r.subir && subidas < SUBIR_POR_FOTOGRAMA) {
                    subidas++;
                    r.textura.upload();
                    r.subir = false;
                }
                float sx = (float) (x0 + w / 2.0 + (rx * (double) LADO - cx) * escala);
                float sy = (float) (y0 + h / 2.0 + (rz * (double) LADO - cz) * escala);
                g.pose().pushPose();
                g.pose().translate(sx, sy, 0);
                g.pose().scale(escala, escala, 1);
                g.blit(r.id, 0, 0, 0, 0, LADO, LADO, LADO, LADO);
                g.pose().popPose();
                visibles++;
            }
    }

    /** La altura de la superficie en ese sitio, si el chunk está cargado ahora; si no, null. */
    public static Integer alturaCargada(int x, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        LevelChunk ch = mc.level.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        if (ch == null || ch.isEmpty()) return null;
        return altura(mc.level, ch, x, z, mc.player.getBlockY(), new BlockPos.MutableBlockPos()) + 1;
    }

    /** La dimensión cuyo mapa se está llevando ({@code minecraft:overworld}...), o null. */
    public static String dimension() {
        return dimension;
    }

    /** Para que se vea en las pruebas: lo que hay en memoria, en una línea. */
    public static String resumen() {
        int[] m = enMemoria();
        return "regiones=" + m[0] + " texturas=" + m[1] + " leyendo=" + LEYENDO.size() + " texturas_hechas=" + TEXTURAS.registradas()
                + " nombres=" + TEXTURAS.nombres();
    }

    /** Cuántas texturas de regiones se han hecho desde que se arrancó el juego (si crece sin parar, se están rehaciendo). */
    public static long texturasHechas() {
        return TEXTURAS.registradas();
    }

    /** El byte del mapa de esa columna (0 = sin explorar o región que no está en memoria). */
    public static int color(int x, int z) {
        Region r = REGIONES.get(clave(Math.floorDiv(x, LADO), Math.floorDiv(z, LADO)));
        return r == null ? 0 : r.colores[Math.floorMod(z, LADO) * LADO + Math.floorMod(x, LADO)] & 0xFF;
    }

    /**
     * Solo para la prueba en el juego: rellena con un dibujo las regiones de alrededor del jugador que no tienen nada
     * (ni en memoria ni en disco), para tener muchas regiones a la vista con el zoom más lejano. No se guardan.
     *
     * @return cuántas ha puesto
     */
    public static int regionesDePrueba(int radioX, int radioZ) {
        Minecraft mc = Minecraft.getInstance();
        if (carpeta == null || mc.player == null) return 0;
        int prx = Math.floorDiv(mc.player.getBlockX(), LADO), prz = Math.floorDiv(mc.player.getBlockZ(), LADO);
        byte agua = MapColor.WATER.getPackedId(MapColor.Brightness.NORMAL), hierba = MapColor.GRASS.getPackedId(MapColor.Brightness.NORMAL),
                arena = MapColor.SAND.getPackedId(MapColor.Brightness.HIGH);
        int puestas = 0;
        for (int rx = prx - radioX; rx <= prx + radioX; rx++)
            for (int rz = prz - radioZ; rz <= prz + radioZ; rz++) {
                long k = clave(rx, rz);
                if (REGIONES.containsKey(k) || LEYENDO.contains(k) || Files.exists(archivo(carpeta, rx, rz))) continue;
                byte[] c = new byte[LADO * LADO];
                for (int z = 0; z < LADO; z++)
                    for (int x = 0; x < LADO; x++) {
                        int dx = x - LADO / 2, dz = z - LADO / 2;
                        int d2 = dx * dx + dz * dz;
                        c[z * LADO + x] = d2 < 150 * 150 ? agua : d2 < 170 * 170 ? arena : hierba;
                    }
                SIN_ARCHIVO.remove(k);
                meter(new Region(rx, rz, c));
                puestas++;
            }
        return puestas;
    }

    static Map<Long, Region> regiones() {
        return REGIONES;
    }
}
