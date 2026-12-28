package net.hopiavuori.fineidprobe

import org.bouncycastle.asn1.*
import java.io.*
import java.security.MessageDigest

fun main(args:Array<String>) {
    val nonce=ByteArray(32){it.toByte()}
    val key=ByteArray(32){42}
    fun record(state:Int,lock:Boolean=true,level:Int=1):ByteArray {
        val boot=DERSequence(arrayOf<ASN1Encodable>(DEROctetString(key),ASN1Boolean.getInstance(lock),ASN1Enumerated(state),DEROctetString(ByteArray(32))))
        val hw=DERSequence(DERTaggedObject(true,704,boot))
        return DEROctetString(DERSequence(arrayOf<ASN1Encodable>(
            ASN1Integer(4L),ASN1Enumerated(level),ASN1Integer(4L),ASN1Enumerated(level),
            DEROctetString(nonce),DEROctetString(ByteArray(0)),DERSequence(),hw
        )).encoded).encoded
    }
    fun parse(b:ByteArray)=Integrity.parse(b,setOf(key.hexString()),nonce)
    check(parse(record(0))==Verdict.VERIFIED)
    check(parse(record(1))==Verdict.GRAPHENE)
    check(Integrity.parse(record(1),emptySet(),nonce)==Verdict.UNKNOWN)
    check(parse(record(0,false))==Verdict.COMPROMISED)
    for(i in 2..3)check(parse(record(i))==Verdict.COMPROMISED)
    check(runCatching {parse(record(0,true,0))}.isFailure)
    check(runCatching {parse(byteArrayOf(1))}.isFailure)
    check(runCatching {Integrity.parse(record(0),emptySet(),ByteArray(32))}.isFailure)
    println("9 synthetic attestation record cases passed")
    for(bytes in listOf(ByteArray(0),"abc".toByteArray(),File(args[0]).readBytes())) {
        val hashes=Checksums(OutputStream.nullOutputStream()).apply { write(bytes) }.finish()
        check(hashes==listOf("SHA-256","SHA3-384").map{MessageDigest.getInstance(it).digest(bytes).hexString()})
    }
    println("SHA-256 and SHA3-384 matched JDK on empty input, abc and signed APK")
}
