/*
 * Copyright (c) 2026 Leander Kioutsoukis
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * SPDX-License-Identifier: MPL-2.0
 */

package io.github.leanderk007.multicore.client.fast;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import java.util.Arrays;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;
import org.joml.Math;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryUtil;

/**
 * The geometry of a model cube, laid out for writing it in one go. The faces of a cube share their corners, so each corner
 * only has to be transformed once instead of once for every face. Everything is calculated with the same operations as in
 * Minecraft, so the vertices are the same to the last bit.
 */
public final class CubeMesh {
	/** Position, color, texture, overlay, light and normal, as in {@code DefaultVertexFormat.ENTITY}. */
	public static final int VERTEX_SIZE = 36;

	/** Three coordinates for each different corner. */
	private final float[] corners;
	/** The corner each vertex is at. */
	private final byte[] cornerOf;
	/** The texture coordinates of each vertex: the bits of u, then those of v. */
	private final long[] textures;
	private final Vector3fc[] normals;

	private CubeMesh(final float[] corners, final byte[] cornerOf, final long[] textures, final Vector3fc[] normals) {
		this.corners = corners;
		this.cornerOf = cornerOf;
		this.textures = textures;
		this.normals = normals;
	}

	/** The mesh, or null if these aren't ordinary faces with four corners each. */
	public static CubeMesh of(final ModelPart.Polygon[] polygons) {
		float[] corners = new float[polygons.length * 12];
		byte[] cornerOf = new byte[polygons.length * 4];
		long[] textures = new long[polygons.length * 4];
		Vector3fc[] normals = new Vector3fc[polygons.length];
		if (polygons.length > 6) {
			return null;
		}

		int count = 0;
		int index = 0;
		for (int face = 0; face < polygons.length; face++) {
			ModelPart.Polygon polygon = polygons[face];
			if (polygon == null || polygon.vertices().length != 4) {
				return null;
			}

			normals[face] = polygon.normal();
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				float x = vertex.worldX();
				float y = vertex.worldY();
				float z = vertex.worldZ();
				int corner = 0;
				while (corner < count && !(same(corners[corner * 3], x) && same(corners[corner * 3 + 1], y) && same(corners[corner * 3 + 2], z))) {
					corner++;
				}

				if (corner == count) {
					corners[count * 3] = x;
					corners[count * 3 + 1] = y;
					corners[count * 3 + 2] = z;
					count++;
				}

				cornerOf[index] = (byte)corner;
				textures[index++] = pair(Float.floatToRawIntBits(vertex.u()), Float.floatToRawIntBits(vertex.v()));
			}
		}

		return new CubeMesh(Arrays.copyOf(corners, count * 3), cornerOf, textures, normals);
	}

	public int vertices() {
		return this.cornerOf.length;
	}

	/** Writes all vertices to the memory at the pointer. The computer must be little endian. */
	void write(final long pointer, final PoseStack.Pose pose, final int abgr, final int overlay, final int light, final Scratch scratch) {
		Matrix4f matrix = pose.pose();
		Vector3f vector = scratch.vector;
		long[] xy = scratch.xy;
		long[] zColor = scratch.zColor;
		float[] corners = this.corners;
		long color = (long)abgr << 32;
		float m00 = matrix.m00();
		float m01 = matrix.m01();
		float m02 = matrix.m02();
		float m10 = matrix.m10();
		float m11 = matrix.m11();
		float m12 = matrix.m12();
		float m20 = matrix.m20();
		float m21 = matrix.m21();
		float m22 = matrix.m22();
		float m30 = matrix.m30();
		float m31 = matrix.m31();
		float m32 = matrix.m32();
		boolean simple = isSimple(matrix);
		for (int i = 0, corner = 0; i < corners.length; i += 3, corner++) {
			float x = corners[i];
			float y = corners[i + 1];
			float z = corners[i + 2];
			if (simple) {
				matrix.transformPosition(x, y, z, vector);
				xy[corner] = pair(Float.floatToRawIntBits(vector.x), Float.floatToRawIntBits(vector.y));
				zColor[corner] = Float.floatToRawIntBits(vector.z) & 0xFFFFFFFFL | color;
			} else {
				xy[corner] = pair(Float.floatToRawIntBits(transform(m00, m10, m20, m30, x, y, z)), Float.floatToRawIntBits(transform(m01, m11, m21, m31, x, y, z)));
				zColor[corner] = Float.floatToRawIntBits(transform(m02, m12, m22, m32, x, y, z)) & 0xFFFFFFFFL | color;
			}
		}

		long overlayLight = pair(overlay, light);
		byte[] cornerOf = this.cornerOf;
		long[] textures = this.textures;
		long at = pointer;
		int index = 0;
		for (Vector3fc faceNormal : this.normals) {
			pose.transformNormal(faceNormal, vector);
			int normal = packNormal(vector.x) | packNormal(vector.y) << 8 | packNormal(vector.z) << 16;
			for (int end = index + 4; index < end; index++) {
				int corner = cornerOf[index];
				MemoryUtil.memPutLong(at, xy[corner]);
				MemoryUtil.memPutLong(at + 8L, zColor[corner]);
				MemoryUtil.memPutLong(at + 16L, textures[index]);
				MemoryUtil.memPutLong(at + 24L, overlayLight);
				MemoryUtil.memPutInt(at + 32L, normal);
				at += VERTEX_SIZE;
			}
		}
	}

	/** As VertexConsumer.putBakedQuad. */
	public static void writeQuad(final long pointer, final PoseStack.Pose pose, final BakedQuad quad, final QuadInstance instance, final Scratch scratch) {
		Matrix4f matrix = pose.pose();
		Vector3f vector = scratch.vector;
		pose.transformNormal(quad.direction().getUnitVec3f(), vector);
		int normal = packNormal(vector.x) | packNormal(vector.y) << 8 | packNormal(vector.z) << 16;
		int emission = quad.materialInfo().lightEmission();
		int overlay = instance.overlayCoords();
		float m00 = matrix.m00();
		float m01 = matrix.m01();
		float m02 = matrix.m02();
		float m10 = matrix.m10();
		float m11 = matrix.m11();
		float m12 = matrix.m12();
		float m20 = matrix.m20();
		float m21 = matrix.m21();
		float m22 = matrix.m22();
		float m30 = matrix.m30();
		float m31 = matrix.m31();
		float m32 = matrix.m32();
		boolean simple = isSimple(matrix);
		long at = pointer;
		for (int vertex = 0; vertex < 4; vertex++) {
			Vector3fc position = quad.position(vertex);
			float x = position.x();
			float y = position.y();
			float z = position.z();
			float newX;
			float newY;
			float newZ;
			if (simple) {
				matrix.transformPosition(x, y, z, vector);
				newX = vector.x;
				newY = vector.y;
				newZ = vector.z;
			} else {
				newX = transform(m00, m10, m20, m30, x, y, z);
				newY = transform(m01, m11, m21, m31, x, y, z);
				newZ = transform(m02, m12, m22, m32, x, y, z);
			}

			MemoryUtil.memPutLong(at, pair(Float.floatToRawIntBits(newX), Float.floatToRawIntBits(newY)));
			MemoryUtil.memPutLong(at + 8L, pair(Float.floatToRawIntBits(newZ), ARGB.toABGR(ARGB.scaleRGB(instance.getColor(), instance.getBrightness(vertex)))));
			// With u in the lower half, as in the buffer.
			MemoryUtil.memPutLong(at + 16L, quad.packedUV(vertex));
			MemoryUtil.memPutLong(at + 24L, pair(overlay, instance.getLightCoordsWithEmission(vertex, emission)));
			MemoryUtil.memPutInt(at + 32L, normal);
			at += VERTEX_SIZE;
		}
	}

	/** JOML has shortcuts for these, which can round differently. */
	private static boolean isSimple(final Matrix4f matrix) {
		return (matrix.properties() & (Matrix4fc.PROPERTY_IDENTITY | Matrix4fc.PROPERTY_TRANSLATION)) != 0;
	}

	/** One coordinate, as Vector3f.mulPosition. */
	private static float transform(final float a, final float b, final float c, final float d, final float x, final float y, final float z) {
		return Math.fma(a, x, Math.fma(b, y, Math.fma(c, z, d)));
	}

	private static boolean same(final float a, final float b) {
		return Float.floatToRawIntBits(a) == Float.floatToRawIntBits(b);
	}

	private static long pair(final int low, final int high) {
		return low & 0xFFFFFFFFL | (long)high << 32;
	}

	/** As BufferBuilder.normalIntValue. */
	private static int packNormal(final float value) {
		float clamped = value < -1.0F ? -1.0F : Math.min(value, 1.0F);
		return (int)(clamped * 127.0F) & 0xFF;
	}

	/** Reused memory. One for each buffer, as a buffer is only ever written by one thread at a time. */
	public static final class Scratch {
		final Vector3f vector = new Vector3f();
		/** One entry for each corner; without shared corners there are up to 24. */
		final long[] xy = new long[24];
		final long[] zColor = new long[24];
	}
}
