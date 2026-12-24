package com.yapper.tntopt;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * An exact short circuit for ServerExplosion.getSeenPercent.
 *
 * Profiling a 3000 TNT detonation showed 44% of the whole server thread inside getSeenPercent
 * and its rays, against 6.9% in the block destruction raycast that optimization mods usually
 * target. getSeenPercent casts about 64 rays per entity per explosion, from a grid over the
 * entity's bounding box to the explosion centre, and counts how many reach it without hitting
 * a block collider.
 *
 * If every block between the entity and the centre is air, then every one of those rays misses,
 * and the answer is exactly 1.0. Proving that is far cheaper than casting the rays:
 *  - take the integer box enclosing the entity's bounding box and the centre, padded by one
 *    block (the sampling grid offsets the ray origins by up to half a block outside the box);
 *  - every cell any ray could enter lies inside it, because both endpoints do and the region
 *    is convex;
 *  - if every chunk section it touches reports hasOnlyAir, accept immediately, which in open
 *    air costs a couple of section lookups instead of hundreds of cell visits;
 *  - otherwise walk the cells, taking air as trivially empty and only asking for a collision
 *    shape when a block is present.
 * Any block with a non-empty collider, any unloaded chunk, or a region bigger than the cap
 * falls back to the real calculation, so a wrong answer is never returned, only a refusal.
 *
 * Fluids are not consulted because getSeenPercent uses ClipContext.Fluid.NONE.
 */
public final class ClearPath {

    private static long accepted;
    private static long rejected;

    private ClearPath() {
    }

    /** True when the whole corridor is air, so the exposure is provably 1.0. */
    public static boolean isClear(final Level level, final Vec3 center, final AABB bb) {
        final int x0 = Mth.floor(Math.min(bb.minX, center.x)) - 1;
        final int x1 = Mth.floor(Math.max(bb.maxX, center.x)) + 1;
        final int z0 = Mth.floor(Math.min(bb.minZ, center.z)) - 1;
        final int z1 = Mth.floor(Math.max(bb.maxZ, center.z)) + 1;
        int y0 = Mth.floor(Math.min(bb.minY, center.y)) - 1;
        int y1 = Mth.floor(Math.max(bb.maxY, center.y)) + 1;

        // Anything above or below the world is air, so the region only has to be checked
        // where the world actually exists.
        y0 = Math.max(y0, level.getMinY());
        y1 = Math.min(y1, level.getMaxY());
        if (y0 > y1) {
            accepted++;
            return true;
        }

        final long volume = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        if (volume > Config.clearPathMaxVolume) {
            rejected++;
            return false;
        }

        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int cx = x0 >> 4; cx <= (x1 >> 4); cx++) {
            for (int cz = z0 >> 4; cz <= (z1 >> 4); cz++) {
                final ChunkAccess chunk = level.getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
                if (chunk == null) {
                    rejected++;
                    return false;
                }

                final int bx0 = Math.max(x0, cx << 4);
                final int bx1 = Math.min(x1, (cx << 4) + 15);
                final int bz0 = Math.max(z0, cz << 4);
                final int bz1 = Math.min(z1, (cz << 4) + 15);

                for (int sy = y0 >> 4; sy <= (y1 >> 4); sy++) {
                    final int index = level.getSectionIndexFromSectionY(sy);
                    final LevelChunkSection[] sections = chunk.getSections();
                    if (index < 0 || index >= sections.length) {
                        continue;
                    }
                    final LevelChunkSection section = sections[index];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }

                    final int by0 = Math.max(y0, sy << 4);
                    final int by1 = Math.min(y1, (sy << 4) + 15);

                    for (int y = by0; y <= by1; y++) {
                        for (int x = bx0; x <= bx1; x++) {
                            for (int z = bz0; z <= bz1; z++) {
                                final BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
                                if (state.isAir()) {
                                    continue;
                                }
                                pos.set(x, y, z);
                                if (!state.getCollisionShape(level, pos, CollisionContext.empty()).isEmpty()) {
                                    rejected++;
                                    return false;
                                }
                            }
                        }
                    }
                }
            }
        }

        accepted++;
        return true;
    }

    public static long accepted() {
        return accepted;
    }

    public static long rejected() {
        return rejected;
    }

    public static void resetStats() {
        accepted = 0;
        rejected = 0;
    }
}
