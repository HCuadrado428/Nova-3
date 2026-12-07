package com.nova3.pociones;

import com.nova3.config.Config;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.alchemy.Potion;

/**
 * Una poción de Nova 3: su efecto, sus botellas (normal, larga y, si tiene sentido, fuerte) y lo que hace falta para
 * fabricarla. Se describe con los métodos encadenados y se apunta con {@link Pociones#registrar}, que es quien la mete en
 * los registros del juego, le pone su interruptor ({@code pociones.<id>.activa}) y, si la ven los demás, su marca en el
 * estado que se reparte a los clientes ({@link EstadoPociones}). Las arrojadizas, persistentes y flechas las saca el
 * juego solo de cada botella.
 */
public final class PocionNova {

    public final String id;
    public final EfectoNova efecto;
    /** Cuánto duran (tics) la normal, la larga y la fuerte (0: no hay). */
    int corta = 3600, larga = 9600, fuerte;
    boolean soloAdmin, seVe;
    /** Con qué se fabrica en el soporte de pociones (null: no se fabrica así). */
    Potion base;
    Item ingrediente;
    /** Su marca en el estado que ven los clientes (-1: los demás no necesitan saberlo). */
    int bit = -1;
    /** Desde qué nivel (0 = I) la ven los demás: el sedante solo se ve dormido con el fuerte. */
    int seVeDesde;
    /** Las botellas, ya registradas. */
    Potion normal, pocionLarga, pocionFuerte;

    public PocionNova(String id, MobEffectCategory categoria, int color) {
        this.id = id;
        this.efecto = new EfectoNova(categoria, color);
    }

    /** Lo que duran la normal y la larga, en tics. */
    public PocionNova dura(int corta, int larga) {
        this.corta = corta;
        this.larga = larga;
        return this;
    }

    /** Tiene versión fuerte (nivel II) que dura eso. */
    public PocionNova fuerte(int tics) {
        this.fuerte = tics;
        return this;
    }

    /** Los demás jugadores tienen que saber que la lleva (para dibujarla): va en el estado que se les reparte. */
    public PocionNova seVe() {
        this.seVe = true;
        return this;
    }

    /**
     * El efecto que da. Siempre con sus burbujitas: el color de la botella sale solo de los efectos que las llevan (sin
     * ellas, la botella sale negra). Las de uno mismo con otro tamaño se esconden en primera persona en el cliente.
     */
    public MobEffectInstance instancia(int tics, int nivel) {
        return new MobEffectInstance(efecto, tics, nivel);
    }

    /** Los demás solo tienen que saberlo desde ese nivel (0 = I, 1 = II): va en el estado que se les reparte. */
    public PocionNova seVeDesde(int nivel) {
        this.seVe = true;
        this.seVeDesde = nivel;
        return this;
    }

    /** Solo para admins: sin receta y fuera del creativo de los rangos con límite. */
    public PocionNova soloAdmin() {
        this.soloAdmin = true;
        return this;
    }

    /** Se fabrica con esa poción y ese ingrediente en el soporte de pociones. */
    public PocionNova receta(Potion base, Item ingrediente) {
        this.base = base;
        this.ingrediente = ingrediente;
        return this;
    }

    public boolean esSoloAdmin() {
        return soloAdmin;
    }

    public Potion normal() {
        return normal;
    }

    public Potion larga() {
        return pocionLarga;
    }

    /** La fuerte, o null si no tiene. */
    public Potion fuerte() {
        return pocionFuerte;
    }

    /** Su marca en el estado que se reparte (-1 si los demás no la ven). */
    public int marca() {
        return bit;
    }

    /** La clave de su interruptor en la configuración. */
    public String clave() {
        return "pociones." + id + ".activa";
    }

    /** Si su interruptor está encendido. */
    public boolean activa() {
        return Config.SERVIDOR.bool(clave());
    }

    @Override
    public String toString() {
        return "nova3:" + id;
    }
}
