package yibo.multilinecb.client.mixin;

import net.minecraft.client.gui.screens.inventory.MinecartCommandBlockEditScreen;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import yibo.multilinecb.client.access.CommandBlockScreenAccess;
import yibo.multilinecb.registry.MultilineCommandRegistry;

@Mixin(MinecartCommandBlockEditScreen.class)
public class MinecartCommandBlockEditScreenMixin implements CommandBlockScreenAccess {
	@Final
    @Shadow
	private MinecartCommandBlock minecart;

	@Override
	public String multilinecb$getKind() {
		return "minecart";
	}

	@Override
	public String multilinecb$getTargetId() {
		return MultilineCommandRegistry.minecartTargetId(this.minecart.getUUID());
	}
}
