package com.yapper.tntopt.mixin;

import com.yapper.tntopt.ClearPath;
import com.yapper.tntopt.Config;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {

    /**
     * Skips the ~64 exposure rays when nothing but air lies between the entity and the blast,
     * in which case every ray would have missed and the result is exactly 1.0. Anything else
     * falls through to the original calculation. See ClearPath.
     */
    @Inject(method = "getSeenPercent", at = @At("HEAD"), cancellable = true)
    private static void tntopt$clearPath(
        final Vec3 center,
        final Entity entity,
        final CallbackInfoReturnable<Float> cir
    ) {
        if (!Config.clearPath || ClearPath.bypassed()) {
            return;
        }
        if (!ClearPath.isClear(entity.level(), center, entity.getBoundingBox())) {
            return;
        }
        if (Config.verifyClearPath) {
            // Re-enter the real calculation with the short circuit disabled and compare.
            // Only for checking the mod; it is slower than doing nothing at all.
            ClearPath.verify(center, entity);
        }
        cir.setReturnValue(1.0F);
    }
}
