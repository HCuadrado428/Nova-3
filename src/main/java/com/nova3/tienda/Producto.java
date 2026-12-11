package com.nova3.tienda;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

/**
 * Algo que está a la venta en la tienda del servidor. Solo lo cambia {@link Tienda} (en el hilo del servidor).
 *
 * <p>El objeto que se entrega es siempre una <b>copia</b> de {@link #objeto} (que se guarda con una sola unidad): el
 * producto no se gasta al venderlo, lo que baja es {@link #stock}.
 */
public final class Producto {

    /** El stock de un producto sin límite. */
    public static final int SIN_LIMITE = -1;

    /** Lo más que puede valer una unidad (el máximo que admite la configuración {@code tienda.precio_maximo}). */
    public static final long PRECIO_TOPE = 1_000_000_000L;

    private static final String[] CONOCIDAS = {"id", "objeto", "precio", "lote", "stock", "tope_dia", "categoria", "visible", "creado", "autor"};

    public final long id;
    /** Lo que se vende, con sus datos y una sola unidad. Nunca se entrega este: siempre copias. */
    public ItemStack objeto;
    /** Lo que cuesta cada unidad (sin la comisión). Entre 1 y {@code tienda.precio_maximo}. */
    public long precio;
    /** Cuántas unidades van juntas: se compra de {@code lote} en {@code lote}. */
    public int lote;
    /** Las unidades que quedan, o {@link #SIN_LIMITE}. */
    public int stock;
    /** Cuántas unidades puede comprar cada jugador al día (0: sin tope). */
    public int topeDia;
    /** Su categoría («» si no tiene). */
    public String categoria;
    /** Si sale en el móvil. Uno oculto no se puede comprar. */
    public boolean visible;
    /** Cuándo se puso a la venta y quién lo puso. */
    public long creado;
    public String autor;
    /** Lo que traía el archivo y esta versión no entiende. */
    CompoundTag otros;

    public Producto(long id, ItemStack objeto, long precio, int lote, int stock, int topeDia, String categoria, boolean visible, long creado,
                    String autor) {
        this.id = id;
        this.objeto = objeto.copyWithCount(1);
        this.precio = precio;
        this.lote = lote;
        this.stock = stock;
        this.topeDia = topeDia;
        this.categoria = categoria;
        this.visible = visible;
        this.creado = creado;
        this.autor = autor;
    }

    public boolean sinLimite() {
        return stock == SIN_LIMITE;
    }

    /** Cómo se llama, para el registro y el historial: su nombre puesto a mano o el del objeto. */
    public String nombre() {
        return Tienda.nombre(objeto);
    }

    /** El id de registro del objeto ({@code minecraft:diamond}). */
    public String idObjeto() {
        return BuiltInRegistries.ITEM.getKey(objeto.getItem()).toString();
    }

    public CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putLong("id", id);
        t.put("objeto", objeto.save(new CompoundTag()));
        t.putLong("precio", precio);
        t.putInt("lote", lote);
        t.putInt("stock", stock);
        t.putInt("tope_dia", topeDia);
        t.putString("categoria", categoria);
        t.putBoolean("visible", visible);
        t.putLong("creado", creado);
        t.putString("autor", autor);
        return t;
    }

    /**
     * @return el producto, o null si ese trozo no se entiende (o su objeto ya no existe en el juego: entonces se conserva
     * tal cual en el archivo, sin venderse)
     */
    public static Producto cargar(CompoundTag t) {
        if (!t.contains("id", CompoundTag.TAG_LONG) || !t.contains("objeto", CompoundTag.TAG_COMPOUND)) return null;
        ItemStack o = ItemStack.of(t.getCompound("objeto"));
        if (o.isEmpty()) return null;
        long precio = t.getLong("precio");
        int lote = t.getInt("lote"), stock = t.getInt("stock"), tope = t.getInt("tope_dia");
        if (precio < 1 || lote < 1 || stock < SIN_LIMITE || tope < 0) return null;
        // lo que se salga de lo que el panel deja poner se acota: un archivo tocado a mano no desborda cuentas ni regala nada
        precio = Math.min(precio, PRECIO_TOPE);
        lote = Math.min(lote, Tienda.MAX_LOTE);
        stock = Math.min(stock, Tienda.MAX_STOCK);
        tope = Math.min(tope, Tienda.MAX_TOPE_DIA);
        Producto p = new Producto(t.getLong("id"), o, precio, lote, stock, tope, t.getString("categoria"), t.getBoolean("visible"),
                t.getLong("creado"), t.getString("autor"));
        CompoundTag resto = t.copy();
        for (String clave : CONOCIDAS) resto.remove(clave);
        p.otros = resto.isEmpty() ? null : resto;
        return p;
    }

    /** Lo que el móvil y el panel necesitan de él (el panel, además, lo de {@link #escribirPanel}). */
    public void escribir(FriendlyByteBuf b) {
        b.writeVarLong(id);
        b.writeItem(objeto);
        b.writeVarLong(precio);
        b.writeVarInt(lote);
        b.writeInt(stock);
        b.writeVarInt(topeDia);
        b.writeUtf(categoria);
    }

    public void escribirPanel(FriendlyByteBuf b) {
        escribir(b);
        b.writeBoolean(visible);
        b.writeUtf(autor);
    }
}
