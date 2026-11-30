package yibo.multilinecb.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import yibo.multilinecb.MultilineCommandRegistry;
import yibo.multilinecb.client.CommandBlockScreenAccess;
import yibo.multilinecb.client.gui.MultilineCommandEdit;

/**
 * Replaces the single-line command field with a multi-line editor. The original
 * EditBox is kept (hidden) as a transport for the command coming from the block.
 */
@Mixin(AbstractCommandBlockEditScreen.class)
public abstract class AbstractCommandBlockEditScreenMixin extends Screen {
	protected AbstractCommandBlockEditScreenMixin(final Component title) {
		super(title);
	}

	@Shadow
	protected EditBox commandEdit;

	@Shadow
	protected EditBox previousEdit;

	@Shadow
	protected Button doneButton;

	@Shadow
	protected Button cancelButton;

	@Shadow
	protected CycleButton<Boolean> outputButton;

	@Shadow
	private CommandSuggestions commandSuggestions;

	@Unique
	private MultilineCommandEdit multilineEdit;

	@Unique
	private String savedText;

	@Unique
	private boolean syncedFromBlock;

	@Unique
	private int previousRowY;

	@Inject(method = "init", at = @At("TAIL"))
	private void initMultilineEditor(final CallbackInfo ci) {
		this.removeWidget(this.commandEdit);
		this.commandEdit.setVisible(false);

		// Lower control block placement: previous output, mode controls, Done/Cancel.
		int lowerShift = Mth.clamp((this.height - this.doneButton.getY() - 20) / 4, 0, 40);
		for (GuiEventListener child : this.children()) {
			if (!(child instanceof AbstractWidget widget)) {
				continue;
			}
			if (widget == this.previousEdit || widget == this.outputButton
				|| widget == this.doneButton || widget == this.cancelButton || widget.getY() >= 160) {
				widget.setY(widget.getY() + lowerShift);
			}
		}

		int controlY = this.doneButton.getY() - 24;
		this.previousRowY = controlY - 28;
		for (GuiEventListener child : this.children()) {
			if (!(child instanceof AbstractWidget widget)) {
				continue;
			}
			if (widget == this.previousEdit || widget == this.outputButton) {
				widget.setY(this.previousRowY);
			} else if (widget != this.doneButton && widget != this.cancelButton && widget.getY() >= 160) {
				widget.setY(controlY);
			}
		}

		int boxHeight = Mth.clamp(this.previousRowY - 80, 70, 170);
		this.multilineEdit = new MultilineCommandEdit(
			Minecraft.getInstance(), (Screen)(Object)this, this.font, this.width / 2 - 150, 50, 300, boxHeight
		);
		this.addRenderableWidget(this.multilineEdit);
		boolean restored = this.savedText != null;
		if (restored) {
			this.multilineEdit.setValue(this.savedText);
			this.savedText = null;
		}

		// Completions are drawn per line by the editor, so the built-in renderer is silent.
		this.commandSuggestions = new SilentCommandSuggestions(Minecraft.getInstance(), (Screen)(Object)this, this.commandEdit, this.font);

		this.syncedFromBlock = restored;
	}

	@Inject(method = "setInitialFocus()V", at = @At("HEAD"), cancellable = true)
	private void focusMultilineEditor(final CallbackInfo ci) {
		if (this.multilineEdit != null) {
			this.setInitialFocus(this.multilineEdit);
			ci.cancel();
		}
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void syncCommandFromBlock(final CallbackInfo ci) {
		if (this.multilineEdit != null && !this.syncedFromBlock && !this.commandEdit.getValue().isEmpty()) {
			String stored = this.commandEdit.getValue();
			String original = MultilineCommandRegistry.resolve(stored);
			this.multilineEdit.setValue(original == null ? stored : original);
			this.syncedFromBlock = true;
		}
	}

	@Inject(method = "resize", at = @At("HEAD"))
	private void saveMultilineText(final int width, final int height, final CallbackInfo ci) {
		if (this.multilineEdit != null) {
			this.savedText = this.multilineEdit.getValue();
		}
	}

	@Inject(method = "onDone", at = @At("HEAD"))
	private void copyMultilineTextToOriginalField(final CallbackInfo ci) {
		if (this.multilineEdit == null) {
			return;
		}

		String text = this.multilineEdit.getValue();
		if (!text.contains("\n")) {
			// Replacing a multi-line command with a plain one leaves no function behind.
			if (this instanceof CommandBlockScreenAccess access) {
				MultilineCommandRegistry.unregister(access.multilinecb$getKind(), access.multilinecb$getTargetId());
			}
			this.commandEdit.setValue(text);
			return;
		}

		if (!(this instanceof CommandBlockScreenAccess access)) {
			this.commandEdit.setValue(text);
			return;
		}

		String kind = access.multilinecb$getKind();
		String targetId = access.multilinecb$getTargetId();
		boolean created = !MultilineCommandRegistry.contains(kind, targetId);
		this.commandEdit.setValue(MultilineCommandRegistry.register(kind, targetId, text));

		if (Minecraft.getInstance().player != null) {
			String key = created ? "multilinecb.function.created" : "multilinecb.function.updated";
			Minecraft.getInstance().player.sendSystemMessage(Component.translatable(key, text));
		}
	}

	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void handleMultilineKey(final KeyEvent event, final CallbackInfoReturnable<Boolean> cir) {
		if (this.multilineEdit != null && this.multilineEdit.handleSuggestionKey(event)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void handleMultilineClick(final MouseButtonEvent event, final boolean doubleClick, final CallbackInfoReturnable<Boolean> cir) {
		if (this.multilineEdit != null && this.multilineEdit.handleSuggestionClick(event)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
	private void handleMultilineScroll(final double x, final double y, final double scrollX, final double scrollY, final CallbackInfoReturnable<Boolean> cir) {
		if (this.multilineEdit != null && this.multilineEdit.handleSuggestionScroll(scrollY)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void extractLayeredRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		graphics.centeredText(this.font, Component.translatable("advMode.setCommand"), this.width / 2, 20, -1);
		graphics.text(this.font, Component.translatable("advMode.command"), this.width / 2 - 150 + 1, 40, -6250336);

		if (this.multilineEdit != null) {
			if (!this.previousEdit.getValue().isEmpty()) {
				graphics.text(
					this.font,
					Component.translatable("advMode.previousOutput"),
					this.width / 2 - 150 + 1,
					this.previousRowY - 10,
					-6250336
				);
				this.previousEdit.extractRenderState(graphics, mouseX, mouseY, a);
			}

			this.multilineEdit.refreshSuggestionPosition();
			graphics.nextStratum();
			this.multilineEdit.renderOverlay(graphics, mouseX, mouseY);
		}

		ci.cancel();
	}

	/** Keeps the original field non-null but completely silent. */
	@Unique
	private static final class SilentCommandSuggestions extends CommandSuggestions {
		private SilentCommandSuggestions(final Minecraft minecraft, final Screen screen, final EditBox input, final Font font) {
			super(minecraft, screen, input, font, true, true, 0, 7, false, Integer.MIN_VALUE);
		}

		@Override
		public void updateCommandInfo() {
		}

		@Override
		public void setAllowSuggestions(final boolean allowSuggestions) {
		}

		@Override
		public boolean keyPressed(final KeyEvent event) {
			return false;
		}

		@Override
		public boolean mouseClicked(final MouseButtonEvent event) {
			return false;
		}

		@Override
		public boolean mouseScrolled(final double scroll) {
			return false;
		}

		@Override
		public boolean isVisible() {
			return false;
		}

		@Override
		public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
		}

		@Override
		public Component getNarrationMessage() {
			return CommonComponents.EMPTY;
		}
	}
}
