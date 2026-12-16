package com.zockerpack.dhoptifinecompat;

import com.seibel.distanthorizons.core.dependencyInjection.ModAccessorInjector;
import com.seibel.distanthorizons.core.wrapperInterfaces.modAccessor.IIrisAccessor;
import com.seibel.distanthorizons.forge112.RenderHelper;
import com.zockerpack.dhoptifinecompat.compat.OptiFineIrisAccessor;
import com.zockerpack.dhoptifinecompat.render.DhRenderBridge;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;

@Mod(
	modid = Tags.MOD_ID,
	name = Tags.MOD_NAME,
	version = Tags.VERSION,
	clientSideOnly = true,
	acceptedMinecraftVersions = "[1.12.2]",
	// constructed before DH so the shader accessor is bound before DH's preInit reads it
	dependencies = "before:distanthorizons"
)
public class DhOptiFineCompat
{
	public static final Logger LOGGER = LogManager.getLogger(Tags.MOD_NAME);
	
	private static volatile boolean dhPresent = false;
	private static boolean active = false;
	
	public DhOptiFineCompat()
	{
		boolean optiFine = isClassPresent("net/optifine/shaders/Shaders.class");
		dhPresent = Loader.isModLoaded("distanthorizons");
		if (!optiFine || !dhPresent)
		{
			LOGGER.info("OptiFine present: {}, Distant Horizons present: {}. Nothing to do.", optiFine, dhPresent);
			dhPresent = false;
			return;
		}
		
		try
		{
			ModAccessorInjector.INSTANCE.bind(IIrisAccessor.class, new OptiFineIrisAccessor());
			
			// OptiFine's shadow pass renders terrain before ActiveRenderInfo was ever updated,
			// DH would then read uninitialized matrices (NullPointerException in DhApiMat4f)
			FloatBuffer identity = BufferUtils.createFloatBuffer(16);
			identity.put(new float[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1}).flip();
			RenderHelper.setModelViewMatrixFromBuffer(identity);
			identity.rewind();
			RenderHelper.setProjectionMatrixFromBuffer(identity);
			
			active = true;
			LOGGER.info("Bound OptiFine shader accessor for Distant Horizons.");
		}
		catch (Throwable e)
		{
			dhPresent = false;
			LOGGER.error("Failed to set up Distant Horizons / OptiFine shader compatibility", e);
		}
	}
	
	@Mod.EventHandler
	public void postInit(FMLPostInitializationEvent event)
	{
		if (!active)
		{
			return;
		}
		
		try
		{
			DhRenderBridge.registerDhEventHandlers();
		}
		catch (Throwable e)
		{
			dhPresent = false;
			LOGGER.error("Failed to register Distant Horizons render events", e);
		}
	}
	
	/** true once both DH and OptiFine are known to be installed and the accessor was bound */
	public static boolean isDhPresent() { return dhPresent; }
	
	private static boolean isClassPresent(String resource)
	{
		return DhOptiFineCompat.class.getClassLoader().getResource(resource) != null;
	}
	
}
