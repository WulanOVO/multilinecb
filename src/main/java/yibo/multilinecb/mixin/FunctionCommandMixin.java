package yibo.multilinecb.mixin;

import java.util.Collection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.commands.FunctionCommand;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import yibo.multilinecb.registry.MultilineCommandRegistry;

/** Makes enhanced functions forward inner output while hiding only their own result messages. */
@Mixin(FunctionCommand.class)
public class FunctionCommandMixin {
	@ModifyVariable(method = "queueFunctions", at = @At("HEAD"), argsOnly = true, name = "functionSource")
	private static ExecutionCommandSource<?> restoreOutput(
		final ExecutionCommandSource<?> functionSource,
		final Collection<?> functions,
		final CompoundTag arguments,
		final ExecutionCommandSource<?> originalSource
	) {
		if (originalSource instanceof CommandSourceStack stack && MultilineCommandRegistry.hasEnhancedFunction(functions)) {
			return stack.withMaximumPermission(LevelBasedPermissionSet.GAMEMASTER);
		}
		return functionSource;
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	@ModifyVariable(method = "queueFunctions", at = @At("HEAD"), argsOnly = true, name = "callbacks")
	private static FunctionCommand.Callbacks<?> filterResult(final FunctionCommand.Callbacks<?> callbacks) {
		FunctionCommand.Callbacks delegate = callbacks;
		return (source, id, value) -> {
			if (!MultilineCommandRegistry.isOutputPassthroughFunction(id.toString())) {
				delegate.signalResult(source, id, value);
			}
		};
	}
}
