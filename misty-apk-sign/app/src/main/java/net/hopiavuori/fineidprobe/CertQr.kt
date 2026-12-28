package net.hopiavuori.fineidprobe
import com.google.zxing.*
import com.google.zxing.qrcode.QRCodeWriter
object CertQr {
    // ISO-8859-1 maps bytes one to one into ZXing's default byte mode.
    fun matrix(der:ByteArray,width:Int)=QRCodeWriter().encode(String(der,Charsets.ISO_8859_1),BarcodeFormat.QR_CODE,width,width)
}
