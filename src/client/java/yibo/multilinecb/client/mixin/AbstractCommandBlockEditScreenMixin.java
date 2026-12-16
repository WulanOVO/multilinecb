package yibo.multilinecb.client.mixin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractCommandBlockEditScreen;
import net.minecraft.client.gui.screens.inventory.CommandBlockEditScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BaseCommandBlock;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import yibo.multilinecb.client.access.CommandBlockScreenAccess;
import yibo.multilinecb.client.access.OutputModeSync;
import yibo.multilinecb.client.gui.MultilineCommandEdit;
import yibo.multilinecb.client.network.MultilineClientNetworking;
import yibo.multilinecb.client.network.MultilineContentTarget;
import yibo.multilinecb.registry.MultilineCommandRegistry;

//? if >=26.4 {
import net.minecraft.client.gui.components.AbstractCycleButton;
//?}

/**
 * Replaces the single-line command field with a multi-line editor. The original
 * EditBox is kept (hidden) as a transport for the command coming from the block.
 */
@Mixin(AbstractCommandBlockEditScreen.class)
public abstract class AbstractCommandBlockEditScreenMixin extends Screen implements MultilineContentTarget, OutputModeSync {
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

    @Shadow
    protected abstract BaseCommandBlock getCommandBlock();

    @Shadow
    protected abstract void updatePreviousOutput(boolean isTracking);

    @Shadow
    protected abstract void populateAndSendPacket();

    @Unique
    private MultilineCommandEdit multilineEdit;

    @Unique
    private MultilineCommandEdit.History editHistory;

    @Unique
    private String savedText;

    @Unique
    private boolean syncedFromBlock;

    @Unique
    private String remoteBaseline;

    @Unique
    private int previousRowY;

    @Unique
    private FullscreenButton fullscreenButton;

    @Unique
    private VanillaButton vanillaButton;

    /** Keeps the vanilla screen layout active until this screen instance closes. */
    @Unique
    private boolean vanillaMode;

    @Unique
    private CycleButton<OutputMode> outputModeButton;

    @Unique
    private boolean enhancedAvailable;

    @Unique
    private boolean fullscreen;

    @Unique
    private int normalX;

    @Unique
    private int normalY;

    @Unique
    private int normalWidth;

    @Unique
    private int normalHeight;

    @Unique
    private final Map<AbstractWidget, Boolean> hiddenWidgets = new HashMap<>();

    @Inject(method = "init", at = @At("TAIL"))
    private void initMultilineEditor(final CallbackInfo ci) {
        if (this.vanillaMode) {
            return;
        }
        this.removeWidget(this.commandEdit);
        this.commandEdit.setVisible(false);

        // Lower control block placement: previous output, mode controls, Done/Cancel.
        int lowerShift = Math.clamp((this.height - this.doneButton.getY() - 20) / 4, 0, 40);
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

        CommandBlockScreenAccess access = this instanceof CommandBlockScreenAccess target ? target : null;
        boolean enhanced = access != null && MultilineCommandRegistry.isOutputPassthrough(
            access.multilinecb$getKind(), access.multilinecb$getTargetId());
        OutputMode initial = enhanced ? OutputMode.ENHANCED
            : (this.getCommandBlock().isTrackOutput() ? OutputMode.TRACK_ON : OutputMode.TRACK_OFF);
        this.enhancedAvailable = enhanced;
        //? if >=26.4 {
        this.outputButton.setVisible(false);
        //?} else {
        /*this.outputButton.visible = false;
        *///?}
        this.outputButton.active = false;
        //? if >=26.4 {
        AbstractCycleButton.ValueListSupplier<OutputMode> modes = new AbstractCycleButton.ValueListSupplier<>() {
        //?} else {
        /*CycleButton.ValueListSupplier<OutputMode> modes = new CycleButton.ValueListSupplier<>() {
        *///?}
            @Override
            public @NonNull List<OutputMode> getSelectedList() {
                return outputModeValues();
            }

            @Override
            public @NonNull List<OutputMode> getDefaultList() {
                return outputModeValues();
            }
        };
        this.outputModeButton = CycleButton.<OutputMode>builder(OutputMode::label, () -> initial)
            .withValues(modes)
            .displayOnlyValue()
            .withTooltip(mode -> Tooltip.create(mode.tooltip()))
            .create(
                this.outputButton.getX(), this.outputButton.getY(),
                this.outputButton.getWidth(), this.outputButton.getHeight(),
                Component.translatable("advMode.trackOutput"),
                (_, value) -> this.applyOutputMode(value)
            );
        this.addRenderableWidget(this.outputModeButton);

        int boxHeight = Math.clamp(this.previousRowY - 80, 70, 170);
        this.normalX = this.width / 2 - 150;
        this.normalY = 50;
        this.normalWidth = 300;
        this.normalHeight = boxHeight;
        if (this.editHistory == null) {
            this.editHistory = new MultilineCommandEdit.History("", 0, 0);
        }
        this.multilineEdit = new MultilineCommandEdit(
            this, this.font, this.normalX, this.normalY, this.normalWidth, this.normalHeight, this.editHistory
        );

        this.fullscreenButton = new FullscreenButton(
            this.normalX + this.normalWidth - 14, this.normalY - 14, 14, 14,
            Component.translatable("multilinecb.gui.expand"), _ -> this.toggleFullscreen()
        );
        this.vanillaButton = new VanillaButton(
            this.normalX + this.normalWidth - 30, this.normalY - 14, 14, 14,
            Component.translatable("multilinecb.gui.vanilla"), _ -> this.switchToVanilla()
        );
        this.vanillaButton.setTooltip(Tooltip.create(Component.translatable("multilinecb.gui.vanilla")));
        this.addRenderableWidget(this.fullscreenButton);
        this.addRenderableWidget(this.vanillaButton);
        this.addRenderableWidget(this.multilineEdit);
        this.applyFullscreen();

        boolean restored = this.savedText != null;
        if (restored) {
            this.multilineEdit.setValue(this.savedText);
            this.savedText = null;
        }

        // Completions are drawn per line by the editor, so the built-in renderer is silent.
        this.commandSuggestions = new SilentCommandSuggestions(
            Minecraft.getInstance(), this, this.commandEdit, this.font);

        this.syncedFromBlock = restored;
    }

    @Unique
    private void toggleFullscreen() {
        this.fullscreen = !this.fullscreen;
        this.applyFullscreen();
        this.setFocused(this.multilineEdit);
    }

    @Unique
    private List<OutputMode> outputModeValues() {
        return this.enhancedAvailable
            ? List.of(OutputMode.TRACK_ON, OutputMode.ENHANCED, OutputMode.TRACK_OFF)
            : List.of(OutputMode.TRACK_ON, OutputMode.TRACK_OFF);
    }

    @Unique
    private void updateOutputModes() {
        if (this.outputModeButton == null || this.multilineEdit == null) {
            return;
        }
        String text = this.multilineEdit.getValue();
        if (text.isEmpty()) {
            return;
        }
        boolean available = MultilineCommandRegistry.isMultiline(text);
        if (available == this.enhancedAvailable) {
            return;
        }
        this.enhancedAvailable = available;
        OutputMode current = this.outputModeButton.getValue();
        if (!available && current == OutputMode.ENHANCED) {
            this.outputModeButton.setValue(OutputMode.TRACK_ON);
            this.applyOutputMode(OutputMode.TRACK_ON);
        } else {
            this.outputModeButton.setValue(current);
        }
    }

    @Unique
    private void applyOutputMode(final OutputMode mode) {
        boolean tracking = mode != OutputMode.TRACK_OFF;
        this.getCommandBlock().setTrackOutput(tracking);
        this.updatePreviousOutput(tracking);
        if (this instanceof CommandBlockScreenAccess access) {
            MultilineCommandRegistry.setOutputPassthrough(
                access.multilinecb$getKind(), access.multilinecb$getTargetId(), mode == OutputMode.ENHANCED);
        }
    }

    /** Refreshes the visible mode after the block entity data arrives from the server. */
    @Override
    public void multilinecb$syncOutputMode() {
        if (this.vanillaMode || this.outputModeButton == null) {
            return;
        }
        boolean enhanced = this instanceof CommandBlockScreenAccess access
            && MultilineCommandRegistry.isOutputPassthrough(
                access.multilinecb$getKind(), access.multilinecb$getTargetId());
        OutputMode mode = enhanced && this.enhancedAvailable ? OutputMode.ENHANCED
            : (this.getCommandBlock().isTrackOutput() ? OutputMode.TRACK_ON : OutputMode.TRACK_OFF);
        this.outputModeButton.setValue(mode);
    }

    @Unique
    private void applyFullscreen() {
        if (this.multilineEdit == null || this.fullscreenButton == null) {
            return;
        }

        if (this.fullscreen) {
            this.hiddenWidgets.clear();
            for (GuiEventListener child : this.children()) {
                if (child instanceof AbstractWidget widget && widget != this.multilineEdit &&
                    widget != this.fullscreenButton && widget != this.vanillaButton) {
                    //? if >=26.4 {
                    this.hiddenWidgets.put(widget, widget.isVisible());
                    widget.setVisible(false);
                    //?} else {
                    /*this.hiddenWidgets.put(widget, widget.visible);
                    widget.visible = false;
                    *///?}
                }
            }
            int margin = 8;
            this.multilineEdit.setX(margin);
            this.multilineEdit.setWidth(Math.max(80, this.width - margin * 2));
            this.multilineEdit.setHeight(Math.max(40, this.height - margin - this.normalY));
        } else {
            for (Map.Entry<AbstractWidget, Boolean> entry : this.hiddenWidgets.entrySet()) {
                //? if >=26.4 {
                entry.getKey().setVisible(entry.getValue());
                //?} else {
                /*entry.getKey().visible = entry.getValue();
                *///?}
            }
            this.hiddenWidgets.clear();
            this.multilineEdit.setX(this.normalX);
            this.multilineEdit.setWidth(this.normalWidth);
            this.multilineEdit.setHeight(this.normalHeight);
        }
        this.fullscreenButton.setX(
            this.multilineEdit.getX() + this.multilineEdit.getWidth() - this.fullscreenButton.getWidth());
        this.fullscreenButton.setY(this.multilineEdit.getY() - this.fullscreenButton.getHeight());
        this.vanillaButton.setX(this.fullscreenButton.getX() - this.vanillaButton.getWidth() - 2);
        this.vanillaButton.setY(this.fullscreenButton.getY());
        this.multilineEdit.updateAll();
        this.fullscreenButton.setFull(this.fullscreen);
        String fullscreenKey = this.fullscreen ? "multilinecb.gui.collapse" : "multilinecb.gui.expand";
        this.fullscreenButton.setMessage(Component.translatable(fullscreenKey));
        this.fullscreenButton.setTooltip(Tooltip.create(Component.translatable(fullscreenKey)));
    }

    @Inject(method = "setInitialFocus()V", at = @At("HEAD"), cancellable = true)
    private void focusMultilineEditor(final CallbackInfo ci) {
        if (!this.vanillaMode && this.multilineEdit != null) {
            this.setInitialFocus(this.multilineEdit);
            ci.cancel();
        }
    }

    @Unique
    private String ownFunctionCommand() {
        if (!(this instanceof CommandBlockScreenAccess access)) {
            return null;
        }
        return MultilineCommandRegistry.FUNCTION_PREFIX
            + access.multilinecb$getKind() + "/" + access.multilinecb$getTargetId();
    }

    @Override
    public void multilinecb$applyRemoteContent(final String content, final boolean passthrough) {
        if (this.vanillaMode || this.multilineEdit == null) {
            return;
        }
        if (this.remoteBaseline != null && !this.remoteBaseline.equals(this.multilineEdit.getValue())) {
            return;
        }
        this.remoteBaseline = null;
        this.multilineEdit.setValue(content);
        this.enhancedAvailable = MultilineCommandRegistry.isMultiline(content);
        if (this.outputModeButton != null) {
            OutputMode mode = passthrough && this.enhancedAvailable ? OutputMode.ENHANCED
                : (this.getCommandBlock().isTrackOutput() ? OutputMode.TRACK_ON : OutputMode.TRACK_OFF);
            this.outputModeButton.setValue(mode);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void syncCommandFromBlock(final CallbackInfo ci) {
        if (this.vanillaMode) {
            return;
        }
        if (this.multilineEdit != null && !this.syncedFromBlock && !this.commandEdit.getValue().isEmpty()) {
            String stored = this.commandEdit.getValue();
            String own = this.ownFunctionCommand();
            if (own != null && own.equals(stored)) {
                String original = MultilineCommandRegistry.resolve(stored);
                if (this instanceof CommandBlockScreenAccess access) {
                    this.remoteBaseline = original == null ? "" : original;
                    MultilineClientNetworking.request(access.multilinecb$getKind(), access.multilinecb$getTargetId());
                }
                this.multilineEdit.setValue(original == null ? "" : original);
            } else {
                this.multilineEdit.setValue(stored);
            }
            this.syncedFromBlock = true;
        }
        this.updateOutputModes();
    }

    @Inject(method = "resize", at = @At("HEAD"))
    private void saveMultilineText(final int width, final int height, final CallbackInfo ci) {
        if (!this.vanillaMode && this.multilineEdit != null) {
            this.savedText = this.multilineEdit.getValue();
        }
    }

    /** Writes the editor text into the vanilla field and persists the generated function. */
    @Unique
    private void commitMultilineText() {
        if (this.multilineEdit == null) {
            return;
        }

        String text = this.multilineEdit.getValue();
        if (!text.contains("\n")) {
            String own = this.ownFunctionCommand();
            String stored = this.commandEdit.getValue();
            boolean foreign = MultilineCommandRegistry.functionId(stored) != null
                && (own == null || !own.equals(stored));
            if (!foreign && this instanceof CommandBlockScreenAccess access) {
                MultilineCommandRegistry.unregister(access.multilinecb$getKind(), access.multilinecb$getTargetId());
                MultilineClientNetworking.save(access.multilinecb$getKind(), access.multilinecb$getTargetId(), "", false);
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
        String functionCommand = MultilineCommandRegistry.register(kind, targetId, text);
        this.commandEdit.setValue(functionCommand);
        boolean passthrough = this.outputModeButton != null
            && this.outputModeButton.getValue() == OutputMode.ENHANCED;
        MultilineClientNetworking.save(kind, targetId, text, passthrough);

        if (Minecraft.getInstance().player != null) {
            String key = created ? "multilinecb.function.created" : "multilinecb.function.updated";
            Minecraft.getInstance().player.sendSystemMessage(
                Component.translatable(key, MultilineCommandRegistry.functionId(functionCommand)));
        }
    }

    @Inject(method = "onDone", at = @At("HEAD"))
    private void copyMultilineTextToOriginalField(final CallbackInfo ci) {
        if (!this.vanillaMode) {
            this.commitMultilineText();
        }
    }

    /** Confirms pending edits, then rebuilds a fully vanilla layout for this screen instance. */
    @Unique
    private void switchToVanilla() {
        this.commitMultilineText();
        this.populateAndSendPacket();
        String command = this.commandEdit.getValue();
        this.vanillaMode = true;
        this.rebuildWidgets();
        this.commandEdit.setValue(command);
        Object self = this;
        if (self instanceof CommandBlockEditScreen blockScreen) {
            blockScreen.updateGui();
            this.commandEdit.setValue(command);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void handleMultilineKey(final KeyEvent event, final CallbackInfoReturnable<Boolean> cir) {
        if (this.vanillaMode) {
            return;
        }
        if (this.multilineEdit != null && this.multilineEdit.handleSuggestionKey(event)) {
            cir.setReturnValue(true);
            return;
        }
        if (this.fullscreen && event.isEscape()) {
            this.toggleFullscreen();
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void handleMultilineClick(
        final MouseButtonEvent event, final boolean doubleClick, final CallbackInfoReturnable<Boolean> cir) {
        if (!this.vanillaMode && this.multilineEdit != null && this.multilineEdit.handleSuggestionClick(event)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void handleMultilineScroll(
        final double x, final double y, final double scrollX, final double scrollY,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        if (!this.vanillaMode && this.multilineEdit != null && this.multilineEdit.handleSuggestionScroll(scrollY)) {
            cir.setReturnValue(true);
        }
    }

    //? if >=26.4 {
    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void extractLayeredRenderState(final GuiGraphicsExtractor graphics, final CallbackInfo ci) {
        if (this.vanillaMode) {
            return;
        }
        super.extractRenderState(graphics);
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
    //?} else {
    /*@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void extractLayeredRenderState(
        final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a, final CallbackInfo ci) {
        if (this.vanillaMode) {
            return;
        }
        super.extractRenderState(graphics, mouseX, mouseY, a);
    *///?}
        graphics.centeredText(this.font, Component.translatable("advMode.setCommand"), this.width / 2, 20, -1);
        int labelX = this.multilineEdit != null ? this.multilineEdit.getX() + 1 : this.width / 2 - 150 + 1;
        Component commandLabel = Component.translatable("advMode.command");
        graphics.text(this.font, commandLabel, labelX, 40, -6250336);

        String own = this.ownFunctionCommand();
        String missingFunction = own != null && own.equals(this.commandEdit.getValue())
            ? MultilineCommandRegistry.functionId(own) : null;
        if (missingFunction != null && !MultilineCommandRegistry.hasFunction(missingFunction)) {
            Component warning = Component.translatable("multilinecb.gui.functionMissing");
            int warningX = labelX + this.font.width(commandLabel) + 4;
            graphics.text(this.font, warning, warningX, 40, 0xFFFF5555);
            if (mouseX >= warningX && mouseX < warningX + this.font.width(warning)
                && mouseY >= 40 && mouseY < 40 + this.font.lineHeight) {
                graphics.setComponentTooltipForNextFrame(this.font, List.of(
                    Component.translatable("multilinecb.gui.functionMissing.tip"),
                    Component.translatable("multilinecb.gui.functionMissing.id", missingFunction)
                ), mouseX, mouseY);
            }
        }

        if (this.multilineEdit != null) {
            if (!this.fullscreen && !this.previousEdit.getValue().isEmpty()) {
                graphics.text(
                    this.font,
                    Component.translatable("advMode.previousOutput"),
                    labelX,
                    this.previousRowY - 10,
                    -6250336
                );
                //? if >=26.4 {
                this.previousEdit.extractRenderState(graphics);
                //?} else {
                /*this.previousEdit.extractRenderState(graphics, mouseX, mouseY, a);
                *///?}
            }

            this.multilineEdit.refreshSuggestionPosition();
            graphics.nextStratum();
            this.multilineEdit.renderOverlay(graphics, mouseX, mouseY);
        }

        ci.cancel();
    }

    /** Small icon button drawn from rectangles instead of a texture. */
    @Unique
    private static final class FullscreenButton extends Button {
        private boolean full;

        private FullscreenButton(
            final int x, final int y, final int width, final int height, final Component message,
            final OnPress onPress
        ) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        private void setFull(final boolean full) {
            this.full = full;
        }

        @Override
        //? if >=26.4 {
        protected void extractContents(final @NonNull GuiGraphicsExtractor graphics) {
        //?} else {
        /*protected void extractContents(
            final @NonNull GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        *///?}
            int color = this.isHovered() ? -256 : -1;
            int x = this.getX();
            int y = this.getY();
            if (this.full) {
                graphics.fill(x + 3, y + 5, x + 6, y + 6, color);
                graphics.fill(x + 5, y + 3, x + 6, y + 6, color);
                graphics.fill(x + 8, y + 5, x + 11, y + 6, color);
                graphics.fill(x + 8, y + 3, x + 9, y + 6, color);
                graphics.fill(x + 3, y + 8, x + 6, y + 9, color);
                graphics.fill(x + 5, y + 8, x + 6, y + 11, color);
                graphics.fill(x + 8, y + 8, x + 11, y + 9, color);
                graphics.fill(x + 8, y + 8, x + 9, y + 11, color);
            } else {
                graphics.fill(x + 3, y + 3, x + 6, y + 4, color);
                graphics.fill(x + 3, y + 3, x + 4, y + 6, color);
                graphics.fill(x + 8, y + 3, x + 11, y + 4, color);
                graphics.fill(x + 10, y + 3, x + 11, y + 6, color);
                graphics.fill(x + 3, y + 10, x + 6, y + 11, color);
                graphics.fill(x + 3, y + 8, x + 4, y + 11, color);
                graphics.fill(x + 8, y + 10, x + 11, y + 11, color);
                graphics.fill(x + 10, y + 8, x + 11, y + 11, color);
            }
        }
    }

    /** Rectangle-drawn button that switches the screen back to the vanilla layout. */
    @Unique
    private static final class VanillaButton extends Button {
        private VanillaButton(
            final int x, final int y, final int width, final int height, final Component message,
            final OnPress onPress
        ) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        }

        @Override
        //? if >=26.4 {
        protected void extractContents(final @NonNull GuiGraphicsExtractor graphics) {
        //?} else {
        /*protected void extractContents(
            final @NonNull GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        *///?}
            int color = this.isHovered() ? -256 : -1;
            int x = this.getX();
            int y = this.getY();
            graphics.fill(x + 3, y + 3, x + 11, y + 4, color);
            graphics.fill(x + 3, y + 10, x + 11, y + 11, color);
            graphics.fill(x + 3, y + 3, x + 4, y + 11, color);
            graphics.fill(x + 10, y + 3, x + 11, y + 11, color);
            graphics.fill(x + 5, y + 6, x + 9, y + 7, color);
        }
    }

    private enum OutputMode {
        TRACK_ON {
            @Override
            Component label() {
                return Component.literal("O");
            }

            @Override
            Component tooltip() {
                return Component.translatable("multilinecb.gui.output.on");
            }
        },
        TRACK_OFF {
            @Override
            Component label() {
                return Component.literal("X");
            }

            @Override
            Component tooltip() {
                return Component.translatable("multilinecb.gui.output.off");
            }
        },
        ENHANCED {
            @Override
            Component label() {
                return Component.literal("+").withStyle(ChatFormatting.GREEN);
            }

            @Override
            Component tooltip() {
                return Component.empty()
                    .append(Component.translatable("multilinecb.gui.output.enhanced"))
                    .append(Component.literal("\n"))
                    .append(Component.translatable("multilinecb.gui.output.enhanced.desc"))
                    .append(Component.literal("\n"))
                    .append(Component.translatable("multilinecb.gui.output.enhanced.note").withStyle(ChatFormatting.YELLOW));
            }
        };

        abstract Component label();

        abstract Component tooltip();
    }

    /** Keeps the original field non-null but completely silent. */
    @Unique
    private static final class SilentCommandSuggestions extends CommandSuggestions {
        private SilentCommandSuggestions(
            final Minecraft minecraft, final Screen screen, final EditBox input, final Font font) {
            super(minecraft, screen, input, font, true, true, 0, 7, false, Integer.MIN_VALUE);
        }

        @Override
        public void updateCommandInfo() {
        }

        @Override
        public void setAllowSuggestions(final boolean allowSuggestions) {
        }

        @Override
        public boolean keyPressed(final @NonNull KeyEvent event) {
            return false;
        }

        @Override
        public boolean mouseClicked(final @NonNull MouseButtonEvent event) {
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
        //? if >=26.4 {
        public void extractRenderState(final @NonNull GuiGraphicsExtractor graphics) {
        //?} else {
        /*public void extractRenderState(final @NonNull GuiGraphicsExtractor graphics, final int mouseX, final int mouseY) {
        *///?}
        }

        @Override
        public @NonNull Component getNarrationMessage() {
            return CommonComponents.EMPTY;
        }
    }
}
