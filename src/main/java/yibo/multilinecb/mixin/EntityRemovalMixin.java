package yibo.multilinecb.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import yibo.multilinecb.registry.MultilineCommandRegistry;

/** Drops cached functions when a command block minecart is killed or discarded. */
@Mixin(Entity.class)
public class EntityRemovalMixin {
	@Inject(method = "setRemoved", at = @At("HEAD"))
	private void unregisterRemovedMinecart(final Entity.RemovalReason reason, final CallbackInfo ci) {
		// Unloads and dimension changes keep the entity (and its UUID) alive.
		if (!reason.shouldDestroy()) {
			return;
		}

		Entity self = (Entity)(Object)this;
		if (!(self instanceof MinecartCommandBlock)) {
			return;
		}

		Level level = self.level();
		if (level == null || level.isClientSide()) {
			return;
		}

		MultilineCommandRegistry.unregister("minecart", MultilineCommandRegistry.minecartTargetId(self.getUUID()));
	}
}
