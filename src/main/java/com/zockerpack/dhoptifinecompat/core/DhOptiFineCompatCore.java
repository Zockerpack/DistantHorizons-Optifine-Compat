package com.zockerpack.dhoptifinecompat.core;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import javax.annotation.Nullable;
import java.util.Map;

/**
 * Only exists so the jar is loaded as a coremod: the mixin config listed in the manifest
 * is then applied before OptiFine's shader classes and RenderGlobal are loaded.
 */
@IFMLLoadingPlugin.Name("DhOptiFineCompatCore")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.TransformerExclusions("com.zockerpack.dhoptifinecompat.core")
@IFMLLoadingPlugin.SortingIndex(1001)
public class DhOptiFineCompatCore implements IFMLLoadingPlugin
{
	@Override
	public String[] getASMTransformerClass() { return new String[0]; }
	
	@Override
	public String getModContainerClass() { return null; }
	
	@Nullable
	@Override
	public String getSetupClass() { return null; }
	
	@Override
	public void injectData(Map<String, Object> data) { }
	
	@Override
	public String getAccessTransformerClass() { return null; }
	
}
