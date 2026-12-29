package com.example.autoreply

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class Rule(val chat: Long, val chatName: String, val users: Set<Long>, val userNames: String, val prefix: String, val template: String) {
    fun json() = JSONObject().put("chat", chat).put("chatName", chatName).put("users", JSONArray(users.toList())).put("userNames", userNames).put("prefix", prefix).put("template", template)
    companion object {
        fun from(j: JSONObject): Rule {
            val a = j.getJSONArray("users")
            return Rule(j.getLong("chat"), j.getString("chatName"), (0 until a.length()).map { a.getLong(it) }.toSet(), j.optString("userNames"), j.getString("prefix"), j.getString("template"))
        }
    }
}

class Store(context: Context) : SQLiteOpenHelper(context, "autoreply.db", null, 1) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) { prefs.edit().putBoolean("enabled", value).commit() }
    fun rules(): List<Rule> = runCatching {
        val a = JSONArray(prefs.getString("rules", "[]"))
        (0 until a.length()).map { Rule.from(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())
    fun saveRules(rules: List<Rule>) = prefs.edit().putString("rules", JSONArray(rules.map { it.json() }).toString()).commit()
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (ks.getKey("autoreply-key", null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("autoreply-key", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun seal(s: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(s.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }
    private fun open(s: String): String {
        val bytes = Base64.decode(s, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0,12)))
        return String(c.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }
    fun setCredentials(id: Int, hash: String): Boolean = prefs.edit().putString("credentials", seal("$id:$hash")).commit()
    fun credentials(): Pair<Int,String>? {
        val s = prefs.getString("credentials", null) ?: return null
        val parts = open(s).split(":", limit=2)
        return parts[0].toInt() to parts[1]
    }
    @Synchronized fun databaseKey(): String {
        prefs.getString("dbkey", null)?.let { return open(it) }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val value = Base64.encodeToString(bytes, Base64.NO_WRAP)
        check(prefs.edit().putString("dbkey", seal(value)).commit())
        return value
    }
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sent (chat INTEGER NOT NULL, message INTEGER NOT NULL, time INTEGER NOT NULL, status TEXT NOT NULL, PRIMARY KEY(chat,message))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion:Int, newVersion:Int) {}
    fun claim(chat:Long, message:Long): Boolean {
        val values = android.content.ContentValues().apply { put("chat",chat); put("message",message); put("time",System.currentTimeMillis()); put("status","Отправка начата") }
        return writableDatabase.insertWithOnConflict("sent", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }
    fun status(chat:Long, message:Long, status:String) {
        writableDatabase.execSQL("UPDATE sent SET status=? WHERE chat=? AND message=?", arrayOf(status,chat,message))
    }
    fun history(): List<String> = readableDatabase.rawQuery("SELECT time,status FROM sent ORDER BY time DESC LIMIT 50",null).use { c ->
        buildList { while(c.moveToNext()) add(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(c.getLong(0))) + " — " + c.getString(1)) }
    }
}

