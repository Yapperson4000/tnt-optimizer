package com.yapper.tntopt;

import net.minecraft.network.syncher.EntityDataAccessor;

/**
 * Implemented on SynchedEntityData by mixin. Lets a value be written without marking the
 * entity's synched data dirty, so no ClientboundSetEntityDataPacket is produced for it.
 *
 * Only safe for values the client derives identically on its own side. In this mod it is
 * used for the primed TNT fuse, which the client decrements in its own tick.
 */
public interface QuietSync {
    <T> void tntopt$setQuiet(EntityDataAccessor<T> accessor, T value);
}
