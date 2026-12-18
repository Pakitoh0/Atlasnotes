package com.atlasnotes.duallab

import android.hardware.usb.UsbDevice
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.io.IOException

// Eco por el puerto MIDI USB de la tablet (modo «MIDI» en la notificación USB).
// No necesita depuración USB, drivers en el PC ni permiso de Internet.
class MidiEchoActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = HandlerThread("DualLab-MIDI").apply { start() }
    private val io = Handler(worker.looper)
    private val midi by lazy { getSystemService(MidiManager::class.java) }
    private var status by mutableIntStateOf(R.string.midi_waiting)
    private var bytes by mutableLongStateOf(0L)
    @Volatile private var closing = false
    private var device: MidiDevice? = null
    private var toPc: MidiInputPort? = null
    private var fromPc: MidiOutputPort? = null

    private val callback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) { if (device == null && peripheral(info)) open(info) }
        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            if (device?.info?.id == info.id) { release(); status = R.string.disconnected }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.Center) {
                        Column(Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("AtlasNotes Dual Lab MIDI", style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(status), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            if (bytes > 0) Text(stringResource(R.string.midi_bytes, bytes / 1024))
                            Button(onClick = { if (device == null) finish() else closing = true },
                                modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(R.string.close_lab))
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val manager = midi ?: run { status = R.string.midi_unsupported; return }
        manager.registerDeviceCallback(callback, main)
        val all = if (Build.VERSION.SDK_INT >= 33)
            manager.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        else @Suppress("DEPRECATION") manager.devices.toList()
        all.firstOrNull(::peripheral)?.let(::open)
    }

    // El puerto periférico es USB pero, a diferencia de un teclado conectado a la tablet, no trae UsbDevice.
    private fun peripheral(info: MidiDeviceInfo): Boolean {
        if (info.type != MidiDeviceInfo.TYPE_USB || info.inputPortCount < 1 || info.outputPortCount < 1) return false
        val usb = if (Build.VERSION.SDK_INT >= 33)
            info.properties.getParcelable(MidiDeviceInfo.PROPERTY_USB_DEVICE, UsbDevice::class.java)
        else @Suppress("DEPRECATION") info.properties.getParcelable<UsbDevice>(MidiDeviceInfo.PROPERTY_USB_DEVICE)
        return usb == null
    }

    private fun open(info: MidiDeviceInfo) {
        status = R.string.running
        closing = false
        midi?.openDevice(info, { opened ->
            if (opened == null) { status = R.string.midi_failed; return@openDevice }
            val input = opened.openInputPort(0)
            val output = opened.openOutputPort(0)
            if (input == null || output == null) { opened.close(); status = R.string.midi_failed; return@openDevice }
            device = opened; toPc = input; fromPc = output
            val parser = MidiParser()
            val peer = MidiPeer({ closing }) { total -> if (total % 65_536 < 1024) main.post { bytes = total } }
            output.connect(object : MidiReceiver() {
                override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                    try {
                        parser.feed(msg, offset, count) { p ->
                            val reply = peer.handle(p) ?: return@feed
                            send(input, reply.encode())
                            if (reply.kind == 'c') main.post { release(); finish() }
                        }
                    } catch (_: MidiDamaged) {
                        main.post { status = R.string.corrupt }
                    } catch (_: IOException) {
                        main.post { status = R.string.disconnected }
                    }
                }
            })
        }, io)
    }

    // MidiInputPort.send admite como máximo 1015 bytes por llamada.
    private fun send(port: MidiInputPort, wire: ByteArray) {
        var pos = 0
        while (pos < wire.size) {
            val n = minOf(1015, wire.size - pos)
            port.send(wire, pos, n)
            pos += n
        }
    }

    private fun release() {
        try { fromPc?.close(); toPc?.close(); device?.close() } catch (_: IOException) { }
        fromPc = null; toPc = null; device = null
    }

    override fun onStop() {
        midi?.unregisterDeviceCallback(callback)
        release()
        super.onStop()
    }

    override fun onDestroy() {
        worker.quitSafely()
        super.onDestroy()
    }
}
