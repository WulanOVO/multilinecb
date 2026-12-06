package yibo.multilinecb.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CommandBlockEditScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import yibo.multilinecb.client.access.CommandBlockScreenAccess;
import yibo.multilinecb.registry.MultilineCommandRegistry;

@Mixin(CommandBlockEditScreen.class)
public class CommandBlockEditScreenMixin implements CommandBlockScreenAccess {
	@Final
    @Shadow
	private CommandBlockEntity autoCommandBlock;

	@Override
	public String multilinecb$getKind() {
		return "block";
	}

	@Override
	public String multilinecb$getTargetId() {
		BlockPos pos = this.autoCommandBlock.getBlockPos();
		return MultilineCommandRegistry.blockTargetId(Minecraft.getInstance().level, pos);
	}
}
