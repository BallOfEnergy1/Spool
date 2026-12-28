package com.gamma.spool.mixin.minecraft;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gamma.gammalib.util.concurrent.IThreadSafe;
import com.gamma.spool.api.annotations.Synchronize;
import com.gamma.spool.async.EntityLoadingAsync;
import com.gamma.spool.core.SpoolCompat;
import com.gamma.spool.util.EntitySection;
import com.gamma.spool.util.distancemk2.IDistanceWorld;
import com.gamma.spool.util.distancemk2.TickBatch;
import com.gamma.spool.util.path.IBlockStamp;
import com.gtnewhorizons.angelica.config.AngelicaConfig;
import com.gtnewhorizons.angelica.utils.ConcurrentTileEntityMap;

@Mixin(value = Chunk.class, priority = 1001)
public abstract class ChunkMixin implements IThreadSafe, IBlockStamp {

    @Shadow
    public List<Entity>[] entityLists;

    @Shadow
    private ExtendedBlockStorage[] storageArrays;

    @Shadow
    public Map<ChunkPosition, TileEntity> chunkTileEntityMap;

    @Shadow
    @Final
    public int xPosition;

    @Shadow
    @Final
    public int zPosition;

    @Shadow
    public World worldObj;

    @Inject(method = "<init>(Lnet/minecraft/world/World;II)V", at = @At("RETURN"))
    public void onInit(CallbackInfo ci) {
        for (int k = 0; k < this.entityLists.length; ++k) {
            this.entityLists[k] = new EntitySection();
        }
        if (SpoolCompat.isModLoadedFast(SpoolCompat.CompatibleMods.ANGELICA) && AngelicaConfig.enableCeleritas)
            this.chunkTileEntityMap = new ConcurrentTileEntityMap();
        else this.chunkTileEntityMap = new ConcurrentHashMap<>();
    }

    @Override
    public long spool$getBlockStamp() {
        long stamp = 0;
        // Every section starts with a number of its own and they only ever increase, so the sum is different too.
        for (ExtendedBlockStorage section : storageArrays)
            if (section != null) stamp += ((IBlockStamp) section).spool$getBlockStamp();
        return stamp;
    }

    @Inject(method = "onChunkLoad", at = @At("HEAD"))
    private void onLoad(CallbackInfo ci) {
        TickBatch batch = ((IDistanceWorld) worldObj).spool$getTickBatch();
        if (batch != null) batch.onChunkLoaded();
    }

    @Inject(method = "func_150812_a", at = @At("RETURN"))
    private void onTileEntityPlaced(int x, int y, int z, TileEntity tile, CallbackInfo ci) {
        if (worldObj != null) ((IDistanceWorld) worldObj).spool$onTileEntityMoved(tile);
    }

    /**
     * Unloading a chunk removes its entities from the world. With dimension threading, the chunk which a player was
     * teleported out of can be unloaded before the player was ticked, so while they are still in its list. That would
     * leave them in the game without ever being ticked again, or getting any chunks.
     */
    @Redirect(
        method = "onChunkUnload",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;unloadEntities(Ljava/util/List;)V"))
    private void unloadEntitiesExceptPlayers(World world, List<Entity> entities) {
        if (!world.isRemote && !entities.isEmpty()) entities.removeIf(entity -> {
            if (!(entity instanceof EntityPlayer)) return false;
            // Makes their next tick add them to the chunk they are actually in, unless that already happened.
            if (entity.chunkCoordX == xPosition && entity.chunkCoordZ == zPosition) entity.addedToChunk = false;
            return true;
        });
        world.unloadEntities(entities);
    }

    @Inject(method = "addEntity", at = @At("HEAD"), cancellable = true)
    private void injectedAddEntity(Entity p_76612_1_, CallbackInfo ci) {
        int x = MathHelper.floor_double(p_76612_1_.posX / 16.0D);
        int z = MathHelper.floor_double(p_76612_1_.posZ / 16.0D);
        if (x != this.xPosition || z != this.zPosition) {
            IChunkProvider provider = this.worldObj.getChunkProvider();
            if (provider.chunkExists(x, z)) provider.provideChunk(x, z)
                .addEntity(p_76612_1_);
            else EntityLoadingAsync.addPendingEntity(p_76612_1_, x, z);
            ci.cancel();
        }
    }

    @Shadow
    @Synchronize(
        on = { "Lnet/minecraft/world/chunk/Chunk;heightMap:[I",
            "Lnet/minecraft/world/chunk/Chunk;precipitationHeightMap:[I", })
    public abstract boolean func_150807_a(int p_150807_1_, int p_150807_2_, int p_150807_3_, Block p_150807_4_,
        int p_150807_5_);

    @Shadow
    @Synchronize(
        on = { "Lnet/minecraft/world/chunk/Chunk;heightMap:[I",
            "Lnet/minecraft/world/chunk/Chunk;precipitationHeightMap:[I" })
    public abstract void generateSkylightMap();

    // @Shadow
    // @Synchronize(on = "Lnet/minecraft/world/chunk/Chunk;heightMap:[I")
    // public abstract int getHeightValue(int x, int z);

    // @Shadow
    // @Synchronize(on = "Lnet/minecraft/world/chunk/Chunk;heightMap:[I")
    // public abstract boolean canBlockSeeTheSky(int x, int y, int z);

    // @Shadow
    // @Synchronize(on = "Lnet/minecraft/world/chunk/Chunk;precipitationHeightMap:[I")
    // public abstract int getPrecipitationHeight(int x, int y);
}
