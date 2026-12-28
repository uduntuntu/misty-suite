package net.hopiavuori.fineidprobe

import java.math.BigInteger
import java.security.MessageDigest

internal object Card {
    // Send the original command exactly once. Only GET RESPONSE can follow.
    private fun exchange(name:String, command:ByteArray, tx:(ByteArray)->ByteArray):ByteArray {
        var request=command
        val data=java.io.ByteArrayOutputStream()
        repeat(16) {
            val reply=tx(request)
            check(reply.size>=2) { "$name missing status" }
            val n=reply.size-2
            val sw1=reply[n].toInt() and 255
            val sw2=reply[n+1]
            check(n<=256) { "$name oversized response" }
            if(sw1==0x6c && request!==command && n==0) {
                request=byteArrayOf(0,-64,0,0,sw2)
                return@repeat
            }
            data.write(reply,0,n)
            when {
                sw1==0x61 -> request=byteArrayOf(0,-64,0,0,sw2)
                sw1==0x90 && sw2.toInt()==0 -> return data.toByteArray()
                else -> error("$name SW=%02X%02X. Stopped.".format(sw1,sw2))
            }
        }
        error("$name continuation limit reached")
    }

    // OpenSC esteid_get_pin_info uses the FIRST byte of DF21.
    fun pinStatus(tx:(ByteArray)->ByteArray):String {
        val data=exchange("PIN status",byteArrayOf(0,-53,0,-1,5,-96,3,-125,1,17,0),tx)
        var pos=0
        val layout=StringBuilder()
        fun read():Int {
            check(pos<data.size) { "Truncated status at $pos · $layout" }
            return data[pos++].toInt() and 255
        }
        fun length():Int {
            val first=read()
            if(first<128)return first
            check(first in 129..130) { "Invalid length at $pos · $layout" }
            var n=0
            repeat(first-128){n=n*256+read()}
            return n
        }
        check(read()==0xa0 && length()==data.size-pos) { "Invalid A0 status envelope (${data.size} bytes)" }
        var tries:Int?=null
        var changeSeen=false
        while(pos<data.size) {
            var tag=read()
            if((tag and 31)==31) {
                do {
                    val b=read()
                    check(tag<=65535) { "Oversized tag at $pos" }
                    tag=tag*256+b
                } while((b and 128)!=0)
            }
            val n=length()
            layout.append("%X[%d] ".format(tag,n))
            check(n<=data.size-pos) { "Truncated field · $layout" }
            when(tag) {
                0xdf21 -> {
                    check(n>0 && tries==null) { "Invalid retry field · $layout" }
                    tries=data[pos].toInt() and 255
                }
                0xdf2f -> {
                    check(n==1 && !changeSeen) { "Invalid PIN change flag · $layout" }
                    changeSeen=true
                    check(data[pos].toInt()!=0) { "PIN change required" }
                }
            }
            pos+=n
        }
        check(tries!=null) { "Missing PIN1 retry count · $layout" }
        check(tries>=2) { "Low PIN1 retry count ($tries) · $layout" }
        // Observed FineID reports 5. Treat other unrecognised values separately.
        check(tries<=5) { "Unrecognised PIN1 count ($tries) · $layout" }
        return "PIN1 status OK · $tries attempts remaining\n$layout"
    }

    // FinEID 2022 PIN1, OpenSC 0.27.1. Never submit twice, even on transport errors.
    fun authenticate(pin: ByteArray, tx: (ByteArray)->ByteArray) {
        val verify = ByteArray(17)
        try {
            require(pin.size in 4..12 && pin.all { it.toInt() in 48..57 })
            pinStatus(tx)
            byteArrayOf(0,32,0,17,12).copyInto(verify)
            pin.copyInto(verify,5)
            exchange("PIN1",verify,tx)
        } finally { pin.fill(0); verify.fill(0) }
    }

    fun sign(challenge: ByteArray, tx: (ByteArray)->ByteArray): ByteArray {
        val hash=MessageDigest.getInstance("SHA-512").digest(challenge).copyOf(48)
        exchange("Set hash",byteArrayOf(0,42,-112,-96,50,-112,48)+hash,tx)
        val raw=exchange("Sign",byteArrayOf(0,42,-98,-102,96),tx)
        require(raw.size==96) { "Expected 96-byte P-384 signature" }
        fun integer(start:Int):ByteArray {
            val value=BigInteger(1,raw.copyOfRange(start,start+48)).toByteArray()
            return byteArrayOf(2,value.size.toByte())+value
        }
        val pair=integer(0)+integer(48)
        return byteArrayOf(48,pair.size.toByte())+pair
    }
}
