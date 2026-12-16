package com.zockerpack.dhoptifinecompat.mixin.optifine;

import com.zockerpack.dhoptifinecompat.shader.ShaderHooks;
import net.optifine.shaders.Program;
import net.optifine.shaders.Shaders;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Shaders.class, remap = false)
public abstract class MixinShaders
{
	@Inject(method = "init", at = @At("HEAD"))
	private static void dhoptifinecompat$initHead(CallbackInfo ci)
	{
		ShaderHooks.onShadersInit();
	}
	
	@Inject(method = "init", at = @At("TAIL"))
	private static void dhoptifinecompat$initTail(CallbackInfo ci)
	{
		ShaderHooks.onShadersInitDone();
	}
	
	@Inject(method = "setupProgram", at = @At("HEAD"))
	private static void dhoptifinecompat$setupProgramHead(Program program, String vShaderPath, String gShaderPath, String fShaderPath, CallbackInfo ci)
	{
		ShaderHooks.onSetupProgramStart(program);
	}
	
	@Inject(method = "setupProgram", at = @At("RETURN"))
	private static void dhoptifinecompat$setupProgramReturn(Program program, String vShaderPath, String gShaderPath, String fShaderPath, CallbackInfo ci)
	{
		ShaderHooks.onSetupProgramEnd();
	}
	
	/** binds DH's vertex attribute locations right before OptiFine links the program */
	@ModifyArg(
		method = "setupProgram",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/ARBShaderObjects;glLinkProgramARB(I)V")
	)
	private static int dhoptifinecompat$beforeLink(int programId)
	{
		ShaderHooks.beforeLink(programId);
		return programId;
	}
	
	@ModifyArg(
		method = "createVertShader",
		at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/ARBShaderObjects;glShaderSourceARB(ILjava/lang/CharSequence;)V"),
		index = 1
	)
	private static CharSequence dhoptifinecompat$patchVertexSource(CharSequence source)
	{
		return ShaderHooks.patchVertexSource(source);
	}
	
	@Inject(method = "useProgram", at = @At("RETURN"))
	private static void dhoptifinecompat$afterUseProgram(Program program, CallbackInfo ci)
	{
		ShaderHooks.afterUseProgram();
	}
	
	@Inject(method = "beginRender", at = @At("HEAD"))
	private static void dhoptifinecompat$beginRender(CallbackInfo ci)
	{
		ShaderHooks.onBeginRender();
	}
}
