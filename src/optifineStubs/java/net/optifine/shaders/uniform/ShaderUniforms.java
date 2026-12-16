package net.optifine.shaders.uniform;

public class ShaderUniforms
{
	public void setProgram(int program) { throw new AbstractMethodError(); }
	public void reset() { throw new AbstractMethodError(); }
	public ShaderUniform1i make1i(String name) { throw new AbstractMethodError(); }
	public ShaderUniform1f make1f(String name) { throw new AbstractMethodError(); }
	public ShaderUniform3f make3f(String name) { throw new AbstractMethodError(); }
	public ShaderUniformM4 makeM4(String name) { throw new AbstractMethodError(); }
}
