package net.optifine.shaders;

/** Compile-time stub of OptiFine's Shaders. Only public members used by the compat mod. Never shipped. */
public class Shaders
{
	public static boolean shaderPackLoaded;
	public static boolean isShaderPackInitialized;
	public static boolean isShadowPass;
	public static boolean isRenderingDfb;
	public static int renderWidth;
	public static int renderHeight;
	public static int activeProgramID;
	public static Program activeProgram;
	public static Program ProgramNone;
	public static Program ProgramTerrain;

	public static void useProgram(Program program) { throw new AbstractMethodError(); }
	public static int checkGLError(String location) { throw new AbstractMethodError(); }
}
