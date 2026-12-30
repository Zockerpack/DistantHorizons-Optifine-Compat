package com.zockerpack.dhoptifinecompat.render;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.rendering.EDhApiRenderPass;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiFramebuffer;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShaderProgram;
import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeApplyShaderRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeDeferredRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeFogRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeGenericObjectRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderCleanupEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderSetupEvent;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeTextureClearEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.api.objects.DhApiResult;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;
import com.seibel.distanthorizons.core.config.Config;
import com.seibel.distanthorizons.core.config.types.ConfigEntry;
import com.seibel.distanthorizons.coreapi.DependencyInjection.OverrideInjector;
import com.zockerpack.dhoptifinecompat.DhOptiFineCompat;
import com.zockerpack.dhoptifinecompat.shader.ShaderHooks;
import net.minecraft.client.renderer.GlStateManager;
import net.optifine.shaders.Program;
import net.optifine.shaders.Shaders;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;

/**
 * Glue between Distant Horizons' render API and OptiFine's shader pipeline.
 * <p>
 * Flow of one frame with an OptiFine shader pack that has dh_terrain:
 * <ol>
 *     <li>OptiFine shadow pass: DH's injected call is cancelled (no dh_shadow support).</li>
 *     <li>Start of the solid terrain layer: DH renders opaque LODs. We redirect DH into
 *     OptiFine's gbuffer framebuffer (with DH's own depth texture attached in place of
 *     OptiFine's), using the pack's dh_terrain program via OptiFine's useProgram, so the
 *     pack's uniforms, custom uniforms and DRAWBUFFERS all apply.</li>
 *     <li>Afterwards the depth is copied to dhDepthTex1, OptiFine's depth attachment, program,
 *     matrices and viewport are restored.</li>
 *     <li>OptiFine's deferred passes run and can read dhDepthTex0/1.</li>
 *     <li>Translucent layer: DH renders water LODs with dh_water the same way.</li>
 *     <li>Composite passes read dhDepthTex0 (opaque + water) and dhDepthTex1 (opaque).</li>
 * </ol>
 */
public final class DhRenderBridge
{
	public static final UniformValues UNIFORMS = new UniformValues();

	static final OptiFineDhFramebuffer FRAMEBUFFER = new OptiFineDhFramebuffer();
	static final OptiFineDhShaderProgram PROGRAM = new OptiFineDhShaderProgram();
	static final OptiFineShadowFrustum SHADOW_FRUSTUM = new OptiFineShadowFrustum();

	private static final String API_USER = "dhoptifinecompat";

	// per DH render pass state
	static boolean inDhPass = false;
	static EDhApiRenderPass currentPass = EDhApiRenderPass.OPAQUE;
	/** true while DH renders into OptiFine's shadow map with dh_shadow */
	static boolean inShadowPass = false;
	static int targetFramebuffer = 0;
	private static Program savedProgram;
	private static int savedDepthAttachment = -1;
	private static boolean depthSwapped = false;
	private static boolean matricesPushed = false;

	// depth textures
	private static final DepthTextures DEPTH = new DepthTextures();

	private static boolean configOverridesActive = false;
	private static boolean warnedNoProgram = false;

	private static final float[] TMP = new float[16];

	private DhRenderBridge() { }



	//=======//
	// state //
	//=======//

	public static boolean isShaderPackActive()
	{
		return Shaders.shaderPackLoaded && Shaders.isShaderPackInitialized;
	}

	private static boolean shouldRenderThroughShaderPack()
	{
		return isShaderPackActive() && !Shaders.isShadowPass && ShaderHooks.dhProgramsAvailable();
	}



	//================//
	// event handlers //
	//================//

	public static void registerDhEventHandlers()
	{
		DhApi.events.bind(DhApiBeforeRenderEvent.class, new DhApiBeforeRenderEvent()
		{
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) { onBeforeRender(event, false); }
		});
		DhApi.events.bind(DhApiBeforeDeferredRenderEvent.class, new DhApiBeforeDeferredRenderEvent()
		{
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) { onBeforeRender(event, true); }
		});
		DhApi.events.bind(DhApiBeforeRenderSetupEvent.class, new DhApiBeforeRenderSetupEvent()
		{
			@Override
			public void beforeSetup(DhApiEventParam<DhApiRenderParam> event) { onBeforeSetup(event.value); }
		});
		DhApi.events.bind(DhApiBeforeTextureClearEvent.class, new DhApiBeforeTextureClearEvent()
		{
			@Override
			public void beforeClear(DhApiCancelableEventParam<DhApiRenderParam> event) { onBeforeTextureClear(event); }
		});
		DhApi.events.bind(DhApiBeforeRenderCleanupEvent.class, new DhApiBeforeRenderCleanupEvent()
		{
			@Override
			public void beforeCleanup(DhApiEventParam<DhApiRenderParam> event) { onBeforeCleanup(event.value); }
		});
		DhApi.events.bind(DhApiBeforeApplyShaderRenderEvent.class, new DhApiBeforeApplyShaderRenderEvent()
		{
			@Override
			public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event)
			{
				// LODs are already in OptiFine's gbuffers, don't copy DH's color texture onto MC's framebuffer
				if (inDhPass)
				{
					event.cancelEvent();
				}
			}
		});
		DhApi.events.bind(DhApiBeforeFogRenderEvent.class, new DhApiBeforeFogRenderEvent()
		{
			@Override
			public void beforeRender(DhApiCancelableEventParam<EventParam> event)
			{
				// the shader pack draws its own fog
				if (inDhPass)
				{
					event.cancelEvent();
				}
			}
		});
		DhApi.events.bind(DhApiBeforeGenericObjectRenderEvent.class, new DhApiBeforeGenericObjectRenderEvent()
		{
			@Override
			public void beforeRender(DhApiCancelableEventParam<EventParam> event)
			{
				// DH's generic objects (clouds, beacon beams) use DH's own shader which would
				// write garbage into the pack's extra gbuffers
				if (inDhPass)
				{
					event.cancelEvent();
				}
			}
		});
	}

	private static void onBeforeRender(DhApiCancelableEventParam<DhApiRenderParam> event, boolean deferred)
	{
		boolean shaders = isShaderPackActive();
		updateConfigOverrides(shaders);

		if (DhApi.Delayed.renderProxy != null)
		{
			// with shaders: opaque LODs before deferred, water LODs during the translucent pass (like Iris)
			DhApi.Delayed.renderProxy.setDeferTransparentRendering(shaders);
		}

		if (!shaders)
		{
			return;
		}

		if (Shaders.isShadowPass)
		{
			// LODs cast shadows only if the pack has dh_shadow; water LODs never do
			if (deferred || !ShaderHooks.dhProgramsAvailable() || !ShaderHooks.dhShadowAvailable() || !OptiFineShadowState.capture())
			{
				event.cancelEvent();
				return;
			}
			// cull against the shadow map; DH looks this up while building the shadow render list
			OverrideInjector.INSTANCE.bind(IDhApiShadowCullingFrustum.class, SHADOW_FRUSTUM);
			return;
		}

		if (!ShaderHooks.dhProgramsAvailable())
		{
			if (!warnedNoProgram)
			{
				warnedNoProgram = true;
				DhOptiFineCompat.LOGGER.warn("The active shader pack has no dh_terrain program, Distant Horizons LODs won't be rendered.");
			}
			event.cancelEvent();
			return;
		}
		warnedNoProgram = false;
	}

	private static void onBeforeSetup(DhApiRenderParam params)
	{
		// always start from a clean override state
		OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, FRAMEBUFFER);
		OverrideInjector.INSTANCE.unbind(IDhApiShaderProgram.class, PROGRAM);
		inDhPass = false;
		inShadowPass = false;

		boolean shadowPass = isShaderPackActive() && Shaders.isShadowPass;
		if (shadowPass ? !(ShaderHooks.dhProgramsAvailable() && ShaderHooks.dhShadowAvailable()) : !shouldRenderThroughShaderPack())
		{
			return;
		}

		currentPass = params.renderPass;
		if (currentPass == EDhApiRenderPass.OPAQUE_AND_TRANSPARENT)
		{
			// shouldn't happen since transparent rendering is deferred, treat it as opaque
			currentPass = EDhApiRenderPass.OPAQUE;
		}

		savedProgram = Shaders.activeProgram;
		targetFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
		savedDepthAttachment = -1;
		depthSwapped = false;

		if (shadowPass)
		{
			// OptiFine's shadow framebuffer, viewport and matrices are already set up, nothing to swap
			inShadowPass = true;
		}
		else
		{
			UNIFORMS.update(params);
		}

		OverrideInjector.INSTANCE.bind(IDhApiFramebuffer.class, FRAMEBUFFER);
		OverrideInjector.INSTANCE.bind(IDhApiShaderProgram.class, PROGRAM);
		inDhPass = true;
	}

	private static void onBeforeTextureClear(DhApiCancelableEventParam<DhApiRenderParam> event)
	{
		if (!inDhPass)
		{
			return;
		}

		if (inShadowPass)
		{
			// LODs go straight into OptiFine's shadow map, which must not be cleared
			event.cancelEvent();
			return;
		}

		// DH may have (re)created its depth texture after the framebuffer was bound
		attachDhDepth();

		if (event.value.renderPass != EDhApiRenderPass.TRANSPARENT)
		{
			GlStateManager.depthMask(true);
			GL11.glClearDepth(1.0);
			GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
		}

		// never let DH clear the color attachments, they are OptiFine's gbuffers
		event.cancelEvent();
	}

	private static void onBeforeCleanup(DhApiRenderParam params)
	{
		if (!inDhPass)
		{
			return;
		}
		inDhPass = false;

		if (inShadowPass)
		{
			inShadowPass = false;
			try
			{
				restoreAfterDhPass();
				// DH clears the bound framebuffer's depth right after this event when it renders into
				// MC's/OptiFine's framebuffer, which would erase the shadow map. A clear respects the
				// depth mask, and DH restores the mask through GlStateManager afterwards.
				GlStateManager.depthMask(false);
			}
			finally
			{
				OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, FRAMEBUFFER);
				OverrideInjector.INSTANCE.unbind(IDhApiShaderProgram.class, PROGRAM);
				OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, SHADOW_FRUSTUM);
			}
			return;
		}

		try
		{
			int dhDepth = getDhDepthTextureId();
			if (currentPass != EDhApiRenderPass.TRANSPARENT && dhDepth > 0)
			{
				// dhDepthTex1 = LOD depth without translucents
				DEPTH.copyToNoTranslucent(dhDepth);
			}

			restoreAfterDhPass();

			if (dhDepth > 0)
			{
				DEPTH.bindForShaders(dhDepth);
			}
		}
		finally
		{
			OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, FRAMEBUFFER);
			OverrideInjector.INSTANCE.unbind(IDhApiShaderProgram.class, PROGRAM);
		}
	}



	//=================//
	// depth / buffers //
	//=================//

	static int getDhDepthTextureId()
	{
		if (DhApi.Delayed.renderProxy == null)
		{
			return -1;
		}
		DhApiResult<Integer> result = DhApi.Delayed.renderProxy.getDhDepthTextureGlId();
		return (result != null && result.success && result.payload != null) ? result.payload : -1;
	}

	/** Swaps OptiFine's gbuffer depth attachment for DH's depth texture (once per DH pass). */
	static void attachDhDepth()
	{
		int dhDepth = getDhDepthTextureId();
		if (dhDepth <= 0)
		{
			return;
		}

		if (!depthSwapped)
		{
			int type = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
			savedDepthAttachment = (type == GL11.GL_TEXTURE)
				? GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME)
				: -1;
			depthSwapped = true;
		}
		GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, dhDepth, 0);
	}

	private static void restoreAfterDhPass()
	{
		// framebuffer + depth attachment
		GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetFramebuffer);
		if (depthSwapped)
		{
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, Math.max(savedDepthAttachment, 0), 0);
			depthSwapped = false;
		}

		popMatrices();

		// viewport (DH sets MC's framebuffer size, OptiFine may render at a different scale)
		if (!inShadowPass && !Shaders.isShadowPass && Shaders.isRenderingDfb && Shaders.renderWidth > 0 && Shaders.renderHeight > 0)
		{
			GlStateManager.viewport(0, 0, Shaders.renderWidth, Shaders.renderHeight);
		}

		// program + draw buffers
		if (savedProgram != null)
		{
			Shaders.useProgram(savedProgram);
		}
		GL30.glBindVertexArray(0);
	}

	/**
	 * DH calls glUseProgram(0) behind OptiFine's back after rendering (and even when the render
	 * was cancelled), which would make the following terrain render without the shader pack.
	 * Called from the head of RenderGlobal#renderBlockLayer.
	 */
	public static void restoreOptiFineProgram()
	{
		if (inDhPass)
		{
			// DH threw half way through its pass (it catches & logs that itself), undo our changes
			inDhPass = false;
			restoreAfterDhPass();
			inShadowPass = false;
			OverrideInjector.INSTANCE.unbind(IDhApiFramebuffer.class, FRAMEBUFFER);
			OverrideInjector.INSTANCE.unbind(IDhApiShaderProgram.class, PROGRAM);
		}
		OverrideInjector.INSTANCE.unbind(IDhApiShadowCullingFrustum.class, SHADOW_FRUSTUM);
		
		if (Shaders.shaderPackLoaded && Shaders.activeProgramID > 0)
		{
			GL20.glUseProgram(Shaders.activeProgramID);
		}
	}

	/** start of an OptiFine shader frame */
	public static void onFrameStart()
	{
		DEPTH.bindDefaults();
	}



	//==========//
	// matrices //
	//==========//

	/** Loads DH's projection/model view into the fixed function matrices for gl_ModelViewMatrix & co. */
	static void pushMatrices()
	{
		if (matricesPushed)
		{
			return;
		}
		matricesPushed = true;

		// shadow pass: OptiFine's shadow camera, so gl_ModelViewMatrix etc. match the pack's shadow programs
		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.pushMatrix();
		GL11.glLoadMatrix(inShadowPass ? OptiFineShadowState.PROJECTION : UNIFORMS.projection);
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.pushMatrix();
		GL11.glLoadMatrix(inShadowPass ? OptiFineShadowState.MODEL_VIEW : UNIFORMS.modelView);
	}

	private static void popMatrices()
	{
		if (!matricesPushed)
		{
			return;
		}
		matricesPushed = false;

		GlStateManager.matrixMode(GL11.GL_PROJECTION);
		GlStateManager.popMatrix();
		GlStateManager.matrixMode(GL11.GL_MODELVIEW);
		GlStateManager.popMatrix();
	}



	//==================//
	// config overrides //
	//==================//

	/** Features of DH's own renderer that conflict with a shader pack's gbuffers. */
	private static void updateConfigOverrides(boolean shadersActive)
	{
		if (shadersActive == configOverridesActive)
		{
			return;
		}
		configOverridesActive = shadersActive;

		Boolean value = shadersActive ? Boolean.FALSE : null;
		setOverride(Config.Client.Advanced.Graphics.enableSsao, value);
		setOverride(Config.Client.Advanced.Graphics.Texture.enableTexturedLods, value);
		setOverride(Config.Client.Advanced.Graphics.GenericRendering.enableGenericRendering, value);
		setOverride(Config.Client.Advanced.Graphics.Fog.enableDhFog, value);
	}

	private static void setOverride(ConfigEntry<Boolean> entry, Boolean value)
	{
		try
		{
			entry.setMcVersionOverrideValue(value);
		}
		catch (RuntimeException e)
		{
			DhOptiFineCompat.LOGGER.warn("Unable to override DH config [" + entry + "]", e);
		}
	}



	//==========//
	// uniforms //
	//==========//

	public static final class UniformValues
	{
		public float nearPlane = 0.05f;
		public float farPlane = 1.0f;
		public int renderDistance = 0;
		public final FloatBuffer projection = identity();
		public final FloatBuffer projectionInverse = identity();
		public final FloatBuffer previousProjection = identity();
		public final FloatBuffer modelView = identity();
		private final float[] lastProjection = new float[16];
		private boolean hasLast = false;

		void update(DhApiRenderParam params)
		{
			this.nearPlane = params.nearClipPlane;
			this.farPlane = params.farClipPlane;
			try
			{
				this.renderDistance = DhApi.Delayed.configs.graphics().chunkRenderDistance().getValue() * 16;
			}
			catch (RuntimeException ignored) { }

			// only roll the previous projection once per frame (opaque pass)
			if (params.renderPass != EDhApiRenderPass.TRANSPARENT && this.hasLast)
			{
				this.previousProjection.clear();
				this.previousProjection.put(this.lastProjection).flip();
			}

			putColumnMajor(params.dhProjectionMatrix, this.projection);
			putColumnMajor(params.dhModelViewMatrix, this.modelView);

			// DhApiMat4f#invert() returns a wrong matrix in DH 3.5.0 (e.g. -98.4 instead of 2.12 for a 0.472
			// x-scale), which breaks every pack that reconstructs LOD positions from dhProjectionInverse.
			// Invert the uploaded column-major matrix ourselves instead.
			float[] proj = new float[16];
			float[] inv = new float[16];
			for (int i = 0; i < 16; i++)
			{
				proj[i] = this.projection.get(i);
			}
			if (invert4x4(proj, inv))
			{
				this.projectionInverse.clear();
				this.projectionInverse.put(inv).flip();
			}

			if (params.renderPass != EDhApiRenderPass.TRANSPARENT)
			{
				for (int i = 0; i < 16; i++)
				{
					this.lastProjection[i] = this.projection.get(i);
				}
				if (!this.hasLast)
				{
					this.previousProjection.clear();
					this.previousProjection.put(this.lastProjection).flip();
				}
				this.hasLast = true;
			}
		}

		/** general 4x4 inverse (cofactor expansion), works on column-major and row-major alike */
		static boolean invert4x4(float[] m, float[] out)
		{
			float[] inv = new float[16];
			inv[0] = m[5] * m[10] * m[15] - m[5] * m[11] * m[14] - m[9] * m[6] * m[15] + m[9] * m[7] * m[14] + m[13] * m[6] * m[11] - m[13] * m[7] * m[10];
			inv[4] = -m[4] * m[10] * m[15] + m[4] * m[11] * m[14] + m[8] * m[6] * m[15] - m[8] * m[7] * m[14] - m[12] * m[6] * m[11] + m[12] * m[7] * m[10];
			inv[8] = m[4] * m[9] * m[15] - m[4] * m[11] * m[13] - m[8] * m[5] * m[15] + m[8] * m[7] * m[13] + m[12] * m[5] * m[11] - m[12] * m[7] * m[9];
			inv[12] = -m[4] * m[9] * m[14] + m[4] * m[10] * m[13] + m[8] * m[5] * m[14] - m[8] * m[6] * m[13] - m[12] * m[5] * m[10] + m[12] * m[6] * m[9];
			inv[1] = -m[1] * m[10] * m[15] + m[1] * m[11] * m[14] + m[9] * m[2] * m[15] - m[9] * m[3] * m[14] - m[13] * m[2] * m[11] + m[13] * m[3] * m[10];
			inv[5] = m[0] * m[10] * m[15] - m[0] * m[11] * m[14] - m[8] * m[2] * m[15] + m[8] * m[3] * m[14] + m[12] * m[2] * m[11] - m[12] * m[3] * m[10];
			inv[9] = -m[0] * m[9] * m[15] + m[0] * m[11] * m[13] + m[8] * m[1] * m[15] - m[8] * m[3] * m[13] - m[12] * m[1] * m[11] + m[12] * m[3] * m[9];
			inv[13] = m[0] * m[9] * m[14] - m[0] * m[10] * m[13] - m[8] * m[1] * m[14] + m[8] * m[2] * m[13] + m[12] * m[1] * m[10] - m[12] * m[2] * m[9];
			inv[2] = m[1] * m[6] * m[15] - m[1] * m[7] * m[14] - m[5] * m[2] * m[15] + m[5] * m[3] * m[14] + m[13] * m[2] * m[7] - m[13] * m[3] * m[6];
			inv[6] = -m[0] * m[6] * m[15] + m[0] * m[7] * m[14] + m[4] * m[2] * m[15] - m[4] * m[3] * m[14] - m[12] * m[2] * m[7] + m[12] * m[3] * m[6];
			inv[10] = m[0] * m[5] * m[15] - m[0] * m[7] * m[13] - m[4] * m[1] * m[15] + m[4] * m[3] * m[13] + m[12] * m[1] * m[7] - m[12] * m[3] * m[5];
			inv[14] = -m[0] * m[5] * m[14] + m[0] * m[6] * m[13] + m[4] * m[1] * m[14] - m[4] * m[2] * m[13] - m[12] * m[1] * m[6] + m[12] * m[2] * m[5];
			inv[3] = -m[1] * m[6] * m[11] + m[1] * m[7] * m[10] + m[5] * m[2] * m[11] - m[5] * m[3] * m[10] - m[9] * m[2] * m[7] + m[9] * m[3] * m[6];
			inv[7] = m[0] * m[6] * m[11] - m[0] * m[7] * m[10] - m[4] * m[2] * m[11] + m[4] * m[3] * m[10] + m[8] * m[2] * m[7] - m[8] * m[3] * m[6];
			inv[11] = -m[0] * m[5] * m[11] + m[0] * m[7] * m[9] + m[4] * m[1] * m[11] - m[4] * m[3] * m[9] - m[8] * m[1] * m[7] + m[8] * m[3] * m[5];
			inv[15] = m[0] * m[5] * m[10] - m[0] * m[6] * m[9] - m[4] * m[1] * m[10] + m[4] * m[2] * m[9] + m[8] * m[1] * m[6] - m[8] * m[2] * m[5];
			float det = m[0] * inv[0] + m[1] * inv[4] + m[2] * inv[8] + m[3] * inv[12];
			if (det == 0.0f || Float.isNaN(det) || Float.isInfinite(det))
			{
				return false;
			}
			float invDet = 1.0f / det;
			for (int i = 0; i < 16; i++)
			{
				out[i] = inv[i] * invDet;
			}
			return true;
		}

		private static FloatBuffer identity()
		{
			FloatBuffer buffer = BufferUtils.createFloatBuffer(16);
			buffer.put(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}).flip();
			return buffer;
		}
	}

	/** DhApiMat4f is row major (mRC = row R, column C), GL wants column major */
	static void putColumnMajor(DhApiMat4f m, FloatBuffer out)
	{
		float[] a = TMP;
		a[0] = m.m00; a[1] = m.m10; a[2] = m.m20; a[3] = m.m30;
		a[4] = m.m01; a[5] = m.m11; a[6] = m.m21; a[7] = m.m31;
		a[8] = m.m02; a[9] = m.m12; a[10] = m.m22; a[11] = m.m32;
		a[12] = m.m03; a[13] = m.m13; a[14] = m.m23; a[15] = m.m33;
		out.clear();
		out.put(a).flip();
	}



	//================//
	// depth textures //
	//================//

	private static final class DepthTextures
	{
		/** 1x1 depth texture containing the far plane, used when DH didn't render this frame */
		private int emptyDepth = 0;
		private int noTranslucent = 0;
		private int noTranslucentWidth = 0;
		private int noTranslucentHeight = 0;
		private int readFbo = 0;
		private int drawFbo = 0;
		private boolean unitsChecked = false;
		private boolean unitsAvailable = true;

		private boolean checkUnits()
		{
			if (!this.unitsChecked)
			{
				this.unitsChecked = true;
				int maxUnits = GL11.glGetInteger(GL20.GL_MAX_TEXTURE_IMAGE_UNITS);
				this.unitsAvailable = maxUnits > ShaderHooks.UNIT_DH_DEPTH_1;
				if (!this.unitsAvailable)
				{
					DhOptiFineCompat.LOGGER.error("GPU only supports " + maxUnits + " fragment texture units, dhDepthTex0/1 (units "
						+ ShaderHooks.UNIT_DH_DEPTH_0 + "/" + ShaderHooks.UNIT_DH_DEPTH_1 + ") are unavailable.");
				}
			}
			return this.unitsAvailable;
		}

		void bindDefaults()
		{
			if (!this.checkUnits())
			{
				return;
			}

			if (this.emptyDepth == 0)
			{
				this.emptyDepth = createDepthTexture(1, 1);
				FloatBuffer one = BufferUtils.createFloatBuffer(1);
				one.put(1.0f).flip();
				int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.emptyDepth);
				GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, one);
				GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
			}

			bindToUnit(ShaderHooks.UNIT_DH_DEPTH_0, this.emptyDepth);
			bindToUnit(ShaderHooks.UNIT_DH_DEPTH_1, this.emptyDepth);
		}

		void bindForShaders(int dhDepthTexture)
		{
			if (!this.checkUnits())
			{
				return;
			}

			bindToUnit(ShaderHooks.UNIT_DH_DEPTH_0, dhDepthTexture);
			bindToUnit(ShaderHooks.UNIT_DH_DEPTH_1, this.noTranslucent != 0 ? this.noTranslucent : dhDepthTexture);
		}

		void copyToNoTranslucent(int dhDepthTexture)
		{
			int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, dhDepthTexture);
			int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
			int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
			if (width <= 0 || height <= 0)
			{
				return;
			}

			if (this.noTranslucent == 0 || width != this.noTranslucentWidth || height != this.noTranslucentHeight)
			{
				if (this.noTranslucent != 0)
				{
					GL11.glDeleteTextures(this.noTranslucent);
				}
				this.noTranslucent = createDepthTexture(width, height);
				this.noTranslucentWidth = width;
				this.noTranslucentHeight = height;
			}
			if (this.readFbo == 0)
			{
				this.readFbo = GL30.glGenFramebuffers();
				this.drawFbo = GL30.glGenFramebuffers();
			}

			int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
			int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);

			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.readFbo);
			GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, dhDepthTexture, 0);
			GL11.glReadBuffer(GL11.GL_NONE);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.drawFbo);
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, this.noTranslucent, 0);
			GL11.glDrawBuffer(GL11.GL_NONE);

			GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);

			// detach so DH can freely delete/recreate its texture
			GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);

			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
		}

		private static int createDepthTexture(int width, int height)
		{
			int texture = GL11.glGenTextures();
			int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12_CLAMP_TO_EDGE);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12_CLAMP_TO_EDGE);
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_DEPTH_COMPONENT32F, width, height, 0, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (FloatBuffer) null);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
			return texture;
		}

		private static void bindToUnit(int unit, int texture)
		{
			int previousUnit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
			GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
			GL13.glActiveTexture(previousUnit);
		}

		private static final int GL12_CLAMP_TO_EDGE = 0x812F;
	}

}
