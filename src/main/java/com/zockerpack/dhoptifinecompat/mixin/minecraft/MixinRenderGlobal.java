package com.zockerpack.dhoptifinecompat.mixin.minecraft;

import com.zockerpack.dhoptifinecompat.DhOptiFineCompat;
import com.zockerpack.dhoptifinecompat.render.DhRenderBridge;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockRenderLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Distant Horizons calls glUseProgram(0) after rendering LODs (directly, without telling
 * OptiFine). OptiFine then believes its gbuffers program is still active and renders
 * all terrain with the fixed function pipeline into its gbuffers, which garbles the image.
 * Re-activate OptiFine's program at the start of every terrain layer.
 * <p>
 * DH wraps the 4-arg method with @WrapMethod, so this HEAD injection runs inside the
 * wrapped original, i.e. after DH's LOD rendering.
 */
@Mixin(value = RenderGlobal.class, priority = 1100)
public abstract class MixinRenderGlobal
{
	@Inject(method = "renderBlockLayer(Lnet/minecraft/util/BlockRenderLayer;DILnet/minecraft/entity/Entity;)I", at = @At("HEAD"))
	private void dhoptifinecompat$restoreProgram(BlockRenderLayer layer, double partialTicks, int pass, Entity entity, CallbackInfoReturnable<Integer> cir)
	{
		if (DhOptiFineCompat.isDhPresent())
		{
			DhRenderBridge.restoreOptiFineProgram();
		}
	}
	
	@Inject(method = "renderBlockLayer(Lnet/minecraft/util/BlockRenderLayer;)V", at = @At("HEAD"))
	private void dhoptifinecompat$restoreProgramInner(BlockRenderLayer layer, CallbackInfo ci)
	{
		if (DhOptiFineCompat.isDhPresent())
		{
			DhRenderBridge.restoreOptiFineProgram();
		}
	}
}
