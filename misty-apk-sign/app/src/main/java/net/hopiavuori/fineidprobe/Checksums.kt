package net.hopiavuori.fineidprobe

import java.security.MessageDigest
import java.io.*
import org.bouncycastle.crypto.digests.SHA3Digest

fun ByteArray.hexString()=joinToString("") {"%02x".format(it.toInt() and 255)}

class Checksums(private val sink:OutputStream):OutputStream() {
    private val sha=MessageDigest.getInstance("SHA-256")
    private val sha3=SHA3Digest(384)
    override fun write(b:Int)=write(byteArrayOf(b.toByte()),0,1)
    override fun write(b:ByteArray,off:Int,len:Int) {
        sink.write(b,off,len)
        sha.update(b,off,len)
        sha3.update(b,off,len)
    }
    fun finish()=listOf(sha.digest().hexString(),ByteArray(48).also {sha3.doFinal(it,0)}.hexString())
}
