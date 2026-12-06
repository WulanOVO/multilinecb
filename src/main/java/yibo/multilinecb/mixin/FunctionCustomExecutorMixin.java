package yibo.multilinecb.mixin;

import com.mojang.brigadier.context.ContextChain;
import java.util.function.Supplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.execution.ChainModifiers;
import net.minecraft.commands.execution.ExecutionControl;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import yibo.multilinecb.registry.MultilineCommandRegistry;

/** Hides the vanilla "scheduled function" message when enhanced output is active. */
@Mixin(targets = "net.minecraft.server.commands.FunctionCommand$FunctionCustomExecutor")
public class FunctionCustomExecutorMixin {
	@Inject(
		method = "runGuarded(Lnet/minecraft/commands/CommandSourceStack;Lcom/mojang/brigadier/context/ContextChain;Lnet/minecraft/commands/execution/ChainModifiers;Lnet/minecraft/commands/execution/ExecutionControl;)V",
		at = @At("HEAD")
	)
	private void resetEnhancedCall(
		final CommandSourceStack sender,
		final ContextChain<CommandSourceStack> currentStep,
		final ChainModifiers modifiers,
		final ExecutionControl<CommandSourceStack> output,
		final CallbackInfo ci
	) {
		MultilineCommandRegistry.clearEnhancedCall();
	}

	@Redirect(
		method = "runGuarded(Lnet/minecraft/commands/CommandSourceStack;Lcom/mojang/brigadier/context/ContextChain;Lnet/minecraft/commands/execution/ChainModifiers;Lnet/minecraft/commands/execution/ExecutionControl;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/CommandSourceStack;sendSuccess(Ljava/util/function/Supplier;Z)V")
	)
	private void suppressScheduledMessage(
		final CommandSourceStack source,
		final Supplier<Component> message,
		final boolean broadcast
	) {
		if (!MultilineCommandRegistry.enhancedCallActive()) {
			source.sendSuccess(message, broadcast);
		}
	}
}
