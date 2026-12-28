package net.hopiavuori.fineidprobe
import com.google.zxing.qrcode.decoder.Decoder
import java.util.Random
fun main(){
    for(n in listOf(800,1200,1800,2500,2953)){
        val der=ByteArray(n).also{Random(1).nextBytes(it)}
        val m=CertQr.matrix(der,1)
        val raw=com.google.zxing.common.BitMatrix(m.width-8)
        for(y in 0 until raw.height) for(x in 0 until raw.width) if(m[x+4,y+4])raw.set(x,y)
        check(Decoder().decode(raw).byteSegments.single().contentEquals(der))
    }
    println("Five QR binary round trips passed")
}
