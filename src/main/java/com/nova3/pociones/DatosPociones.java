package com.nova3.pociones;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Lo que el servidor necesita recordar de cada criatura mientras le duran las pociones (no se guarda en disco ni se
 * manda a nadie). Cada criatura lleva el suyo ({@link #de}), que crea el {@code EntidadVivaMixin} cuando hace falta.
 */
public final class DatosPociones {

    /** Lo lleva {@link LivingEntity} gracias al mixin. */
    public interface Con {
        DatosPociones nova3$datosPociones();

        /** El suyo si ya lo tiene (sin crearlo), o null. */
        DatosPociones nova3$datosPocionesSiHay();
    }

    public static DatosPociones de(LivingEntity e) {
        return ((Con) e).nova3$datosPociones();
    }

    /** Cuándo cambió de tamaño por última vez (hora del mundo): un rato después no se asfixia aunque roce un bloque. */
    long cambioTamano = Long.MIN_VALUE / 2;
    /** Hasta cuándo no se vuelve a buscar un sitio donde quepa (no lo hubo la última vez). */
    long reintentoSitio = Long.MIN_VALUE / 2;
    /** Gigante: cuándo pisó fuerte por última vez. */
    long ultimoPisoton = Long.MIN_VALUE / 2;
    /** Cupido: la pareja que se encontró en la última búsqueda, cuánto falta para la siguiente y el último tirón mandado. */
    LivingEntity parejaCupido;
    int esperaCupido;
    Vec3 tironMandado;
    /** Cuándo se le avisó por última vez de que no cabe. */
    long avisoNoCabe = Long.MIN_VALUE / 2;
    /** Tras reventar (o acabarse) la burbuja: la caída no le hace daño hasta que toque el suelo. */
    boolean caidaSegura;
    /** Pies de hielo: el último bloque donde se le hizo hielo. */
    BlockPos ultimoBloque;
    /** Ecolocalización: si estaba agachado el tic anterior y cuánto falta para poder dar otra palmada. */
    boolean agachadoAntes;
    int esperaPalmada;
    /** Enemigo: cuánto falta para el próximo daño. */
    int esperaEnemigo;
    /** Espejismo: cuánto falta para volver a mirar si su imitado sigue valiendo. */
    int esperaEspejismo;

    /** Borrachera: cuánto falta para el próximo hipo (0: aún no se ha empezado a contar). */
    int esperaHipo;

    /** Estática: cuánto falta para el próximo calambre. */
    int esperaCalambre;
    /** Sedante fuerte: si estaba dormido el tic anterior (para levantarlo al acabar), dónde se durmió y el daño desde entonces. */
    boolean dormido;
    Vec3 anclaSueno;
    float danoDormido;

    /** Si cambió de tamaño hace menos de esos tics. */
    public static boolean cambioReciente(LivingEntity e, int tics) {
        return e.level().getGameTime() - de(e).cambioTamano <= tics;
    }
}
