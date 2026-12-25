package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.lwjgl.input.Mouse;
import org.polyfrost.moderncommands.client.MinecraftCommandEnvironment;
import org.polyfrost.moderncommands.client.ModernCommandSuggestions;
import org.polyfrost.moderncommands.client.ModernCommandsConfig;
import org.polyfrost.moderncommands.client.ServerSuggestionCache;
import org.polyfrost.moderncommands.hook.SuggestionScreenHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChatScreen.class, priority = 900)
public abstract class Mixin_ChatScreen extends Screen implements SuggestionScreenHook {
    @Shadow protected TextFieldWidget chatField;
    @Shadow private String initialChatText;

    @Unique private ModernCommandSuggestions moderncommands$suggestions;

    @Inject(method = "init", at = @At("TAIL"))
    private void moderncommands$init(CallbackInfo ci) {
        this.moderncommands$suggestions = new ModernCommandSuggestions(
            this.minecraft,
            this,
            this.chatField,
            this.textRenderer,
            false,
            false,
            1,
            true,
            ModernCommandsConfig::chatFillColor,
            ModernCommandsConfig::chatLineLimit,
            MinecraftCommandEnvironment.INSTANCE
        );
        boolean startsWithSlash = this.initialChatText != null && this.initialChatText.startsWith("/");
        this.moderncommands$suggestions.setAllowSuggestions(startsWithSlash);
        this.moderncommands$suggestions.updateCommandInfo(false);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void moderncommands$tick(CallbackInfo ci) {
        if (this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.tick();
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void moderncommands$keyPressed(char chr, int key, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null && this.moderncommands$suggestions.keyPressed(key)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "keyPressed",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/game/ChatScreen;sendChatMessage(Ljava/lang/String;)V"
        )
    )
    private void moderncommands$recordSentCommand(char chr, int key, CallbackInfo ci) {
        if (this.chatField != null) {
            ServerSuggestionCache.recordSentCommand(this.chatField.getText().trim());
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void moderncommands$mouseClicked(int mouseX, int mouseY, int mouseButton, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null && this.moderncommands$suggestions.mouseClicked(mouseX, mouseY, mouseButton)) {
            ci.cancel();
        }
    }

    @Redirect(
        method = "handleMouse",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getEventDWheel()I", remap = false)
    )
    private int moderncommands$handleMouseWheel() {
        int dWheel = Mouse.getEventDWheel();
        if (dWheel != 0 && this.moderncommands$suggestions != null && this.minecraft != null && this.minecraft.width > 0 && this.minecraft.height > 0) {
            int mouseX = Mouse.getX() * this.width / this.minecraft.width;
            int mouseY = this.height - Mouse.getY() * this.height / this.minecraft.height - 1;
            if (this.moderncommands$suggestions.mouseScrolled(mouseX, mouseY, dWheel)) {
                return 0;
            }
        }
        return dWheel;
    }

    @Inject(method = "goThroughHistory(I)V", at = @At("HEAD"))
    private void moderncommands$onHistoryMove(int offset, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.setAllowSuggestions(false);
        }
    }

    @Inject(method = "setMessageHistory", at = @At("HEAD"), cancellable = true)
    private void moderncommands$onLegacySuggestions(String[] suggestions, CallbackInfo ci) {
        if (ModernCommandsConfig.getEnabled() && this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.onServerSuggestions(suggestions);
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void moderncommands$render(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        if (this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.render(mouseX, mouseY);
        }
    }

    @Override
    public boolean moderncommands$handleServerSuggestions(String[] suggestions) {
        if (ModernCommandsConfig.getEnabled() && this.moderncommands$suggestions != null) {
            this.moderncommands$suggestions.onServerSuggestions(suggestions);
            return true;
        }
        return false;
    }
}
