package net.hopiavuori.fineidprobe
import java.security.*
import java.security.spec.ECGenParameterSpec

fun main() {
    val ok=byteArrayOf(-112,0)
    // Observed field order and lengths. Other values are synthetic.
    for(count in listOf(0,1,2,3,4,5,6,255)) {
        val fields=byteArrayOf(-96,35,-125,1,17,-116,4,0,0,0,0,-100,4,0,0,0,0,
            -33,33,4,count.toByte(),0,0,0,-33,39,2,0,0,-33,40,1,0,-33,47,1,1)
        check(fields.size==37)
        var calls=0
        val success=runCatching {
            Card.authenticate(byteArrayOf(49,50,51,52)) { cmd ->
                when(++calls) {
                    1 -> {check(cmd[1].toInt()==-53); byteArrayOf(97,37)}
                    2 -> {check(cmd.contentEquals(byteArrayOf(0,-64,0,0,37)));fields+ok}
                    3 -> {check(cmd[1].toInt()==32);ok}
                    else -> error("extra command")
                }
            }
        }.isSuccess
        check(success==(count in 2..5))
        check(calls==if(success)3 else 2)
    }
    println("8 observed-layout counter cases passed")
    fun status(vararg fields:Int):Boolean {
        var calls=0
        val success=runCatching {
            Card.pinStatus { cmd ->
                calls++
                check(cmd[1].toInt()==-53)
                byteArrayOf(-96,fields.size.toByte())+fields.map{it.toByte()}.toByteArray()+ok
            }
        }.isSuccess
        check(calls==1)
        return success
    }
    check(status(223,33,2,3,1,223,47,1,1))
    check(!status(223,33,2,1,3))
    check(!status(223,33,0))
    check(!status(223,33,1,3,223,33,1,3))
    check(!status(223,33,1,3,223,47,1,0))
    check(!status(223,33,2,3))
    check(!status(223,33,1,3,223))
    check(!status(223,47,1,1))
    println("8 status-only cases passed")
    // Synthetic 37-byte A0 reply matching the observed 6125 continuation length.
    val body=byteArrayOf(-96,35,-33,33,1,3,-33,34,28)+ByteArray(28)
    val more=byteArrayOf(0x61,0x25)
    val get=byteArrayOf(0,-64,0,0,37)
    for(mode in 0..5) {
        var count=0
        var verifies=0
        val success=runCatching {
            Card.authenticate(byteArrayOf(49,50,51,52)) { cmd ->
                count++
                when(cmd[1].toInt()) {
                    -53 -> {check(count==1);more}
                    -64 -> {
                        if(count==2) check(cmd.contentEquals(get))
                        when(mode) {
                            1 -> more
                            2 -> byteArrayOf(0x69,-126)
                            3 -> if(count==2) body.copyOf(20)+byteArrayOf(97,17) else {
                                check(cmd.last().toInt()==17); body.copyOfRange(20,37)+ok
                            }
                            4 -> if(count==2) byteArrayOf(108,37) else body+ok
                            else -> body+ok
                        }
                    }
                    32 -> { verifies++; if(mode==5) byteArrayOf(108,12) else ok }
                    else -> error("unexpected")
                }
            }
        }.isSuccess
        check(success==(mode in listOf(0,3,4)))
        check(verifies==if(mode in 1..2)0 else 1)
        if(mode==1)check(count==16)
    }
    var sent=0
    Card.sign(ByteArray(4)) { cmd ->
        when(++sent) {
            1 -> ok
            2 -> byteArrayOf(97,96)
            3 -> {check(cmd.contentEquals(byteArrayOf(0,-64,0,0,96))); ByteArray(96){1}+ok}
            else -> error("replayed signing command")
        }
    }
    check(sent==3)
    println("7 continuation cases passed")
    for (tries in listOf(0,1,2,3)) for (accept in listOf(true,false)) {
        var calls=0
        val pin=byteArrayOf(49,50,51,52)
        val success=runCatching {
            Card.authenticate(pin) { cmd ->
                if(cmd[1].toInt()==-53) byteArrayOf(-96,4,-33,33,1,tries.toByte())+ok
                else {
                    calls++
                    check(cmd.contentEquals(byteArrayOf(0,32,0,17,12,49,50,51,52)+ByteArray(8)))
                    if(accept) ok else byteArrayOf(99,-62)
                }
            }
        }.isSuccess
        check(success==(tries>=2 && accept))
        check(calls==if(tries>=2)1 else 0)
        check(pin.all{it.toInt()==0})
    }
    val keys=KeyPairGenerator.getInstance("EC").apply {initialize(ECGenParameterSpec("secp384r1"))}.generateKeyPair()
    repeat(32) {
        val message=ByteArray(64).also{SecureRandom().nextBytes(it)}
        var raw=byteArrayOf()
        val der=Card.sign(message) { cmd ->
            if(cmd[2].toInt()==-112) {
                check(cmd.size==55)
                raw=Signature.getInstance("NONEwithECDSAinP1363Format").run {
                    initSign(keys.private);update(cmd.copyOfRange(7,55));sign()
                }
                ok
            } else raw+ok
        }
        val verify=Signature.getInstance("SHA512withECDSA")
        verify.initVerify(keys.public);verify.update(message); check(verify.verify(der))
        message[0]=message[0].inc()
        verify.update(message);check(!verify.verify(der))
    }
    println("8 retry/verification cases and 32 P-384 round trips including tamper checks passed")
}
