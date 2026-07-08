package com.realikun.aicommand.mixin;

import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 彻底解除聊天栏字数限制。
 * 构造器和 setMaxLength 后都强制覆盖为 32767。
 */
@Mixin(EditBox.class)
public class ChatLengthMixin {

	@Shadow
	private int maxLength;

	@Inject(method = "<init>*", at = @At("TAIL"))
	private void initMaxLength(CallbackInfo ci) {
		this.maxLength = 32767;
	}

	@Inject(method = "setMaxLength", at = @At("TAIL"))
	private void enforceMaxLength(int val, CallbackInfo ci) {
		this.maxLength = 32767;
	}
}
