package com.zockerpack.dhoptifinecompat.render;

import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiFramebuffer;
import org.lwjgl.opengl.GL30;

/**
 * Makes DH draw into whatever OptiFine framebuffer was bound when DH started rendering
 * (OptiFine's gbuffer framebuffer during the terrain pass). DH's own depth texture is attached
 * in place of OptiFine's depth while DH draws, so LODs never touch vanilla terrain depth.
 */
public class OptiFineDhFramebuffer implements IDhApiFramebuffer
{
	@Override
	public boolean overrideThisFrame() { return DhRenderBridge.inDhPass; }
	
	@Override
	public void bind()
	{
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, DhRenderBridge.targetFramebuffer);
	}
	
	/** attached in the texture clear event, once DH's depth texture is known to be current */
	@Override
	public void addDepthAttachment(int textureId, boolean isCombinedStencil) { }
	
	/** OptiFine's gbuffers are the color attachments, never replace them */
	@Override
	public void addColorAttachment(int textureIndex, int textureId) { }
	
	@Override
	public int getId() { return DhRenderBridge.targetFramebuffer; }
	
	@Override
	public int getStatus()
	{
		this.bind();
		return GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
	}
	
	/** OptiFine owns the framebuffer */
	@Override
	public void destroy() { }
	
	@Override
	public int getPriority() { return 1000; }
	
}
