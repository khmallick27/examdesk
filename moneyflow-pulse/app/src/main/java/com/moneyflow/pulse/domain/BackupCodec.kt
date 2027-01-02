package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.Goal
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.Txn
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class Snapshot(
    val accounts: List<Account>, val categories: List<Category>, val txns: List<Txn>,
    val budgets: List<Budget>, val goals: List<Goal>, val recurring: List<Recurring>,
)

class BackupPasswordException(msg: String) : Exception(msg)

/** Full JSON backup, optionally encrypted with AES-256-GCM using a key derived from a user password (PBKDF2). */
object BackupCodec {
    const val VERSION = 1

    fun encode(s: Snapshot, exportedAt: Long): String = JSONObject().apply {
        put("app", "MoneyFlow Pulse"); put("version", VERSION); put("exportedAt", exportedAt)
        put("accounts", JSONArray(s.accounts.map { JSONObject().put("id", it.id).put("name", it.name).put("type", it.type).put("openingBalance", it.openingBalance).put("colorIndex", it.colorIndex).put("archived", it.archived) }))
        put("categories", JSONArray(s.categories.map { JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind).put("emoji", it.emoji).put("colorIndex", it.colorIndex).put("parentId", it.parentId ?: JSONObject.NULL) }))
        put("transactions", JSONArray(s.txns.map {
            JSONObject().put("id", it.id).put("amount", it.amount).put("timestamp", it.timestamp).put("type", it.type)
                .put("categoryId", it.categoryId ?: JSONObject.NULL).put("accountId", it.accountId).put("toAccountId", it.toAccountId ?: JSONObject.NULL)
                .put("merchant", it.merchant).put("paymentMethod", it.paymentMethod).put("note", it.note).put("source", it.source)
                .put("sourceApp", it.sourceApp).put("referenceId", it.referenceId).put("recurringId", it.recurringId ?: JSONObject.NULL)
        }))
        put("budgets", JSONArray(s.budgets.map {
            JSONObject().put("id", it.id).put("name", it.name).put("categoryId", it.categoryId ?: JSONObject.NULL).put("amount", it.amount).put("period", it.period)
                .put("customStart", it.customStart ?: JSONObject.NULL).put("customEnd", it.customEnd ?: JSONObject.NULL).put("alertsEnabled", it.alertsEnabled)
        }))
        put("goals", JSONArray(s.goals.map {
            JSONObject().put("id", it.id).put("name", it.name).put("emoji", it.emoji).put("target", it.target).put("saved", it.saved)
                .put("deadline", it.deadline ?: JSONObject.NULL).put("reminder", it.reminder).put("colorIndex", it.colorIndex)
        }))
        put("recurring", JSONArray(s.recurring.map {
            JSONObject().put("id", it.id).put("title", it.title).put("type", it.type).put("amount", it.amount).put("categoryId", it.categoryId ?: JSONObject.NULL)
                .put("accountId", it.accountId).put("merchant", it.merchant).put("paymentMethod", it.paymentMethod).put("frequency", it.frequency)
                .put("nextDue", it.nextDue).put("autoPost", it.autoPost).put("remindDaysBefore", it.remindDaysBefore).put("active", it.active).put("anchorDay", it.anchorDay)
        }))
    }.toString(2)

    private fun JSONObject.optLongOrNull(k: String): Long? = if (isNull(k) || !has(k)) null else getLong(k)
    private fun JSONObject.arr(k: String): List<JSONObject> = optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()

    fun decode(json: String): Snapshot {
        val o = JSONObject(json)
        require(o.optString("app") == "MoneyFlow Pulse") { "Not a MoneyFlow Pulse backup" }
        return Snapshot(
            accounts = o.arr("accounts").map { Account(it.getLong("id"), it.getString("name"), it.getString("type"), it.optLong("openingBalance"), it.optInt("colorIndex"), it.optBoolean("archived")) },
            categories = o.arr("categories").map { Category(it.getLong("id"), it.getString("name"), it.getString("kind"), it.optString("emoji", "📦"), it.optInt("colorIndex"), it.optLongOrNull("parentId")) },
            txns = o.arr("transactions").map {
                Txn(it.getLong("id"), it.getLong("amount"), it.getLong("timestamp"), it.getString("type"), it.optLongOrNull("categoryId"), it.getLong("accountId"),
                    it.optLongOrNull("toAccountId"), it.optString("merchant"), it.optString("paymentMethod", "Other"), it.optString("note"), it.optString("source", "IMPORT"),
                    it.optString("sourceApp"), it.optString("referenceId"), it.optLongOrNull("recurringId"))
            },
            budgets = o.arr("budgets").map { Budget(it.getLong("id"), it.getString("name"), it.optLongOrNull("categoryId"), it.getLong("amount"), it.optString("period", "MONTHLY"), it.optLongOrNull("customStart"), it.optLongOrNull("customEnd"), it.optBoolean("alertsEnabled", true)) },
            goals = o.arr("goals").map { Goal(it.getLong("id"), it.getString("name"), it.optString("emoji", "🎯"), it.getLong("target"), it.optLong("saved"), it.optLongOrNull("deadline"), it.optBoolean("reminder"), it.optInt("colorIndex")) },
            recurring = o.arr("recurring").map {
                Recurring(it.getLong("id"), it.getString("title"), it.getString("type"), it.getLong("amount"), it.optLongOrNull("categoryId"), it.getLong("accountId"),
                    it.optString("merchant"), it.optString("paymentMethod", "UPI"), it.optString("frequency", "MONTHLY"), it.getLong("nextDue"), it.optBoolean("autoPost"),
                    it.optInt("remindDaysBefore", 1), it.optBoolean("active", true), anchorDay = it.optInt("anchorDay"))
            },
        )
    }

    // ---- optional encryption ----
    private const val ITER = 120_000

    fun encrypt(plain: String, password: String): String {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes); val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv)) }
        val b64 = Base64.getEncoder()
        return JSONObject().put("app", "MoneyFlow Pulse").put("encrypted", true).put("kdf", "PBKDF2WithHmacSHA256/$ITER")
            .put("salt", b64.encodeToString(salt)).put("iv", b64.encodeToString(iv))
            .put("data", b64.encodeToString(c.doFinal(plain.toByteArray(Charsets.UTF_8)))).toString()
    }

    fun isEncrypted(text: String) = runCatching { JSONObject(text).optBoolean("encrypted") }.getOrDefault(false)

    fun decrypt(text: String, password: String): String {
        val o = JSONObject(text); val d = Base64.getDecoder()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(password, d.decode(o.getString("salt"))), GCMParameterSpec(128, d.decode(o.getString("iv")))) }
        return try { String(c.doFinal(d.decode(o.getString("data"))), Charsets.UTF_8) } catch (e: javax.crypto.AEADBadTagException) { throw BackupPasswordException("Wrong password") }
    }

    private fun key(password: String, salt: ByteArray) = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ITER, 256)).encoded, "AES",
    )
}
