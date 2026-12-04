package com.nova3.pruebas;

import com.nova3.Nova3;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Lo mínimo: que el mod carga en un servidor de verdad. */
public class BasePruebas implements FabricGameTest {

    @GameTest(template = EMPTY_STRUCTURE)
    public void modCargado(GameTestHelper h) {
        if (!FabricLoader.getInstance().isModLoaded("nova3")) h.fail("nova3 no está cargado");
        if (!Nova3.id("x").toString().equals("nova3:x")) h.fail("Nova3.id no usa el modid");
        h.succeed();
    }
}
