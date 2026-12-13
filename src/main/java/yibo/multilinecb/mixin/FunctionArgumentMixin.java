package yibo.multilinecb.mixin;

import java.util.Arrays;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.item.FunctionArgument;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.resources.Identifier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import yibo.multilinecb.MultilineCommandBlock;
import yibo.multilinecb.registry.MultilineCommandRegistry;

//? if >=26.4 {
import net.minecraft.commands.functions.CommandParser;
import net.minecraft.server.ServerFunctionLibrary;
import net.minecraft.server.ServerFunctionManager;
//?} else {
/*import com.mojang.brigadier.context.CommandContext;
import net.minecraft.server.commands.FunctionCommand;
*///?}

/**
 * Supplies cached function contents before FunctionArgument looks the function up in the
 * loaded data pack. A freshly edited command block therefore runs immediately, without
 * waiting for the generated data pack to be saved and reloaded.
 */
@Mixin(FunctionArgument.class)
public class FunctionArgumentMixin {
    //? if >=26.4 {
    @Inject(method = "getFunction", at = @At("HEAD"), cancellable = true)
    private static void provideCachedFunction(
        final CommandSourceStack context,
        final Identifier id,
        final CallbackInfoReturnable<CommandFunction<CommandSourceStack>> cir
    ) {
        MultilineCommandRegistry.markEnhancedFunction(id.toString());
        String cached = MultilineCommandRegistry.resolveFunctionId(id.toString());
        if (cached == null) {
            return;
        }

        try {
            ServerFunctionManager manager = context.getServer().getFunctions();
            ServerFunctionLibrary library = ((ServerFunctionManagerAccessor) manager).multilinecb$library();
            CommandParser.Provider<CommandSourceStack> parserProvider =
                ((ServerFunctionLibraryAccessor) library).multilinecb$parserProvider();
            cir.setReturnValue(CommandFunction.fromLines(id, parserProvider, Arrays.asList(cached.split("\n", -1))));
        } catch (RuntimeException e) {
            MultilineCommandBlock.LOGGER.warn("Could not build cached multiline function {}", id, e);
        }
    }
    //?} else {
	/*@Inject(method = "getFunction", at = @At("HEAD"), cancellable = true)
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
	*///?}
}
