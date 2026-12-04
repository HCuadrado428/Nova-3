package com.nova3.admin;

import java.util.Set;

/**
 * Lo que un rango deja coger en creativo.
 *
 * <p>Las pestañas del creativo solo existen de verdad en el cliente (su contenido se calcula allí, y cada mod puede
 * añadir cosas solo en el cliente), así que el servidor no las interpreta: guarda <b>la lista de objetos ya
 * resuelta</b>, tal como la mandó el panel del op que guardó el rango, y contra esa lista decide. Las pestañas
 * marcadas enteras se guardan aparte solo para que el panel las vuelva a enseñar marcadas (y para avisar al op si
 * su contenido ha cambiado desde entonces).
 *
 * @param pestanas ids de las pestañas marcadas enteras ({@code minecraft:building_blocks})
 * @param objetos  ids de registro de todos los objetos permitidos ({@code minecraft:stone}), los de las pestañas
 *                 enteras incluidos
 */
public record LimiteCreativo(Set<String> pestanas, Set<String> objetos) {

    /** Un número que cambia cuando cambia el límite: el panel lo usa para saber si lo que tiene está al día. */
    public int firma() {
        return 31 * pestanas.hashCode() + objetos.hashCode();
    }
}
