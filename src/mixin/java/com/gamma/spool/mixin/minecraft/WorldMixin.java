package com.gamma.spool.mixin.minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantLock;

import net.minecraft.crash.CrashReport;
import net.minecraft.crash.CrashReportCategory;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ReportedException;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.IWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.ForgeModContainer;

import org.spongepowered.asm.lib.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gamma.spool.api.annotations.Synchronize;
import com.gamma.spool.config.ThreadsConfig;
import com.gamma.spool.util.AddedTileEntityList;
import com.gamma.spool.util.LightLock;
import com.gamma.spool.util.RWLockedList;
import com.gamma.spool.util.SidedLock;
import com.gamma.spool.util.ThreadLocalList;
import com.gamma.spool.util.distancemk2.DistanceUtil;
import com.gamma.spool.util.distancemk2.IDistanceWorld;
import com.gamma.spool.util.distancemk2.TickBatch;
import com.gamma.spool.util.path.PathsAhead;

import cpw.mods.fml.common.FMLLog;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectLists;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;

@Mixin(value = World.class, priority = 1001)
public abstract class WorldMixin implements IDistanceWorld {

    @Shadow
    public List<Entity> loadedEntityList;

    @Shadow
    protected List<Entity> unloadedEntityList;

    @Shadow
    public List<TileEntity> loadedTileEntityList;

    @Shadow
    private List<TileEntity> addedTileEntityList;

    @Shadow
    private List<TileEntity> field_147483_b; // removedTileEntityList

    @Shadow
    public List<EntityPlayer> playerEntities;

    @Shadow
    public List<Entity> weatherEffects;

    @Shadow
    public boolean field_147481_N;

    @Shadow
    public boolean isRemote;

    @Shadow
    protected List<IWorldAccess> worldAccesses;

    @Shadow
    private ArrayList<AxisAlignedBB> collidingBoundingBoxes;

    @Invoker("chunkExists")
    public abstract boolean invokeChunkExists(int x, int z);

    // @Unique
    // private final AtomicInteger spool$ambientTickCountdown = new AtomicInteger(this.ambientTickCountdown);

    @Unique
    private ReadWriteLock spool$loadedEntityLock;

    @Unique
    private TickBatch spool$tickBatch;

    @Override
    public TickBatch spool$getTickBatch() {
        return spool$tickBatch;
    }

    @Unique
    private final ThreadLocal<ArrayList<AxisAlignedBB>> spool$AABBCache = ThreadLocal.withInitial(ArrayList::new);

    @Unique
    private final ReentrantLock spool$tileEntityLock = new ReentrantLock();

    @Unique
    private final LightLock spool$lightLock = new LightLock();

    @Override
    public LightLock spool$getLightLock() {
        return spool$lightLock;
    }

    @Inject(
        method = "<init>(Lnet/minecraft/world/storage/ISaveHandler;Ljava/lang/String;Lnet/minecraft/world/WorldSettings;Lnet/minecraft/world/WorldProvider;Lnet/minecraft/profiler/Profiler;)V",
        at = @At("RETURN"))
    private void onInitServer(ISaveHandler p_i45369_1_, String p_i45369_2_, WorldSettings p_i45369_3_,
        WorldProvider p_i45369_4_, Profiler p_i45369_5_, CallbackInfo ci) {
        loadedEntityList = new RWLockedList<>(
            spool$loadedEntityLock = new SidedLock((World) (Object) this),
            new ObjectArrayList<>());

        playerEntities = new CopyOnWriteArrayList<>();
        worldAccesses = new CopyOnWriteArrayList<>();

        unloadedEntityList = ObjectLists.synchronize(new ObjectArrayList<>());
        loadedTileEntityList = ObjectLists.synchronize(new ObjectArrayList<>());
        addedTileEntityList = new AddedTileEntityList();
        field_147483_b = ObjectLists.synchronize(new ObjectArrayList<>());
        weatherEffects = ObjectLists.synchronize(new ObjectArrayList<>());

        // The redirect below only covers vanilla's own methods; CoFHCore uses this field directly for entities that
        // can't be pushed (bats, items), which would share one list between all distance threads.
        collidingBoundingBoxes = new ThreadLocalList<>();

        // noinspection DataFlowIssue no it won't, pipe down.
        spool$tickBatch = new TickBatch((World) (Object) this);
    }

    @Inject(
        method = "<init>(Lnet/minecraft/world/storage/ISaveHandler;Ljava/lang/String;Lnet/minecraft/world/WorldProvider;Lnet/minecraft/world/WorldSettings;Lnet/minecraft/profiler/Profiler;)V",
        at = @At("RETURN"))
    private void onInitClient(ISaveHandler p_i45368_1_, String p_i45368_2_, WorldProvider p_i45368_3_,
        WorldSettings p_i45368_4_, Profiler p_i45368_5_, CallbackInfo ci) {
        addedTileEntityList = new AddedTileEntityList(); // Chunks can be rendered by other threads.
    }

    @Redirect(
        method = { "getCollidingBoundingBoxes", "func_147461_a" },
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/World;collidingBoundingBoxes:Ljava/util/ArrayList;"))
    private ArrayList<AxisAlignedBB> getCollidingBoundingBoxesCache(World instance) {
        return spool$AABBCache.get();
    }

    /**
     * @author BallOfEnergy01
     * @reason Add concurrency and threading for entity updates.
     */
    @Overwrite
    public void updateEntities() {
        World instance = (World) (Object) this;
        instance.theProfiler.startSection("entities");
        instance.theProfiler.startSection("global");

        int i;
        Entity entity;
        TickBatch batch = DistanceUtil.begin(instance); // null if distance threading is off.

        if (batch != null) spool$tickWeatherEffects(batch);
        else synchronized (weatherEffects) {
            for (i = 0; i < weatherEffects.size(); i++) {
                entity = weatherEffects.get(i);

                try {
                    ++entity.ticksExisted;
                    entity.onUpdate();
                } catch (Throwable throwable2) {
                    spool$entityFailed(entity, throwable2);
                }

                if (entity.isDead) {
                    weatherEffects.remove(i--);
                }
            }
        }

        instance.theProfiler.endStartSection("remove");
        loadedEntityList.removeAll(new ReferenceOpenHashSet<>(this.unloadedEntityList)); // Hodgepodge
        int j;
        int l;

        synchronized (unloadedEntityList) {
            for (i = 0; i < this.unloadedEntityList.size(); i++) {
                entity = this.unloadedEntityList.get(i);
                j = entity.chunkCoordX;
                l = entity.chunkCoordZ;

                if (entity.addedToChunk && this.invokeChunkExists(j, l)) {
                    instance.getChunkFromChunkCoords(j, l)
                        .removeEntity(entity);
                }
                instance.onEntityRemoved(entity);
            }
        }

        this.unloadedEntityList.clear();
        instance.theProfiler.endStartSection("regular");

        if (batch != null) spool$tickEntities(batch);
        else synchronized (loadedEntityList) {
            if (!isRemote && ThreadsConfig.isEntityAIThreadingEnabled())
                PathsAhead.search(instance, loadedEntityList.toArray(), loadedEntityList.size());
            for (i = 0; i < loadedEntityList.size(); i++) {
                entity = loadedEntityList.get(i);

                if (entity.ridingEntity != null) {
                    if (!entity.ridingEntity.isDead && entity.ridingEntity.riddenByEntity == entity) {
                        continue;
                    }

                    entity.ridingEntity.riddenByEntity = null;
                    entity.ridingEntity = null;
                }

                instance.theProfiler.startSection("tick");

                if (!entity.isDead) {
                    try {
                        instance.updateEntity(entity);
                    } catch (Throwable throwable1) {
                        spool$entityFailed(entity, throwable1);
                    }
                }

                instance.theProfiler.endSection();
                instance.theProfiler.startSection("remove");
                if (entity.isDead) {
                    j = entity.chunkCoordX;
                    l = entity.chunkCoordZ;

                    if (entity.addedToChunk && this.invokeChunkExists(j, l)) {
                        instance.getChunkFromChunkCoords(j, l)
                            .removeEntity(entity);
                    }

                    loadedEntityList.remove(i--);
                    instance.onEntityRemoved(entity);
                }
                instance.theProfiler.endSection();
            }
        }

        instance.theProfiler.endStartSection("pendingBlockEntitiesPre");

        spool$loadAddedTileEntities();

        instance.theProfiler.endStartSection("blockEntities");
        this.field_147481_N = true;
        if (batch != null) spool$tickTileEntities(batch);
        Iterator<TileEntity> iterator = loadedTileEntityList.iterator();

        synchronized (loadedTileEntityList) {
            while (iterator.hasNext()) {
                TileEntity tileentity = iterator.next();

                // With distance threading they have already been ticked, so this only removes the invalid ones.
                if (batch == null && !tileentity.isInvalid()
                    && tileentity.hasWorldObj()
                    && instance.blockExists(tileentity.xCoord, tileentity.yCoord, tileentity.zCoord)) {
                    try {
                        tileentity.updateEntity();
                    } catch (Throwable throwable) {
                        spool$tileEntityFailed(tileentity, throwable);
                    }
                }

                if (tileentity.isInvalid()) {
                    iterator.remove();

                    if (this.invokeChunkExists(tileentity.xCoord >> 4, tileentity.zCoord >> 4)) {
                        Chunk chunk = instance.getChunkFromChunkCoords(tileentity.xCoord >> 4, tileentity.zCoord >> 4);

                        if (chunk != null) {
                            chunk.removeInvalidTileEntity(
                                tileentity.xCoord & 15,
                                tileentity.yCoord,
                                tileentity.zCoord & 15);
                        }
                    }
                }
            }
        }

        instance.theProfiler.endStartSection("pendingBlockEntitiesPost");

        spool$loadAddedTileEntities();

        synchronized (field_147483_b) {
            if (!this.field_147483_b.isEmpty()) {
                for (TileEntity tile : this.field_147483_b) {
                    tile.onChunkUnload();
                }

                loadedTileEntityList.removeAll(new ReferenceOpenHashSet<>(this.field_147483_b)); // Hodgepodge
                this.field_147483_b.clear();
            }
        }

        this.field_147481_N = false;

        instance.theProfiler.endSection();
        instance.theProfiler.endSection();
    }

    @Unique
    private void spool$loadAddedTileEntities() {
        // noinspection SynchronizeOnNonFinalField
        synchronized (addedTileEntityList) {
            if (addedTileEntityList.isEmpty()) return;

            // Searching the whole list for each of them takes longer than this, unless there are only a few.
            Set<TileEntity> loaded = null;
            if (addedTileEntityList.size() >= 16) synchronized (loadedTileEntityList) {
                loaded = new ObjectOpenHashSet<>(loadedTileEntityList);
            }
            for (TileEntity tile : addedTileEntityList) {
                if (!tile.isInvalid()) {
                    if (loaded != null ? loaded.add(tile) : !loadedTileEntityList.contains(tile))
                        loadedTileEntityList.add(tile);
                } else if (this.invokeChunkExists(tile.xCoord >> 4, tile.zCoord >> 4)) {
                    Chunk chunk = ((World) (Object) this).getChunkFromChunkCoords(tile.xCoord >> 4, tile.zCoord >> 4);

                    if (chunk != null) chunk.removeInvalidTileEntity(tile.xCoord & 15, tile.yCoord, tile.zCoord & 15);
                }
            }

            addedTileEntityList.clear();
        }
    }

    @Unique
    private void spool$tickWeatherEffects(TickBatch batch) {
        synchronized (weatherEffects) {
            if (weatherEffects.isEmpty()) return;
            for (Entity entity : weatherEffects)
                batch.add(DistanceUtil.toChunk(entity.posX), DistanceUtil.toChunk(entity.posZ), entity);
        }
        batch.run(TickBatch.Phase.WEATHER, entity -> {
            ++entity.ticksExisted;
            entity.onUpdate();
        }, this::spool$entityFailed);
        synchronized (weatherEffects) {
            weatherEffects.removeIf(entity -> entity.isDead);
        }
    }

    @Unique
    private void spool$tickEntities(TickBatch batch) {
        World instance = (World) (Object) this;

        // Entities spawned by other entities are ticked in the same tick, like vanilla does.
        int start = 0;
        while (start < loadedEntityList.size()) {
            // A copy, as every single access to the actual list takes its lock.
            Object[] entities = loadedEntityList.toArray();
            for (int i = start; i < entities.length; i++) {
                Entity entity = (Entity) entities[i];

                if (entity.ridingEntity != null) {
                    if (spool$isTickedByMount(entity)) continue;

                    entity.ridingEntity.riddenByEntity = null;
                    entity.ridingEntity = null;
                }

                if (entity.isDead) continue;
                batch.add(DistanceUtil.toChunk(entity.posX), DistanceUtil.toChunk(entity.posZ), entity);
            }
            batch.run(
                TickBatch.Phase.ENTITIES,
                (targets, size) -> PathsAhead.search(instance, targets, size),
                entity -> {
                    // Could have been killed by an entity before it.
                    if (!entity.isDead) instance.updateEntity(entity);
                },
                this::spool$entityFailed);
            start = entities.length;
        }

        List<Entity> dead = null;
        for (Object o : loadedEntityList.toArray()) {
            Entity entity = (Entity) o;
            if (!entity.isDead || spool$isTickedByMount(entity)) continue;
            if (dead == null) dead = new ObjectArrayList<>();
            dead.add(entity);
        }
        if (dead == null) return;

        for (Entity entity : dead) {
            int x = entity.chunkCoordX;
            int z = entity.chunkCoordZ;
            if (entity.addedToChunk && this.invokeChunkExists(x, z)) {
                instance.getChunkFromChunkCoords(x, z)
                    .removeEntity(entity);
            }
        }
        loadedEntityList.removeAll(new ReferenceOpenHashSet<>(dead)); // All at once, each removal moves the rest.
        for (Entity entity : dead) instance.onEntityRemoved(entity);
    }

    @Unique
    private static boolean spool$isTickedByMount(Entity entity) {
        Entity mount = entity.ridingEntity;
        return mount != null && !mount.isDead && mount.riddenByEntity == entity;
    }

    @Unique
    private void spool$tickTileEntities(TickBatch batch) {
        World instance = (World) (Object) this;
        synchronized (loadedTileEntityList) {
            for (TileEntity tile : loadedTileEntityList) batch.add(tile.xCoord >> 4, tile.zCoord >> 4, tile);
        }
        batch.run(TickBatch.Phase.TILE_ENTITIES, tile -> {
            if (!tile.isInvalid() && tile.hasWorldObj() && instance.blockExists(tile.xCoord, tile.yCoord, tile.zCoord))
                tile.updateEntity();
        }, this::spool$tileEntityFailed);
    }

    @Unique
    private void spool$entityFailed(Entity entity, Throwable error) {
        CrashReport crashreport = CrashReport.makeCrashReport(error, "Ticking entity");
        CrashReportCategory crashreportcategory = crashreport.makeCategory("Entity being ticked");
        if (entity == null) crashreportcategory.addCrashSection("Entity", "~~NULL~~");
        else entity.addEntityCrashInfo(crashreportcategory);

        if (!ForgeModContainer.removeErroringEntities) throw new ReportedException(crashreport);

        FMLLog.getLogger()
            .log(org.apache.logging.log4j.Level.ERROR, crashreport.getCompleteReport());
        if (entity != null) ((World) (Object) this).removeEntity(entity);
    }

    @Unique
    private void spool$tileEntityFailed(TileEntity tile, Throwable error) {
        CrashReport crashreport = CrashReport.makeCrashReport(error, "Ticking block entity");
        CrashReportCategory crashreportcategory = crashreport.makeCategory("Block entity being ticked");
        tile.func_145828_a(crashreportcategory);

        if (!ForgeModContainer.removeErroringTileEntities) throw new ReportedException(crashreport);

        FMLLog.getLogger()
            .log(org.apache.logging.log4j.Level.ERROR, crashreport.getCompleteReport());
        tile.invalidate();
        ((World) (Object) this).setBlockToAir(tile.xCoord, tile.yCoord, tile.zCoord);
    }

    /**
     * Two threads must not create the same missing tile entity. A distance thread is the only one in its region, so it
     * doesn't have to wait for the others.
     */
    @Unique
    private Lock spool$lockTileEntities(int x, int y, int z, TileEntity tile) {
        if (spool$tileEntityLock == null) return null; // Still in the constructor of the world.
        if (spool$tickBatch != null && spool$tickBatch.isOwnedByCurrentThread(x >> 4, z >> 4)) return null;
        spool$tileEntityLock.lock();
        return spool$tileEntityLock;
    }

    @Shadow
    @Synchronize(lock = "spool$lockTileEntities")
    public abstract void setTileEntity(int x, int y, int z, TileEntity tileEntityIn);

    /** Vanilla goes through the whole list to invalidate and remove those at this position. */
    @Redirect(
        method = "setTileEntity",
        at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"),
        require = 0)
    private Iterator<TileEntity> removeAddedTileEntities(List<TileEntity> list, int x, int y, int z,
        TileEntity tileEntityIn) {
        if (!(list instanceof AddedTileEntityList added)) return list.iterator();
        added.invalidateAt(x, y, z);
        return Collections.emptyIterator();
    }

    @Override
    public void spool$onTileEntityMoved(TileEntity tile) {
        if (addedTileEntityList instanceof AddedTileEntityList added) added.onMoved(tile);
    }

    // @Inject(method = "setTileEntity", at = @At(value = "INVOKE", target =
    // "Ljava/util/List;iterator()Ljava/util/Iterator;"))
    // private void setTileEntityHead(int x, int y, int z, TileEntity tileEntityIn, CallbackInfo ci) {
    // spool$addedTileEntityLock.readLock()
    // .lock();
    // }

    // @Inject(method = "setTileEntity", at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z",
    // ordinal = 0, shift = At.Shift.AFTER))
    // private void setTileEntityReturn(int x, int y, int z, TileEntity tileEntityIn, CallbackInfo ci) {
    // spool$addedTileEntityLock.readLock()
    // .unlock();
    // }

    /**
     * @author BallOfEnergy01
     * @reason Concurrency. Wrapping it would allocate objects for every call, and this is called all the time.
     */
    @Overwrite
    public TileEntity getTileEntity(int x, int y, int z) {
        if (y < 0 || y >= 256) return null;

        TileEntity tile = field_147481_N ? spool$getAddedTileEntity(x, y, z) : null;
        if (tile != null) return tile;

        Chunk chunk = ((World) (Object) this).getChunkFromChunkCoords(x >> 4, z >> 4);
        if (chunk != null) {
            // The lock is only needed to create a missing tile entity.
            if (!isRemote && DistanceUtil.enabled()) {
                tile = chunk.getTileEntityUnsafe(x & 15, y, z & 15);
                if (tile != null) return tile;
                if (!chunk.getBlock(x & 15, y, z & 15)
                    .hasTileEntity(chunk.getBlockMetadata(x & 15, y, z & 15))) return spool$getAddedTileEntity(x, y, z);
            }

            Lock lock = spool$lockTileEntities(x, y, z, null);
            try {
                tile = chunk.func_150806_e(x & 15, y, z & 15);
            } finally {
                if (lock != null) lock.unlock();
            }
        }
        return tile != null ? tile : spool$getAddedTileEntity(x, y, z);
    }

    @Unique
    private TileEntity spool$getAddedTileEntity(int x, int y, int z) {
        if (addedTileEntityList instanceof AddedTileEntityList added) return added.find(x, y, z);
        // Another mod has replaced it.
        for (int i = 0; i < addedTileEntityList.size(); i++) {
            TileEntity tile = addedTileEntityList.get(i);
            if (!tile.isInvalid() && tile.xCoord == x && tile.yCoord == y && tile.zCoord == z) return tile;
        }
        return null;
    }

    // @Inject(method = "getTileEntity", at = @At("HEAD"))
    // private void getTileEntityHead(int x, int y, int z, CallbackInfoReturnable<TileEntity> cir) {
    // spool$addedTileEntityLock.readLock()
    // .lock();
    // }

    // @Inject(method = "getTileEntity", at = @At("RETURN"))
    // private void getTileEntityReturn(int x, int y, int z, CallbackInfoReturnable<TileEntity> cir) {
    // spool$addedTileEntityLock.readLock()
    // .unlock();
    // }

    // @Definition(id = "ambientTickCountdown", field = "Lnet/minecraft/world/World;ambientTickCountdown:I")
    // @Expression("this.ambientTickCountdown > 0")
    // @ModifyExpressionValue(method = "setActivePlayerChunksAndCheckLight", at = @At("MIXINEXTRAS:EXPRESSION"))
    // private boolean redirectedAmbientTickCountdownCheck1(boolean original) {
    // return true;
    // }

    // @Redirect(
    // method = "setActivePlayerChunksAndCheckLight",
    // at = @At(
    // value = "FIELD",
    // target = "Lnet/minecraft/world/World;ambientTickCountdown:I",
    // opcode = Opcodes.PUTFIELD))
    // private void redirectedAmbientTickCountdownDecrement(World instance, int value) {
    // spool$ambientTickCountdown.decrementAndGet();
    // }

    // @Definition(id = "ambientTickCountdown", field = "Lnet/minecraft/world/World;ambientTickCountdown:I")
    // @Expression("this.ambientTickCountdown == 0")
    // @ModifyExpressionValue(method = "func_147467_a", at = @At("MIXINEXTRAS:EXPRESSION"))
    // private boolean redirectedAmbientTickCountdownCheck2(boolean original) {
    // int previousValue;
    // int newValue;
    // do {
    // previousValue = spool$ambientTickCountdown.get();
    // if (previousValue > 0) return false;
    // newValue = this.rand.nextInt(12000) + 6000;
    // } while (spool$ambientTickCountdown.compareAndSet(previousValue, newValue));
    // return true;
    // }

    // @Redirect(
    // method = "func_147467_a",
    // at = @At(
    // value = "FIELD",
    // target = "Lnet/minecraft/world/World;ambientTickCountdown:I",
    // opcode = Opcodes.PUTFIELD))
    // private void redirectedAmbientTickCountdownAssign(World instance, int value) {
    // // NOOP
    // }

    @Inject(method = "countEntities(Ljava/lang/Class;)I", at = @At("HEAD"))
    private void countEntitiesHead(Class<? extends Entity> p_72907_1_, CallbackInfoReturnable<Integer> cir) {
        spool$loadedEntityLock.readLock()
            .lock();
    }

    @Inject(method = "countEntities(Ljava/lang/Class;)I", at = @At("RETURN"))
    private void countEntitiesReturn(Class<? extends Entity> p_72907_1_, CallbackInfoReturnable<Integer> cir) {
        spool$loadedEntityLock.readLock()
            .unlock();
    }

    @Inject(method = "countEntities(Lnet/minecraft/entity/EnumCreatureType;Z)I", at = @At("HEAD"), remap = false)
    private void countEntitiesHead(EnumCreatureType type, boolean forSpawnCount, CallbackInfoReturnable<Integer> cir) {
        spool$loadedEntityLock.readLock()
            .lock();
    }

    @Inject(method = "countEntities(Lnet/minecraft/entity/EnumCreatureType;Z)I", at = @At("RETURN"), remap = false)
    private void countEntitiesReturn(EnumCreatureType type, boolean forSpawnCount,
        CallbackInfoReturnable<Integer> cir) {
        spool$loadedEntityLock.readLock()
            .unlock();
    }

    /**
     * A light update reaches 17 blocks, so at most 2 chunks. With distance threading, that's always within the region
     * which the thread is ticking, so those can update light at the same time (read lock). Everything else has to be
     * alone (write lock).
     */
    @Unique
    private Lock spool$lockLight(EnumSkyBlock type, int x, int y, int z) {
        return spool$lightLock.lock(spool$tickBatch != null && spool$tickBatch.isOwnedByCurrentThread(x >> 4, z >> 4));
    }

    @Shadow
    @Synchronize(lock = "spool$lockLight")
    public abstract boolean updateLightByType(EnumSkyBlock type, int x, int y, int z);

    @Redirect(
        method = "updateLightByType",
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETFIELD,
            target = "Lnet/minecraft/world/World;lightUpdateBlockList:[I"))
    private int[] getLightUpdateList(World instance) {
        return LightLock.getUpdateList();
    }
}
