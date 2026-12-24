package com.yapper.tntopt.mixin;

import com.yapper.tntopt.QuietSync;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds a write that updates a synched value without marking it dirty, so no entity data packet
 * is produced for it. Nothing in vanilla calls this; only the TNT fuse path does.
 */
@Mixin(SynchedEntityData.class)
public abstract class SynchedEntityDataMixin implements QuietSync {

    @Shadow
    @Final
    private SynchedEntityData.DataItem<?>[] itemsById;

    @Shadow
    @Final
    private SyncedDataHolder entity;

    @Override
    @Unique
    @SuppressWarnings("unchecked")
    public <T> void tntopt$setQuiet(final EntityDataAccessor<T> accessor, final T value) {
        final SynchedEntityData.DataItem<T> item = (SynchedEntityData.DataItem<T>) this.itemsById[accessor.id()];
        if (!value.equals(item.getValue())) {
            item.setValue(value);
            // Kept so anything listening for the change still sees it; only the dirty flag,
            // and therefore the packet, is skipped.
            this.entity.onSyncedDataUpdated(accessor);
        }
    }
}
