package com.nova3.banco;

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
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lo que el banco guarda en el servidor: el saldo y el historial de cada jugador. Va en {@code data/nova3_banco.dat},
 * dentro del mundo y aparte de todo lo demás: si un día otro archivo del mod se estropea, los saldos no se enteran.
 *
 * <p>Lleva número de versión. Lo que venga de una versión más nueva, o que esta no entienda, se conserva tal cual al
 * volver a guardar (en el archivo, en cada cuenta y en cada movimiento). Antes de abrirlo se comprueba que se puede
 * leer ({@link ArchivoSeguro}): si se lee bien, queda al lado una copia buena de ese arranque ({@code .bien}); si está
 * dañado, queda una copia de cómo estaba y el banco se da por {@link #roto roto} hasta que se reinicie: {@link Banco} y
 * {@link Cajero} no mueven nada mientras tanto, en vez de seguir con todos los saldos a cero.
 *
 * <p><b>Al disco en cuanto cambia.</b> El juego guarda el inventario de un jugador cuando sale, pero estos archivos
 * solo en el autoguardado o al parar: si el servidor se cae entre medias, quien retiró esmeraldas y salió tendría las
 * esmeraldas y el saldo. Por eso el archivo se escribe al acabar cada tic en que haya cambiado ({@link #volcar}), a un
 * temporal que luego ocupa su sitio de una vez. El guardado normal del mundo sigue igual: solo que casi nunca le
 * queda nada por escribir.
 *
 * <p>Esta clase solo guarda: las reglas (quién puede mover qué) están en {@link Banco} y {@link Cajero}.
 */
public class DatosBanco extends SavedData {

    public static final int VERSION = 1;
    private static final String ARCHIVO = "nova3_banco";
    private static final String[] CONOCIDAS = {"saldo", "dia", "enviado_hoy", "siguiente", "sin_ver", "movimientos"};
    /** El servidor cuyo archivo ya se ha comprobado (se mira una vez por arranque, antes de abrirlo). */
    private static MinecraftServer revisado;
    /** Si el archivo de ese servidor estaba ilegible al arrancar. */
    private static boolean roto;
    /** Los datos de ese servidor, una vez abiertos (para no abrirlos solo por mirar si hay algo que escribir). */
    private static DatosBanco abiertos;
    /** Cuándo se avisó por última vez de que no se puede escribir el archivo (para no llenar el registro). */
    private static long ultimoFallo;

    /** La cuenta de un jugador. */
    public static final class Cuenta {
        /** Nunca negativo ni mayor que {@link Banco#SALDO_MAXIMO}. */
        public long saldo;
        /** El último día (de verdad) en que envió un Bizum, y cuánto lleva enviado ese día. */
        public long dia, enviadoHoy;
        /** El número que llevará su próximo movimiento. */
        public long siguiente = 1;
        /** Cuántos Bizum ha recibido desde la última vez que miró el banco. */
        public int sinVer;
        /** Del más viejo al más nuevo. */
        public final Deque<Movimiento> movimientos = new ArrayDeque<>();
        private final List<Tag> ilegibles = new ArrayList<>();
        private CompoundTag otros;
    }

    /** Lo que venía en el archivo, para devolver al guardar lo que no entendemos. */
    private CompoundTag original = new CompoundTag();
    private final Map<UUID, Cuenta> cuentas = new HashMap<>();

    /** Dónde está el archivo de ese servidor. */
    public static Path archivo(MinecraftServer servidor) {
        return servidor.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ARCHIVO + ".dat");
    }

    public static DatosBanco de(MinecraftServer servidor) {
        if (revisado != servidor) {
            revisado = servidor;
            abiertos = null;
            roto = ArchivoSeguro.comprobar(archivo(servidor)) == ArchivoSeguro.Estado.ROTO;
            if (roto)
                Nova3.LOG.error("[Banco] El archivo del banco ({}) no se puede leer. LOS CAJEROS Y EL BIZUM QUEDAN CERRADOS hasta que se reinicie el"
                        + " servidor: no se empieza con los saldos a cero. Para recuperarlo, para el servidor, copia nova3_banco.dat.bien (la copia"
                        + " del último arranque bueno) encima de nova3_banco.dat y arranca. Si prefieres empezar de cero, borra nova3_banco.dat.",
                        archivo(servidor));
        }
        DatosBanco d = servidor.overworld().getDataStorage().computeIfAbsent(DatosBanco::cargar, DatosBanco::new, ARCHIVO);
        abiertos = d;
        return d;
    }

    /** Si el archivo del banco de ese servidor no se pudo leer al arrancar. */
    public static boolean roto(MinecraftServer servidor) {
        if (revisado != servidor) de(servidor);
        return roto;
    }

    /** Da el archivo por roto (o por bueno). Solo para las pruebas. */
    public static void marcarRoto(MinecraftServer servidor, boolean siRoto) {
        if (revisado != servidor) de(servidor);
        roto = siRoto;
    }

    /** Escribe el archivo en disco ahora mismo, si ha cambiado algo desde la última vez. @return si se ha escrito */
    public static boolean volcar(MinecraftServer servidor) {
        DatosBanco d = revisado == servidor ? abiertos : null;
        if (d == null || !d.isDirty()) return false;
        Path destino = archivo(servidor), temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        try {
            // lo mismo que escribe el juego para un archivo de datos guardados: lo nuestro dentro de «data», y la versión
            CompoundTag raiz = new CompoundTag();
            raiz.put("data", d.save(new CompoundTag()));
            NbtUtils.addCurrentDataVersion(raiz);
            Files.createDirectories(destino.getParent());
            NbtIo.writeCompressed(raiz, temporal.toFile());
            ArchivoSeguro.mover(temporal, destino);
            // ya está en el disco: al guardado normal del mundo no le queda nada que hacer hasta el próximo cambio
            d.setDirty(false);
            return true;
        } catch (IOException | RuntimeException e) {
            // se queda marcado como cambiado: lo intentará el guardado normal del mundo, y el tic siguiente
            long ahora = System.currentTimeMillis();
            if (ahora - ultimoFallo > 60_000L) {
                ultimoFallo = ahora;
                Nova3.LOG.error("[Banco] No se ha podido escribir el archivo del banco {} (se sigue intentando)", destino, e);
            }
            return false;
        }
    }

    /** Al parar el servidor: el siguiente (otro mundo de un jugador) comprueba y abre su propio archivo. */
    static void cerrar() {
        revisado = null;
        abiertos = null;
        roto = false;
    }

    /** Hay que llamarlo después de cambiar cualquier cosa, para que se guarde con el mundo. */
    public void cambiado() {
        setDirty();
    }

    /** Una copia de ese trozo sin las claves que sí se entienden, o null si no sobra nada. */
    static CompoundTag sobrante(CompoundTag t, String... conocidas) {
        CompoundTag resto = t.copy();
        for (String clave : conocidas) resto.remove(clave);
        return resto.isEmpty() ? null : resto;
    }

    /** La cuenta de ese jugador. Si no tenía, se le abre vacía. */
    public Cuenta cuenta(UUID jugador) {
        return cuentas.computeIfAbsent(jugador, u -> new Cuenta());
    }

    /** La cuenta de ese jugador, o null si nunca ha tenido. */
    public Cuenta siTiene(UUID jugador) {
        return cuentas.get(jugador);
    }

    /** Quiénes tienen cuenta. */
    public Set<UUID> titulares() {
        return Collections.unmodifiableSet(cuentas.keySet());
    }

    /**
     * Apunta un movimiento en una cuenta con el saldo que tiene ahora (hay que haberlo cambiado antes). Si el
     * historial pasa de {@code tope}, se borran los más viejos.
     */
    public Movimiento anotar(Cuenta c, String tipo, UUID otro, String nombre, long cantidad, String concepto, int tope) {
        Movimiento m = new Movimiento(c.siguiente++, System.currentTimeMillis(), tipo, otro, nombre == null ? "" : nombre, cantidad, c.saldo,
                concepto == null ? "" : concepto, null);
        c.movimientos.addLast(m);
        while (c.movimientos.size() > Math.max(1, tope)) c.movimientos.removeFirst();
        setDirty();
        return m;
    }

    /** Hasta {@code cuantos} movimientos de esa cuenta anteriores al número {@code antesDe}, del más nuevo al más viejo. */
    public static List<Movimiento> pagina(Cuenta c, long antesDe, int cuantos) {
        List<Movimiento> l = new ArrayList<>();
        Iterator<Movimiento> it = c.movimientos.descendingIterator();
        while (it.hasNext() && l.size() < cuantos) {
            Movimiento m = it.next();
            if (m.n() < antesDe) l.add(m);
        }
        return l;
    }

    // ------------------------------------------------------------------ archivo

    public static DatosBanco cargar(CompoundTag tag) {
        DatosBanco d = new DatosBanco();
        d.original = tag.copy();
        int version = tag.getInt("version");
        if (version > VERSION)
            Nova3.LOG.warn("Los datos del banco son de una versión más nueva ({}): se usa lo que se entiende y el resto se conserva", version);
        CompoundTag cs = tag.getCompound("cuentas");
        for (String clave : cs.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(clave);
            } catch (IllegalArgumentException e) {
                // no es una cuenta: se queda en "original" y vuelve al archivo tal cual
                continue;
            }
            CompoundTag t = cs.getCompound(clave);
            Cuenta c = new Cuenta();
            c.saldo = t.getLong("saldo");
            if (c.saldo < 0 || c.saldo > Banco.SALDO_MAXIMO) {
                Nova3.LOG.warn("[Banco] La cuenta {} tenía guardado un saldo imposible ({}): se ajusta", clave, c.saldo);
                c.saldo = Math.max(0, Math.min(Banco.SALDO_MAXIMO, c.saldo));
            }
            c.dia = t.getLong("dia");
            c.enviadoHoy = Math.max(0, t.getLong("enviado_hoy"));
            c.sinVer = Math.max(0, t.getInt("sin_ver"));
            long mayor = 0;
            if (t.contains("movimientos", Tag.TAG_LIST)) {
                for (Tag x : (ListTag) t.get("movimientos")) {
                    Movimiento m = x instanceof CompoundTag ct ? Movimiento.cargar(ct) : null;
                    if (m == null) {
                        c.ilegibles.add(x.copy());
                        continue;
                    }
                    c.movimientos.addLast(m);
                    mayor = Math.max(mayor, m.n());
                }
            }
            c.siguiente = Math.max(Math.max(1, t.getLong("siguiente")), mayor + 1);
            c.otros = sobrante(t, CONOCIDAS);
            d.cuentas.put(id, c);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (String clave : original.getAllKeys()) tag.put(clave, original.get(clave).copy());
        tag.putInt("version", Math.max(VERSION, original.getInt("version")));
        CompoundTag cs = tag.getCompound("cuentas");
        cuentas.forEach((id, c) -> {
            CompoundTag t = c.otros == null ? new CompoundTag() : c.otros.copy();
            t.putLong("saldo", c.saldo);
            t.putLong("dia", c.dia);
            t.putLong("enviado_hoy", c.enviadoHoy);
            t.putLong("siguiente", c.siguiente);
            t.putInt("sin_ver", c.sinVer);
            ListTag ms = new ListTag();
            for (Movimiento m : c.movimientos) ms.add(m.guardar());
            for (Tag raro : c.ilegibles) if (raro instanceof CompoundTag) ms.add(raro.copy());
            t.put("movimientos", ms);
            cs.put(id.toString(), t);
        });
        tag.put("cuentas", cs);
        return tag;
    }
}
