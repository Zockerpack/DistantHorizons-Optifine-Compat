package com.zockerpack.dhoptifinecompat.core;

import net.minecraft.launchwrapper.Launch;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Skips every mixin when OptiFine isn't installed, there is nothing to fix then. */
public class MixinPlugin implements IMixinConfigPlugin
{
	private boolean optiFinePresent;
	
	@Override
	public void onLoad(String mixinPackage)
	{
		this.optiFinePresent = Launch.classLoader.getResource("net/optifine/shaders/Shaders.class") != null;
	}
	
	@Override
	public String getRefMapperConfig() { return null; }
	
	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return this.optiFinePresent; }
	
	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) { }
	
	@Override
	public List<String> getMixins() { return null; }
	
	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	
	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) { }
	
}
