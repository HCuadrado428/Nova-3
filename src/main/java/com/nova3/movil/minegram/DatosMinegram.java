package com.nova3.movil.minegram;

import com.nova3.Nova3;
import com.nova3.movil.datos.ArchivoSeguro;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.PriorityQueue;
import java.util.Iterator;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Lo que Minegram guarda en el servidor: las publicaciones (con sus me gusta y sus comentarios) y el perfil de cada
 * jugador (su presentación, a quién sigue y sus avisos). Las fotos en sí no van aquí: una publicación apunta a una
 * foto de {@link com.nova3.movil.fotos.DatosFotos}. Va en {@code data/nova3_minegram.dat}, aparte de todo lo demás.
 *
 * <p>Lleva número de versión. Lo que venga de una versión más nueva, o que esta no entienda, se conserva tal cual al
 * volver a guardar (en el archivo, en cada publicación, comentario, perfil y aviso). Se comprueba al abrirlo
 * ({@link ArchivoSeguro}).
 *
 * <p><b>Al disco por tandas.</b> Igual que el índice de las fotos: cuando cambia, como mucho cada {@link #CADA_MS} ms
 * se prepara en el hilo del servidor y se escribe fuera de él ({@link #volcarSiToca}), a un temporal que luego ocupa su
 * sitio de una vez; además se guarda con el mundo y al parar. Cada copia lleva un número y nunca se escribe una más
 * vieja encima de una más nueva.
 *
 * <p><b>Sin copiar todo cada vez.</b> Cada publicación y cada perfil guardan su NBT ya hecho; al preparar el archivo
 * solo se rehace el de lo que ha cambiado desde la vez anterior ({@link #cambiado(Publicacion)},
 * {@link #cambiado(Perfil)}) y lo demás se reutiliza tal cual. Ese NBT no se toca nunca después de hecho (cuando algo
 * cambia se hace uno nuevo), así que el hilo del disco lo puede leer mientras el servidor sigue. En el hilo del
 * servidor queda solo juntar las listas (una referencia por publicación y perfil) y rehacer lo cambiado.
 * {@link #cambiado()} sin nada rehace todo la próxima vez (por si alguien cambia algo sin decir qué).
 *
 * <p>Esta clase solo guarda: las reglas (quién puede hacer qué) están en {@link Minegram}.
 */
public class DatosMinegram extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_minegram";
    private static final String[] PUB_CONOCIDAS = {"n", "autor", "foto", "ancho", "alto", "pie", "cuando", "megusta", "comentarios", "siguiente"};
    private static final String[] COM_CONOCIDAS = {"n", "autor", "texto", "cuando"};
    private static final String[] PERFIL_CONOCIDAS = {"id", "nombre", "bio", "sigue", "avisos", "siguiente", "visto"};
    private static final String[] AVISO_CONOCIDAS = {"n", "tipo", "pub", "quienes", "total", "cuando", "texto"};
    /** Cada cuánto se escribe, como mucho, el archivo mientras cambia. */
    public static final long CADA_MS = 5_000L;

    private static MinecraftServer revisado;
    private static DatosMinegram abiertos;
    private static long ultimoFallo, ultimoVolcado;
    private static final Object CERROJO = new Object();
    private static long versionEscrita, versionHecha;

    // ------------------------------------------------------------------ lo que se guarda

    /** Una publicación: una foto de su autor con su pie, sus me gusta y sus comentarios. */
    public static final class Publicacion {
        public final long n;
        public final UUID autor;
        public final String foto;
        public final int ancho, alto;
        public final String pie;
        public final long cuando;
        /** Quién le ha dado me gusta (en orden). */
        public final Set<UUID> megusta = new LinkedHashSet<>();
        /** Por su número (crece siempre). */
        public final TreeMap<Long, Comentario> comentarios = new TreeMap<>();
        public long siguiente = 1;
        /** Quién ha hecho ya saltar un aviso de me gusta (no se guarda: quitar y volver a dar no avisa otra vez). */
        final Set<UUID> avisados = new HashSet<>();
        private CompoundTag otros;
        private final List<Tag> comentariosRaros = new ArrayList<>();

        public Publicacion(long n, UUID autor, String foto, int ancho, int alto, String pie, long cuando) {
            this.n = n;
            this.autor = autor;
            this.foto = foto;
            this.ancho = ancho;
            this.alto = alto;
            this.pie = pie;
            this.cuando = cuando;
        }
    }

    /** Un comentario de una publicación. */
    public static final class Comentario {
        public final long n;
        public final UUID autor;
        public final String texto;
        public final long cuando;
        private CompoundTag otros;

        public Comentario(long n, UUID autor, String texto, long cuando) {
            this.n = n;
            this.autor = autor;
            this.texto = texto;
            this.cuando = cuando;
        }
    }

    /**
     * Un aviso, ya agrupado: «a Ana y 3 más les gusta tu foto». Mientras no se ha visto, lo que llega del mismo tipo y
     * de la misma publicación se junta en él (y pasa a ser el más nuevo).
     */
    public static final class Aviso {
        public long n;
        public final int tipo;
        /** La publicación de la que va (0 si es de seguir). */
        public final long pub;
        /** Quién, del más reciente al más viejo (como mucho {@link #QUIENES}). */
        public final LinkedList<UUID> quienes = new LinkedList<>();
        /** Cuánta gente distinta ha sido en total. */
        public int total;
        public long cuando;
        /** Lo último que se dijo (un comentario), cortado. */
        public String texto = "";
        private CompoundTag otros;

        public Aviso(long n, int tipo, long pub) {
            this.n = n;
            this.tipo = tipo;
            this.pub = pub;
        }
    }

    /** Cuánta gente se recuerda en cada aviso (los demás solo cuentan). */
    public static final int QUIENES = 20;

    /** El perfil de un jugador: se crea la primera vez que usa Minegram. */
    public static final class Perfil {
        public final UUID id;
        public String nombre;
        public String bio = "";
        /** A quién sigue. */
        public final Set<UUID> sigue = new LinkedHashSet<>();
        /** Sus avisos, del más viejo al más nuevo (por número). */
        public final Deque<Aviso> avisos = new ArrayDeque<>();
        public long siguiente = 1;
        /** El número del último aviso que ha visto. */
        public long visto;
        /** Quién ha hecho ya saltar un aviso de seguir (no se guarda). */
        final Set<UUID> seguidoresAvisados = new HashSet<>();
        private CompoundTag otros;
        private final List<Tag> avisosRaros = new ArrayList<>();

        public Perfil(UUID id, String nombre) {
            this.id = id;
            this.nombre = nombre;
        }

        /** Cuántos avisos tiene sin ver. */
        public int sinVer() {
            int n = 0;
            for (Aviso a : avisos)
                if (a.n > visto) n++;
            return n;
        }
    }

    private CompoundTag original = new CompoundTag();
    private final TreeMap<Long, Publicacion> publicaciones = new TreeMap<>();
    private final Map<UUID, Perfil> perfiles = new LinkedHashMap<>();
    private final List<Tag> pubsRaras = new ArrayList<>(), perfilesRaros = new ArrayList<>();
    private long siguiente = 1;
    // índices (no se guardan: salen de lo de arriba)
    private final Map<UUID, TreeMap<Long, Publicacion>> deCadaUno = new HashMap<>();
    private final Map<String, Publicacion> porFoto = new HashMap<>();
    private final Map<UUID, Set<UUID>> seguidores = new HashMap<>();
    // el NBT ya hecho de cada cosa (no se toca después de hecho) y lo que hay que rehacer
    private final Map<Long, CompoundTag> nbtPub = new HashMap<>();
    private final Map<UUID, CompoundTag> nbtPerfil = new HashMap<>();
    private final Set<Long> pubsCambiadas = new HashSet<>();
    private final Set<UUID> perfilesCambiados = new HashSet<>();
    private boolean todoCambiado = true;
    private int pubsRehechas, perfilesRehechos;

    // ------------------------------------------------------------------ abrir y escribir

    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosMinegram de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            ArchivoSeguro.comprobar(archivo(servidor));
        }
        DatosMinegram d = servidor.overworld().getDataStorage().computeIfAbsent(DatosMinegram::cargar, DatosMinegram::new, ARCHIVO);
        abiertos = d;
        return d;
    }

    static void cerrar() {
        revisado = null;
        abiertos = null;
    }

    /** Algo ha cambiado sin decir qué: la próxima vez se rehace todo. */
    public void cambiado() {
        todoCambiado = true;
        setDirty();
    }

    /** Esa publicación ha cambiado (me gusta, comentarios...). */
    public void cambiado(Publicacion p) {
        pubsCambiadas.add(p.n);
        setDirty();
    }

    /** Ese perfil ha cambiado (presentación, a quién sigue, avisos...). */
    public void cambiado(Perfil p) {
        perfilesCambiados.add(p.id);
        setDirty();
    }

    /** Cuántas publicaciones y perfiles se rehicieron la última vez que se preparó el archivo (para las pruebas). */
    public int[] rehechos() {
        return new int[]{pubsRehechas, perfilesRehechos};
    }

    private CompoundTag copia() {
        CompoundTag raiz = new CompoundTag();
        raiz.put("data", save(new CompoundTag()));
        NbtUtils.addCurrentDataVersion(raiz);
        return raiz;
    }

    private static boolean escribir(CompoundTag raiz, long version, Path destino) {
        synchronized (CERROJO) {
            if (version <= versionEscrita) return true;
            Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
            try {
                Files.createDirectories(destino.getParent());
                NbtIo.writeCompressed(raiz, temporal.toFile());
                ArchivoSeguro.mover(temporal, destino);
                versionEscrita = version;
                return true;
            } catch (IOException | RuntimeException e) {
                long ahora = System.currentTimeMillis();
                if (ahora - ultimoFallo > 60_000L) {
                    ultimoFallo = ahora;
                    Nova3.LOG.error("[Minegram] No se ha podido escribir {} (se sigue intentando)", destino, e);
                }
                return false;
            }
        }
    }

    /** Si ha cambiado y hace al menos {@link #CADA_MS} ms del último volcado, lo copia (aquí) y lo escribe en {@code disco}. */
    public static void volcarSiToca(MinecraftServer servidor, Executor disco) {
        DatosMinegram d = revisado == servidor ? abiertos : null;
        long ahora = net.minecraft.Util.getMillis();
        if (d == null || !d.isDirty() || ahora - ultimoVolcado < CADA_MS) return;
        ultimoVolcado = ahora;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        Path destino = archivo(servidor);
        d.setDirty(false);
        disco.execute(() -> {
            if (!escribir(raiz, version, destino)) servidor.execute(() -> d.setDirty(true));
        });
    }

    /** Lo escribe ahora mismo y en este hilo, si ha cambiado (al parar). @return si queda escrito */
    public static boolean volcarYa(MinecraftServer servidor) {
        DatosMinegram d = revisado == servidor ? abiertos : null;
        if (d == null || !d.isDirty()) return true;
        CompoundTag raiz = d.copia();
        long version = ++versionHecha;
        d.setDirty(false);
        boolean bien = escribir(raiz, version, archivo(servidor));
        if (!bien) d.setDirty(true);
        return bien;
    }

    @Override
    public void save(java.io.File archivo) {
        if (!isDirty()) return;
        CompoundTag raiz = copia();
        long version = ++versionHecha;
        setDirty(false);
        if (!escribir(raiz, version, archivo.toPath())) setDirty(true);
    }

    // ------------------------------------------------------------------ publicaciones

    public Publicacion publicacion(long n) {
        return publicaciones.get(n);
    }

    /** La publicación de esa foto, o null si no está publicada. */
    public Publicacion deFoto(String foto) {
        return foto == null ? null : porFoto.get(foto);
    }

    public Collection<Publicacion> todas() {
        return Collections.unmodifiableCollection(publicaciones.values());
    }

    /** Cuántas publicaciones tiene esa persona. */
    public int cuantas(UUID autor) {
        TreeMap<Long, Publicacion> suyas = deCadaUno.get(autor);
        return suyas == null ? 0 : suyas.size();
    }

    /** Hasta {@code cuantas} publicaciones de todo el servidor con número menor que {@code antesDe}, de la más nueva a la más vieja. */
    public List<Publicacion> paginaTodo(long antesDe, int cuantas) {
        List<Publicacion> l = new ArrayList<>();
        for (Publicacion p : publicaciones.headMap(antesDe, false).descendingMap().values()) {
            if (l.size() >= cuantas) break;
            l.add(p);
        }
        return l;
    }

    /** Lo mismo, pero solo de esas personas: se mezclan las listas de cada una (no se recorre todo el servidor). */
    public List<Publicacion> paginaDe(Collection<UUID> autores, long antesDe, int cuantas) {
        PriorityQueue<Map.Entry<Publicacion, Iterator<Publicacion>>> cola =
                new PriorityQueue<>((a, b) -> Long.compare(b.getKey().n, a.getKey().n));
        for (UUID autor : autores) {
            TreeMap<Long, Publicacion> suyas = deCadaUno.get(autor);
            if (suyas == null) continue;
            Iterator<Publicacion> it = suyas.headMap(antesDe, false).descendingMap().values().iterator();
            if (it.hasNext()) cola.add(Map.entry(it.next(), it));
        }
        List<Publicacion> l = new ArrayList<>();
        while (!cola.isEmpty() && l.size() < cuantas) {
            Map.Entry<Publicacion, Iterator<Publicacion>> e = cola.poll();
            l.add(e.getKey());
            if (e.getValue().hasNext()) cola.add(Map.entry(e.getValue().next(), e.getValue()));
        }
        return l;
    }

    /** Las de una persona, de la más nueva a la más vieja, con número menor que {@code antesDe}. */
    public List<Publicacion> paginaDe(UUID autor, long antesDe, int cuantas) {
        return paginaDe(List.of(autor), antesDe, cuantas);
    }

    /** Apunta una publicación nueva. No comprueba nada: eso es cosa de {@link Minegram}. */
    public Publicacion nueva(UUID autor, String foto, int ancho, int alto, String pie, long cuando) {
        Publicacion p = new Publicacion(siguiente++, autor, foto, ancho, alto, pie, cuando);
        meter(p);
        cambiado(p);
        return p;
    }

    private void meter(Publicacion p) {
        publicaciones.put(p.n, p);
        deCadaUno.computeIfAbsent(p.autor, u -> new TreeMap<>()).put(p.n, p);
        porFoto.put(p.foto, p);
    }

    public void quitar(Publicacion p) {
        publicaciones.remove(p.n);
        TreeMap<Long, Publicacion> suyas = deCadaUno.get(p.autor);
        if (suyas != null) {
            suyas.remove(p.n);
            if (suyas.isEmpty()) deCadaUno.remove(p.autor);
        }
        if (porFoto.get(p.foto) == p) porFoto.remove(p.foto);
        cambiado(p);
    }

    /** Añade un comentario; si pasa de {@code maximo}, se va el más viejo. */
    public Comentario comentar(Publicacion p, UUID autor, String texto, long cuando, int maximo) {
        Comentario c = new Comentario(p.siguiente++, autor, texto, cuando);
        p.comentarios.put(c.n, c);
        while (p.comentarios.size() > maximo) p.comentarios.pollFirstEntry();
        cambiado(p);
        return c;
    }

    // ------------------------------------------------------------------ perfiles

    public Perfil perfil(UUID id) {
        return perfiles.get(id);
    }

    /** El perfil de esa persona, creándolo si no lo tenía; el nombre se pone al día. */
    public Perfil perfil(UUID id, String nombre) {
        Perfil p = perfiles.get(id);
        if (p == null) {
            p = new Perfil(id, nombre);
            perfiles.put(id, p);
            cambiado(p);
        } else if (!p.nombre.equals(nombre)) {
            p.nombre = nombre;
            cambiado(p);
        }
        return p;
    }

    public Collection<Perfil> perfiles() {
        return Collections.unmodifiableCollection(perfiles.values());
    }

    /** El nombre de esa persona (si tiene perfil), o «?». */
    public String nombre(UUID id) {
        Perfil p = perfiles.get(id);
        return p == null ? "?" : p.nombre;
    }

    /** Cuánta gente sigue a esa persona. */
    public int seguidores(UUID id) {
        Set<UUID> s = seguidores.get(id);
        return s == null ? 0 : s.size();
    }

    /** Que {@code quien} siga (o deje de seguir) a {@code aQuien}. @return si ha cambiado algo */
    public boolean seguir(Perfil quien, UUID aQuien, boolean si) {
        boolean cambia = si ? quien.sigue.add(aQuien) : quien.sigue.remove(aQuien);
        if (!cambia) return false;
        if (si) seguidores.computeIfAbsent(aQuien, u -> new HashSet<>()).add(quien.id);
        else {
            Set<UUID> s = seguidores.get(aQuien);
            if (s != null) {
                s.remove(quien.id);
                if (s.isEmpty()) seguidores.remove(aQuien);
            }
        }
        cambiado(quien);
        return true;
    }

    // ------------------------------------------------------------------ archivo

    private static CompoundTag resto(CompoundTag c, String[] conocidas) {
        CompoundTag r = c.copy();
        for (String clave : conocidas) r.remove(clave);
        return r.isEmpty() ? null : r;
    }

    private static ListTag uuids(Collection<UUID> l) {
        ListTag t = new ListTag();
        for (UUID u : l) t.add(NbtUtils.createUUID(u));
        return t;
    }

    private static List<UUID> uuids(ListTag t) {
        List<UUID> l = new ArrayList<>();
        for (Tag x : t) {
            try {
                l.add(NbtUtils.loadUUID(x));
            } catch (IllegalArgumentException e) {
                // no es un UUID: se salta
            }
        }
        return l;
    }

    public static DatosMinegram cargar(CompoundTag tag) {
        DatosMinegram d = new DatosMinegram();
        d.original = tag.copy();
        d.original.remove("publicaciones");
        d.original.remove("perfiles");
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos de Minegram son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        long mayor = 0;
        for (Tag t : tag.getList("publicaciones", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("autor") || !c.contains("n", Tag.TAG_LONG) || !c.contains("foto", Tag.TAG_STRING)
                    || d.publicaciones.containsKey(c.getLong("n")) || d.porFoto.containsKey(c.getString("foto"))) {
                d.pubsRaras.add(t.copy());
                continue;
            }
            Publicacion p = new Publicacion(c.getLong("n"), c.getUUID("autor"), c.getString("foto"), c.getInt("ancho"), c.getInt("alto"),
                    c.getString("pie"), c.getLong("cuando"));
            p.megusta.addAll(uuids(c.getList("megusta", Tag.TAG_INT_ARRAY)));
            long mayorCom = 0;
            for (Tag tc : c.getList("comentarios", Tag.TAG_COMPOUND)) {
                CompoundTag cc = (CompoundTag) tc;
                if (!cc.hasUUID("autor") || !cc.contains("n", Tag.TAG_LONG) || p.comentarios.containsKey(cc.getLong("n"))) {
                    p.comentariosRaros.add(tc.copy());
                    continue;
                }
                Comentario com = new Comentario(cc.getLong("n"), cc.getUUID("autor"), cc.getString("texto"), cc.getLong("cuando"));
                com.otros = resto(cc, COM_CONOCIDAS);
                p.comentarios.put(com.n, com);
                mayorCom = Math.max(mayorCom, com.n);
            }
            p.siguiente = Math.max(Math.max(1, c.getLong("siguiente")), mayorCom + 1);
            p.otros = resto(c, PUB_CONOCIDAS);
            d.meter(p);
            mayor = Math.max(mayor, p.n);
        }
        d.siguiente = Math.max(Math.max(1, tag.getLong("siguiente")), mayor + 1);
        for (Tag t : tag.getList("perfiles", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("id") || d.perfiles.containsKey(c.getUUID("id"))) {
                d.perfilesRaros.add(t.copy());
                continue;
            }
            Perfil p = new Perfil(c.getUUID("id"), c.getString("nombre"));
            p.bio = c.getString("bio");
            long mayorAviso = 0;
            for (Tag ta : c.getList("avisos", Tag.TAG_COMPOUND)) {
                CompoundTag ca = (CompoundTag) ta;
                if (!ca.contains("n", Tag.TAG_LONG) || !ca.contains("tipo", Tag.TAG_INT)) {
                    p.avisosRaros.add(ta.copy());
                    continue;
                }
                Aviso a = new Aviso(ca.getLong("n"), ca.getInt("tipo"), ca.getLong("pub"));
                a.quienes.addAll(uuids(ca.getList("quienes", Tag.TAG_INT_ARRAY)));
                a.total = Math.max(a.quienes.size(), ca.getInt("total"));
                a.cuando = ca.getLong("cuando");
                a.texto = ca.getString("texto");
                a.otros = resto(ca, AVISO_CONOCIDAS);
                p.avisos.add(a);
                mayorAviso = Math.max(mayorAviso, a.n);
            }
            // por si venían desordenados
            List<Aviso> ordenados = new ArrayList<>(p.avisos);
            ordenados.sort((x, y) -> Long.compare(x.n, y.n));
            p.avisos.clear();
            p.avisos.addAll(ordenados);
            p.siguiente = Math.max(Math.max(1, c.getLong("siguiente")), mayorAviso + 1);
            p.visto = c.getLong("visto");
            p.otros = resto(c, PERFIL_CONOCIDAS);
            d.perfiles.put(p.id, p);
            for (UUID u : uuids(c.getList("sigue", Tag.TAG_INT_ARRAY))) d.seguir(p, u, true);
        }
        d.setDirty(false);
        return d;
    }

    /**
     * El archivo entero. Lo de cada publicación y perfil sale de su NBT ya hecho si no ha cambiado (el mismo objeto:
     * quien lo reciba no debe cambiarlo).
     */
    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        tag.putLong("siguiente", siguiente);
        if (todoCambiado) {
            nbtPub.clear();
            nbtPerfil.clear();
            todoCambiado = false;
        }
        for (Long n : pubsCambiadas) nbtPub.remove(n);
        for (UUID u : perfilesCambiados) nbtPerfil.remove(u);
        pubsCambiadas.clear();
        perfilesCambiados.clear();
        pubsRehechas = 0;
        perfilesRehechos = 0;
        ListTag pubs = new ListTag();
        for (Publicacion p : publicaciones.values()) {
            CompoundTag hecho = nbtPub.get(p.n);
            if (hecho == null) {
                hecho = nbt(p);
                nbtPub.put(p.n, hecho);
                pubsRehechas++;
            }
            pubs.add(hecho);
        }
        for (Tag raro : pubsRaras) pubs.add(raro.copy());
        tag.put("publicaciones", pubs);
        ListTag ps = new ListTag();
        for (Perfil p : perfiles.values()) {
            CompoundTag hecho = nbtPerfil.get(p.id);
            if (hecho == null) {
                hecho = nbt(p);
                nbtPerfil.put(p.id, hecho);
                perfilesRehechos++;
            }
            ps.add(hecho);
        }
        for (Tag raro : perfilesRaros) ps.add(raro.copy());
        tag.put("perfiles", ps);
        return tag;
    }

    private static CompoundTag nbt(Publicacion p) {
        CompoundTag c = p.otros == null ? new CompoundTag() : p.otros.copy();
        c.putLong("n", p.n);
        c.putUUID("autor", p.autor);
        c.putString("foto", p.foto);
        c.putInt("ancho", p.ancho);
        c.putInt("alto", p.alto);
        c.putString("pie", p.pie);
        c.putLong("cuando", p.cuando);
        c.put("megusta", uuids(p.megusta));
        ListTag coms = new ListTag();
        for (Comentario com : p.comentarios.values()) {
            CompoundTag cc = com.otros == null ? new CompoundTag() : com.otros.copy();
            cc.putLong("n", com.n);
            cc.putUUID("autor", com.autor);
            cc.putString("texto", com.texto);
            cc.putLong("cuando", com.cuando);
            coms.add(cc);
        }
        for (Tag raro : p.comentariosRaros) coms.add(raro.copy());
        c.put("comentarios", coms);
        c.putLong("siguiente", p.siguiente);
        return c;
    }

    private static CompoundTag nbt(Perfil p) {
        CompoundTag c = p.otros == null ? new CompoundTag() : p.otros.copy();
        c.putUUID("id", p.id);
        c.putString("nombre", p.nombre);
        c.putString("bio", p.bio);
        c.put("sigue", uuids(p.sigue));
        ListTag avisos = new ListTag();
        for (Aviso a : p.avisos) {
            CompoundTag ca = a.otros == null ? new CompoundTag() : a.otros.copy();
            ca.putLong("n", a.n);
            ca.putInt("tipo", a.tipo);
            ca.putLong("pub", a.pub);
            ca.put("quienes", uuids(a.quienes));
            ca.putInt("total", a.total);
            ca.putLong("cuando", a.cuando);
            ca.putString("texto", a.texto);
            avisos.add(ca);
        }
        for (Tag raro : p.avisosRaros) avisos.add(raro.copy());
        c.put("avisos", avisos);
        c.putLong("siguiente", p.siguiente);
        c.putLong("visto", p.visto);
        return c;
    }
}
