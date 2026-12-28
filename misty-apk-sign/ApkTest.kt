package net.hopiavuori.fineidprobe
import java.io.File
import java.security.*
import java.security.cert.X509Certificate
fun main(args:Array<String>) {
    val pass="android".toCharArray()
    val ks=KeyStore.getInstance("PKCS12").apply {File(args[0]).inputStream().use {load(it,pass)}}
    val id=ks.aliases().nextElement()
    val a=Apk(File(args[1]),ks.getCertificate(id) as X509Certificate)
    val sig=Signature.getInstance("SHA512withECDSA").run {initSign(ks.getKey(id,pass) as PrivateKey); update(a.data); sign()}
    File(args[2]).outputStream().use{a.write(sig,it)}
    check(runCatching{Apk(File(args[2]),a.cert)}.isFailure)
}
