package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.CommandSuggestionsS2CPacket;
import net.minecraft.network.packet.s2c.play.LoginS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import net.minecraft.text.Text;
import org.polyfrost.moderncommands.client.GameModeSwitcherLogic;
import org.polyfrost.moderncommands.client.ModernCommandsConfig;
import org.polyfrost.moderncommands.client.ServerSuggestionCache;
import org.polyfrost.moderncommands.hook.SuggestionScreenHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class Mixin_ClientPlayNetworkHandler {
    @Shadow private Minecraft minecraft;

    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void moderncommands$onLogin(LoginS2CPacket packet, CallbackInfo ci) {
        ServerSuggestionCache.resetConnectionState();
        GameModeSwitcherLogic.resetHistory();
    }

    @Inject(method = "handlePlayerRespawn", at = @At("HEAD"))
    private void moderncommands$onRespawn(PlayerRespawnS2CPacket packet, CallbackInfo ci) {
        ServerSuggestionCache.onServerSwitch();
    }

    @Inject(method = "onDisconnect", at = @At("HEAD"))
    private void moderncommands$onDisconnect(Text reason, CallbackInfo ci) {
        ServerSuggestionCache.resetConnectionState();
        GameModeSwitcherLogic.resetHistory();
    }

    @Inject(
        method = "handleCommandSuggestions",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/network/packet/s2c/play/CommandSuggestionsS2CPacket;getSuggestions()[Ljava/lang/String;"
        ),
        cancellable = true
    )
    private void moderncommands$onCommandSuggestions(CommandSuggestionsS2CPacket packet, CallbackInfo ci) {
        if (!ModernCommandsConfig.getEnabled()) {
            return;
        }
        String[] suggestions = packet.getSuggestions();
        if (this.minecraft != null && this.minecraft.screen instanceof SuggestionScreenHook) {
            SuggestionScreenHook hook = (SuggestionScreenHook) this.minecraft.screen;
            if (hook.moderncommands$handleServerSuggestions(suggestions)) {
                ci.cancel();
                return;
            }
        }
        ServerSuggestionCache.recordServerResponse(suggestions);
    }
}
