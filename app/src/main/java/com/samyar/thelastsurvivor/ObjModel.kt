package com.samyar.thelastsurvivor

import android.content.Context
import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Lightweight Wavefront OBJ position/face loader; supports triangulated and polygon faces. */
class ObjModel(context: Context, assetPath: String, maxTriangles: Int = 45000) {
    private val vertices: FloatBuffer
    private val count: Int
    private val program: Int
    private val posLoc: Int
    private val mvpLoc: Int
    private val colorLoc: Int
    init {
        val source = context.assets.open(assetPath).bufferedReader().useLines { lines ->
            val positions = ArrayList<FloatArray>(90000)
            val triangles = ArrayList<Float>(maxTriangles * 9)
            lines.forEach { line ->
                if (line.startsWith("v ")) {
                    val a = line.trim().split(Regex("\\s+"))
                    if (a.size >= 4) positions.add(floatArrayOf(a[1].toFloat(), a[2].toFloat(), a[3].toFloat()))
                } else if (line.startsWith("f ") && triangles.size < maxTriangles * 9) {
                    val refs = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { token ->
                        token.substringBefore('/').toIntOrNull()?.let { if (it < 0) positions.size + it else it - 1 }
                    }
                    if (refs.size >= 3) for (i in 1 until refs.size - 1) {
                        for (index in intArrayOf(refs[0], refs[i], refs[i + 1])) {
                            if (index in positions.indices) { val v=positions[index]; triangles.add(v[0]); triangles.add(v[1]); triangles.add(v[2]) }
                        }
                        if (triangles.size >= maxTriangles * 9) return@forEach
                    }
                }
            }
            triangles.toFloatArray()
        }
        count = source.size / 3
        val b = ByteBuffer.allocateDirect(source.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        b.put(source); b.position(0); vertices=b
        val vs="attribute vec3 aPosition; uniform mat4 uMvp; void main(){gl_Position=uMvp*vec4(aPosition,1.0);}"
        val fs="precision mediump float; uniform vec4 uColor; void main(){gl_FragColor=uColor;}"
        program=GLES20.glCreateProgram().also { pr ->
            GLES20.glAttachShader(pr, shader(GLES20.GL_VERTEX_SHADER,vs)); GLES20.glAttachShader(pr,shader(GLES20.GL_FRAGMENT_SHADER,fs)); GLES20.glLinkProgram(pr)
            val ok=IntArray(1); GLES20.glGetProgramiv(pr,GLES20.GL_LINK_STATUS,ok,0); check(ok[0]==GLES20.GL_TRUE)
        }
        posLoc=GLES20.glGetAttribLocation(program,"aPosition"); mvpLoc=GLES20.glGetUniformLocation(program,"uMvp"); colorLoc=GLES20.glGetUniformLocation(program,"uColor")
    }
    fun draw(vp:FloatArray,x:Float,y:Float,z:Float,s:Float,color:FloatArray,yaw:Float=0f) {
        val model=FloatArray(16); Matrix.setIdentityM(model,0); Matrix.translateM(model,0,x,y,z); Matrix.rotateM(model,0,yaw,0f,1f,0f); Matrix.scaleM(model,0,s,s,s)
        val mvp=FloatArray(16); Matrix.multiplyMM(mvp,0,vp,0,model,0)
        GLES20.glUseProgram(program); GLES20.glEnableVertexAttribArray(posLoc); GLES20.glVertexAttribPointer(posLoc,3,GLES20.GL_FLOAT,false,0,vertices)
        GLES20.glUniformMatrix4fv(mvpLoc,1,false,mvp,0); GLES20.glUniform4fv(colorLoc,1,color,0); GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,count); GLES20.glDisableVertexAttribArray(posLoc)
    }
    private fun shader(type:Int,src:String)=GLES20.glCreateShader(type).also { GLES20.glShaderSource(it,src); GLES20.glCompileShader(it); val ok=IntArray(1); GLES20.glGetShaderiv(it,GLES20.GL_COMPILE_STATUS,ok,0); check(ok[0]==GLES20.GL_TRUE) }
}
