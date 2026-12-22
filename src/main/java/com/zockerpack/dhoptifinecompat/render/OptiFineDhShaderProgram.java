package com.zockerpack.dhoptifinecompat.render;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShaderProgram;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3f;
import com.zockerpack.dhoptifinecompat.shader.GlslPatcher;
import com.zockerpack.dhoptifinecompat.shader.ShaderHooks;
import net.minecraft.client.renderer.GlStateManager;
import net.optifine.shaders.Program;
import net.optifine.shaders.Shaders;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * Renders DH's LOD buffers with the shader pack's dh_terrain / dh_water program, activated
 * through OptiFine's own useProgram so all of OptiFine's uniforms, samplers and draw buffers apply.
 */
public class OptiFineDhShaderProgram implements IDhApiShaderProgram
{
	/** bytes per vertex of DH's POS_META_COLOR_MATERIAL_NORMAL_TEXTURE format */
	private static final int STRIDE = 16;
	
	private int vao = 0;
	private int modelOffsetProgram = -1;
	private int modelOffsetLocation = -1;
	
	
	private Program currentProgram()
	{
		if (DhRenderBridge.inShadowPass)
		{
			return ShaderHooks.dhShadow;
		}
		if (DhRenderBridge.currentPass == EDhApiRenderPass.TRANSPARENT && ShaderHooks.dhWater != null && ShaderHooks.dhWater.getId() != 0)
		{
			return ShaderHooks.dhWater;
		}
		return ShaderHooks.dhTerrain;
	}
	
	@Override
	public boolean overrideThisFrame() { return DhRenderBridge.inDhPass; }
	
	@Override
	public int getId() { return Shaders.activeProgramID; }
	
	@Override
	public void bind()
	{
		Shaders.useProgram(this.currentProgram());
		// OptiFine thinks the program is already active if DH reset GL behind its back
		GL20.glUseProgram(Shaders.activeProgramID);
		
		if (this.vao == 0)
		{
			this.vao = GL30.glGenVertexArrays();
		}
		GL30.glBindVertexArray(this.vao);
	}
	
	@Override
	public void unbind()
	{
		// the program is restored to OptiFine's in DhRenderBridge, never glUseProgram(0) here
		GL30.glBindVertexArray(0);
	}
	
	@Override
	public void free()
	{
		if (this.vao != 0)
		{
			GL30.glDeleteVertexArrays(this.vao);
			this.vao = 0;
		}
	}
	
	@Override
	public void fillUniformData(DhApiRenderParam params)
	{
		// DH calls this twice per pass (once as override, once as the frame's program)
		DhRenderBridge.pushMatrices();
		
		// DH set MC's framebuffer size, OptiFine's gbuffers may be scaled (DH leaves the shadow viewport alone)
		if (!DhRenderBridge.inShadowPass && Shaders.renderWidth > 0 && Shaders.renderHeight > 0)
		{
			GlStateManager.viewport(0, 0, Shaders.renderWidth, Shaders.renderHeight);
		}
		
		// apply new projection/fog related uniforms now that the values are known
		ShaderHooks.afterUseProgram();
		
		// gbuffer programs expect texture unit 0 to be active
		GlStateManager.setActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
		GL11.glMatrixMode(GL11.GL_MODELVIEW);
	}
	
	@Override
	public void setModelOffsetPos(DhApiVec3f pos)
	{
		int program = Shaders.activeProgramID;
		if (program != this.modelOffsetProgram)
		{
			this.modelOffsetProgram = program;
			this.modelOffsetLocation = GL20.glGetUniformLocation(program, GlslPatcher.UNIFORM_MODEL_OFFSET);
		}
		if (this.modelOffsetLocation >= 0)
		{
			GL20.glUniform3f(this.modelOffsetLocation, pos.x, pos.y, pos.z);
		}
	}
	
	@Override
	public void bindVertexBuffer(int vbo)
	{
		GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
		
		GL20.glEnableVertexAttribArray(GlslPatcher.LOC_POSITION);
		GL20.glVertexAttribPointer(GlslPatcher.LOC_POSITION, 4, GL11.GL_UNSIGNED_SHORT, false, STRIDE, 0);
		GL20.glEnableVertexAttribArray(GlslPatcher.LOC_COLOR);
		GL20.glVertexAttribPointer(GlslPatcher.LOC_COLOR, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, 8);
		GL20.glEnableVertexAttribArray(GlslPatcher.LOC_EXTRA);
		GL20.glVertexAttribPointer(GlslPatcher.LOC_EXTRA, 4, GL11.GL_UNSIGNED_BYTE, false, STRIDE, 12);
	}
	
	@Override
	public int getPriority() { return 1000; }
	
}
