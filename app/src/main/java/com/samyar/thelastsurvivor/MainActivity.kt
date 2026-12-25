package com.samyar.thelastsurvivor

import android.app.Activity
import android.os.Bundle
import android.opengl.GLSurfaceView
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import android.graphics.Color
import android.graphics.Typeface
import android.content.pm.ActivityInfo
import android.widget.Button
import kotlin.math.*

class MainActivity : Activity() {
    private lateinit var world: SurvivalRenderer
    private lateinit var glView: GLSurfaceView
    private lateinit var status: TextView
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        val layout = FrameLayout(this)
        glView = GLSurfaceView(this)
        glView.setEGLContextClientVersion(2)
        world = SurvivalRenderer(this)
        glView.setRenderer(world)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        layout.addView(glView)
        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            text = "آخرین بازمانده  |  سلامت: 100  |  مهمات: 12"
            setPadding(18, 12, 18, 12)
            setBackgroundColor(0x99000000.toInt())
        }
        layout.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        val joystick = TouchPad(this) { x, y -> world.setMove(x, y) }
        val jp = FrameLayout.LayoutParams(190, 150, Gravity.BOTTOM or Gravity.START)
        jp.setMargins(28, 0, 0, 20); layout.addView(joystick, jp)
        // Independent right-side look pad: movement no longer rotates the camera.
        val lookPad = LookPad(this) { x, y -> world.setLook(x, y) }
        val lp = FrameLayout.LayoutParams(190, 150, Gravity.BOTTOM or Gravity.END)
        lp.setMargins(0, 0, 28, 20); layout.addView(lookPad, lp)

        fun button(label:String, w:Int, h:Int, gravity:Int, action:()->Unit, marginRight:Int=24, marginBottom:Int=24) {
            val b=Button(this).apply { text=label; textSize=12f; setOnClickListener { action() }; alpha=.88f }
            val p=FrameLayout.LayoutParams(w,h,gravity); p.setMargins(16,0,marginRight,marginBottom); layout.addView(b,p)
        }
        button("ضربه",100,62,Gravity.CENTER_VERTICAL or Gravity.END,{world.melee()},135)
        button("شلیک",100,62,Gravity.CENTER_VERTICAL or Gravity.END,{world.shoot()},24)
        button("جست‌وجو",105,54,Gravity.TOP or Gravity.END,{world.search() },24,0)
        button("کوله",85,48,Gravity.TOP or Gravity.START,{world.toggleBag()},20,0)
        button("نقشه",85,48,Gravity.TOP or Gravity.START,{world.toggleMap()},115,0)
        button("شروع / ادامه",130,52,Gravity.CENTER,{world.startGame()},24,24)
        val refresh = Runnable {
            if (!isFinishing) {
                status.text = "سلامت: ${world.health}  |  مهمات: ${world.ammo}  |  زامبی‌ها: ${world.zombiesLeft}  |  ${world.message}"
                status.postDelayed(thisRefreshHolder, 250)
            }
        }
        thisRefreshHolder = refresh
        status.post(refresh)
        setContentView(layout)
    }

    private lateinit var thisRefreshHolder: Runnable
    override fun onPause() { if (::glView.isInitialized) glView.onPause(); super.onPause() }
    override fun onResume() { super.onResume(); if (::glView.isInitialized) glView.onResume(); if (::world.isInitialized) world.resume() }
}

private class TouchPad(context: android.content.Context, val changed:(Float,Float)->Unit) : View(context) {
    private var cx=0f; private var cy=0f
    override fun onDraw(c:android.graphics.Canvas) {
        super.onDraw(c)
        val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color=0x55333333; c.drawCircle(width/2f,height/2f, min(width,height)*.44f,p)
        p.color=0x99eeeeee.toInt(); c.drawCircle(cx.takeIf{it>0}?:width/2f,cy.takeIf{it>0}?:height/2f, min(width,height)*.18f,p)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        val x=e.x-width/2f; val y=e.y-height/2f
        val len=max(1f,sqrt(x*x+y*y)); val radius=min(width,height)*.36f
        when(e.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val k=min(1f,radius/len); cx=width/2f+x*k; cy=height/2f+y*k
                changed((x*k/radius).coerceIn(-1f,1f),(-y*k/radius).coerceIn(-1f,1f)); invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { cx=0f; cy=0f; changed(0f,0f); invalidate() }
        }
        return true
    }
}


private class LookPad(context: android.content.Context, val changed:(Float,Float)->Unit) : View(context) {
    private var lastX=0f; private var lastY=0f; private var active=false
    override fun onDraw(c:android.graphics.Canvas) {
        super.onDraw(c)
        val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color=0x44333333; c.drawCircle(width/2f,height/2f,min(width,height)*.44f,p)
        p.color=0x88eeeeee.toInt(); c.drawCircle(if(active) lastX else width/2f,if(active) lastY else height/2f,min(width,height)*.14f,p)
    }
    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.action) {
            MotionEvent.ACTION_DOWN -> { active=true; lastX=e.x; lastY=e.y; invalidate() }
            MotionEvent.ACTION_MOVE -> {
                val dx=(e.x-lastX)/max(1f,width.toFloat())
                val dy=(e.y-lastY)/max(1f,height.toFloat())
                changed(dx.coerceIn(-.25f,.25f),dy.coerceIn(-.25f,.25f))
                lastX=e.x; lastY=e.y; invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { active=false; invalidate() }
        }
        return true
    }
}
