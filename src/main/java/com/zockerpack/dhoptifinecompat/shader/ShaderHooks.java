package com.zockerpack.dhoptifinecompat.shader;

import com.zockerpack.dhoptifinecompat.DhOptiFineCompat;
import com.zockerpack.dhoptifinecompat.render.DhRenderBridge;
import net.optifine.shaders.Program;
import net.optifine.shaders.Programs;
import net.optifine.shaders.Shaders;
import net.optifine.shaders.uniform.ShaderUniform1f;
import net.optifine.shaders.uniform.ShaderUniform1i;
import net.optifine.shaders.uniform.ShaderUniformM4;
import net.optifine.shaders.uniform.ShaderUniforms;
import org.lwjgl.opengl.ARBVertexShader;

/**
 * Static entry points called from the mixins into OptiFine's shader code.
 * Everything here runs on the render thread.
 */
public final class ShaderHooks
{
	public static final String PROGRAM_DH_TERRAIN = "dh_terrain";
	public static final String PROGRAM_DH_WATER = "dh_water";
	public static final String PROGRAM_DH_SHADOW = "dh_shadow";

	/** Texture units used for dhDepthTex0 / dhDepthTex1. OptiFine itself only uses units 0-15. */
	public static final int UNIT_DH_DEPTH_0 = 16;
	public static final int UNIT_DH_DEPTH_1 = 17;

	/** Set by {@link #registerPrograms} while OptiFine's Shaders class initializes. */
	public static Program dhTerrain;
	public static Program dhWater;
	public static Program dhShadow;

	/** program currently being compiled/linked by OptiFine's setupProgram */
	private static Program programInSetup;

	// uniforms (our own registry so we never touch OptiFine's private one)
	private static ShaderUniforms uniforms;
	private static ShaderUniform1f uDhNearPlane;
	private static ShaderUniform1f uDhFarPlane;
	private static ShaderUniform1i uDhRenderDistance;
	private static ShaderUniformM4 uDhProjection;
	private static ShaderUniformM4 uDhProjectionInverse;
	private static ShaderUniformM4 uDhPreviousProjection;
	private static ShaderUniform1i uDhDepthTex;
	private static ShaderUniform1i uDhDepthTex0;
	private static ShaderUniform1i uDhDepthTex1;
	private static ShaderUniform1f uMicroOffset;

	private ShaderHooks() { }



	//=====================//
	// program registration //
	//=====================//

	/** Called right before OptiFine creates its "final" program, so the program count/buffers include ours. */
	public static void registerPrograms(Programs programs)
	{
		if (dhTerrain != null)
		{
			return;
		}

		// same fallback chain as Iris: dh_water falls back to dh_terrain, dh_terrain has no fallback
		dhTerrain = programs.makeGbuffers(PROGRAM_DH_TERRAIN, programs.getProgramNone());
		dhWater = programs.makeGbuffers(PROGRAM_DH_WATER, dhTerrain);
		// no fallback: without dh_shadow LODs simply don't cast shadows (same as Iris)
		dhShadow = programs.makeShadow(PROGRAM_DH_SHADOW, programs.getProgramNone());
		DhOptiFineCompat.LOGGER.info("Registered OptiFine shader programs [{}], [{}] and [{}]", PROGRAM_DH_TERRAIN, PROGRAM_DH_WATER, PROGRAM_DH_SHADOW);
	}

	public static boolean isDhProgram(Program program)
	{
		return program != null && (program == dhTerrain || program == dhWater || program == dhShadow);
	}
	
	/** @return true if the loaded shader pack provides an enabled dh_shadow program */
	public static boolean dhShadowAvailable()
	{
		return dhShadow != null && dhShadow.getId() != 0;
	}
	
	
	
	//============================//
	// useProgram in shadow pass  //
	//============================//
	
	/** the program passed to the current OptiFine useProgram call */
	private static Program requestedProgram;
	
	public static void onUseProgramRequest(Program program) { requestedProgram = program; }
	
	/**
	 * OptiFine replaces every program with ProgramShadow during the shadow pass.
	 * Let dh_shadow through, everything else keeps OptiFine's behavior.
	 */
	public static Program overrideShadowPassProgram(Program program)
	{
		Program requested = requestedProgram;
		requestedProgram = null;
		if (Shaders.isShadowPass && requested != null && requested == dhShadow && dhShadowAvailable())
		{
			return dhShadow;
		}
		return program;
	}

	/** @return true if the loaded shader pack provides a usable dh_terrain program */
	public static boolean dhProgramsAvailable()
	{
		return dhTerrain != null && dhTerrain.getId() != 0;
	}



	//========//
	// macros //
	//========//

	public static String getExtraMacroLines()
	{
		if (!DhOptiFineCompat.isDhPresent())
		{
			return "";
		}

		// same macros Iris defines when Distant Horizons is installed
		return "#define DISTANT_HORIZONS\n"
			+ "#define DH_BLOCK_UNKNOWN 0\n"
			+ "#define DH_BLOCK_LEAVES 1\n"
			+ "#define DH_BLOCK_STONE 2\n"
			+ "#define DH_BLOCK_WOOD 3\n"
			+ "#define DH_BLOCK_METAL 4\n"
			+ "#define DH_BLOCK_DIRT 5\n"
			+ "#define DH_BLOCK_LAVA 6\n"
			+ "#define DH_BLOCK_DEEPSLATE 7\n"
			+ "#define DH_BLOCK_SNOW 8\n"
			+ "#define DH_BLOCK_SAND 9\n"
			+ "#define DH_BLOCK_TERRACOTTA 10\n"
			+ "#define DH_BLOCK_NETHER_STONE 11\n"
			+ "#define DH_BLOCK_WATER 12\n"
			+ "#define DH_BLOCK_GRASS 13\n"
			+ "#define DH_BLOCK_AIR 14\n"
			+ "#define DH_BLOCK_ILLUMINATED 15\n";
	}



	//=====================//
	// compiling / linking //
	//=====================//

	public static void onSetupProgramStart(Program program) { programInSetup = program; }
	public static void onSetupProgramEnd() { programInSetup = null; }

	public static CharSequence patchVertexSource(CharSequence source)
	{
		if (!isDhProgram(programInSetup))
		{
			return source;
		}

		try
		{
			return GlslPatcher.patchVertex(source.toString());
		}
		catch (RuntimeException e)
		{
			DhOptiFineCompat.LOGGER.error("Failed to patch vertex shader of [" + programInSetup.getName() + "], LODs won't be drawn by the shader pack.", e);
			return source;
		}
	}

	/** Called right before OptiFine links a program. */
	public static void beforeLink(int programId)
	{
		if (!isDhProgram(programInSetup))
		{
			return;
		}

		// location 0 must be our position: in the compatibility profile nothing is drawn
		// unless generic attribute 0 (or gl_Vertex) is fed by an array
		ARBVertexShader.glBindAttribLocationARB(programId, GlslPatcher.LOC_POSITION, GlslPatcher.ATTR_POSITION);
		ARBVertexShader.glBindAttribLocationARB(programId, GlslPatcher.LOC_COLOR, GlslPatcher.ATTR_COLOR);
		ARBVertexShader.glBindAttribLocationARB(programId, GlslPatcher.LOC_EXTRA, GlslPatcher.ATTR_EXTRA);
	}



	//==========//
	// uniforms //
	//==========//

	private static void createUniforms()
	{
		if (uniforms != null)
		{
			return;
		}

		uniforms = new ShaderUniforms();
		uDhNearPlane = uniforms.make1f("dhNearPlane");
		uDhFarPlane = uniforms.make1f("dhFarPlane");
		uDhRenderDistance = uniforms.make1i("dhRenderDistance");
		uDhProjection = uniforms.makeM4("dhProjection");
		uDhProjectionInverse = uniforms.makeM4("dhProjectionInverse");
		uDhPreviousProjection = uniforms.makeM4("dhPreviousProjection");
		uDhDepthTex = uniforms.make1i("dhDepthTex");
		uDhDepthTex0 = uniforms.make1i("dhDepthTex0");
		uDhDepthTex1 = uniforms.make1i("dhDepthTex1");
		uMicroOffset = uniforms.make1f(GlslPatcher.UNIFORM_MICRO_OFFSET);
	}

	/** OptiFine is (re)loading the shader pack, program ids may be reused. */
	public static void onShadersInit()
	{
		createUniforms();
		uniforms.reset();
	}

	public static void onShadersInitDone()
	{
		if (!DhOptiFineCompat.isDhPresent() || !Shaders.shaderPackLoaded)
		{
			return;
		}

		if (dhProgramsAvailable())
		{
			DhOptiFineCompat.LOGGER.info("Shader pack provides [{}], Distant Horizons LODs will be rendered through it.", PROGRAM_DH_TERRAIN);
			if (dhShadowAvailable())
			{
				DhOptiFineCompat.LOGGER.info("Shader pack provides [{}], Distant Horizons LODs will cast shadows.", PROGRAM_DH_SHADOW);
			}
		}
		else
		{
			DhOptiFineCompat.LOGGER.warn("Shader pack has no [{}] program, Distant Horizons LODs are hidden while it is active.", PROGRAM_DH_TERRAIN);
		}
	}

	/** Called after every OptiFine useProgram (all return paths). */
	public static void afterUseProgram()
	{
		int programId = Shaders.activeProgramID;
		if (programId <= 0 || uniforms == null || !DhOptiFineCompat.isDhPresent())
		{
			return;
		}

		uniforms.setProgram(programId);
		DhRenderBridge.UniformValues values = DhRenderBridge.UNIFORMS;
		uDhNearPlane.setValue(values.nearPlane);
		uDhFarPlane.setValue(values.farPlane);
		uDhRenderDistance.setValue(values.renderDistance);
		uDhProjection.setValue(false, values.projection);
		uDhProjectionInverse.setValue(false, values.projectionInverse);
		uDhPreviousProjection.setValue(false, values.previousProjection);
		uDhDepthTex.setValue(UNIT_DH_DEPTH_0);
		uDhDepthTex0.setValue(UNIT_DH_DEPTH_0);
		uDhDepthTex1.setValue(UNIT_DH_DEPTH_1);
		uMicroOffset.setValue(0.01f);
	}

	public static void onBeginRender()
	{
		DhRenderBridge.onFrameStart();
	}

}
