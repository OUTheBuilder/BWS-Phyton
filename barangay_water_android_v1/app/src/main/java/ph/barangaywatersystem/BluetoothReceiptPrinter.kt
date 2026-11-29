package ph.barangaywatersystem

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class PairedReceiptPrinter(
    val name: String,
    val address: String
)

object BluetoothReceiptPrinter {
    private val serialPortProfile = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    fun pairedPrinters(context: Context): List<PairedReceiptPrinter> {
        val manager = context.getSystemService(BluetoothManager::class.java)
            ?: return emptyList()
        val adapter = manager.adapter ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return adapter.bondedDevices
            .map { PairedReceiptPrinter(it.name ?: "Bluetooth printer", it.address) }
            .sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    suspend fun printReceipt(context: Context, address: String, receipt: String) {
        withContext(Dispatchers.IO) {
            val manager = context.getSystemService(BluetoothManager::class.java)
                ?: error("Bluetooth is not available on this device.")
            val adapter = manager.adapter ?: error("Bluetooth is not available on this device.")
            if (!adapter.isEnabled) error("Turn on Bluetooth and try again.")
            val device = adapter.bondedDevices.firstOrNull { it.address == address }
                ?: error("The selected printer is no longer paired.")
            adapter.cancelDiscovery()
            val socket = device.createRfcommSocketToServiceRecord(serialPortProfile)
            try {
                socket.connect()
                val output = socket.outputStream
                output.write(byteArrayOf(0x1B, 0x40)) // ESC @: initialize printer
                output.write(receipt.toByteArray(Charsets.UTF_8))
                output.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                output.write(byteArrayOf(0x1D, 0x56, 0x00)) // partial cut on supported ESC/POS printers
                output.flush()
            } finally {
                try { socket.close() } catch (_: Exception) { }
            }
        }
    }
}
