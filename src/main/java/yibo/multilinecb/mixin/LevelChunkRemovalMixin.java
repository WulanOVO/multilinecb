package yibo.multilinecb.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import yibo.multilinecb.MultilineCommandRegistry;

/**
 * Drops cached functions when a command block is broken, replaced by setblock/fill,
 * blown up or otherwise removed. Chunk unloads go through clearAllBlockEntities and
 * deliberately do not reach here, so travelling away never loses the cache.
 */
@Mixin(LevelChunk.class)
public class LevelChunkRemovalMixin {
	@Inject(method = "removeBlockEntity", at = @At("HEAD"))
	private void unregisterRemovedCommandBlock(final BlockPos pos, final CallbackInfo ci) {
		LevelChunk self = (LevelChunk)(Object)this;
		Level level = self.getLevel();
		if (level == null || level.isClientSide()) {
			return;
		}

		BlockEntity removed = self.getBlockEntity(pos);
		if (removed instanceof CommandBlockEntity) {
			MultilineCommandRegistry.unregister("block", MultilineCommandRegistry.blockTargetId(level, pos));
		}
	}

	@Inject(method = "setBlockEntity", at = @At("HEAD"))
	private void unregisterReplacedCommandBlock(final BlockEntity blockEntity, final CallbackInfo ci) {
		LevelChunk self = (LevelChunk)(Object)this;
		Level level = self.getLevel();
		if (level == null || level.isClientSide()) {
			return;
		}

		BlockPos pos = blockEntity.getBlockPos();
		BlockEntity previous = self.getBlockEntity(pos);
		if (previous != null && previous != blockEntity && previous instanceof CommandBlockEntity) {
			MultilineCommandRegistry.unregister("block", MultilineCommandRegistry.blockTargetId(level, pos));
		}
	}
}
