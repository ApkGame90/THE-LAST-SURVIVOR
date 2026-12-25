package com.samyar.thelastsurvivor

import android.opengl.GLSurfaceView
import android.opengl.GLES20
import android.opengl.GLU
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

private data class Enemy(var x:Float,var z:Float,var hp:Int=3,var alive:Boolean=true,var attackCooldown:Float=0f)
private data class Block(val x:Float,val z:Float,val sx:Float,val sy:Float,val sz:Float,val color:FloatArray)

class SurvivalRenderer : GLSurfaceView.Renderer {
    @Volatile private var moveX=0f
    @Volatile private var moveY=0f
    @Volatile var health=100; private set
    @Volatile var ammo=12; private set
    @Volatile var zombiesLeft=3; private set
    @Volatile var message="شهر متروکه مهرگان"
    private var playerX=0f; private var playerZ=5f
    private var yaw=0f
    private var running=false
    private var bag=false; private var map=false
    private var last=System.nanoTime()
    private val enemies= mutableListOf(Enemy(-3f,-5f),Enemy(3f,-10f),Enemy(0f,-16f))
    private val buildings= mutableListOf<Block>()
    private lateinit var cube: Cube

    fun setMove(x:Float,y:Float) { moveX=x; moveY=y; if(abs(x)+abs(y)>.15f) yaw=atan2(x,y) }
    fun startGame() { running=true; message="برای بقا حرکت کن؛ زامبی‌ها نزدیک می‌شوند" }
    fun pause() { }
    fun resume() { last=System.nanoTime() }
    fun toggleBag() { bag=!bag; message=if(bag) "کوله: چاقو، بانداژ، مهمات" else "کوله بسته شد" }
    fun toggleMap() { map=!map; message=if(map) "نقشه: مهرگان — منطقه تونل نظامی در شمال" else "نقشه بسته شد" }
    fun search() { message="جست‌وجو: 3 فشنگ و یک بانداژ پیدا کردی"; ammo=min(30,ammo+3); health=min(100,health+5) }
    fun melee() {
        val target=nearestEnemy(2.2f)
        if(target!=null) { target.hp-=2; if(target.hp<=0) target.alive=false; updateCount(); message="ضربه وارد شد" }
        else message="زامبی‌ای در برد ضربه نیست"
    }
    fun shoot() {
        if(ammo<=0) { message="مهمات تمام شد؛ جست‌وجو کن"; return }
        ammo--
        val target=nearestEnemy(13f)
        if(target!=null) { target.hp-=3; if(target.hp<=0) target.alive=false; updateCount(); message="شلیک انجام شد" }
        else message="شلیک کردی؛ هدفی در مسیر نیست"
    }
    private fun nearestEnemy(range:Float):Enemy? = enemies.filter{it.alive}.minByOrNull { hypot(it.x-playerX,it.z-playerZ) }?.takeIf{hypot(it.x-playerX,it.z-playerZ)<range}
    private fun updateCount(){ zombiesLeft=enemies.count{it.alive} }

    override fun onSurfaceCreated(gl:GL10?, config:EGLConfig?) {
        GLES20.glClearColor(.34f,.43f,.37f,1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        cube=Cube()
        // Dense, simple abandoned city blocks arranged around a road.
        val grey=floatArrayOf(.35f,.36f,.34f,1f); val dark=floatArrayOf(.23f,.25f,.24f,1f)
        for(i in 0..8) {
            val z=-i*7f-5f
            buildings.add(Block(-8f,z,4f,5f,5f,if(i%2==0) grey else dark))
            buildings.add(Block(8f,z-2f,4.5f,6f,5.5f,if(i%2==0) dark else grey))
        }
    }
    override fun onSurfaceChanged(gl:GL10?,w:Int,h:Int) {
        GLES20.glViewport(0,0,w,h)
        val ratio=w.toFloat()/max(1,h)
        val proj=FloatArray(16); android.opengl.Matrix.perspectiveM(proj,0,58f,ratio,.1f,150f)
        projection=proj
    }
    private var projection=FloatArray(16)
    override fun onDrawFrame(gl:GL10?) {
        val now=System.nanoTime(); val dt=((now-last)/1e9).toFloat().coerceIn(0f,.05f); last=now
        if(running) update(dt)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val view=FloatArray(16)
        val eyeX=playerX+sin(yaw)*8f; val eyeZ=playerZ+cos(yaw)*8f
        android.opengl.Matrix.setLookAtM(view,0,eyeX,5.2f,eyeZ,playerX,1f,playerZ-3f,0f,1f,0f)
        val vp=FloatArray(16); android.opengl.Matrix.multiplyMM(vp,0,projection,0,view,0)
        cube.draw(vp,0f,-.35f,-35f,80f,.3f,100f,floatArrayOf(.25f,.27f,.25f,1f))
        // road markings
        for(i in 0..17) cube.draw(vp,0f,-.17f,-i*6f, .12f,.03f,2.4f,floatArrayOf(.75f,.69f,.45f,1f))
        buildings.forEach { cube.draw(vp,it.x,it.sy/2f-.1f,it.z,it.sx,it.sy,it.sz,it.color) }
        // scattered wrecked vehicles
        cube.draw(vp,-4f,.55f,-12f,2.2f,.9f,4f,floatArrayOf(.25f,.20f,.16f,1f))
        cube.draw(vp,4.5f,.5f,-25f,2f,.8f,3.8f,floatArrayOf(.18f,.22f,.23f,1f))
        // player: simple third-person survivor placeholder
        cube.draw(vp,playerX,.65f,playerZ,.65f,1.3f,.45f,floatArrayOf(.62f,.48f,.32f,1f))
        cube.draw(vp,playerX,1.55f,playerZ,.38f,.38f,.38f,floatArrayOf(.68f,.53f,.4f,1f))
        enemies.filter{it.alive}.forEach {
            cube.draw(vp,it.x,.65f,it.z,.62f,1.25f,.48f,floatArrayOf(.35f,.48f,.30f,1f))
            cube.draw(vp,it.x,1.48f,it.z,.4f,.38f,.4f,floatArrayOf(.42f,.52f,.38f,1f))
        }
        if(map) {
            // map overlay panel
            cube.draw(vp,playerX,5f,playerZ-4f,5f,3f,.12f,floatArrayOf(.08f,.12f,.1f,.95f))
        }
    }
    private fun update(dt:Float) {
        val speed=3.2f
        val nx=playerX+moveX*speed*dt
        val nz=playerZ-moveY*speed*dt
        // Roadside building collision; keep player inside street.
        if(abs(nx)<5.4f) playerX=nx
        playerZ=nz.coerceIn(-100f,12f)
        enemies.filter{it.alive}.forEach { e ->
            val dx=playerX-e.x; val dz=playerZ-e.z; val d=max(.001f,hypot(dx,dz))
            if(d>1.25f) { e.x += dx/d*1.05f*dt; e.z += dz/d*1.05f*dt }
            else { e.attackCooldown-=dt; if(e.attackCooldown<=0f) { health=max(0,health-5); e.attackCooldown=1.4f; message="زامبی به تو آسیب زد!" } }
        }
        if(health<=0) { running=false; message="شکست خوردی — بازی را دوباره شروع کن" }
    }
}

private class Cube {
    private val vertices=floatArrayOf(
        -1f,-1f,1f, 1f,-1f,1f, 1f,1f,1f, -1f,-1f,1f, 1f,1f,1f, -1f,1f,1f,
        1f,-1f,-1f, -1f,-1f,-1f, -1f,1f,-1f, 1f,-1f,-1f, -1f,1f,-1f, 1f,1f,-1f,
        -1f,-1f,-1f, -1f,-1f,1f, -1f,1f,1f, -1f,-1f,-1f, -1f,1f,1f, -1f,1f,-1f,
        1f,-1f,1f, 1f,-1f,-1f, 1f,1f,-1f, 1f,-1f,1f, 1f,1f,-1f, 1f,1f,1f,
        -1f,1f,1f, 1f,1f,1f, 1f,1f,-1f, -1f,1f,1f, 1f,1f,-1f, -1f,1f,-1f,
        -1f,-1f,-1f, 1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,-1f, 1f,-1f,1f, -1f,-1f,1f
    )
    private val buffer:FloatBuffer=ByteBuffer.allocateDirect(vertices.size*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply{put(vertices);position(0)}
    private val vertexShader="""attribute vec4 aPosition; uniform mat4 uMVP; void main(){ gl_Position=uMVP*aPosition; }"""
    private val fragmentShader="""precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor=uColor; }"""
    private val program:Int
    init {
        fun shader(type:Int,src:String):Int { val s=GLES20.glCreateShader(type); GLES20.glShaderSource(s,src); GLES20.glCompileShader(s); return s }
        program=GLES20.glCreateProgram()
        GLES20.glAttachShader(program,shader(GLES20.GL_VERTEX_SHADER,vertexShader))
        GLES20.glAttachShader(program,shader(GLES20.GL_FRAGMENT_SHADER,fragmentShader))
        GLES20.glLinkProgram(program)
    }
    fun draw(vp:FloatArray,x:Float,y:Float,z:Float,sx:Float,sy:Float,sz:Float,color:FloatArray) {
        val model=FloatArray(16); android.opengl.Matrix.setIdentityM(model,0)
        android.opengl.Matrix.translateM(model,0,x,y,z); android.opengl.Matrix.scaleM(model,0,sx/2f,sy/2f,sz/2f)
        val mvp=FloatArray(16); android.opengl.Matrix.multiplyMM(mvp,0,vp,0,model,0)
        GLES20.glUseProgram(program)
        val pos=GLES20.glGetAttribLocation(program,"aPosition")
        GLES20.glEnableVertexAttribArray(pos)
        GLES20.glVertexAttribPointer(pos,3,GLES20.GL_FLOAT,false,0,buffer)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"uMVP"),1,false,mvp,0)
        GLES20.glUniform4fv(GLES20.glGetUniformLocation(program,"uColor"),1,color,0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,36)
        GLES20.glDisableVertexAttribArray(pos)
    }
}
