package com.nova3.movil.datos;

import com.nova3.Nova3;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Cuida los archivos de datos del mod. Si el juego no puede leer un archivo guardado, lo da por vacío y lo pisa en el
 * siguiente guardado: se perdería lo de todos los jugadores. Antes de dejar que lo abra, se comprueba:
 * <ul>
 *   <li>si se lee bien, se deja al lado una copia ({@code <archivo>.bien}): la del último arranque en que estaba sano;</li>
 *   <li>si está roto, se guarda una copia de cómo estaba ({@code <archivo>.roto-<fecha>}), se avisa en el registro y
 *       la copia {@code .bien} no se toca.</li>
 * </ul>
 */
public final class ArchivoSeguro {

    private ArchivoSeguro() {}

    /** Cómo está un archivo de datos al ir a abrirlo. */
    public enum Estado {
        /** No existe: se empieza de cero. */
        NO_HAY,
        /** Se lee bien (y ya tiene su copia {@code .bien} al lado). */
        BIEN,
        /** No se puede leer (queda una copia {@code .roto-<fecha>} al lado). */
        ROTO
    }

    /** Lo que ha salido de comprobar un archivo: cómo está y, si estaba roto, la copia que se ha hecho. */
    private record Revision(Estado estado, Path copia) {}

    /** Comprueba ese archivo antes de abrirlo y deja al lado la copia que toque. */
    public static Estado comprobar(Path archivo) {
        return revisar(archivo).estado();
    }

    /** @return la copia que se ha hecho, o null si el archivo no existe o se lee bien */
    public static Path respaldarSiEstaRoto(Path archivo) {
        return revisar(archivo).copia();
    }

    private static Revision revisar(Path archivo) {
        if (!Files.isRegularFile(archivo)) return new Revision(Estado.NO_HAY, null);
        try {
            NbtIo.readCompressed(archivo.toFile());
        } catch (Exception e) {
            Path copia = archivo.resolveSibling(archivo.getFileName() + ".roto-" + System.currentTimeMillis());
            try {
                Files.copy(archivo, copia, StandardCopyOption.REPLACE_EXISTING);
                Nova3.LOG.error("El archivo de datos {} no se puede leer. Se ha guardado una copia en {}.", archivo, copia.getFileName(), e);
                return new Revision(Estado.ROTO, copia);
            } catch (IOException e2) {
                Nova3.LOG.error("El archivo de datos {} no se puede leer y tampoco se ha podido copiar", archivo, e2);
                return new Revision(Estado.ROTO, null);
            }
        }
        // se lee bien: queda la copia buena de este arranque (primero a un temporal, para no dejarla a medias)
        Path bien = archivo.resolveSibling(archivo.getFileName() + ".bien"), temporal = archivo.resolveSibling(archivo.getFileName() + ".bien.tmp");
        try {
            Files.copy(archivo, temporal, StandardCopyOption.REPLACE_EXISTING);
            mover(temporal, bien);
        } catch (IOException e) {
            Nova3.LOG.warn("No se ha podido dejar la copia {} del archivo de datos {}", bien.getFileName(), archivo, e);
        }
        return new Revision(Estado.BIEN, null);
    }

    /** Pone un archivo en el sitio de otro de una vez (o, si el disco no sabe, pisándolo). */
    public static void mover(Path de, Path a) throws IOException {
        try {
            Files.move(de, a, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(de, a, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
