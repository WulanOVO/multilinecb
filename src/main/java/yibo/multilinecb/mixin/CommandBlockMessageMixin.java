package yibo.multilinecb.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.protocol.game.ServerboundSetCommandBlockPacket;
import net.minecraft.network.protocol.game.ServerboundSetCommandMinecartPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import yibo.multilinecb.registry.MultilineCommandRegistry;

/**
 * The vanilla "command set" chat message prints the stored function reference,
 * which is meaningless for our multi-line blocks. Our own message replaces it.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public class CommandBlockMessageMixin {
	@ModifyExpressionValue(
		method = "handleSetCommandBlock",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StringUtil;isNullOrEmpty(Ljava/lang/String;)Z")
	)
	private boolean hideBlockSuccessMessage(final boolean original, final ServerboundSetCommandBlockPacket packet) {
		return original || isMultilineCommand(packet.getCommand());
	}

	@ModifyExpressionValue(
		method = "handleSetCommandMinecart",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/util/StringUtil;isNullOrEmpty(Ljava/lang/String;)Z")
	)
	private boolean hideMinecartSuccessMessage(final boolean original, final ServerboundSetCommandMinecartPacket packet) {
		return original || isMultilineCommand(packet.getCommand());
	}

	@Unique
    private static boolean isMultilineCommand(final String command) {
		return command != null && command.startsWith(MultilineCommandRegistry.FUNCTION_PREFIX);
	}
}
