package yibo.multilinecb.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import yibo.multilinecb.registry.MultilineCommandRegistry;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
	@Inject(method = "loadLevel", at = @At("HEAD"))
	private void loadMultilinePack(final CallbackInfo ci) {
		MultilineCommandRegistry.loadFromPack(((MinecraftServer)(Object)this).getWorldPath(LevelResource.DATAPACK_DIR));
	}

	@Inject(method = "saveEverything", at = @At("HEAD"))
	private void saveMultilinePack(
		final boolean silent, final boolean flush, final boolean force, final CallbackInfoReturnable<Boolean> cir
	) {
		MultilineCommandRegistry.writeToPack(((MinecraftServer)(Object)this).getWorldPath(LevelResource.DATAPACK_DIR));
	}
}
