package com.samyar.thelastsurvivor

import android.content.Context
import android.opengl.GLES20
import android.opengl.Matrix
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.ShortBuffer
import java.nio.Buffer

/** Minimal static glTF 2.0 binary mesh renderer for the project's bundled GLB assets.
 * Skinning/animation and PBR textures are intentionally not claimed; geometry is rendered
 * with its material base color so real meshes appear on GLES2 devices. */
class GlbModel(context: Context, assetPath: String) {
    private val positions: FloatBuffer
    private val vertexCount: Int
    private val program: Int
    private val color: FloatArray
    private val positionLocation: Int
    private val mvpLocation: Int
    private val colorLocation: Int

    init {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        require(bytes.size > 20 && bytes[0] == 'g'.code.toByte()) { "Invalid GLB: $assetPath" }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        header.position(12)
        var json: JSONObject? = null
        var binary: ByteArray? = null
        while (header.remaining() >= 8) {
            val length = header.int
            val type = header.int
            require(length >= 0 && length <= header.remaining()) { "Invalid GLB chunk" }
            val chunk = ByteArray(length); header.get(chunk)
            when (type) {
                0x4E4F534A -> json = JSONObject(String(chunk, Charsets.UTF_8).trimEnd('\u0000', ' '))
                0x004E4942 -> binary = chunk
            }
        }
        val doc = requireNotNull(json) { "GLB JSON missing" }
        val bin = requireNotNull(binary) { "GLB binary missing" }
        val views = doc.getJSONArray("bufferViews")
        val accessors = doc.getJSONArray("accessors")
        val meshes = doc.getJSONArray("meshes")
        val all = ArrayList<Float>(180000)
        var selectedMaterial = -1
        // Merge all mesh primitives into one GLES2-compatible non-indexed vertex stream.
        for (mi in 0 until meshes.length()) {
            val primitives = meshes.getJSONObject(mi).getJSONArray("primitives")
            for (pi in 0 until primitives.length()) {
                val primitive = primitives.getJSONObject(pi)
                if (!primitive.has("indices")) continue
                val posAccessor = accessors.getJSONObject(primitive.getJSONObject("attributes").getInt("POSITION"))
                val posView = views.getJSONObject(posAccessor.getInt("bufferView"))
                val count = posAccessor.getInt("count")
                val stride = posView.optInt("byteStride", 12)
                val start = posView.optInt("byteOffset", 0) + posAccessor.optInt("byteOffset", 0)
                val raw = ByteBuffer.wrap(bin).order(ByteOrder.LITTLE_ENDIAN)
                val vertexData = FloatArray(count * 3)
                for (i in 0 until count) {
                    val at = start + i * stride
                    vertexData[i*3] = raw.getFloat(at)
                    vertexData[i*3+1] = raw.getFloat(at+4)
                    vertexData[i*3+2] = raw.getFloat(at+8)
                }
                val ia = accessors.getJSONObject(primitive.getInt("indices"))
                val iv = views.getJSONObject(ia.getInt("bufferView"))
                val indexStart = iv.optInt("byteOffset", 0) + ia.optInt("byteOffset", 0)
                val component = ia.getInt("componentType")
                val n = ia.getInt("count")
                val bytesPerIndex = when (component) { 5121 -> 1; 5123 -> 2; 5125 -> 4; else -> error("Unsupported GLB index type") }
                // GLES2 does not guarantee 32-bit element indices. Expand to triangles instead.
                val triangleCount = n / 3
                val triangleStep = maxOf(1, kotlin.math.ceil(triangleCount / 40000.0).toInt())
                // Sample triangles across the entire mesh instead of keeping only its first section.
                for (triangle in 0 until triangleCount step triangleStep) {
                    for (corner in 0..2) {
                    val i = triangle * 3 + corner
                    val at = indexStart + i * bytesPerIndex
                    val idx = when (component) {
                        5121 -> raw.get(at).toInt() and 255
                        5123 -> raw.getShort(at).toInt() and 65535
                        else -> raw.getInt(at)
                    }
                    if (idx in 0 until count) {
                        all.add(vertexData[idx*3]); all.add(vertexData[idx*3+1]); all.add(vertexData[idx*3+2])
                    }
                    }
                }
                if (selectedMaterial < 0) selectedMaterial = primitive.optInt("material", -1)
            }
        }
        require(all.isNotEmpty()) { "GLB contains no renderable triangles: $assetPath" }
        vertexCount = all.size / 3
        val verts = ByteBuffer.allocateDirect(all.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        all.forEach { verts.put(it) }; verts.position(0); positions = verts
        color = if (selectedMaterial >= 0) {
            val materials = doc.optJSONArray("materials")
            val factor = materials?.optJSONObject(selectedMaterial)?.optJSONObject("pbrMetallicRoughness")?.optJSONArray("baseColorFactor")
            if (factor != null && factor.length() >= 3) floatArrayOf(factor.getDouble(0).toFloat(), factor.getDouble(1).toFloat(), factor.getDouble(2).toFloat(), 1f)
            else floatArrayOf(.62f, .62f, .58f, 1f)
        } else floatArrayOf(.62f, .62f, .58f, 1f)
        val vs = "attribute vec3 aPosition; uniform mat4 uMvp; void main(){ gl_Position=uMvp*vec4(aPosition,1.0); }"
        val fs = "precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor=uColor; }"
        program = GLES20.glCreateProgram().also { pr ->
            GLES20.glAttachShader(pr, compile(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(pr, compile(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(pr)
            val status = IntArray(1); GLES20.glGetProgramiv(pr, GLES20.GL_LINK_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { "GLB shader link failed" }
        }
        positionLocation = GLES20.glGetAttribLocation(program, "aPosition")
        mvpLocation = GLES20.glGetUniformLocation(program, "uMvp")
        colorLocation = GLES20.glGetUniformLocation(program, "uColor")
    }

    fun draw(vp: FloatArray, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, tint: FloatArray? = null, yaw: Float = 0f) {
        val model = FloatArray(16); Matrix.setIdentityM(model, 0)
        Matrix.translateM(model, 0, x, y, z)
        Matrix.rotateM(model, 0, yaw, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, sx, sy, sz)
        val mvp = FloatArray(16); Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        GLES20.glUseProgram(program)
        GLES20.glEnableVertexAttribArray(positionLocation)
        GLES20.glVertexAttribPointer(positionLocation, 3, GLES20.GL_FLOAT, false, 0, positions)
        GLES20.glUniformMatrix4fv(mvpLocation, 1, false, mvp, 0)
        GLES20.glUniform4fv(colorLocation, 1, tint ?: color, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(positionLocation)
    }

    private fun compile(type: Int, source: String): Int = GLES20.glCreateShader(type).also {
        GLES20.glShaderSource(it, source); GLES20.glCompileShader(it)
        val status = IntArray(1); GLES20.glGetShaderiv(it, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "GLB shader compile failed" }
    }
}
