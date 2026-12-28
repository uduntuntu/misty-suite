package net.hopiavuori.fineidprobe

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.Executors

object Native {
    init { System.loadLibrary("fineid_probe") }
    external fun probe(transport: UsbCcid, atr: ByteArray, index: Int, template:Int): ByteArray
}

class MainActivity : Activity() {
    private lateinit var manager: UsbManager
    private lateinit var status: TextView
    private lateinit var results: TextView
    private lateinit var read: Button
    private var pending: UsbDevice? = null
    private val worker = Executors.newSingleThreadExecutor()
    private val permissionAction = "net.hopiavuori.mistyapksign.USB_PERMISSION"
    private val permissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != permissionAction) return
            val device = pending ?: return
            pending = null
            if (manager.hasPermission(device)) inspect(device)
            else { status.text = "USB permission not granted"; read.isEnabled = true }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        manager = getSystemService(UsbManager::class.java)
        val filter = IntentFilter(permissionAction)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(permissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(permissionReceiver, filter)

        fun dp(n: Int) = (n * resources.displayMetrics.density + 0.5f).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(17, 23, 30))
            setPadding(dp(20),dp(20),dp(20),dp(12))
        }
        layout.setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION") v.setPadding(dp(20)+insets.systemWindowInsetLeft,dp(20)+insets.systemWindowInsetTop,dp(20)+insets.systemWindowInsetRight,dp(12)+insets.systemWindowInsetBottom)
            insets
        }
        val title = TextView(this).apply { text = "Misty APK Sign"; textSize = 25f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD) }
        layout.addView(title)
        layout.addView(TextView(this).apply { text="1.0.1  ·  Security test build  ·  Implemented by GPT-6"; textSize=13f })
        status = TextView(this).apply { text = "Connect a USB CCID reader with the card inserted."; textSize = 15f; setTextColor(0xffb5c5d5.toInt()); setPadding(0,dp(10),0,dp(10)) }
        layout.addView(status)
        read = Button(this).apply { text = "READ CERTIFICATES"; setOnClickListener { assessReader() } }
        layout.addView(read)
        reveal=Button(this).apply { text="Show details"; isEnabled=false; setOnClickListener {
            AlertDialog.Builder(this@MainActivity).setTitle("Choose a certificate")
                .setItems(cards.map{it.first}.toTypedArray()){_,i->revealDetails(cards[i])}.show()
        } }
        sign=Button(this).apply { text="Sign APK"; isEnabled=false; setOnClickListener { approvePicker() } }
        layout.addView(reveal)
        layout.addView(sign)
        results = TextView(this).apply {
            text = "Read certificates first. Details stay hidden until fingerprint approval. Choose an unsigned APK to sign."; textSize = 14f
            setTextColor(0xffe6edf3.toInt()); isSaveEnabled=false; setPadding(0,dp(12),0,dp(12))
        }
        val scroll = ScrollView(this).apply { addView(results); isFillViewport = true }
        layout.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        setContentView(layout)
        layout.requestApplyInsets()
    }

    private fun label(device: UsbDevice): String = "${device.productName ?: "USB CCID reader"} (%04X:%04X)".format(device.vendorId,device.productId)
    private fun assessReader() {
        ++epoch
        cards=emptyList(); publicText=""; auth=null; selected=null; hideDetails(); controls(true)
        status.text="Checking hardware attestation…"
        worker.execute {
            val verdict=runCatching {Device.assess(this)}.getOrDefault(Verdict.UNKNOWN)
            runOnUiThread {
                if(isDestroyed || isFinishing) return@runOnUiThread
                controls(false)
                when(verdict) {
                    Verdict.COMPROMISED -> status.text="Compromised device"
                    Verdict.UNKNOWN -> status.text="Device integrity could not be verified"
                    else -> {
                        status.text=if(verdict==Verdict.GRAPHENE)"GrapheneOS · locked" else "Verified boot · locked"
                        chooseReader()
                    }
                }
            }
        }
    }
    private fun chooseReader() {
        val readers = manager.deviceList.values.filter { UsbCcid.isReader(it) }
        when (readers.size) {
            0 -> { status.text = "No USB CCID reader detected"; results.text = "Android USB Host did not expose a class 0B interface. Reconnect the reader in your current Android user profile." }
            1 -> request(readers.first())
            else -> AlertDialog.Builder(this).setTitle("Select smart card reader").setItems(readers.map(::label).toTypedArray()) { _, i -> request(readers[i]) }.show()
        }
    }

    private fun request(device: UsbDevice) {
        read.isEnabled = false
        if (manager.hasPermission(device)) inspect(device)
        else {
            pending = device
            status.text = "Waiting for USB permission…"
            val intent = Intent(permissionAction).setPackage(packageName)
            // We check UsbManager.hasPermission rather than trusting result extras.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            try { manager.requestPermission(device, PendingIntent.getBroadcast(this, 0, intent, flags)) }
            catch (e: Exception) { pending = null; read.isEnabled = true; status.text = "USB permission request failed: ${e.message}" }
        }
    }

    private fun inspect(device: UsbDevice) {
        read.isEnabled = false
        status.text = "Reading ${label(device)}…"
        results.text = "Opening reader…"
        worker.execute {
            val summary=StringBuilder()
            val readCards=mutableListOf<Pair<String,X509Certificate>>()
            var candidate:X509Certificate?=null
            var found = 0
            try {
                UsbCcid.open(manager, device).use { ccid ->
                    val atr = ccid.powerOn()
                    summary.appendLine("Reader: ${label(device)}")
                    summary.appendLine("ATR: ${hex(atr)}\n")
                    for ((i, title) in listOf("Authentication / encryption", "Qualified signature").withIndex()) {
                        try {
                            val der = Native.probe(ccid, atr, i, 0)
                            val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
                            readCards.add(title to cert); found++
                            val ec=cert.publicKey as? ECPublicKey
                            summary.appendLine(title.uppercase())
                            summary.appendLine("File: ${if(i==0) "4331" else "5016/4332"}")
                            summary.appendLine()
                            if(i==0 && ec?.params?.curve?.field?.fieldSize==384 && cert.keyUsage?.getOrNull(0)==true) {
                                try {
                                    val report=ccid.pinStatus()
                                    summary.insert(0,"$report\nNo PIN sent.\n\n")
                                    candidate=cert
                                } catch(e:Exception) {
                                    val reason=if(e is IllegalStateException)e.message else e.javaClass.simpleName
                                    summary.insert(0,"PIN1 status unavailable · $reason\nNo PIN sent. Signing disabled.\n\n")
                                }
                            }
                        } catch (e: Exception) { summary.appendLine("$title · unavailable") }
                    }
                }
            } catch (e: Exception) { summary.appendLine("Probe failed") }
            catch (e: LinkageError) { summary.appendLine("Native library unavailable") }
            runOnUiThread {
                if (!isDestroyed) {
                    status.text = "Read $found of 2 end-entity certificates"
                    cards=readCards; selected=device
                    auth=candidate
                    publicText=summary.toString()+if(found==0)"No certificates. Check the card and reader." else "\nPersonal details hidden.\nSigning uses the authentication key only."
                    hideDetails()
                    controls(false)
                }
            }
        }
    }

    private val gate by lazy { Gate(this) }
    private lateinit var reveal:Button
    private lateinit var sign:Button
    private var selected:UsbDevice?=null
    private var auth:X509Certificate?=null
    private var cards=listOf<Pair<String,X509Certificate>>()
    private var publicText=""
    @Volatile private var epoch=0
    private var showing=false
    private var details:AlertDialog?=null
    private var revealing=false
    private fun controls(lock:Boolean) {
        read.isEnabled=!lock
        reveal.isEnabled=!lock && cards.isNotEmpty()
        sign.isEnabled=!lock && auth!=null
    }
    private fun hideDetails() {
        if(showing) status.text="Details hidden"
        showing=false
        details?.dismiss(); details=null
        reveal.text="Show details"
        results.text=publicText
    }
    private fun showPrivate(item:Pair<String,X509Certificate>) {
        val (role,cert)=item
        val body=android.widget.FrameLayout(this).apply {setPadding(32,16,32,16)}
        val info=TextView(this).apply {textSize=15f; isSaveEnabled=false; setTextColor(Color.WHITE)}
        body.addView(info)
        val text=android.text.SpannableString("Full DER · contains personal identifiers\n\n"+describe(cert)+"\nSerial: "+cert.serialNumber.toString(16))
        try {
            val side=minOf((resources.displayMetrics.widthPixels*.31).toInt(),(138*resources.displayMetrics.density).toInt())
            val m=CertQr.matrix(cert.encoded,side)
            val bitmap=android.graphics.Bitmap.createBitmap(IntArray(m.width*m.height){if(m[it%m.width,it/m.width])Color.BLACK else Color.WHITE},m.width,m.height,android.graphics.Bitmap.Config.ARGB_8888)
            val span=object:android.text.style.LeadingMarginSpan.Standard(side+20,0),android.text.style.LeadingMarginSpan.LeadingMarginSpan2 {
                override fun getLeadingMarginLineCount()=side/info.lineHeight+2
            }
            text.setSpan(span,0,text.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val image=android.widget.ImageView(this).apply {
                setImageBitmap(bitmap); drawable.isFilterBitmap=false
                contentDescription="Full certificate QR. Tap to enlarge."
                setOnClickListener {
                    val large=layoutParams.width==side
                    layoutParams=android.widget.FrameLayout.LayoutParams(if(large)body.width-64 else side,if(large)body.width-64 else side)
                    info.visibility=if(large)View.GONE else View.VISIBLE
                }
            }
            body.addView(image,android.widget.FrameLayout.LayoutParams(side,side))
        } catch(e:Exception) { status.text="QR unavailable" }
        info.text=text
        val d=AlertDialog.Builder(this).setTitle(role)
            .setView(ScrollView(this).apply{addView(body)}).setPositiveButton("Hide",null).create()
        details=d
        d.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        d.setOnDismissListener { if(details===d) hideDetails() }
        d.show()
    }
    private fun revealDetails(item:Pair<String,X509Certificate>) {
        if(showing) { hideDetails(); return }
        ++epoch; val ticket=epoch
        controls(true)
        status.text="Authorising reveal…"
        revealing=true
        try {
            val nonce=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            gate.approve("Show details for 30 seconds", "reveal".toByteArray()+nonce+MessageDigest.getInstance("SHA-256").digest(item.second.encoded),gate.prepare()) { ok ->
                if(ticket==epoch) {
                    revealing=false
                    if(ok) {
                        status.text="Details visible for 30 seconds"
                        showing=true
                        showPrivate(item)
                        reveal.text="Hide details"
                        results.postDelayed({if(ticket==epoch)hideDetails()},30000)
                    } else status.text="Details hidden"
                    controls(false)
                }
            }
        } catch(e:Exception) { revealing=false; status.text="Fingerprint unavailable"; controls(false) }
    }

    private var activeApk:Apk?=null
    private var signed:ByteArray?=null
    private var review:AlertDialog?=null
    private fun reset(message:String) {
        activeApk?.file?.delete()
        activeApk=null; signed=null; controls(false); status.text=message
    }
    private fun approvePicker() {
        val ticket=++epoch
        controls(true)
        hideDetails()
        try {
            val nonce=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
            gate.approve("Choose an APK","picker".toByteArray()+nonce,gate.prepare()) { ok ->
                if(ok && ticket==epoch) pick() else reset("Selection cancelled")
            }
        } catch(e:Exception) {reset("Fingerprint unavailable")}
    }

    private var exportData:ByteArray?=null
    private fun receipt(hashes:List<String>,cert:X509Certificate,fileName:String) {
        val box=LinearLayout(this).apply {orientation=LinearLayout.VERTICAL; setPadding(32,12,32,12)}
        val labels=listOf("APK SHA-256","APK SHA3-384","Certificate SHA-256")
        val values=hashes+MessageDigest.getInstance("SHA-256").digest(cert.encoded).hexString()
        results.text=labels.zip(values).joinToString("\n\n"){it.first+"\n"+it.second}
        values.forEachIndexed { i,value ->
            val label=labels[i]
            box.addView(TextView(this).apply { text=label+"\n"+value; isSaveEnabled=false; typeface=Typeface.MONOSPACE })
            val row=LinearLayout(this)
            row.addView(Button(this).apply {text="Copy";setOnClickListener {
                getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(label,value))
            }})
            if(i<2)row.addView(Button(this).apply {text="Export";setOnClickListener {
                val suffix=if(i==0)".sha256" else ".sha3-384"
                exportData=("$value  $fileName\n").toByteArray()
                try {startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,fileName+suffix),103)}
                catch(e:Exception){exportData=null;status.text="Export unavailable"}
            }})
            box.addView(row)
        }
        AlertDialog.Builder(this).setTitle("Signed APK · saved bytes checked")
            .setView(ScrollView(this).apply {addView(box)}).setPositiveButton("Done",null).show()
    }

    private fun pick() {
        hideDetails()
        controls(true)
        
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),101)
        } catch(e:Exception) {  reset("File picker unavailable") }
    }
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==103) {
            val bytes=exportData ?: return
            exportData=null
            val outUri=data?.data ?: return
            if(resultCode!=RESULT_OK)return
            worker.execute {
                val ok=runCatching {requireNotNull(contentResolver.openOutputStream(outUri,"wt")).use {it.write(bytes)}}.isSuccess
                runOnUiThread {status.text=if(ok)"Checksum exported" else "Export failed"}
            }
            return
        }
        if(requestCode!=101 && requestCode!=102) return
        
        val uri=data?.data
        if(resultCode!=RESULT_OK || uri==null) {reset("Cancelled");return}
        if(requestCode==102) {
            val a=activeApk ?: return reset("Session expired")
            val sig=signed ?: return reset("Session expired")
            worker.execute {
                try {
                    val expected=requireNotNull(contentResolver.openOutputStream(uri,"wt")).use {
                        val sums=Checksums(it)
                        a.write(sig,sums)
                        sums.finish()
                    }
                    val actual=Checksums(object:java.io.OutputStream(){
                        override fun write(b:Int) {}
                        override fun write(b:ByteArray,off:Int,len:Int) {}
                    })
                    requireNotNull(contentResolver.openInputStream(uri)).use {it.copyTo(actual,65536)}
                    check(actual.finish()==expected)
                    val name=runCatching {contentResolver.query(uri,arrayOf("_display_name"),null,null,null)?.use {
                        if(it.moveToFirst())it.getString(0) else null
                    }}.getOrNull()?.takeIf {it.length in 1..200 && it.none { c-> c.isISOControl() || c in "/\\" }} ?: "signed.apk"
                    runOnUiThread {
                        reset("Card signature verified · saved bytes match")
                        if(!isDestroyed && !isFinishing)receipt(expected,a.cert,name)
                    }
                } catch(e:Exception) {runOnUiThread {reset("Save or readback failed · verify output independently")}}
            }
            return
        }
        val cert=auth ?: return reset("Read certificates again")
        ++epoch; val ticket=epoch
        status.text="Checking unsigned APK…"
        worker.execute {
            var temp:java.io.File?=null
            try {
                val name=contentResolver.query(uri,arrayOf("_display_name"),null,null,null)?.use {
                    if(it.moveToFirst())it.getString(0) else null
                } ?: "Selected APK"
                val f=java.io.File.createTempFile("unsigned-", ".apk",cacheDir)
                temp=f
                requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                    f.outputStream().use { out ->
                        val buf=ByteArray(65536)
                        var total=0L
                        while(true) {
                            val n=input.read(buf)
                            if(n<0)break
                            total+=n
                            check(total<Int.MAX_VALUE) { "ZIP32 size limit exceeded" }
                            out.write(buf,0,n)
                        }
                    }
                }
                val a=Apk(f,cert)
                runOnUiThread {
                    if(ticket!=epoch) { f.delete(); reset("Cancelled"); return@runOnUiThread }
                    activeApk=a
                    status.text="Authenticate to review APK"
                    try {
                        val nonce=ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
                        gate.approve("Review APK for signing", "apk-review".toByteArray()+nonce+a.hash+a.data,gate.prepare()) { ok ->
                            if(ok && ticket==epoch) reviewApk(a,name,ticket)
                            else reset("Fingerprint cancelled or unavailable · no PIN sent")
                        }
                    } catch(e:Exception) { reset("Fingerprint unavailable · no PIN sent") }
                }
            } catch(e:Exception) {
                temp?.delete()
                runOnUiThread {reset(if(e is IllegalStateException)e.message ?: "Invalid APK" else "Cannot read unsigned APK · ${e.javaClass.simpleName}")}
            }
        }
    }
    private fun reviewApk(a:Apk,name:String,ticket:Int) {
        status.text="Fingerprint accepted · review before signing"
        val d=AlertDialog.Builder(this).setTitle("Review APK")
            .setMessage("$name\n${a.file.length()} bytes\nSHA-256\n${hex(a.hash)}\n\nAPK v2 · P-384 · authentication key\n${a.cert.subjectX500Principal.name}\n\nThe full certificate, including SATU, will be public in the APK. Only sign code you trust.")
            .setNegativeButton("Cancel"){_,_->reset("Cancelled")}
            .setOnCancelListener {reset("Cancelled")}
            .setPositiveButton("Continue to PIN1"){_,_->if(ticket==epoch)commit(a,ticket) else reset("Expired")}.create()
        d.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        review=d
        d.show()
        d.getButton(-1).filterTouchesWhenObscured=true
    }
    private fun commit(a:Apk,ticket:Int) {
        val device=selected ?: return reset("Reader missing")
        val cert=a.cert
        if(!manager.hasPermission(device))return reset("Read the card again")
        gate.pin(label(device)) { pin ->
            if(pin==null || ticket!=epoch) { pin?.fill(0); reset("Cancelled") }
            else {
                status.text="Checking card and PIN1…"
                worker.execute {
                    var stage="Reader"
                    try {
                        val sig=UsbCcid.open(manager,device).use { ccid ->
                            val atr=ccid.powerOn()
                            check(Native.probe(ccid,atr,0,0).contentEquals(cert.encoded)) { "Card changed" }
                            cert.checkValidity()
                            stage="Select signing key"
                            val mse=Native.probe(ccid,atr,0,1)
                            check(mse.contentEquals(byteArrayOf(-112,0))) { "SW=${hex(mse)}. No PIN sent." }
                            ccid.authenticate(pin, { ticket==epoch }) { step -> stage=step }
                            stage="PIN1 accepted · signing"
                            ccid.signChallenge(a.data) { ticket==epoch }
                        }
                        check(java.security.Signature.getInstance("SHA512withECDSA").run {
                            initVerify(cert.publicKey);update(a.data);verify(sig)
                        }) { "Invalid card signature" }
                        runOnUiThread {
                            if(ticket!=epoch)reset("Signing session ended")
                            else {
                                signed=sig
                                status.text="Signature verified · choose output"
                                
                                try {
                                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/vnd.android.package-archive").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"signed.apk"),102)
                                } catch(e:Exception) {reset("Save picker unavailable")}
                            }
                        }
                    } catch(e:Exception) {
                        val message="$stage · "+(if(e is IllegalStateException)e.message else e.javaClass.simpleName)
                        runOnUiThread { reset(message) }
                    } finally { pin.fill(0) }
                }
            }
        }
    }
    override fun onPause() {
        ++epoch
        if(review?.isShowing==true)review?.cancel()
        gate.cancel()
        if(showing) hideDetails()
        if(revealing) { revealing=false; status.text="Details hidden"; controls(false) }
        super.onPause()
    }
    private fun describe(cert: X509Certificate): String {
        val names = listOf("Digital Signature", "Non Repudiation / Content Commitment", "Key Encipherment", "Data Encipherment", "Key Agreement", "Certificate Sign", "CRL Sign", "Encipher Only", "Decipher Only")
        val usages = cert.keyUsage?.let { bits -> bits.indices.filter { bits[it] }.joinToString(", ") { i -> names.getOrElse(i) { "Bit $i" } } } ?: "Not present"
        val key = cert.publicKey
        val bits = when (key) { is ECPublicKey -> key.params.curve.field.fieldSize; is RSAPublicKey -> key.modulus.bitLength(); else -> null }
        return buildString {
            appendLine("Subject: ${cert.subjectX500Principal.name}")
            appendLine("Issuer: ${cert.issuerX500Principal.name}")
            appendLine("Valid from: ${cert.notBefore}")
            appendLine("Valid to: ${cert.notAfter}")
            appendLine("Public key: ${key.algorithm}${bits?.let { " ($it bits)" } ?: ""}")
            appendLine("Certificate signature: ${cert.sigAlgName}")
            appendLine("Key Usage${if (cert.criticalExtensionOIDs?.contains("2.5.29.15") == true) " (critical)" else ""}: $usages")
            appendLine("Extended Key Usage: ${cert.extendedKeyUsage?.joinToString(", ") ?: "Not present"}")
            appendLine("SHA-256: ${hex(MessageDigest.getInstance("SHA-256").digest(cert.encoded))}")
        }.trimEnd()
    }
    private fun hex(bytes: ByteArray): String = bytes.joinToString(":") { "%02X".format(it.toInt() and 0xff) }
    override fun onDestroy() { unregisterReceiver(permissionReceiver); worker.shutdown(); super.onDestroy() }
}
