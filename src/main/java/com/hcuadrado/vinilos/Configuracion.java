package com.hcuadrado.vinilos;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.nio.file.Files;
import java.nio.file.Path;

/** config/vinilos.json. Las probabilidades van de 0 a 1. */
public class Configuracion {
    public double creeper_matado_por_jugador = 0.05;
    public double creeper_matado_por_esqueleto = 1.0;

    public static Configuracion cargar(Path archivo) {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            if (Files.exists(archivo)) {
                Configuracion c = gson.fromJson(Files.readString(archivo), Configuracion.class);
                if (c != null) return c;
            }
            Configuracion c = new Configuracion();
            Files.createDirectories(archivo.getParent());
            Files.writeString(archivo, gson.toJson(c));
            return c;
        } catch (Exception e) {
            Vinilos.LOG.error("No se pudo leer {}; uso los valores por defecto", archivo, e);
            return new Configuracion();
        }
    }
}
