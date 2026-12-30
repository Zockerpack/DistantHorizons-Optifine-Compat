package com.zockerpack.dhoptifinecompat.shader;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rewrites the vertex shader of a shader pack's {@code dh_terrain} / {@code dh_water} program
 * so it can consume Distant Horizons' LOD vertex buffers.
 * <p>
 * This mirrors what Iris does for DH ("DH terrain" patch), but keeps the source as
 * compatibility-profile GLSL (OptiFine packs are usually {@code #version 120}), so integer
 * vertex attributes are avoided: all DH vertex data is read as plain floats and decoded with
 * float math.
 * <p>
 * DH vertex layout ({@code POS_META_COLOR_MATERIAL_NORMAL_TEXTURE}, 16 bytes):
 * <pre>
 *  0: ushort x, y, z, meta   (meta = light (low byte) | micro offset bits (high byte))
 *  8: ubyte  r, g, b, a
 * 12: ubyte  material id, normal index, ushort texture tile id
 * </pre>
 */
public final class GlslPatcher
{
	public static final String ATTR_POSITION = "dhcompat_Position";
	public static final String ATTR_COLOR = "dhcompat_Color";
	public static final String ATTR_EXTRA = "dhcompat_Extra";
	public static final int LOC_POSITION = 0;
	public static final int LOC_COLOR = 1;
	public static final int LOC_EXTRA = 2;

	public static final String UNIFORM_MODEL_OFFSET = "modelOffset";
	public static final String UNIFORM_MICRO_OFFSET = "mircoOffset";

	private static final Pattern VERSION = Pattern.compile("^\\s*#\\s*version\\s+(\\d+)", Pattern.MULTILINE);
	private static final Pattern MAIN = Pattern.compile("void\\s+main\\s*\\(\\s*(?:void)?\\s*\\)\\s*\\{");
	private static final Pattern MATERIAL_DECL = Pattern.compile("^[ \\t]*(?:(?:flat|in|attribute|varying|uniform|const)\\s+)*int\\s+dhMaterialId\\s*;", Pattern.MULTILINE);

	private GlslPatcher() { }


	public static String patchVertex(String src)
	{
		int version = 110;
		Matcher versionMatcher = VERSION.matcher(src);
		if (versionMatcher.find())
		{
			version = Integer.parseInt(versionMatcher.group(1));
		}
		String attributeKeyword = version >= 130 ? "in" : "attribute";

		// the pack may declare it itself (Iris only adds it if missing), we always provide our own
		src = MATERIAL_DECL.matcher(src).replaceAll("");

		// vertex inputs -> decoded DH values
		src = src.replaceAll("\\bftransform\\s*\\(\\s*\\)", "(gl_ModelViewProjectionMatrix * dhcompat_vertex)");
		src = src.replaceAll("\\bgl_Vertex\\b", "dhcompat_vertex");
		src = src.replaceAll("\\bgl_Color\\b", "dhcompat_color");
		src = src.replaceAll("\\bgl_Normal\\b", "dhcompat_normal");
		src = src.replaceAll("\\bgl_MultiTexCoord0\\b", "vec4(0.0, 0.0, 0.0, 1.0)");
		src = src.replaceAll("\\bgl_MultiTexCoord[12]\\b", "dhcompat_lmcoord");
		src = src.replaceAll("\\bgl_MultiTexCoord[3-7]\\b", "vec4(0.0, 0.0, 0.0, 1.0)");
		// DH's light coordinates are already normalized, texture coordinates don't exist
		src = src.replaceAll("\\bgl_TextureMatrix\\s*\\[\\s*\\d+\\s*\\]", "mat4(1.0)");

		Matcher mainMatcher = MAIN.matcher(src);
		if (!mainMatcher.find())
		{
			throw new IllegalArgumentException("No main() found in DH vertex shader");
		}
		src = src.substring(0, mainMatcher.end()) + "\n    dhcompat_init();\n" + src.substring(mainMatcher.end());

		String header = ""
			+ attributeKeyword + " vec4 " + ATTR_POSITION + ";\n"
			+ attributeKeyword + " vec4 " + ATTR_COLOR + ";\n"
			+ attributeKeyword + " vec4 " + ATTR_EXTRA + ";\n"
			+ "uniform vec3 " + UNIFORM_MODEL_OFFSET + ";\n"
			+ "uniform float " + UNIFORM_MICRO_OFFSET + ";\n"
			+ "vec4 dhcompat_vertex;\n"
			+ "vec4 dhcompat_color;\n"
			+ "vec3 dhcompat_normal;\n"
			+ "vec4 dhcompat_lmcoord;\n"
			+ "int dhMaterialId;\n"
			+ "float dhcompat_bit(float value, float bit) { return mod(floor(value / bit), 2.0); }\n"
			+ "void dhcompat_init() {\n"
			+ "    float meta = " + ATTR_POSITION + ".w;\n"
			+ "    float lights = mod(meta, 256.0);\n"
			+ "    float micro = floor(meta / 256.0);\n"
			// micro offset per axis: bit0 = offset, bit1 = negative (DH ignores y)
			+ "    float mx = dhcompat_bit(micro, 1.0) * " + UNIFORM_MICRO_OFFSET + ";\n"
			+ "    if (dhcompat_bit(micro, 2.0) > 0.5) mx = -mx;\n"
			+ "    float mz = dhcompat_bit(micro, 16.0) * " + UNIFORM_MICRO_OFFSET + ";\n"
			+ "    if (dhcompat_bit(micro, 32.0) > 0.5) mz = -mz;\n"
			+ "    dhcompat_vertex = vec4(" + ATTR_POSITION + ".xyz + " + UNIFORM_MODEL_OFFSET + " + vec3(mx, 0.0, mz), 1.0);\n"
			+ "    dhcompat_color = " + ATTR_COLOR + ";\n"
			// x = block light (high nibble), y = sky light (low nibble), same as Iris
			+ "    dhcompat_lmcoord = vec4((floor(lights / 16.0) + 0.5) / 16.0, (mod(lights, 16.0) + 0.5) / 16.0, 0.0, 1.0);\n"
			+ "    float n = floor(" + ATTR_EXTRA + ".y + 0.5);\n"
			+ "    if (n < 0.5) dhcompat_normal = vec3(0.0, -1.0, 0.0);\n"
			+ "    else if (n < 1.5) dhcompat_normal = vec3(0.0, 1.0, 0.0);\n"
			+ "    else if (n < 2.5) dhcompat_normal = vec3(0.0, 0.0, -1.0);\n"
			+ "    else if (n < 3.5) dhcompat_normal = vec3(0.0, 0.0, 1.0);\n"
			+ "    else if (n < 4.5) dhcompat_normal = vec3(-1.0, 0.0, 0.0);\n"
			+ "    else dhcompat_normal = vec3(1.0, 0.0, 0.0);\n"
			+ "    dhMaterialId = int(" + ATTR_EXTRA + ".x + 0.5);\n"
			+ "}\n";

		int insertAt = findDeclarationInsertPosition(src);
		return src.substring(0, insertAt) + header + src.substring(insertAt);
	}

	/**
	 * Declarations must come after every {@code #extension} directive (some drivers reject
	 * an {@code #extension} after non-preprocessor tokens) and must not land inside an
	 * {@code #if} block. Returns the index of the start of the first line after the
	 * {@code #version} line / last top-level {@code #extension} line.
	 */
	static int findDeclarationInsertPosition(String src)
	{
		String[] lines = src.split("\n", -1);
		int depth = 0;
		int insertLine = -1; // insert *after* this line
		int pendingExtensionLine = -1;
		boolean inBlockComment = false;
		for (int i = 0; i < lines.length; i++)
		{
			String line = lines[i].trim();

			// Only #extension directives that come before any real code matter: GLSL requires
			// them before non-preprocessor tokens, so one that appears later (e.g. inside an
			// #ifdef FRAGMENT_SHADER block of an included file) is already after code in the
			// original source. Stop at the first code line, otherwise the declarations end up
			// after code that uses them.
			if (inBlockComment)
			{
				int end = line.indexOf("*/");
				if (end < 0)
				{
					continue;
				}
				inBlockComment = false;
				line = line.substring(end + 2).trim();
			}
			if (line.startsWith("/*"))
			{
				int end = line.indexOf("*/", 2);
				if (end < 0)
				{
					inBlockComment = true;
					continue;
				}
				line = line.substring(end + 2).trim();
			}
			if (line.isEmpty() || line.startsWith("//"))
			{
				continue;
			}
			if (!line.startsWith("#"))
			{
				break;
			}

			if (line.startsWith("#"))
			{
				String directive = line.substring(1).trim();
				if (directive.startsWith("version"))
				{
					if (insertLine < i)
					{
						insertLine = i;
					}
				}
				else if (directive.startsWith("extension"))
				{
					pendingExtensionLine = i;
				}
				else if (directive.startsWith("if"))
				{
					depth++;
				}
				else if (directive.startsWith("endif"))
				{
					depth = Math.max(0, depth - 1);
				}
			}

			if (pendingExtensionLine >= 0 && depth == 0)
			{
				insertLine = i;
				pendingExtensionLine = -1;
			}
		}

		int pos = 0;
		for (int i = 0; i <= insertLine && i < lines.length; i++)
		{
			pos += lines[i].length() + 1;
		}
		return Math.min(pos, src.length());
	}

}
