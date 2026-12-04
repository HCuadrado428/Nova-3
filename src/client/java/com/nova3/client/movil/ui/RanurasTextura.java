package com.nova3.client.movil.ui;

import com.nova3.Nova3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;

/**
 * Un juego de nombres de textura que se reutilizan, para texturas que se hacen y se tiran a menudo (las fotos, las
 * regiones del mapa).
 *
 * <p><b>Por qué.</b> En 1.20.1, {@code TextureManager.release(id)} solo borra la textura de la tarjeta gráfica: no
 * cierra la imagen nativa de una {@link DynamicTexture} (memoria fuera de Java que no se recupera) ni la quita de la
 * lista del gestor, que crece con cada nombre nuevo. Aquí, al soltar se cierra la textura ({@link DynamicTexture#close}:
 * imagen nativa y textura de la tarjeta) y su nombre vuelve a la lista de libres; al registrar otra con ese nombre, el
 * gestor cambia la vieja (ya cerrada) por la nueva. Así hay como mucho tantos nombres como texturas vivas a la vez.
 *
 * <p>Solo desde el hilo del juego.
 */
public final class RanurasTextura {

    private final String prefijo;
    private final ArrayDeque<ResourceLocation> libres = new ArrayDeque<>();
    private int nombres, vivas;
    private long registradas;

    /** @param prefijo el principio de los nombres ({@code mapa/r}: {@code nova3:mapa/r0}, {@code nova3:mapa/r1}...) */
    public RanurasTextura(String prefijo) {
        this.prefijo = prefijo;
    }

    /** Registra esa textura con un nombre libre (uno ya usado si lo hay) y lo devuelve. */
    public ResourceLocation registrar(DynamicTexture tex) {
        ResourceLocation id = libres.poll();
        if (id == null) id = Nova3.id(prefijo + nombres++);
        Minecraft.getInstance().getTextureManager().register(id, tex);
        vivas++;
        registradas++;
        return id;
    }

    /** Cierra esa textura (imagen nativa y tarjeta gráfica) y deja su nombre libre. */
    public void soltar(ResourceLocation id, DynamicTexture tex) {
        tex.close();
        libres.push(id);
        vivas--;
    }

    /** Cuántas texturas hay vivas ahora. */
    public int vivas() {
        return vivas;
    }

    /** Cuántas se han registrado desde que se arrancó el juego (para ver si se rehacen sin parar). */
    public long registradas() {
        return registradas;
    }

    /** Cuántos nombres distintos se han usado (como mucho, el mayor número de texturas vivas a la vez). */
    public int nombres() {
        return nombres;
    }
}
