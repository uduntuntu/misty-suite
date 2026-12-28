@file:Suppress("DEPRECATION")
package net.hopiavuori.fineidprobe

import android.app.Activity
import android.app.AlertDialog
import android.hardware.fingerprint.FingerprintManager
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.view.WindowManager
import android.widget.*
import java.security.*
import java.security.spec.ECGenParameterSpec

// Use fingerprint-specific API deliberately. A generic strong biometric can be face.
class Gate(private val host:Activity) {
    private var dialog: AlertDialog?=null
    fun cancel() { dialog?.dismiss() }
    private fun show(d:AlertDialog) {
        dialog=d
        d.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        d.show()
    }
    private fun sensor():FingerprintManager {
        val fm=host.getSystemService(FingerprintManager::class.java)
        check(fm!=null && fm.isHardwareDetected && fm.hasEnrolledFingerprints()) { "An enrolled Android fingerprint is required." }
        return fm
    }
    private val alias="FineID-per-action-v1"
    fun prepare():Signature {
        sensor()
        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if(!store.containsAlias(alias)) {
            KeyPairGenerator.getInstance("EC","AndroidKeyStore").apply {
                initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256).setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true).build())
                generateKeyPair()
            }
        }
        try {
            return Signature.getInstance("SHA256withECDSA").apply { initSign(store.getKey(alias,null) as PrivateKey) }
        } catch(e:android.security.keystore.KeyPermanentlyInvalidatedException) {
            store.deleteEntry(alias)
            error("Fingerprint settings changed. Start again.")
        }
    }
    fun approve(title:String, data:ByteArray, operation:Signature, done:(Boolean)->Unit) {
        val signal=CancellationSignal()
        val d=AlertDialog.Builder(host).setTitle(title).setMessage("Touch the fingerprint sensor. Approval expires in 30 seconds.")
            .setNegativeButton("Cancel",null).create()
        var finished=false
        fun finish(ok:Boolean) {
            if(finished) return
            finished=true
            signal.cancel()
            if(dialog===d) dialog=null
            d.dismiss()
            done(ok)
        }
        d.setOnDismissListener { finish(false) }
        show(d)
        host.window.decorView.postDelayed({finish(false)},30000)
        try {
            sensor().authenticate(FingerprintManager.CryptoObject(operation),signal,0,object:FingerprintManager.AuthenticationCallback(){
                override fun onAuthenticationError(code:Int,msg:CharSequence){ finish(false) }
                override fun onAuthenticationFailed(){ d.setMessage("Fingerprint did not match. Try again or cancel.") }
                override fun onAuthenticationHelp(code:Int,msg:CharSequence){ d.setMessage(msg) }
                override fun onAuthenticationSucceeded(result:FingerprintManager.AuthenticationResult){
                    if(finished || !d.isShowing || host.isFinishing || host.isDestroyed) return
                    finish(runCatching {
                        val sig=requireNotNull(result.cryptoObject?.signature)
                        sig.update(data)
                        val proof=sig.sign()
                        val store=KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                        Signature.getInstance("SHA256withECDSA").run {
                            initVerify(store.getCertificate(alias).publicKey); update(data); verify(proof)
                        }
                    }.getOrDefault(false))
                }
            },null)
        } catch(e:Exception){ finish(false) }
    }
    fun pin(reader:String,submit:(ByteArray?)->Unit) {
        val digits=ByteArray(12)
        var count=0
        var sent=false
        val box=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL }
        val display=TextView(host).apply { textSize=20f; gravity=17 }
        box.addView(display)
        val d=AlertDialog.Builder(host).setTitle("Sign APK with PIN1")
            .setView(ScrollView(host).apply{addView(box)})
            .setNegativeButton("Cancel",null).setPositiveButton("Authorise signing",null).create()
        box.addView(TextView(host).apply { text="  $reader\n  Use a trusted reader. A wrong PIN costs an attempt.\n  PIN1 commits the reviewed APK signature." })
        for(row in listOf("123","456","789","C0⌫")) {
            val line=LinearLayout(host)
            for(c in row) line.addView(Button(host).apply {
                text=c.toString(); filterTouchesWhenObscured=true
                setOnClickListener {
                    when(c) {
                        'C' -> { digits.fill(0); count=0 }
                        '⌫' -> if(count>0) { count--; digits[count]=0 }
                        else -> if(count<12) { digits[count]=c.code.toByte(); count++ }
                    }
                    display.text="•".repeat(count)
                    d.getButton(-1).isEnabled=count>=4
                }
            },LinearLayout.LayoutParams(0,-2,1f))
            box.addView(line)
        }
        d.setOnDismissListener { digits.fill(0); if(dialog===d) dialog=null; if(!sent)submit(null) }
        show(d)
        d.getButton(-1).apply {
            isEnabled=false; filterTouchesWhenObscured=true
            setOnClickListener {
                if(!sent && count>=4) {
                    sent=true
                    val pin=digits.copyOf(count)
                    digits.fill(0); d.dismiss(); submit(pin)
                }
            }
        }
    }
}
