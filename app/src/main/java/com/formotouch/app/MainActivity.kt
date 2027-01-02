package com.formotouch.app

import android.app.PendingIntent
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import com.formotouch.app.ui.FormoTouchScreen
import com.formotouch.app.ui.theme.FormoTouchTheme
import com.formotouch.app.viewmodel.FormoTouchViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: FormoTouchViewModel by viewModels()
    private var nfcAdapter: NfcAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // Keep screen awake during touch guidance so TalkBack & camera tracking never sleep mid-task
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        handleNfcIntent(intent)

        setContent {
            FormoTouchTheme {
                FormoTouchScreen(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val adapter = nfcAdapter ?: return
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getActivity(
            this,
            0,
            Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            flag
        )
        runCatching { adapter.enableForegroundDispatch(this, pending, null, null) }
    }

    override fun onPause() {
        runCatching { nfcAdapter?.disableForegroundDispatch(this) }
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNfcIntent(intent)
    }

    private fun handleNfcIntent(intent: Intent?) {
        if (intent == null) return
        val uriPayload = intent.dataString
        if (!uriPayload.isNullOrBlank()) {
            viewModel.handleNfcPayload(uriPayload)
            return
        }
        if (NfcAdapter.ACTION_NDEF_DISCOVERED == intent.action || NfcAdapter.ACTION_TAG_DISCOVERED == intent.action) {
            @Suppress("DEPRECATION")
            val raw = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES) ?: return
            for (item in raw) {
                val msg = item as? NdefMessage ?: continue
                for (rec in msg.records) {
                    val payload = rec.payload ?: continue
                    if (payload.isEmpty() || payload.size > com.formotouch.app.model.KioskPriorRegistry.MAX_NDEF_BYTES) {
                        continue
                    }
                    val text = when {
                        rec.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
                            rec.type.contentEquals(android.nfc.NdefRecord.RTD_URI) ->
                            com.formotouch.app.model.KioskPriorRegistry.decodeWellKnownPayload(true, payload)
                        rec.tnf == android.nfc.NdefRecord.TNF_WELL_KNOWN &&
                            rec.type.contentEquals(android.nfc.NdefRecord.RTD_TEXT) ->
                            com.formotouch.app.model.KioskPriorRegistry.decodeWellKnownPayload(false, payload)
                        else -> rec.toUri()?.toString() ?: String(payload, Charsets.UTF_8)
                    } ?: continue
                    if (viewModel.handleNfcPayload(text)) return
                }
            }
        }
    }
}
