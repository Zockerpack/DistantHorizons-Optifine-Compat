package com.zockerpack.dhoptifinecompat.render;

import com.zockerpack.dhoptifinecompat.DhOptiFineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.optifine.shaders.Shaders;
import org.lwjgl.BufferUtils;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;

/**
 * Snapshot of OptiFine's shadow camera for the current shadow pass: the matrices
 * (package-private in Shaders, read via reflection) and the world camera position.
 */
final class OptiFineShadowState
{
	static final FloatBuffer PROJECTION = BufferUtils.createFloatBuffer(16);
	static final FloatBuffer MODEL_VIEW = BufferUtils.createFloatBuffer(16);
	
	/** column major shadowProjection * shadowModelView */
	static final float[] VIEW_PROJECTION = new float[16];
	static double cameraX, cameraY, cameraZ;
	
	private static Field projectionField;
	private static Field modelViewField;
	private static boolean reflectionFailed = false;
	
	private OptiFineShadowState() { }
	
	
	/** @return false if OptiFine's shadow matrices couldn't be read */
	static boolean capture()
	{
		if (reflectionFailed)
		{
			return false;
		}
		
		try
		{
			if (projectionField == null)
			{
				projectionField = Shaders.class.getDeclaredField("shadowProjection");
				projectionField.setAccessible(true);
				modelViewField = Shaders.class.getDeclaredField("shadowModelView");
				modelViewField.setAccessible(true);
			}
			
			copy((FloatBuffer) projectionField.get(null), PROJECTION);
			copy((FloatBuffer) modelViewField.get(null), MODEL_VIEW);
		}
		catch (ReflectiveOperationException | RuntimeException e)
		{
			reflectionFailed = true;
			DhOptiFineCompat.LOGGER.error("Unable to read OptiFine's shadow matrices, LOD shadows are disabled.", e);
			return false;
		}
		
		float[] p = new float[16];
		float[] mv = new float[16];
		PROJECTION.get(p).rewind();
		MODEL_VIEW.get(mv).rewind();
		for (int col = 0; col < 4; col++)
		{
			for (int row = 0; row < 4; row++)
			{
				float sum = 0.0f;
				for (int k = 0; k < 4; k++)
				{
					sum += p[k * 4 + row] * mv[col * 4 + k];
				}
				VIEW_PROJECTION[col * 4 + row] = sum;
			}
		}
		
		// same camera position OptiFine's setCameraShadow uses
		Minecraft mc = Minecraft.getMinecraft();
		Entity view = mc.getRenderViewEntity();
		if (view != null)
		{
			float partialTicks = mc.getRenderPartialTicks();
			cameraX = view.lastTickPosX + (view.posX - view.lastTickPosX) * partialTicks;
			cameraY = view.lastTickPosY + (view.posY - view.lastTickPosY) * partialTicks;
			cameraZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * partialTicks;
		}
		return true;
	}
	
	private static void copy(FloatBuffer source, FloatBuffer target)
	{
		target.clear();
		for (int i = 0; i < 16; i++)
		{
			target.put(i, source.get(i));
		}
		target.rewind();
	}
	
}
