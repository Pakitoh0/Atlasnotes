package com.atlasnotes.formula

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import com.atlasnotes.platform.LatexInternals
import com.atlasnotes.platform.MathRendering

/** Instala las fuentes de la pizarra sin abrir la biblioteca ni cargar documentos. */
class FormulaProbeActivity : ComponentActivity() {
    val board = mutableStateOf<com.atlasnotes.ui.InfiniteEditor?>(null)
    val preview = mutableStateOf<android.graphics.Bitmap?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val density = LocalDensity.current
            val text = rememberTextMeasurer(cacheSize = 256)
            val fonts = LatexInternals.defaultFonts()
            LaunchedEffect(density, text, fonts) {
                if (fonts.mainBytes == null) kotlinx.coroutines.delay(500)
                MathRendering.install(density, text, fonts)
            }
            Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
                board.value?.let {
                    com.atlasnotes.ui.HandwritingDialog(it)
                    com.atlasnotes.ui.FormulaDialog(it)
                }
                preview.value?.let { Image(it.asImageBitmap(), null) }
            }
        }
    }
}
