package com.mobile.paringapp


import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.nfc.tech.NfcA
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private var nfcAdapter: NfcAdapter? = null
    private lateinit var tvStatus: TextView
    private lateinit var tvOutput: TextView
    private lateinit var btnClear: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvOutput = findViewById(R.id.tvOutput)
        btnClear = findViewById(R.id.btnClear)

        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
        if (nfcAdapter == null) {
            appendOutput("NFC not supported on this device.")
            tvStatus.text = "NFC NOT supported"
            return
        }

        if (!nfcAdapter!!.isEnabled) {
            tvStatus.text = "NFC disabled — tap to enable"
            tvStatus.setOnClickListener {
                startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
            }
        } else {
            tvStatus.text = "NFC enabled — ready to scan"
        }

        btnClear.setOnClickListener { tvOutput.text = "" }

        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        enableForegroundDispatch()
    }

    override fun onPause() {
        super.onPause()
        disableForegroundDispatch()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }


    private fun enableForegroundDispatch() {
        val adapter = nfcAdapter ?: return
        val intent = Intent(this, javaClass).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_MUTABLE)

        val filters = arrayOf(IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED))
        val techList = arrayOf(
            arrayOf(IsoDep::class.java.name),
            arrayOf(Ndef::class.java.name),
            arrayOf(NfcA::class.java.name)
        )

        adapter.enableForegroundDispatch(this, pendingIntent, filters, techList)
    }

    private fun disableForegroundDispatch() {
        nfcAdapter?.disableForegroundDispatch(this)
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            NfcAdapter.ACTION_TECH_DISCOVERED,
            NfcAdapter.ACTION_TAG_DISCOVERED,
            NfcAdapter.ACTION_NDEF_DISCOVERED -> {
                val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
                tag?.let { processTag(it) }
            }
        }
    }

    private fun processTag(tag: Tag) {
        val idBytes = tag.id
        val idHex = idBytes.joinToString(separator = " ") { String.format("%02X", it) }
        appendOutput("Tag ID (UID): $idHex")

        val isoDep = IsoDep.get(tag)
        if (isoDep != null) {
            appendOutput("IsoDep detected — attempting EMV SELECT and READ operations...")
            CoroutineScope(Dispatchers.IO).launch {
                readIsoDepCard(isoDep)
            }
            return
        }

        val ndef = Ndef.get(tag)
        if (ndef != null) {
            appendOutput("NDEF tag detected — size: ${ndef.maxSize} bytes")
        }
    }

    private fun appendOutput(text: String) {
        runOnUiThread {
            tvOutput.append(text + "\n\n")
        }
    }

    private fun readIsoDepCard(isoDep: IsoDep) {
        try {
            isoDep.connect()
            isoDep.timeout = 5000

            val selectPse = hexStringToByteArray("00A404000E325041592E5359532E4444463031")
            var response = isoDep.transceive(selectPse)

            appendOutput("SELECT PSE response: ${toHex(response)}")

            val selectVisa = hexStringToByteArray("00A4040007A0000000031010")
            response = isoDep.transceive(selectVisa)
            appendOutput("SELECT VISA response: ${toHex(response)}")

            val getProcessingOptions = hexStringToByteArray("80A8000002830000")
            response = isoDep.transceive(getProcessingOptions)
            appendOutput("GPO response: ${toHex(response)}")

            isoDep.close()
            appendOutput("IsoDep session closed")

        } catch (e: IOException) {
            appendOutput("IsoDep I/O error: ${e.message}")
        } catch (e: Exception) {
            appendOutput("IsoDep error: ${e.message}")
        } finally {
            try { if (isoDep.isConnected) isoDep.close() } catch (_: Exception) {}
        }
    }

    private fun hexStringToByteArray(s: String): ByteArray {
        val s2 = s.replace("\\s+".toRegex(), "")
        val len = s2.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            data[i / 2] = ((Character.digit(s2[i], 16) shl 4) + Character.digit(s2[i + 1], 16)).toByte()
            i += 2
        }
        return data
    }

    private fun toHex(bytes: ByteArray): String {
        return bytes.joinToString(" ") { String.format("%02X", it) }
    }
}
