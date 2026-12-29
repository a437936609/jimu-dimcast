package com.uestcit.jimu.obd

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.CRC32

/**
 * Production BLE OTA v2 client tuned for Lynk & Co 820A (Android 9 / SDK 28).
 *
 * Highlights:
 *  - Zero external dependencies (pure Android SDK + JDK CRC32 / SHA-256).
 *  - Supports self-describing compressed `.jota` packages (~35% smaller) and raw `.bin`.
 *  - Uses TRANSPORT_LE + requestMtu(512) + CONNECTION_PRIORITY_HIGH to maximize throughput
 *    while coexisting with 820A Classic Bluetooth (A2DP music / HFP calls).
 *  - Per-4KB CRC-32 block verification with instant single-block retransmit on NAK.
 *  - Automatic disconnect recovery + breakpoint resume (firmware holds state 120s).
 */
class JimuObdBleOtaClient(private val context: Context) {

    companion object {
        val SVC_CTRL: UUID = UUID.fromString("a1b20001-4a49-4d55-4f42-443030310000")
        val CHR_AUTH: UUID = UUID.fromString("a1b21001-4a49-4d55-4f42-443030310000")
        val CHR_STAT: UUID = UUID.fromString("a1b21003-4a49-4d55-4f42-443030310000")
        val SVC_OTA: UUID  = UUID.fromString("a1b20003-4a49-4d55-4f42-443030310000")
        val CHR_OCTL: UUID = UUID.fromString("a1b23001-4a49-4d55-4f42-443030310000")
        val CHR_ODAT: UUID = UUID.fromString("a1b23002-4a49-4d55-4f42-443030310000")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
    }

    data class OtaProgress(
        val percent: Int,
        val bytesSent: Int,
        val totalBytes: Int,
        val speedKBps: Float,
        val retries: Int,
        val stage: String
    )

    data class ParsedPackage(
        val mode: String,        // "ZLIB" or "RAW"
        val payload: ByteArray,
        val rawSize: Int,
        val rawSha256: String
    )

    interface Listener {
        fun onProgress(progress: OtaProgress)
        fun onLog(message: String) {}
    }

    private val cancelled = AtomicBoolean(false)

    fun cancel() {
        cancelled.set(true)
    }

    fun parsePackage(file: File): ParsedPackage = parsePackage(file.readBytes())

    fun parsePackage(bytes: ByteArray): ParsedPackage {
        // Detect self-describing JOT1 compressed package (48-byte header)
        if (bytes.size > 48 &&
            bytes[0] == 'J'.code.toByte() && bytes[1] == 'O'.code.toByte() &&
            bytes[2] == 'T'.code.toByte() && bytes[3] == '1'.code.toByte()
        ) {
            val hdr = ByteBuffer.wrap(bytes, 0, 16).order(ByteOrder.LITTLE_ENDIAN)
            hdr.int // magic
            val flags = hdr.int
            val rawSize = hdr.int
            val paySize = hdr.int
            require(rawSize > 0 && paySize > 0 && 48 + paySize == bytes.size) {
                "Corrupted .jota package length"
            }
            val shaHex = bytes.copyOfRange(16, 48).joinToString("") { "%02x".format(it) }
            val payload = bytes.copyOfRange(48, bytes.size)
            val mode = if ((flags and 1) != 0) "ZLIB" else "RAW"
            return ParsedPackage(mode, payload, rawSize, shaHex)
        }
        require(bytes.size > 32 && bytes[0] == 0xE9.toByte()) {
            "Unsupported firmware format (expected .jota or raw .bin starting with 0xE9)"
        }
        val shaHex = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
        return ParsedPackage("RAW", bytes, bytes.size, shaHex)
    }

    /**
     * Blocking OTA execution — call from a background coroutine / worker thread.
     * Returns Result.success(Unit) once ESP32 confirms SHA-256 and initiates reboot.
     */
    fun performOta(
        device: BluetoothDevice,
        pin: String,
        firmwareFile: File,
        listener: Listener,
        maxReconnects: Int = 3
    ): Result<Unit> {
        cancelled.set(false)
        val pkg = try {
            parsePackage(firmwareFile)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        var reconnectAttempt = 0
        var lastError: Exception? = null
        var totalRetries = 0

        while (reconnectAttempt <= maxReconnects && !cancelled.get()) {
            val session = BleSession(context, device, listener)
            try {
                listener.onProgress(OtaProgress(0, 0, pkg.payload.size, 0f, totalRetries,
                    if (reconnectAttempt == 0) "连接蓝牙..." else "断线重连断点续传($reconnectAttempt)..."))

                session.connectAndDiscover()
                session.authenticate(pin)

                // Handshake BEGIN2 (automatically resumes if reconnecting within 120s)
                val beginCmd = "BEGIN2 ${pkg.payload.size} ${pkg.rawSize} ${pkg.rawSha256} ${pkg.mode}"
                val ready = session.sendOtaCtrlAndWait(beginCmd, 15_000)
                if (!ready.startsWith("READY ")) {
                    throw IllegalStateException("Device rejected BEGIN2: $ready")
                }

                val parts = ready.split(" ")
                val chunkMax = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(16, 492) ?: 240
                val blockSize = parts.getOrNull(2)?.toIntOrNull() ?: 4096
                var offset = parts.getOrNull(3)?.toIntOrNull() ?: 0
                var blockIdx = parts.getOrNull(4)?.toIntOrNull() ?: 0

                if (offset > 0) {
                    listener.onLog("Resumed BLE OTA v2 at block #$blockIdx (offset=$offset/${pkg.payload.size})")
                } else {
                    listener.onLog("Started BLE OTA v2 (${pkg.mode}): chunk=${chunkMax}B, block=${blockSize}B")
                }

                val startMs = System.currentTimeMillis()
                val startOffset = offset
                val crc = CRC32()

                while (offset < pkg.payload.size) {
                    if (cancelled.get()) {
                        runCatching { session.writeOtaCtrlNoWait("ABORT") }
                        throw IllegalStateException("OTA cancelled by user")
                    }

                    val blockEnd = minOf(offset + blockSize, pkg.payload.size)
                    val blockLen = blockEnd - offset
                    crc.reset()
                    crc.update(pkg.payload, offset, blockLen)
                    val crcHex = "%08x".format(crc.value)

                    var blockAcked = false
                    for (attempt in 1..6) {
                        if (cancelled.get()) break
                        // Stream framed packets: [blockIdx:u16LE][offsetInBlock:u16LE][payload]
                        var bo = 0
                        while (bo < blockLen) {
                            val sliceLen = minOf(chunkMax, blockLen - bo)
                            val pkt = ByteArray(4 + sliceLen)
                            pkt[0] = (blockIdx and 0xFF).toByte()
                            pkt[1] = ((blockIdx ushr 8) and 0xFF).toByte()
                            pkt[2] = (bo and 0xFF).toByte()
                            pkt[3] = ((bo ushr 8) and 0xFF).toByte()
                            System.arraycopy(pkg.payload, offset + bo, pkt, 4, sliceLen)
                            session.writeOtaDataPaced(pkt)
                            bo += sliceLen
                        }

                        val reply = session.sendOtaCtrlAndWait("COMMIT $blockIdx $blockLen $crcHex", 10_000)
                        if (reply.startsWith("ACK ")) {
                            blockAcked = true
                            break
                        } else if (reply.startsWith("NAK ")) {
                            totalRetries++
                            listener.onLog("Block #$blockIdx NAK ($reply), retry $attempt/6")
                            Thread.sleep(40)
                        } else {
                            throw IllegalStateException("Unexpected COMMIT reply: $reply")
                        }
                    }
                    if (!blockAcked) {
                        throw IllegalStateException("Block #$blockIdx failed after 6 retries")
                    }

                    offset = blockEnd
                    blockIdx++
                    val elapsedSec = maxOf(0.1f, (System.currentTimeMillis() - startMs) / 1000f)
                    val kbps = (offset - startOffset) / 1024f / elapsedSec
                    val pct = ((offset.toLong() * 100L) / pkg.payload.size).toInt().coerceIn(0, 99)
                    listener.onProgress(OtaProgress(pct, offset, pkg.payload.size, kbps, totalRetries, "传输写入中"))
                }

                listener.onProgress(OtaProgress(99, pkg.payload.size, pkg.payload.size, 0f, totalRetries, "SHA-256 校验中"))
                val fin = session.sendOtaCtrlAndWait("END", 20_000)
                if (!fin.startsWith("OK")) {
                    throw IllegalStateException("Final verify failed: $fin")
                }

                listener.onProgress(OtaProgress(100, pkg.payload.size, pkg.payload.size, 0f, totalRetries, "升级成功，设备重启中"))
                session.close()
                return Result.success(Unit)
            } catch (e: Exception) {
                lastError = e
                listener.onLog("BLE session error: ${e.message}")
                session.close()
                if (cancelled.get()) break
                reconnectAttempt++
                if (reconnectAttempt <= maxReconnects) {
                    Thread.sleep(1500)
                }
            }
        }

        return Result.failure(lastError ?: IllegalStateException("BLE OTA failed"))
    }

    /**
     * Reads CHR_STAT JSON (e.g. to verify new firmware version after OTA reboot).
     */
    fun readDeviceStatus(device: BluetoothDevice): Result<String> {
        val session = BleSession(context, device, object : Listener {
            override fun onProgress(progress: OtaProgress) {}
        })
        return try {
            session.connectAndDiscover()
            val statusJson = session.readSysStatus()
            Result.success(statusJson)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            session.close()
        }
    }

    private class BleSession(
        private val context: Context,
        private val device: BluetoothDevice,
        private val listener: Listener
    ) {
        private var gatt: BluetoothGatt? = null
        private var chrAuth: BluetoothGattCharacteristic? = null
        private var chrStat: BluetoothGattCharacteristic? = null
        private var chrOtaCtrl: BluetoothGattCharacteristic? = null
        private var chrOtaData: BluetoothGattCharacteristic? = null

        private val connectLatch = CountDownLatch(1)
        private val mtuLatch = CountDownLatch(1)
        private val discoverLatch = CountDownLatch(1)
        private val connected = AtomicBoolean(false)

        @Volatile private var discoverStatus: Int = BluetoothGatt.GATT_FAILURE
        @Volatile private var descStatus: Int = BluetoothGatt.GATT_FAILURE
        @Volatile private var writeLatch: CountDownLatch? = null
        @Volatile private var writeStatus: Int = BluetoothGatt.GATT_FAILURE
        @Volatile private var readLatch: CountDownLatch? = null
        @Volatile private var readResult: String? = null
        @Volatile private var descLatch: CountDownLatch? = null

        private val authReplies = ArrayBlockingQueue<String>(8)
        private val otaReplies = ArrayBlockingQueue<String>(16)

        private val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    connected.set(true)
                    connectLatch.countDown()
                } else {
                    connected.set(false)
                    connectLatch.countDown()
                    mtuLatch.countDown()
                    discoverLatch.countDown()
                    writeLatch?.countDown()
                    readLatch?.countDown()
                    descLatch?.countDown()
                    otaReplies.offer("ERR:DISCONNECTED_$status")
                    authReplies.offer("ERR:DISCONNECTED_$status")
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                listener.onLog("820A negotiated MTU=$mtu (status=$status)")
                mtuLatch.countDown()
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                discoverStatus = status
                discoverLatch.countDown()
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                descStatus = status
                descLatch?.countDown()
            }

            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    readResult = c.value?.toString(Charsets.UTF_8)
                }
                readLatch?.countDown()
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                writeStatus = status
                writeLatch?.countDown()
            }

            @Deprecated("Android 9 SDK 28 callback")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                val txt = c.value?.toString(Charsets.UTF_8) ?: return
                when (c.uuid) {
                    CHR_AUTH -> authReplies.offer(txt)
                    CHR_OCTL -> otaReplies.offer(txt)
                }
            }
        }

        @Suppress("MissingPermission")
        fun connectAndDiscover() {
            gatt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
            } else {
                device.connectGatt(context, false, cb)
            }
            check(connectLatch.await(12, TimeUnit.SECONDS) && connected.get()) {
                "BLE connect failed or timed out"
            }

            // On Qualcomm 820A Android 9: settle 200ms -> requestMtu -> discoverServices -> PRIORITY_HIGH
            Thread.sleep(200)
            if (gatt?.requestMtu(512) == true) {
                mtuLatch.await(4, TimeUnit.SECONDS)
            }

            check(gatt?.discoverServices() == true && discoverLatch.await(10, TimeUnit.SECONDS) &&
                discoverStatus == BluetoothGatt.GATT_SUCCESS) {
                "GATT service discovery failed (status=$discoverStatus)"
            }

            gatt?.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)

            val svcCtrl = gatt?.getService(SVC_CTRL) ?: error("Missing JimuOBD control service")
            val svcOta = gatt?.getService(SVC_OTA) ?: error("Missing JimuOBD OTA service")
            chrAuth = svcCtrl.getCharacteristic(CHR_AUTH) ?: error("Missing AUTH char")
            chrStat = svcCtrl.getCharacteristic(CHR_STAT)
            chrOtaCtrl = svcOta.getCharacteristic(CHR_OCTL) ?: error("Missing OTA_CTRL char")
            chrOtaData = svcOta.getCharacteristic(CHR_ODAT) ?: error("Missing OTA_DATA char")

            enableNotify(chrAuth!!)
            enableNotify(chrOtaCtrl!!)
        }

        @Suppress("MissingPermission")
        fun readSysStatus(): String {
            val c = chrStat ?: error("Missing SYS_STATUS char")
            val g = gatt ?: error("No GATT")
            readResult = null
            val latch = CountDownLatch(1)
            readLatch = latch
            check(g.readCharacteristic(c)) { "readCharacteristic returned false" }
            check(latch.await(5, TimeUnit.SECONDS)) { "readCharacteristic timeout" }
            return readResult ?: error("Empty SYS_STATUS response")
        }

        @Suppress("MissingPermission")
        private fun enableNotify(c: BluetoothGattCharacteristic) {
            val g = gatt ?: error("No GATT")
            g.setCharacteristicNotification(c, true)
            val cccd = c.getDescriptor(CCCD_UUID) ?: return
            descLatch = CountDownLatch(1)
            descStatus = BluetoothGatt.GATT_FAILURE
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            check(g.writeDescriptor(cccd)) { "writeDescriptor returned false" }
            check(descLatch?.await(5, TimeUnit.SECONDS) == true && descStatus == BluetoothGatt.GATT_SUCCESS) {
                "Enable notify failed (status=$descStatus)"
            }
        }

        fun authenticate(pin: String) {
            authReplies.clear()
            writeCharacteristicSync(chrAuth!!, "PIN:$pin".toByteArray(Charsets.UTF_8),
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            val reply = authReplies.poll(6, TimeUnit.SECONDS) ?: error("PIN auth timeout")
            check(reply.startsWith("OK:")) { "PIN auth failed: $reply" }
        }

        fun sendOtaCtrlAndWait(cmd: String, timeoutMs: Long): String {
            otaReplies.clear()
            writeCharacteristicSync(chrOtaCtrl!!, cmd.toByteArray(Charsets.UTF_8),
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            val reply = otaReplies.poll(timeoutMs, TimeUnit.MILLISECONDS)
                ?: error("OTA control timeout waiting for '$cmd'")
            if (reply.startsWith("ERR:DISCONNECTED")) error("BLE link dropped ($reply)")
            return reply
        }

        fun writeOtaCtrlNoWait(cmd: String) {
            writeCharacteristicSync(chrOtaCtrl!!, cmd.toByteArray(Charsets.UTF_8),
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        }

        /**
         * Waiting on Android's onCharacteristicWrite callback for WRITE_TYPE_NO_RESPONSE
         * provides hardware-paced flow control without overflowing 820A's Fluoride BT buffer.
         */
        fun writeOtaDataPaced(packet: ByteArray) {
            writeCharacteristicSync(chrOtaData!!, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
        }

        @Suppress("MissingPermission")
        private fun writeCharacteristicSync(c: BluetoothGattCharacteristic, data: ByteArray, writeType: Int) {
            check(connected.get()) { "BLE disconnected" }
            val g = gatt ?: error("No GATT")
            val latch = CountDownLatch(1)
            writeLatch = latch
            writeStatus = BluetoothGatt.GATT_FAILURE
            c.writeType = writeType
            c.value = data
            check(g.writeCharacteristic(c)) { "gatt.writeCharacteristic returned false" }
            check(latch.await(5, TimeUnit.SECONDS)) { "GATT write callback timeout" }
            check(writeStatus == BluetoothGatt.GATT_SUCCESS) { "GATT write failed (status=$writeStatus)" }
        }

        @Suppress("MissingPermission")
        fun close() {
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            gatt = null
        }
    }
}
