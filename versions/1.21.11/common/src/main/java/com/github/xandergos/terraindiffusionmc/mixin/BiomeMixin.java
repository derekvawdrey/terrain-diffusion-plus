package com.github.xandergos.terraindiffusionmc.mixin;

import com.github.xandergos.terraindiffusionmc.config.TerrainDiffusionConfig;
import com.github.xandergos.terraindiffusionmc.world.ScaledAltitude;
import com.github.xandergos.terraindiffusionmc.world.WorldScaleManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Vanilla altitude cooling on Terrain Diffusion worlds. By default it is skipped: the biome was
 * already chosen for the model's temperature at that height, so cooling it again by altitude
 * counts the height twice (warm ranges came out snow-covered). With
 * {@code snow.altitude_cooling=true} it is kept, scaled back to the equivalent model altitude.
 */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @ModifyVariable(method = "getTemperature(Lnet/minecraft/core/BlockPos;I)F",
            at = @At("HEAD"), argsOnly = true)
    private BlockPos terrainDiffusion$useEquivalentAltitude(BlockPos position) {
        if (!WorldScaleManager.isTerrainDiffusionWorldActive()) return position;
        if (!TerrainDiffusionConfig.snowAltitudeCooling()) {
            // At or below sea level vanilla applies no altitude cooling.
            return position.getY() <= ScaledAltitude.SEA_LEVEL ? position
                    : new BlockPos(position.getX(), ScaledAltitude.SEA_LEVEL, position.getZ());
        }
        int scale = WorldScaleManager.getCurrentScale();
        if (scale <= 1) return position;
        return new BlockPos(position.getX(), ScaledAltitude.equivalentY(position.getY(), scale), position.getZ());
    }
}
