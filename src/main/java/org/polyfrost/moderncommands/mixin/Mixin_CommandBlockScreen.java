package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.CommandBlockScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.input.Mouse;
import org.polyfrost.moderncommands.client.MinecraftCommandEnvironment;
import org.polyfrost.moderncommands.client.ModernCommandSuggestions;
import org.polyfrost.moderncommands.client.ModernCommandsConfig;
import org.polyfrost.moderncommands.hook.SuggestionScreenHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CommandBlockScreen.class)
public abstract class Mixin_CommandBlockScreen extends Screen implements SuggestionScreenHook {
    @Shadow private TextFieldWidget input;

    @Unique private ModernCommandSuggestions moderncommands$suggestions;

    @Inject(method = "init", at = @At("TAIL"))
    private void moderncommands$init(CallbackInfo ci) {
        this.moderncommands$suggestions = new ModernCommandSuggestions(
            this.minecraft,
            this,
            this.input,
            this.textRenderer,
            true,
            true,
            0,
            false,
            () -> 0x80000000,
            () -> 7,
            MinecraftCommandEnvironment.INSTANCE
        );
        this.moderncommands$suggestions.setAllowSuggestions(true);
        this.moderncommands$suggestions.updateCommandInfo(false);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void moderncommands$tick(CallbackInfo ci) {
        if (this.moderncommands$suggestions != null && ModernCommandsConfig.getCommandBlockSupport()) {
            this.moderncommands$suggestions.tick();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void moderncommands$keyPressed(char chr, int key, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null
            && ModernCommandsConfig.getCommandBlockSupport()
            && this.moderncommands$suggestions.keyPressed(key)) {
            ci.cancel();
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void moderncommands$mouseClicked(int mouseX, int mouseY, int mouseButton, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null
            && ModernCommandsConfig.getCommandBlockSupport()
            && this.moderncommands$suggestions.mouseClicked(mouseX, mouseY, mouseButton)) {
            ci.cancel();
        }
    }

    @Override
    public void handleMouse() {
        super.handleMouse();
        int dWheel = Mouse.getEventDWheel();
        if (dWheel != 0
            && this.moderncommands$suggestions != null
            && ModernCommandsConfig.getCommandBlockSupport()
            && this.minecraft != null
            && this.minecraft.width > 0
            && this.minecraft.height > 0) {
            int mouseX = Mouse.getX() * this.width / this.minecraft.width;
            int mouseY = this.height - Mouse.getY() * this.height / this.minecraft.height - 1;
            this.moderncommands$suggestions.mouseScrolled(mouseX, mouseY, dWheel);
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void moderncommands$render(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null && ModernCommandsConfig.getCommandBlockSupport()) {
            this.moderncommands$suggestions.render(mouseX, mouseY);
        }
    }

    @Override
    public boolean moderncommands$handleServerSuggestions(String[] suggestions) {
        if (ModernCommandsConfig.getEnabled()
            && ModernCommandsConfig.getCommandBlockSupport()
            && this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.onServerSuggestions(suggestions);
            return true;
        }
        return false;
    }
}
