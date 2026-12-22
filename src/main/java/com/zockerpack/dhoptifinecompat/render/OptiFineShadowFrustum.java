package com.zockerpack.dhoptifinecompat.render;

import com.seibel.distanthorizons.api.interfaces.override.rendering.IDhApiShadowCullingFrustum;
import com.seibel.distanthorizons.api.objects.math.DhApiMat4f;

/**
 * Culls LODs against OptiFine's shadow map instead of the player's view
 * (DH's default for the shadow pass is no culling at all).
 * <p>
 * Shader pack shadow distortion keeps points outside the [-1, 1] clip square outside,
 * so the undistorted clip square is a safe bound.
 */
public class OptiFineShadowFrustum implements IDhApiShadowCullingFrustum
{
	/** extra blocks around each LOD so camera interpolation differences never cull visible LODs */
	private static final float MARGIN = 2.0f;
	
	private int minY = 0;
	private int maxY = 256;
	private final float[] m = OptiFineShadowState.VIEW_PROJECTION;
	
	@Override
	public void update(int worldMinBlockY, int worldMaxBlockY, DhApiMat4f worldViewProjection)
	{
		// DH passes the player camera matrix here, we use the captured shadow matrix instead
		this.minY = worldMinBlockY;
		this.maxY = worldMaxBlockY;
	}
	
	@Override
	public boolean intersects(int lodBlockPosMinX, int lodBlockPosMinZ, int lodBlockWidth, int lodDetailLevel)
	{
		float x0 = (float) (lodBlockPosMinX - OptiFineShadowState.cameraX) - MARGIN;
		float z0 = (float) (lodBlockPosMinZ - OptiFineShadowState.cameraZ) - MARGIN;
		float y0 = (float) (this.minY - OptiFineShadowState.cameraY) - MARGIN;
		float x1 = x0 + lodBlockWidth + 2 * MARGIN;
		float z1 = z0 + lodBlockWidth + 2 * MARGIN;
		float y1 = (float) (this.maxY - OptiFineShadowState.cameraY) + MARGIN;
		
		// bit set = every corner is outside that plane
		int allOutside = 0b1111;
		for (int i = 0; i < 8; i++)
		{
			float x = (i & 1) == 0 ? x0 : x1;
			float y = (i & 2) == 0 ? y0 : y1;
			float z = (i & 4) == 0 ? z0 : z1;
			
			float cx = this.m[0] * x + this.m[4] * y + this.m[8] * z + this.m[12];
			float cy = this.m[1] * x + this.m[5] * y + this.m[9] * z + this.m[13];
			float cw = this.m[3] * x + this.m[7] * y + this.m[11] * z + this.m[15];
			
			int outside = 0;
			if (cx < -cw) outside |= 0b0001;
			if (cx > cw) outside |= 0b0010;
			if (cy < -cw) outside |= 0b0100;
			if (cy > cw) outside |= 0b1000;
			allOutside &= outside;
			if (allOutside == 0)
			{
				return true;
			}
		}
		return false;
	}
	
	@Override
	public int getPriority() { return 1000; }
	
}
