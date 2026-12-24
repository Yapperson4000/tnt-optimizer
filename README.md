# TNT Optimizer

A Fabric mod for Minecraft 26.4.1 that speeds up large TNT detonations, aimed at what a profiler
actually found rather than at what is commonly assumed to be slow.

It is built to sit **on top of Lithium**, not to replace it. Everything Lithium already does is
left alone.

## What the profiler found

A 3000 TNT detonation on a dedicated server with Lithium, recorded with Java Flight Recorder
(1494 samples on the server thread):

| Work | Share of server thread |
| --- | --- |
| Entity exposure rays (`ServerExplosion.getSeenPercent`) | **44.0%** |
| Block destruction rays (`calculateExplodedPositions`) | 6.9% |
| Everything else | 49.1% |

The block destruction raycast is the one optimization mods usually target, and the one Lithium
already has a direct-mapped block cache for. On a real TNT pile it is under a fifteenth of the
cost.

The dominant cost is exposure. For every entity near a blast, vanilla fires roughly 64 rays from
a grid over the entity's bounding box toward the blast centre and counts how many arrive without
hitting a block collider. Primed TNT is an entity, and it is pushed by explosions — that is the
basis of every TNT cannon — so the game cannot skip it. With N TNT in a pile, each of the N
blasts does this for each of the N entities.

## What this mod does

### Clear-path short circuit for exposure (`clear_path`)

Those 64 rays are all looking for a block in the way. If there is nothing but air between the
entity and the blast centre, every ray misses and the answer is exactly `1.0`.

So rather than casting them, the mod proves the corridor is empty: it takes the integer box
enclosing the entity's bounding box and the blast centre, padded by one block (the sampling grid
offsets ray origins up to half a block outside the box), and checks it. Every cell any ray could
enter lies inside that box, because both endpoints do and the region is convex.

- If every chunk section the box touches reports `hasOnlyAir()`, it accepts immediately — two or
  three lookups instead of hundreds of cell visits.
- Otherwise it walks the cells, treating air as trivially empty and only asking for a collision
  shape where a block is actually present.
- An unloaded chunk, a block with a non-empty collider, or a corridor larger than
  `clear_path_max_volume` makes it **decline** and the original calculation runs.

It never returns a different answer than vanilla would. It either proves `1.0` or steps aside.

### Fuse sync suppression (`quiet_fuse`)

`PrimedTnt.tick` writes the decremented fuse into synched entity data every tick. The value
changes every tick, so it is always marked dirty, which costs a `ClientboundSetEntityDataPacket`
per primed TNT per tick — and, because `ServerEntity` treats dirty data as needing a sync, it
also forces the full position update every tick instead of at the normal interval.

The client runs the same countdown in its own `PrimedTnt.tick`, so the value it is being told
every tick is the value it already has. This mod writes the fuse without marking it dirty, and
still syncs it periodically (`fuse_resync_interval`) and always near detonation
(`fuse_always_sync_below`), so a client that drifted or joined late converges and the detonation
flash stays in step.

This only pays when clients are actually tracking the TNT, so it does not show up on a headless
server with nobody connected.

## What was tried and cut

**Exposure caching.** The first attempt memoized `getSeenPercent`, keyed on the blast centre, the
entity's bounding box and a block-change counter. Measured on the benchmark it got **660 cache
hits against 1,401,422 misses** — a hit rate of 5 in 10,000 — and made the run roughly 50% slower
through pure overhead. Explosions destroy terrain constantly, so the block-change counter
invalidated the cache between essentially every explosion. The assumption that many blasts share
a centre with no block change in between holds for a cannon firing in open air, not for TNT
sitting on the ground. Cut rather than shipped.

**Bucketed drop merging.** `ServerExplosion.addOrAppendStack` scans every drop collector gathered
so far for each new stack, which is quadratic in the number of stacks. It was dropped before
measurement: the profile put all block interaction well below the exposure cost, and
`StackCollector` is a private nested class whose constructor cannot be reached from an
`@Invoker`, so a correct implementation needed considerably more machinery than the profile
justified. Revisit only if a profile ever puts it near the top.

## Benchmark

`/tntbench <count> [fuse]` (requires `COMMANDS_GAMEMASTER`) spawns a deterministic lattice of
primed TNT and times every server tick while they fall and detonate, then reports the total,
average and worst tick, plus how often the clear-path shortcut was taken versus declined.

Two runs are only comparable on the same world with the same count and fuse. Run-to-run variance
on an identical configuration was large in testing — a baseline measured 10.1 s on one boot and
16.5 s on another — so compare several passes, not one.

On a headless server, entities only tick inside loaded chunks, so forceload the area first:

```
forceload add -5 -5 5 5
tntbench 3000 40
```

## Config

`config/tntopt.properties`, written on first run. Every optimization can be turned off
individually to bisect a problem.

| Key | Default | Meaning |
| --- | --- | --- |
| `clear_path` | `true` | Clear-path short circuit for entity exposure |
| `clear_path_max_volume` | `1024` | Largest corridor, in blocks, before the check gives up |
| `quiet_fuse` | `true` | Stop re-syncing the fuse every tick |
| `fuse_resync_interval` | `20` | How often the fuse is synced anyway |
| `fuse_always_sync_below` | `10` | Below this fuse value, always sync |

## Notes on 26.x

Minecraft 26.x ships **unobfuscated** — real class names in the jar. Mojang stopped publishing
mapping files after 26.1 and Yarn has no 26.x builds, because neither is needed. Loom 1.19.7+
handles it with no `mappings` declaration and no `mod*` configurations, since nothing needs
remapping; plain `implementation` is correct.

Two other 26.x changes caught this mod during development: numeric command permission levels were
replaced by named permissions (`Commands.hasPermission(new PermissionCheck.Require(...))`, and an
arbitrary lambda in `requires()` is rejected outright), and command arguments must be
Minecraft's own `SerializableArgument` types (`net.minecraft.commands.arguments.IntegerArgument`)
rather than raw Brigadier ones.

## Building

```
gradle build
```

Needs JDK 25. Output: `build/libs/tntopt-1.0.0.jar`.
