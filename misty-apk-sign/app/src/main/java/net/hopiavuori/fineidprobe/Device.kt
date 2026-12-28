package net.hopiavuori.fineidprobe

import android.content.Context
import android.security.keystore.*
import java.security.*
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec

object Device {
    @Synchronized fun assess(ctx:Context):Verdict {
        val alias="misty-read-probe"
        val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)}
        val nonce=ByteArray(32).also {SecureRandom().nextBytes(it)}
        try {
            val spec=KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256).setAttestationChallenge(nonce).build()
            val pair=KeyPairGenerator.getInstance("EC","AndroidKeyStore").apply {initialize(spec)}.generateKeyPair()
            val chain=store.getCertificateChain(alias).map {it as X509Certificate}
            require(chain.first().publicKey.encoded.contentEquals(pair.public.encoded))
            val roots=ctx.assets.open("roots.pem").use {
                CertificateFactory.getInstance("X.509").generateCertificates(it).map {c->c as X509Certificate}
            }
            fun lines(file:String)=ctx.assets.open(file).bufferedReader().use {it.readLines().toSet()}
            return Integrity.verify(chain,roots,lines("blocked.txt"),lines("graphene.txt"),nonce)
        } finally {store.deleteEntry(alias)}
    }
}
