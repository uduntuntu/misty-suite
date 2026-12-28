package net.hopiavuori.fineidprobe

import java.io.*
import java.nio.*
import java.security.*
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

// Android APK Signature Scheme v2, one EC signer, SHA-512. Only unsigned ZIP32.
class Apk(val file:File, val cert:X509Certificate) {
    private fun le(n:Int)=ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()
    private fun wide(n:Int)=le(n)+le(0)
    private fun field(bytes:ByteArray)=le(bytes.size)+bytes
    private val algo=le(0x0202)
    private val magic="APK Sig Block 42".toByteArray()
    private val cd:Int
    private val end:Int
    val data:ByteArray
    val hash:ByteArray
    init {
        require(file.length() in 22..Int.MAX_VALUE.toLong())
        ZipFile(file).use { zip ->
            check(zip.getEntry("AndroidManifest.xml")!=null) { "Select a compiled APK" }
            val names=HashSet<String>()
            for(e in zip.entries()) {
                check(names.add(e.name)) { "Duplicate ZIP entry" }
                check(!Regex("META-INF/[^/]+[.](SF|EC|RSA|DSA)",RegexOption.IGNORE_CASE).matches(e.name)) { "Already signed. Select an unsigned APK." }
            }
        }
        val sha=MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file,"r").use { f ->
            val tail=ByteArray(minOf(65557,file.length().toInt()))
            f.seek(f.length()-tail.size); f.readFully(tail)
            val b=ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
            val i=(tail.size-22 downTo 0).first { b.getInt(it)==0x06054b50 && (b.getShort(it+20).toInt() and 65535)==tail.size-it-22 }
            end=file.length().toInt()-tail.size+i
            cd=b.getInt(i+16)
            require(cd in 16 until end && b.getInt(i+12)==end-cd && b.getInt(i+4)==0)
            f.seek(cd-16L)
            check(!ByteArray(16).also{ f.readFully(it) }.contentEquals(magic)) { "Existing APK signature block. Select an unsigned APK." }
            val chunk=ByteArray(1048576)
            val sizes=listOf(cd,end-cd,file.length().toInt()-end)
            val root=MessageDigest.getInstance("SHA-512")
            root.update(0x5a.toByte()); root.update(le(sizes.sumOf { (it-1)/chunk.size+1 }))
            f.seek(0)
            for(size in sizes) {
                var left=size
                while(left>0) {
                    val n=minOf(left,chunk.size)
                    f.readFully(chunk,0,n)
                    sha.update(chunk,0,n)
                    val part=MessageDigest.getInstance("SHA-512")
                    part.update(0xa5.toByte()); part.update(le(n)); part.update(chunk,0,n)
                    root.update(part.digest())
                    left-=n
                }
            }
            hash=sha.digest()
            data=field(field(algo+field(root.digest())))+field(field(cert.encoded))+le(0)
        }
    }
    fun write(signature:ByteArray,out:OutputStream) {
        check(Signature.getInstance("SHA512withECDSA").run {
            initVerify(cert.publicKey);update(data);verify(signature)
        }) { "Card signature invalid" }
        val signer=field(data)+field(field(algo+field(signature)))+field(cert.publicKey.encoded)
        val pair=le(0x7109871a)+field(field(signer))
        val size=wide(pair.size+32)
        val block=size+wide(pair.size)+pair+size+magic
        require(cd<=Int.MAX_VALUE-block.size)
        file.inputStream().use { input ->
            val buf=ByteArray(65536)
            fun copy(n:Int) {
                var left=n
                while(left>0) {
                    val count=input.read(buf,0,minOf(left,buf.size))
                    check(count>0); out.write(buf,0,count); left-=count
                }
            }
            copy(cd);out.write(block);copy(end-cd+16)
            DataInputStream(input).readInt()
            out.write(le(cd+block.size))
            input.copyTo(out)
        }
    }
}
