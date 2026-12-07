package com.nova3.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.nova3.Nova3;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Pociones de pantalla: si una cadena de shaders de Nova 3 falla a medio cargar (un programa que no compila, por
 * ejemplo), el juego tira el error sin cerrar las imágenes y los programas que ya había creado, y nadie tiene la cadena
 * para cerrarla. Aquí se cierra antes de dejar pasar el error. Las de los demás no se tocan.
 */
@Mixin(PostChain.class)
public abstract class PostChainCargaMixin {

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/PostChain;load(Lnet/minecraft/client/renderer/texture/TextureManager;Lnet/minecraft/resources/ResourceLocation;)V"))
    private void nova3$cerrarSiFalla(PostChain cadena, TextureManager texturas, ResourceLocation ruta, Operation<Void> original) {
        try {
            original.call(cadena, texturas, ruta);
        } catch (Throwable t) {
            if (Nova3.MODID.equals(ruta.getNamespace())) {
                try {
                    cadena.close();
                } catch (Throwable otra) {
                    t.addSuppressed(otra);
                }
            }
            throw nova3$tirar(t);
        }
    }

    /** Deja pasar el error tal cual (también el {@code IOException} de la carga, que no se declara aquí). */
    @Unique
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException nova3$tirar(Throwable t) throws T {
        throw (T) t;
    }
}
