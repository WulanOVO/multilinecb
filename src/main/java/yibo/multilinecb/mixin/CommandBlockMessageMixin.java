package yibo.multilinecb.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.StringUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import yibo.multilinecb.registry.MultilineCommandRegistry;

/**
 * The vanilla "command set" chat message prints the stored function reference,
 * which is meaningless for our multi-line blocks. Our own message replaces it.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public class CommandBlockMessageMixin {
	@Redirect(method = "handleSetCommandBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StringUtil;isNullOrEmpty(Ljava/lang/String;)Z"))
	private boolean hideBlockSuccessMessage(final String command) {
		return isMultilineCommand(command) || StringUtil.isNullOrEmpty(command);
	}

	@Redirect(method = "handleSetCommandMinecart", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StringUtil;isNullOrEmpty(Ljava/lang/String;)Z"))
	private boolean hideMinecartSuccessMessage(final String command) {
		return isMultilineCommand(command) || StringUtil.isNullOrEmpty(command);
	}

	@Unique
    private static boolean isMultilineCommand(final String command) {
		return command != null && command.startsWith(MultilineCommandRegistry.FUNCTION_PREFIX);
	}
}
