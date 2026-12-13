package com.xnotes.formula

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import com.xnotes.ui.InfiniteEditor

/** Pizarra efímera. No abre la biblioteca ni registra un destino de guardado. */
class PerformanceActivity : Activity() {
    lateinit var board: InfiniteEditor
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        board = InfiniteEditor(this)
        setContentView(board.surfaces)
    }
}
