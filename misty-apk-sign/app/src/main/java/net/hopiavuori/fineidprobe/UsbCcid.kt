package net.hopiavuori.fineidprobe

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException

/** USB CCID transport only. Smart-card file selection and reading belong to Rust. */
class UsbCcid private constructor(
    private val connection: UsbDeviceConnection,
    private val iface: UsbInterface,
    private val input: UsbEndpoint,
    private val output: UsbEndpoint
) : Closeable {
    private var sequence = 0
    private var powered = false
    companion object {
        fun isReader(device: UsbDevice): Boolean = (0 until device.interfaceCount).any {
            device.getInterface(it).interfaceClass == 0x0B
        }
        fun open(manager: UsbManager, device: UsbDevice): UsbCcid {
            val iface = (0 until device.interfaceCount).map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == 0x0B }
                ?: throw IOException("No CCID interface")
            val endpoints = (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
            val input = endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_IN }
                ?: throw IOException("No CCID bulk IN endpoint")
            val output = endpoints.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT }
                ?: throw IOException("No CCID bulk OUT endpoint")
            val connection = manager.openDevice(device) ?: throw IOException("USB open failed; check permission")
            if (!connection.claimInterface(iface, false)) {
                connection.close()
                throw IOException("Could not claim CCID interface (reader may be busy)")
            }
            return UsbCcid(connection, iface, input, output)
        }
        private fun Byte.u(): Int = toInt() and 0xff
    }

    /** Read a single CCID message, including any USB fragments. */
    private fun receive(): ByteArray {
        val data = ByteArrayOutputStream()
        var expected = -1
        repeat(32) {
            val buffer = ByteArray(4096)
            val count = connection.bulkTransfer(input, buffer, buffer.size, 5000)
            if (count < 0) throw IOException("USB bulk IN failed or timed out")
            if (count == 0) throw IOException("Empty USB response")
            data.write(buffer, 0, count)
            val bytes = data.toByteArray()
            if (bytes.size >= 10 && expected < 0) {
                val length = (0..3).fold(0L) { v, i -> v or (bytes[1+i].u().toLong() shl (8*i)) }
                if (length > 4096) throw IOException("CCID message exceeds probe limit")
                expected = 10 + length.toInt()
            }
            if (expected >= 0 && bytes.size >= expected) {
                if (bytes.size != expected) throw IOException("Unexpected bytes after CCID message")
                return bytes
            }
        }
        throw IOException("Incomplete CCID message")
    }

    private fun command(type: Int, expectedType: Int, payload: ByteArray = byteArrayOf()): ByteArray {
        val seq = sequence++ and 0xff
        val message = ByteArray(10 + payload.size)
        message[0] = type.toByte()
        for (i in 0..3) message[1+i] = (payload.size ushr (8*i)).toByte()
        message[5] = 0 // single-slot reader
        message[6] = seq.toByte()
        // bytes 7..9 zero: automatic voltage for PowerOn, short APDU XfrBlock.
        payload.copyInto(message, 10)
        val written = try { connection.bulkTransfer(output, message, message.size, 5000) } finally { message.fill(0) }
        if (written != message.size) throw IOException("USB bulk OUT failed ($written/${message.size})")
        repeat(12) {
            val reply = receive()
            if (reply[0].u() != expectedType || reply[5].u() != 0 || reply[6].u() != seq)
                throw IOException("Unexpected CCID response type, slot or sequence")
            val status = reply[7].u()
            when (status and 0xc0) {
                0x80 -> return@repeat // reader time extension, bounded by repeat/timeout
                0x00 -> {
                    if (expectedType == 0x80 && (status and 3) != 0)
                        throw IOException("No powered card in the reader")
                    if (expectedType == 0x80 && reply[9].u() != 0)
                        throw IOException("Unsupported CCID response chaining")
                    return reply.copyOfRange(10, reply.size)
                }
                else -> throw IOException("CCID command failed: status=%02X error=%02X".format(status, reply[8].u()))
            }
        }
        throw IOException("Too many CCID time extensions")
    }

    fun powerOn(): ByteArray {
        val atr = command(0x62, 0x80)
        powered = true
        if (atr.isEmpty()) throw IOException("Empty ATR")
        return atr
    }

    /** Called via JNI by Rust. Defense in depth: no PIN/signing/write APDUs. */
    fun transmit(apdu: ByteArray): ByteArray {
        if (!powered || apdu.size < 4 || apdu[0].u() != 0 || (apdu[1].u() !in setOf(0xA4, 0xB0, 0xC0) && !apdu.contentEquals(byteArrayOf(0,34,65,-74,6,-128,1,84,-124,1,1))))
            throw IOException("Disallowed or malformed APDU")
        return command(0x6F, 0x80, apdu)
    }

    fun pinStatus() = Card.pinStatus { command(0x6F,0x80,it) }

    fun authenticate(pin: ByteArray, active:()->Boolean, stage:(String)->Unit) = Card.authenticate(pin) { if(it[1].toInt()!=-64) stage(if(it[1].toInt()==32) "PIN1 verification" else "PIN status check · PIN not sent"); check(active()) { "Cancelled" }; command(0x6F,0x80,it) }
    fun signChallenge(challenge: ByteArray, active:()->Boolean) = Card.sign(challenge) { check(active()) { "Cancelled" }; command(0x6F,0x80,it) }

    override fun close() {
        try { if (powered) runCatching { command(0x63, 0x81) } }
        finally { connection.releaseInterface(iface); connection.close() }
    }
}
