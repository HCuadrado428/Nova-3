package com.nova3.admin;

import java.util.Set;

/**
 * Un rango de Nova 3.
 *
 * @param id        su nombre interno; lo pone el servidor al crearlo y no cambia nunca
 * @param nombre    el nombre que ven los admins en el panel
 * @param etiqueta  el texto corto que sale junto al nombre de quien lo tiene (vacío: no sale nada)
 * @param color     el color de la etiqueta: uno de los 16 del chat (0..15)
 * @param secciones las secciones del panel que puede usar quien lo tiene sin ser op
 * @param creativo  lo que puede coger en creativo quien lo tiene, o null si no tiene límite. En el cliente va siempre
 *                  a null: allí solo se conoce un resumen (lo lleva {@code PanelCliente})
 */
public record Rango(String id, String nombre, String etiqueta, int color, Set<String> secciones, LimiteCreativo creativo) {

    /** Un rango sin límite en el creativo. */
    public Rango(String id, String nombre, String etiqueta, int color, Set<String> secciones) {
        this(id, nombre, etiqueta, color, secciones, null);
    }
}
