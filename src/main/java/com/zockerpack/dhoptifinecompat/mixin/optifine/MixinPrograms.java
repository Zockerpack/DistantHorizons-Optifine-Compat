package com.zockerpack.dhoptifinecompat.mixin.optifine;

import com.zockerpack.dhoptifinecompat.shader.ShaderHooks;
import net.optifine.shaders.Program;
import net.optifine.shaders.Programs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Adds dh_terrain / dh_water to OptiFine's program list (before "final", so all of Shaders' arrays include them). */
@Mixin(value = Programs.class, remap = false)
public abstract class MixinPrograms
{
	@Inject(method = "makeComposite", at = @At("HEAD"))
	private void dhoptifinecompat$addDhPrograms(String name, CallbackInfoReturnable<Program> cir)
	{
		if ("final".equals(name))
		{
			ShaderHooks.registerPrograms((Programs) (Object) this);
		}
	}
}
