package com.yapper.tntopt.mixin;

import com.yapper.tntopt.Config;
import com.yapper.tntopt.QuietSync;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Stops the fuse countdown from re-syncing to clients every tick.
 *
 * PrimedTnt.tick writes the decremented fuse into synched entity data every tick. Because the
 * value changes every tick it is always marked dirty, which costs a
 * ClientboundSetEntityDataPacket per primed TNT per tick, and, worse, makes ServerEntity treat
 * the entity as needing a full sync every tick instead of at its normal interval. With a few
 * thousand TNT in the air that is the single largest cost in the whole pile.
 *
 * The client runs the same countdown in its own PrimedTnt.tick, so the per-tick value it is
 * being told is the value it already has. The fuse is still synced periodically, and always
 * near detonation, so a client that drifted or joined late converges and the detonation flash
 * stays in step.
 */
@Mixin(PrimedTnt.class)
public abstract class PrimedTntMixin {

    @Shadow
    @Final
    private static EntityDataAccessor<Integer> DATA_FUSE_ID;

    @Redirect(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/entity/item/PrimedTnt;setFuse(I)V"
        )
    )
    private void tntopt$quietFuse(final PrimedTnt self, final int fuse) {
        if (!Config.quietFuse || mustSync(fuse)) {
            self.setFuse(fuse);
            return;
        }
        ((QuietSync) ((Entity) self).getEntityData()).tntopt$setQuiet(DATA_FUSE_ID, fuse);
    }

    private static boolean mustSync(final int fuse) {
        return fuse <= Config.fuseAlwaysSyncBelow || fuse % Config.fuseResyncInterval == 0;
    }
}
