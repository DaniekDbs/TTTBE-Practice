package ph.tttbe.app

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

class AlarmKeys(private val app:PracticeApp) {
    private val db get()=app.db
    private fun encode(bytes:ByteArray)=Base64.encodeToString(bytes,Base64.NO_WRAP)
    private fun derive(input:CharArray,salt:ByteArray):ByteArray {val spec=PBEKeySpec(input,salt,160000,256);return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally {spec.clearPassword()} }
    private fun slot(name:String)=db.rows("SELECT salt,digest FROM alarmCredential WHERE slot=?",name).singleOrNull()
    private fun pinKey():SecretKey {val alias="tttbe.local.override.1";val store=KeyStore.getInstance("AndroidKeyStore").apply {load(null)};return (store.getKey(alias,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").run {init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).build());generateKey()} }
    private fun digest(method:String,input:CharArray,salt:ByteArray):ByteArray {val bytes=ByteArray(input.size){input[it].code.toByte()};return try {if(method=="K1")Mac.getInstance("HmacSHA256").run {init(pinKey());update(salt);doFinal(bytes)} else MessageDigest.getInstance("SHA-256").run {update(salt);digest(bytes)}}finally {bytes.fill(0)}}
    private fun matches(input:CharArray,row:List<String>?):Boolean {if(row==null)return false;val salt=Base64.decode(row[0],0);val method=row[1].substringBefore(':',"");val expected=Base64.decode(row[1].substringAfter(':'),0);val actual=if(method in listOf("K1","R1"))digest(method,input,salt) else derive(input,salt);return MessageDigest.isEqual(actual,expected)}
    fun available()=slot("pin")!=null
    fun needsReplacement()=slot("reset")!=null
    fun verify(input:CharArray)=matches(input,slot("pin"))
    fun createKey():String {val bytes=ByteArray(16).also(SecureRandom()::nextBytes);return bytes.joinToString("") {"%02X".format(it)}.chunked(4).joinToString("-")}
    private fun store(name:String,value:CharArray) {val salt=ByteArray(16).also(SecureRandom()::nextBytes);val method=if(name=="pin")"K1" else "R1";db.exec("INSERT OR REPLACE INTO alarmCredential VALUES(?,?,?)",name,encode(salt),"$method:${encode(digest(method,value,salt))}")}
    fun enroll(old:CharArray,pin:CharArray,recovery:String) {try {require(pin.size==6 && pin.all {it in '0'..'9'}) {"Use exactly six digits."};db.transaction {
        if(!needsReplacement()) { val legacy=app.prefs.getString("pinSalt",null)?.let {listOf(it,app.prefs.getString("pinHash","")!!)};val existing=slot("pin") ?: legacy;if(existing!=null) require(matches(old,existing)) {"Current code did not match."} }
        store("pin",pin);store("key",recovery.replace("-","").uppercase().toCharArray());db.exec("DELETE FROM alarmCredential WHERE slot='reset'")
    };app.prefs.edit().remove("pinHash").remove("pinSalt").commit()} finally {old.fill('\u0000');pin.fill('\u0000')} }
    fun unlock(input:CharArray,recover:Boolean):Boolean=try { db.transaction { val pending=app.occurrences.pending(); val ok=if(recover) {val key=String(input).replace("-","").trim().uppercase();key.matches(Regex("[A-F0-9]{32}")) && matches(key.toCharArray(),slot("key"))} else input.size==6 && input.all {it in '0'..'9'} && verify(input)
        if(ok) {pending?.let {app.occurrences.dismiss(it.day)}; if(recover) {db.exec("DELETE FROM alarmCredential");db.exec("INSERT INTO alarmCredential VALUES('reset','','')");app.occurrences.cancelFuture();app.prefs.edit().putBoolean("armedAudio",false).commit()} };ok }
    } finally {input.fill('\u0000')}
}
