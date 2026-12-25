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
    private lateinit var status: TextView
    private var started = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        val layout = FrameLayout(this)
        val gl = GLSurfaceView(this)
        gl.setEGLContextClientVersion(2)
        world = SurvivalRenderer()
        gl.setRenderer(world)
        gl.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        layout.addView(gl)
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

        fun button(label:String, w:Int, h:Int, gravity:Int, action:()->Unit, marginRight:Int=24, marginBottom:Int=24) {
            val b=Button(this).apply { text=label; textSize=12f; setOnClickListener { action() }; alpha=.88f }
            val p=FrameLayout.LayoutParams(w,h,gravity); p.setMargins(16,0,marginRight,marginBottom); layout.addView(b,p)
        }
        button("ضربه",100,62,Gravity.BOTTOM or Gravity.END,{world.melee()})
        button("شلیک",100,62,Gravity.BOTTOM or Gravity.END,{world.shoot()},140)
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
    override fun onPause() { super.onPause(); if (::world.isInitialized) world.pause() }
    override fun onResume() { super.onResume(); if (::world.isInitialized) world.resume() }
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
