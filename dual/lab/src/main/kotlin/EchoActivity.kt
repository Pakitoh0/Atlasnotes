package com.atlasnotes.duallab

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class EchoActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private var status by mutableIntStateOf(R.string.waiting)
    private var active: Run? = null
    private val usb by lazy { getSystemService(UsbManager::class.java) }
    private val detached = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == UsbManager.ACTION_USB_ACCESSORY_DETACHED) stop(disconnected = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(detached, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(detached, filter)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                        Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("AtlasNotes Dual Lab", style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(status), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            Button(onClick = {
                                if (active == null || status == R.string.blocked) finish()
                                else {
                                    active?.finishOnClose = true
                                    stop(false)
                                }
                            }, enabled = status != R.string.closing, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.close_lab))
                            }
                        }
                    }
                }
            }
        }
        attach(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        attach(intent)
    }

    private fun attach(intent: Intent) {
        if (intent.action != UsbManager.ACTION_USB_ACCESSORY_ATTACHED || active != null) return
        // El intent exportado no es una credencial. Consultar el accesorio presente y su permiso.
        val manager = usb ?: return
        val accessory = manager.accessoryList?.singleOrNull {
            it.manufacturer == "AtlasNotes" && it.model == "Dual Lab" && it.version == "1"
        } ?: return
        if (!manager.hasPermission(accessory)) {
            status = R.string.denied
            return
        }
        val run = Run()
        active = run
        status = R.string.running
        thread(name = "DualLab-USB", isDaemon = true) {
            val result = try {
                // Comprobar el campo previsto para la huella, con un valor público de prueba.
                require(accessory.serial == "0123456789abcdefghijklmnopqrstuvwxyzABCDEFg")
                val fd = manager.openAccessory(accessory) ?: throw IOException()
                run.descriptor.set(fd)
                if (!run.closing) {
                    echo(FileInputStream(fd.fileDescriptor), FileOutputStream(fd.fileDescriptor), { run.closing }) {
                        if (it == 65_536) main.post {
                            if (active === run && !run.closing) status = R.string.sent
                        }
                    }
                }
                R.string.disconnected
            } catch (_: SecurityException) {
                R.string.denied
            } catch (_: IllegalArgumentException) {
                R.string.corrupt
            } catch (_: IOException) {
                R.string.disconnected
            } finally {
                run.release()
            }
            main.post {
                if (active === run) {
                    active = null
                    if (status != R.string.blocked) {
                        status = result
                        if (run.finishOnClose) finish()
                    }
                }
            }
        }
    }

    private fun stop(disconnected: Boolean) {
        val run = active ?: return
        if (run.closing) return
        status = R.string.closing
        run.closing = true
        // El latido permite terminar la lectura normal. El cierre forzado nunca bloquea la UI.
        main.postDelayed({
            if (active === run) thread(name = "DualLab-close", isDaemon = true) { run.release() }
        }, if (disconnected) 0L else 750L)
        main.postDelayed({
            if (active === run) status = R.string.blocked
        }, 2_000L)
    }

    override fun onStop() {
        stop(false)
        super.onStop()
    }

    override fun onDestroy() {
        unregisterReceiver(detached)
        super.onDestroy()
    }

    private class Run {
        var finishOnClose = false
        @Volatile var closing = false
        val descriptor = AtomicReference<ParcelFileDescriptor?>()
        fun release() {
            try { descriptor.getAndSet(null)?.close() } catch (_: IOException) { }
        }
    }
}
