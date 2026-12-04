package com.nova3.movil.datos;

import com.nova3.Nova3;
import net.minecraft.nbt.NbtIo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Cuida los archivos de datos del mod. Si el juego no puede leer un archivo guardado, lo da por vacío y lo pisa en el
 * siguiente guardado: se perdería lo de todos los jugadores. Antes de dejar que lo abra, se comprueba; si está roto,
 * se guarda una copia al lado ({@code <archivo>.roto-<fecha>}) y se avisa en el registro.
 */
public final class ArchivoSeguro {

    private ArchivoSeguro() {}

    /** Cómo está un archivo de datos al ir a abrirlo. */
    public enum Estado {
        NO_HAY, BIEN, ROTO
    }

    /** Comprueba ese archivo antes de abrirlo. */
    public static Estado comprobar(Path archivo) {
        if (!Files.isRegularFile(archivo)) return Estado.NO_HAY;
        return respaldarSiEstaRoto(archivo) != null ? Estado.ROTO : Estado.BIEN;
    }

    /** @return la copia que se ha hecho, o null si el archivo no existe o se lee bien */
    public static Path respaldarSiEstaRoto(Path archivo) {
        if (!Files.isRegularFile(archivo)) return null;
        try {
            NbtIo.readCompressed(archivo.toFile());
            return null;
        } catch (Exception e) {
            Path copia = archivo.resolveSibling(archivo.getFileName() + ".roto-" + System.currentTimeMillis());
            try {
                Files.copy(archivo, copia, StandardCopyOption.REPLACE_EXISTING);
                Nova3.LOG.error("El archivo de datos {} no se puede leer. Se ha guardado una copia en {} y se empieza de cero.",
                        archivo, copia.getFileName(), e);
                return copia;
            } catch (IOException e2) {
                Nova3.LOG.error("El archivo de datos {} no se puede leer y tampoco se ha podido copiar", archivo, e2);
                return null;
            }
        }
    }
}
