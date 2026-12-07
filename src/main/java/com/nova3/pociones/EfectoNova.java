package com.nova3.pociones;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * Un efecto de las pociones de Nova 3. No hace nada por sí solo en cada tic: lo que hace cada efecto lo decide el
 * servidor en {@link TicPociones} (y la física del propio jugador, en {@link Movimiento}).
 */
public class EfectoNova extends MobEffect {

    public EfectoNova(MobEffectCategory categoria, int color) {
        super(categoria, color);
    }
}
