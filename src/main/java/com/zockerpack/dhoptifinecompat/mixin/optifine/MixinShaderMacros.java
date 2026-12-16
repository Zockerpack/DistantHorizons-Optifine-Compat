package com.zockerpack.dhoptifinecompat.mixin.optifine;

import com.zockerpack.dhoptifinecompat.shader.ShaderHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Defines DISTANT_HORIZONS (+ DH_BLOCK_*) for shader sources and shaders.properties, like Iris does. */
@Pseudo
@Mixin(targets = "net.optifine.shaders.config.ShaderMacros", remap = false)
public abstract class MixinShaderMacros
{
	@Inject(method = "getFixedMacroLines", at = @At("RETURN"), cancellable = true)
	private static void dhoptifinecompat$addDhMacros(CallbackInfoReturnable<String> cir)
	{
		String extra = ShaderHooks.getExtraMacroLines();
		if (!extra.isEmpty())
		{
			cir.setReturnValue(cir.getReturnValue() + extra);
		}
	}
}
