package com.bazar.app.license

import android.content.Context
import android.provider.Settings
import com.bazar.app.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** سجل الأكواد المولَّدة (يُحفظ على جهاز المالك فقط). */
data class ArchiveEntry(
    val ts: Long,
    val deviceCode: String,
    val type: LicenseType,
    val days: Int,
    val issueDay: Int,
    val customer: String,
    val code: String
)

/** إدارة الترخيص والحساب المحلي وحجرة المالك على الجهاز. */
object LicenseManager {
    private const val PREFS = "bazar_license"
    private const val K_CODE = "activation_code"
    private const val K_LAST_DAY = "last_seen_day"
    private const val K_USER = "user"
    private const val K_SALT = "salt"
    private const val K_HASH = "hash"
    private const val K_ARCHIVE = "owner_archive"
    private const val K_FAILS = "owner_fails"
    private const val K_LOCK = "owner_lock_until"

    val enabled: Boolean get() = BuildConfig.LICENSE_PUBKEY.isNotBlank()

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun deviceCode(ctx: Context): String {
        val id = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown"
        return LicenseCore.deviceCodeFromId(id)
    }

    fun status(ctx: Context): LicenseStatus {
        if (!enabled) return LicenseStatus.Disabled
        val p = prefs(ctx)
        val code = p.getString(K_CODE, null) ?: return LicenseStatus.NotActivated
        val payload = LicenseCore.parseAndVerify(code, LicenseCore.hexToBytes(BuildConfig.LICENSE_PUBKEY))
        val today = LicenseCore.todayDay()
        val last = p.getInt(K_LAST_DAY, 0)
        val st = LicenseCore.evaluate(payload, deviceCode(ctx), today, last)
        if (st is LicenseStatus.Valid || st is LicenseStatus.Expired) {
            p.edit().putInt(K_LAST_DAY, maxOf(today, last)).apply()
        }
        return st
    }

    /** يفعّل الجهاز بكود. يعيد رسالة خطأ أو null عند النجاح. */
    fun activate(ctx: Context, rawCode: String): String? {
        if (!enabled) return "هذه نسخة تطوير بلا ترخيص"
        val payload = LicenseCore.parseAndVerify(rawCode, LicenseCore.hexToBytes(BuildConfig.LICENSE_PUBKEY))
            ?: return "كود التفعيل غير صحيح. تأكد من نسخه كاملاً دون تعديل"
        if (payload.deviceCode != deviceCode(ctx)) return "هذا الكود صادر لهاتف آخر"
        val st = LicenseCore.evaluate(payload, deviceCode(ctx), LicenseCore.todayDay(), prefs(ctx).getInt(K_LAST_DAY, 0))
        when (st) {
            is LicenseStatus.Expired -> return "انتهت صلاحية هذا الكود. اطلب كوداً جديداً من المالك"
            is LicenseStatus.ClockTampered -> return "تاريخ الجهاز غير صحيح. اضبط التاريخ والوقت تلقائياً"
            else -> Unit
        }
        val clean = rawCode.uppercase().filter { it in 'A'..'Z' || it in '2'..'7' }
        prefs(ctx).edit()
            .putString(K_CODE, clean)
            .putInt(K_LAST_DAY, maxOf(LicenseCore.todayDay(), prefs(ctx).getInt(K_LAST_DAY, 0)))
            .apply()
        return null
    }

    // ---------- الحساب المحلي ----------
    fun hasAccount(ctx: Context): Boolean = prefs(ctx).getString(K_HASH, null) != null

    fun saveAccount(ctx: Context, user: String, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(ctx).edit()
            .putString(K_USER, user.trim().lowercase())
            .putString(K_SALT, LicenseCore.bytesToHex(salt))
            .putString(K_HASH, LicenseCore.bytesToHex(LicenseCore.hashPassword(password, salt)))
            .apply()
    }

    fun checkLogin(ctx: Context, user: String, password: String): Boolean {
        val p = prefs(ctx)
        val saltHex = p.getString(K_SALT, null) ?: return false
        val hashHex = p.getString(K_HASH, null) ?: return false
        if (p.getString(K_USER, "") != user.trim().lowercase()) return false
        val h = LicenseCore.hashPassword(password, LicenseCore.hexToBytes(saltHex))
        return java.security.MessageDigest.isEqual(h, LicenseCore.hexToBytes(hashHex))
    }

    // ---------- حجرة المالك ----------
    /** يفك المفتاح الخاص إن صحّ البريد وكلمة السر، وإلا null. عملية بطيئة نسبياً (شغّلها خارج الواجهة). */
    fun ownerUnlock(email: String, password: String): ByteArray? {
        if (!enabled || BuildConfig.OWNER_BLOB.isBlank()) return null
        return LicenseCore.decryptOwnerBlob(LicenseCore.hexToBytes(BuildConfig.OWNER_BLOB), email, password)
    }

    /** حماية من التخمين على الجهاز: بعد 5 محاولات خاطئة يُقفل الدخول 5 دقائق ويتضاعف القفل مع كل خطأ (حتى 24 ساعة). */
    fun ownerLockRemainingSec(ctx: Context): Long {
        val until = prefs(ctx).getLong(K_LOCK, 0)
        return ((until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    }

    fun ownerFailed(ctx: Context) {
        val p = prefs(ctx)
        val f = p.getInt(K_FAILS, 0) + 1
        val e = p.edit().putInt(K_FAILS, f)
        if (f >= 5) {
            val minutes = minOf(5L shl (minOf(f - 5, 10)), 1440L)
            e.putLong(K_LOCK, System.currentTimeMillis() + minutes * 60_000L)
        }
        e.apply()
    }

    fun ownerSucceeded(ctx: Context) {
        prefs(ctx).edit().remove(K_FAILS).remove(K_LOCK).apply()
    }

    fun archive(ctx: Context): List<ArchiveEntry> {
        val raw = prefs(ctx).getString(K_ARCHIVE, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val type = LicenseType.fromCode(o.getInt("type")) ?: return@mapNotNull null
                ArchiveEntry(
                    o.getLong("ts"), o.getString("dev"), type, o.getInt("days"),
                    o.getInt("issue"), o.optString("customer", ""), o.getString("code")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun addArchive(ctx: Context, e: ArchiveEntry) {
        val arr = JSONArray()
        (listOf(e) + archive(ctx)).forEach {
            arr.put(
                JSONObject().put("ts", it.ts).put("dev", it.deviceCode).put("type", it.type.code)
                    .put("days", it.days).put("issue", it.issueDay).put("customer", it.customer).put("code", it.code)
            )
        }
        prefs(ctx).edit().putString(K_ARCHIVE, arr.toString()).apply()
    }

    fun deleteArchive(ctx: Context, code: String) {
        val arr = JSONArray()
        archive(ctx).filter { it.code != code }.forEach {
            arr.put(
                JSONObject().put("ts", it.ts).put("dev", it.deviceCode).put("type", it.type.code)
                    .put("days", it.days).put("issue", it.issueDay).put("customer", it.customer).put("code", it.code)
            )
        }
        prefs(ctx).edit().putString(K_ARCHIVE, arr.toString()).apply()
    }
}

/** جلسة المالك في الذاكرة فقط؛ تُمسح عند الخروج. */
object OwnerSession {
    @Volatile
    var key: ByteArray? = null

    fun clear() {
        key?.fill(0)
        key = null
    }
}

fun LicenseStatus.describe(): String = when (this) {
    is LicenseStatus.Disabled -> "نسخة تطوير (بلا ترخيص)"
    is LicenseStatus.NotActivated -> "غير مفعّل"
    is LicenseStatus.WrongDevice -> "الترخيص مرتبط بهاتف آخر"
    is LicenseStatus.ClockTampered -> "تاريخ الجهاز غير صحيح"
    is LicenseStatus.Expired -> "${payload.type.label} - منتهٍ"
    is LicenseStatus.Valid ->
        if (daysLeft == null) payload.type.label else "${payload.type.label} - متبقٍ $daysLeft يوم"
}
