package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.lwjgl.input.Keyboard;
import org.polyfrost.moderncommands.client.GameModeSwitcherScreen;
import org.polyfrost.moderncommands.client.ModernCommandsConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Minecraft.class, priority = 1600)
public abstract class Mixin_Minecraft {
    @Inject(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;handleGuiKeyBindings()V",
            shift = At.Shift.AFTER
        )
    )
    private void moderncommands$onKeyTick(CallbackInfo ci) {
        GameModeSwitcherScreen.tryHandleF3F4((Minecraft) (Object) this);
    }

    @Redirect(
        method = "tick",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/GameRenderer;disableShader()V"
        )
    )
    private void moderncommands$skipDisableShaderOnF3F4(GameRenderer gameRenderer) {
        if (ModernCommandsConfig.getEnabled()
            && ModernCommandsConfig.getGameModeSwitcher()
            && Keyboard.isKeyDown(Keyboard.KEY_F3)) {
            return;
        }
        gameRenderer.disableShader();
    }
}
