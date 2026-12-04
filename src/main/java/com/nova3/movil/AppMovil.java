package com.nova3.movil;

/**
 * Una app del móvil, vista desde el código común (cliente y servidor).
 *
 * @param id    su nombre interno, en minúsculas y sin espacios ({@code reloj}); va en la red, en los datos guardados
 *              y en la configuración ({@code movil.<id>.activa})
 * @param orden dónde sale en la pantalla de inicio (de menor a mayor)
 */
public record AppMovil(String id, int orden) {
}
