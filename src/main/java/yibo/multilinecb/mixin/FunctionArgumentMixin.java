package yibo.multilinecb.mixin;

import com.mojang.brigadier.context.CommandContext;
import java.util.Arrays;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.FunctionArgument;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.commands.FunctionCommand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import yibo.multilinecb.MultilineCommandBlock;
import yibo.multilinecb.registry.MultilineCommandRegistry;

/**
 * Supplies cached function contents before FunctionArgument looks the function up in the
 * loaded data pack. A freshly edited command block therefore runs immediately, without
 * waiting for the generated data pack to be saved and reloaded.
 */
@Mixin(FunctionArgument.class)
public class FunctionArgumentMixin {
	@Inject(method = "getFunction", at = @At("HEAD"), cancellable = true)
	private static void provideCachedFunction(
		final CommandContext<CommandSourceStack> context,
		final Identifier id,
		final CallbackInfoReturnable<CommandFunction<CommandSourceStack>> cir
	) {
		MultilineCommandRegistry.markEnhancedFunction(id.toString());
		String cached = MultilineCommandRegistry.resolveFunctionId(id.toString());
		if (cached == null) {
			return;
		}

		try {
			CommandSourceStack source = FunctionCommand.modifySenderForExecution(context.getSource());
			cir.setReturnValue(CommandFunction.fromLines(id, source.dispatcher(), source, Arrays.asList(cached.split("\n", -1))));
		} catch (RuntimeException e) {
			MultilineCommandBlock.LOGGER.warn("Could not build cached multiline function {}", id, e);
		}
	}
}
