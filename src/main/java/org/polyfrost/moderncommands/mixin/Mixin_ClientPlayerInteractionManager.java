package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.world.WorldSettings.GameMode;
import org.polyfrost.moderncommands.client.GameModeSwitcherLogic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class Mixin_ClientPlayerInteractionManager {
    @Inject(method = "setGameMode", at = @At("HEAD"))
    private void moderncommands$trackPreviousGameMode(GameMode gameMode, CallbackInfo ci) {
        GameModeSwitcherLogic.onGameModeChanged(gameMode);
    }
}
