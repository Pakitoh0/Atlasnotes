package com.atlasnotes.formula

import android.app.Instrumentation
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.MotionEvent
import android.view.InputDevice
import com.atlasnotes.EditorActivity
import com.atlasnotes.R
import com.atlasnotes.core.infinite.InfiniteDocument
import com.atlasnotes.core.model.Stroke
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.settings.ToolbarPosition
import com.atlasnotes.ui.Editor
import java.util.concurrent.FutureTask

class EditorInkProbe : Instrumentation() {
    override fun onCreate(arguments: Bundle?) = start()
    private fun report(s: String) = sendStatus(1, Bundle().apply { putString("stream", s+"\n") })
    private fun <T> main(f: () -> T): T {
        val t = FutureTask<T>{f()}
        runOnMainSync(t)
        return t.get()
    }
    private fun waitFor(label:String, f: () -> Boolean) {
        repeat(70) {
            SystemClock.sleep(120)
            if (f()) return
        }
        error(label)
    }
    private fun find(n: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        n ?: return null
        if(n.contentDescription?.toString()==text || n.text?.toString()==text) return n
        for(i in 0 until n.childCount) find(n.getChild(i),text)?.let{return it}
        return null
    }
    private fun click(id:Int) {
        val label=targetContext.getString(id)
        waitFor("button "+label) {
            var n=find(uiAutomation.rootInActiveWindow,label)
            while(n!=null && !n.isClickable) n=n.parent
            n?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true
        }
        SystemClock.sleep(320)
    }
    private fun draw(a: Activity, offset:Int) {
        val (w,h) = main { a.window.decorView.run { width to height } }
        val start = SystemClock.uptimeMillis()
        val prop=MotionEvent.PointerProperties().apply {id=0; toolType=MotionEvent.TOOL_TYPE_STYLUS}
        for(i in 0..24) {
            val xy=MotionEvent.PointerCoords().apply {
                x=w*(.36f+i*.009f)
                y=h*(.42f+.08f*offset+.02f*kotlin.math.sin(i*.22f))
                pressure=.25f+.7f*i/24
                setAxisValue(MotionEvent.AXIS_TILT,.6f)
            }
            val ev=MotionEvent.obtain(start,SystemClock.uptimeMillis(),when(i){0->0;24->1;else->2},1,
                arrayOf(prop),arrayOf(xy),0,0,1f,1f,0,0,InputDevice.SOURCE_STYLUS,0)
            main { a.dispatchTouchEvent(ev) }
            ev.recycle()
            SystemClock.sleep(8)
        }
    }
    override fun onStart() {
        val result=runCatching {
            check(targetContext.packageName=="local.atlasnotes.app.lab")
            val a=startActivitySync(Intent(targetContext,EditorActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as EditorActivity
            val field=EditorActivity::class.java.getDeclaredField("editor").apply{isAccessible=true}
            waitFor("start"){main{field.get(a)!=null}}
            val e=main{field.get(a) as Editor}
            SystemClock.sleep(2200)
            val initial=main{e.toolbarLook}
            report("initial="+initial.position)
            try {
                for (board in listOf(false,true)) {
                    main {
                        if(!board) e.newNote()
                        else Editor::class.java.getDeclaredMethod("openCanvasDocument",InfiniteDocument::class.java,
                            String::class.java,String::class.java,Boolean::class.javaPrimitiveType).apply{isAccessible=true}
                            .invoke(e, InfiniteDocument(),null,"LAB",false)
                    }
                    SystemClock.sleep(1200)
                    fun strokes()=main{(if(board)e.infinite.document.items else e.state.document.pages.first().items).filterIsInstance<Stroke>()}
                    check(strokes().isEmpty())
                    for((edge,label) in listOf(ToolbarPosition.LEFT to R.string.edge_left,ToolbarPosition.RIGHT to R.string.edge_right,
                        ToolbarPosition.BOTTOM to R.string.edge_bottom,ToolbarPosition.TOP to R.string.edge_top)) {
                        click(R.string.pref_toolbar_position)
                        click(label)
                        waitFor("position"){main{e.toolbarLook.position==edge}}
                        report("board="+board+" "+edge)
                    }
                    fun pixels():IntArray {
                        SystemClock.sleep(600)
                        val area=main {
                            val w=a.window.decorView.width
                            val h=a.window.decorView.height
                            val pos=IntArray(2)
                            if(board)e.infinite.view.getLocationInWindow(pos)
                            android.graphics.Rect(w*32/100-pos[0],h*36/100-pos[1],w*62/100-pos[0],h*56/100-pos[1])
                        }
                        val out=android.graphics.Bitmap.createBitmap(area.width(),area.height(),android.graphics.Bitmap.Config.ARGB_8888)
                        val done=java.util.concurrent.CountDownLatch(1)
                        var code=-1
                        val cb=android.view.PixelCopy.OnPixelCopyFinishedListener { code=it;done.countDown() }
                        val handler=android.os.Handler(android.os.Looper.getMainLooper())
                        if(board)android.view.PixelCopy.request(e.infinite.view,area,out,cb,handler)
                        else android.view.PixelCopy.request(a.window,area,out,cb,handler)
                        check(done.await(4,java.util.concurrent.TimeUnit.SECONDS) && code==0)
                        val result=IntArray(out.width*out.height)
                        out.getPixels(result,0,out.width,0,0,out.width,out.height)
                        out.recycle()
                        return result
                    }
                    val blank=pixels()
                    for((index,tip) in listOf(Tool.GRAPHITE to R.string.tool_graphite, Tool.FOUNTAIN to R.string.tool_fountain).withIndex()){
                        click(tip.second)
                        waitFor("arm"){main{(if(board)e.infinite.tool else e.tool)==tip.first}}
                        val before=pixels()
                        draw(a,index)
                        waitFor("draw "+tip.first){strokes().size==index+1}
                        val after=pixels()
                        val changed=after.indices.count{after[it]!=before[it]}
                        report("pixels="+changed+" colors="+after.indices.filter{after[it]!=before[it]}.map{after[it]}.distinct().size)
                        check(changed>25)
                        val stroke=strokes().last()
                        check(stroke.tool==tip.first)
                        if(tip.first==Tool.GRAPHITE)check(stroke.config.opacityEnabled)
                        click(R.string.undo)
                        waitFor("undo"){strokes().size==index}
                        click(R.string.redo)
                        waitFor("redo"){strokes().size==index+1}
                        report("OK "+tip.first+" samples="+stroke.samples.size)
                    }
                    click(R.string.undo)
                    click(R.string.undo)
                    waitFor("empty"){strokes().isEmpty()}
                    val finalPixels=pixels()
                    report("residual="+blank.indices.count{blank[it]!=finalPixels[it]})
                    check(blank.contentEquals(finalPixels))
                }
            } finally { main{e.placeToolbar(initial.position,initial.floating); a.finish()} }
        }
        report(result.exceptionOrNull()?.stackTraceToString()?.take(1600) ?: "PASS")
        finish(if(result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED,Bundle())
    }
}
