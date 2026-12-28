package net.hopiavuori.fineidprobe

import org.bouncycastle.asn1.*
import java.security.cert.*
import java.security.SecureRandom

enum class Verdict { VERIFIED, GRAPHENE, COMPROMISED, UNKNOWN }

// Validate the chain before interpreting any Android attestation records.
object Integrity {
    private const val OID="1.3.6.1.4.1.11129.2.1.17"
    fun verify(chain:List<X509Certificate>, roots:List<X509Certificate>, blocked:Set<String>,
               keys:Set<String>, challenge:ByteArray):Verdict {
        require(chain.size in 2..10 && challenge.size==32)
        val root=roots.single { it.publicKey.encoded.contentEquals(chain.last().publicKey.encoded) }
        root.checkValidity()
        for(cert in chain) {
            cert.checkValidity()
            require(cert.serialNumber.toString(16) !in blocked)
        }
        val path=CertificateFactory.getInstance("X.509").generateCertPath(chain.dropLast(1))
        val params=PKIXParameters(setOf(TrustAnchor(root,null))).apply {isRevocationEnabled=false}
        CertPathValidator.getInstance("PKIX").validate(path,params)
        // Reject multiple records, including appended leaf assertions.
        require(chain.drop(1).none { it.getExtensionValue(OID)!=null })
        return parse(requireNotNull(chain.first().getExtensionValue(OID)),keys,challenge)
    }
    fun parse(extension:ByteArray,keys:Set<String>,challenge:ByteArray):Verdict {
        val record=ASN1Sequence.getInstance(ASN1OctetString.getInstance(extension).octets)
        require(record.size()==8)
        for(i in listOf(1,3)) require(ASN1Enumerated.getInstance(record.getObjectAt(i)).intValueExact() in 1..2)
        require(ASN1OctetString.getInstance(record.getObjectAt(4)).octets.contentEquals(challenge))
        val hw=ASN1Sequence.getInstance(record.getObjectAt(7))
        val tag=hw.map { ASN1TaggedObject.getInstance(it) }.single { it.hasContextTag(704) }
        val boot=ASN1Sequence.getInstance(tag,true)
        val key=ASN1OctetString.getInstance(boot.getObjectAt(0)).octets
        val locked=ASN1Boolean.getInstance(boot.getObjectAt(1)).isTrue
        val state=ASN1Enumerated.getInstance(boot.getObjectAt(2)).intValueExact()
        if(!locked || state in 2..3)return Verdict.COMPROMISED
        require(key.size==32 && key.any {it.toInt()!=0})
        return when {
            state==0 -> Verdict.VERIFIED
            state==1 && key.hexString() in keys -> Verdict.GRAPHENE
            else -> Verdict.UNKNOWN
        }
    }
}
