package com.nova3.admin;

/**
 * Una sección del panel de admins, vista desde el código común (cliente y servidor).
 *
 * @param id     su nombre interno, en minúsculas y sin espacios ({@code mundo}); va en la red, en los rangos guardados
 *               y en la configuración ({@code panel.<id>.activa})
 * @param orden  dónde sale en el menú del panel (de menor a mayor)
 * @param soloOp si solo la pueden usar los op: un rango no puede darla (las que reparten permisos son así)
 */
public record Seccion(String id, int orden, boolean soloOp) {
}
