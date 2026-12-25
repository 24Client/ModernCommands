package org.polyfrost.moderncommands.mixin;

import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.TextRenderer;
import org.polyfrost.moderncommands.client.CommandSyntaxHighlighter;
import org.polyfrost.moderncommands.hook.TextFieldWidgetHook;
import org.polyfrost.moderncommands.hook.TextSpanFormatter;
import org.polyfrost.moderncommands.hook.TextSpanFormatter.TextSpan;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(TextFieldWidget.class)
public abstract class Mixin_TextFieldWidget implements TextFieldWidgetHook {
    @Shadow @Final private TextRenderer textRenderer;
    @Shadow public int x;
    @Shadow public int y;
    @Shadow @Final private int height;
    @Shadow private String text;
    @Shadow private boolean hasBorder;
    @Shadow private int firstCharacterIndex;
    @Shadow private int selectionStart;
    @Shadow private int selectionEnd;
    @Shadow private boolean visible;

    @Shadow public abstract int getInnerWidth();

    @Unique private TextSpanFormatter moderncommands$formatter;
    @Unique private String moderncommands$suggestion;
    @Unique private Runnable moderncommands$responder;

    @Override
    public void moderncommands$setFormatter(TextSpanFormatter formatter) {
        this.moderncommands$formatter = formatter;
    }

    @Override
    public void moderncommands$setSuggestion(String suggestion) {
        this.moderncommands$suggestion = suggestion;
    }

    @Override
    public String moderncommands$getSuggestion() {
        return this.moderncommands$suggestion;
    }

    @Override
    public int moderncommands$getScreenX(int charIndex) {
        int baseX = this.hasBorder ? this.x + 4 : this.x;
        if (charIndex <= this.firstCharacterIndex) {
            return baseX;
        }
        int clamped = Math.min(charIndex, this.text.length());
        return baseX + this.textRenderer.getWidth(this.text.substring(this.firstCharacterIndex, clamped));
    }

    @Override
    public int moderncommands$getFirstCharacterIndex() {
        return this.firstCharacterIndex;
    }

    @Override
    public int moderncommands$getHeight() {
        return this.height;
    }

    @Override
    public void moderncommands$setResponder(Runnable responder) {
        this.moderncommands$responder = responder;
    }

    @Unique
    private void moderncommands$notifyResponder() {
        if (this.moderncommands$responder != null) {
            this.moderncommands$responder.run();
        }
    }

    @Unique
    private int moderncommands$drawFormatted(TextRenderer renderer, String slice, float xPos, float yPos, int defaultColor, int startIndex) {
        if (this.moderncommands$formatter != null && !slice.isEmpty()) {
            List<TextSpan> spans = this.moderncommands$formatter.format(slice, startIndex);
            if (spans != null && !spans.isEmpty()) {
                float curX = xPos;
                for (TextSpan span : spans) {
                    String part = span.getText();
                    if (!part.isEmpty()) {
                        renderer.drawWithShadow(part, curX, yPos, span.getColor());
                        curX += renderer.getWidth(part);
                    }
                }
                // Match TextRenderer.drawWithShadow's return convention (endX + 1 for shadow offset).
                return (int) curX + 1;
            }
        }
        return renderer.drawWithShadow(slice, xPos, yPos, defaultColor);
    }

    @Redirect(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/TextRenderer;drawWithShadow(Ljava/lang/String;FFI)I",
            ordinal = 0
        )
    )
    private int moderncommands$drawBeforeCursor(TextRenderer renderer, String slice, float xPos, float yPos, int color) {
        return moderncommands$drawFormatted(renderer, slice, xPos, yPos, color, this.firstCharacterIndex);
    }

    @Redirect(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/render/TextRenderer;drawWithShadow(Ljava/lang/String;FFI)I",
            ordinal = 1
        )
    )
    private int moderncommands$drawAfterCursor(TextRenderer renderer, String slice, float xPos, float yPos, int color) {
        return moderncommands$drawFormatted(renderer, slice, xPos, yPos, color, this.selectionStart);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void moderncommands$renderGhostSuggestion(CallbackInfo ci) {
        if (!this.visible || this.moderncommands$suggestion == null || this.moderncommands$suggestion.isEmpty()) {
            return;
        }
        if (this.selectionStart != this.text.length() || this.selectionStart != this.selectionEnd) {
            return;
        }
        String visibleSlice = this.textRenderer.trim(this.text.substring(this.firstCharacterIndex), this.getInnerWidth());
        if (this.firstCharacterIndex + visibleSlice.length() != this.text.length()) {
            return;
        }
        int textX = this.hasBorder ? this.x + 4 : this.x;
        int textY = this.hasBorder ? this.y + (this.height - 8) / 2 : this.y;
        int usedWidth = this.textRenderer.getWidth(visibleSlice);
        int remainingWidth = this.getInnerWidth() - usedWidth;
        if (remainingWidth <= 0) {
            return;
        }
        String trimmedSuggestion = this.textRenderer.trim(this.moderncommands$suggestion, remainingWidth);
        if (!trimmedSuggestion.isEmpty()) {
            this.textRenderer.drawWithShadow(
                trimmedSuggestion,
                (float) (textX + usedWidth),
                (float) textY,
                CommandSyntaxHighlighter.COLOR_GHOST_SUFFIX
            );
        }
    }

    @Inject(method = "setText", at = @At("TAIL"))
    private void moderncommands$onSetText(String text, CallbackInfo ci) {
        moderncommands$notifyResponder();
    }

    @Inject(method = "write", at = @At("TAIL"))
    private void moderncommands$onWrite(String text, CallbackInfo ci) {
        moderncommands$notifyResponder();
    }

    @Inject(method = "eraseCharacters", at = @At("TAIL"))
    private void moderncommands$onEraseCharacters(int characterOffset, CallbackInfo ci) {
        moderncommands$notifyResponder();
    }

    @Inject(method = "setCursor", at = @At("TAIL"))
    private void moderncommands$onSetCursor(int cursor, CallbackInfo ci) {
        moderncommands$notifyResponder();
    }
}
