package com.zockerpack.dhoptifinecompat.compat;

import com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.IIrisAccessor;
import net.optifine.shaders.Shaders;

/**
 * Tells Distant Horizons that a shader mod is present. This switches DH to the vertex format,
 * framebuffer handling and render order it uses with Iris; our event handlers do the rest.
 */
public class OptiFineIrisAccessor implements IIrisAccessor
{
	@Override
	public String getModName() { return "OptiFine"; }
	
	@Override
	public boolean isShaderPackInUse() { return Shaders.shaderPackLoaded; }
	
	@Override
	public boolean isRenderingShadowPass() { return Shaders.isShadowPass; }
	
	@Override
	public boolean isReverseZDuringShaders() { return false; }
	
	@Override
	public boolean supportsMultiBackend() { return false; }
	
	@Override
	public int getFramebufferDepthTextureId(Object framebuffer) { return -1; }
	
}
