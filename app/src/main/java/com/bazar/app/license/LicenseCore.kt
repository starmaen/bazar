package com.bazar.app.license

import java.math.BigInteger
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec as Key

/** أنواع التراخيص. */
enum class LicenseType(val code: Int, val label: String, val defaultDays: Int) {
    TRIAL(1, "تجربة مجانية 15 يوماً", 15),
    YEARLY(2, "اشتراك سنوي", 365),
    PERPETUAL(3, "ترخيص دائم", 0);

    companion object {
        fun fromCode(c: Int): LicenseType? = values().firstOrNull { it.code == c }
    }
}

/** محتوى كود التفعيل (موقَّع من المالك ومرتبط برمز الهاتف). */
data class LicensePayload(
    val type: LicenseType,
    val deviceCode: String,   // 10 أحرف قانونية
    val issueDay: Int,        // عدد الأيام منذ 2024-01-01
    val durationDays: Int     // 0 = دائم
) {
    val perpetual: Boolean get() = type == LicenseType.PERPETUAL
    /** آخر يوم صالح (شاملاً)، أو null للدائم. */
    val lastValidDay: Int? get() = if (perpetual) null else issueDay + durationDays
}

sealed interface LicenseStatus {
    /** نسخة تطوير بلا ترخيص. */
    object Disabled : LicenseStatus
    object NotActivated : LicenseStatus
    object WrongDevice : LicenseStatus
    object ClockTampered : LicenseStatus
    data class Expired(val payload: LicensePayload) : LicenseStatus
    data class Valid(val payload: LicensePayload, val daysLeft: Int?) : LicenseStatus
}

/**
 * قلب نظام الترخيص (دوال نقية بلا أندرويد ليسهل اختبارها):
 * - رمز الهاتف: SHA-256 لمعرّف الجهاز، أول 6 بايت، Base32 (10 أحرف).
 * - كود التفعيل: Base32 لـ [الحمولة 12 بايت + توقيع ECDSA P-256 خام 64 بايت]، يوقّعه المالك بمفتاحه الخاص،
 *   والتطبيق يحمل المفتاح العام فقط، فلا يمكن توليد أكواد من داخل التطبيق دون المفتاح الخاص.
 * - المفتاح الخاص مشفّر داخل التطبيق (AES-256-GCM) بمفتاح مشتق من بريد المالك وكلمة سره (PBKDF2-HMAC-SHA256).
 *   لا تُخزَّن كلمة السر ولا هاشها، وأي كلمة خاطئة تفشل في فك التشفير.
 */
object LicenseCore {
    const val OWNER_EMAIL = "starsyria2500@gmail.com"
    const val EPOCH_DAY_OFFSET = 19723 // أيام من 1970-01-01 حتى 2024-01-01
    const val KDF_ITERATIONS = 300_000 // للمفاتيح الجديدة؛ المفاتيح القديمة تحمل عدد تكراراتها داخلها
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val PAYLOAD_LEN = 12
    private const val SIG_LEN = 64

    fun todayDay(nowMillis: Long = System.currentTimeMillis()): Int =
        (nowMillis / 86_400_000L).toInt() - EPOCH_DAY_OFFSET

    fun dayToMillis(day: Int): Long = (day + EPOCH_DAY_OFFSET).toLong() * 86_400_000L

    // ---------- Base32 / Hex ----------
    fun base32Encode(bytes: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
            buffer = buffer and ((1 shl bits) - 1)
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun base32Decode(text: String): ByteArray {
        val out = ArrayList<Byte>()
        var buffer = 0
        var bits = 0
        for (ch in text) {
            val v = ALPHABET.indexOf(ch)
            if (v < 0) continue
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.add(((buffer shr (bits - 8)) and 0xff).toByte())
                bits -= 8
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        return out.toByteArray()
    }

    fun bytesToHex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

    fun hexToBytes(hex: String): ByteArray {
        val h = hex.trim()
        if (h.length % 2 != 0) return ByteArray(0)
        return ByteArray(h.length / 2) { i -> h.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }

    private fun clean(s: String): String = s.uppercase().filter { it in ALPHABET }

    /** يعرض الكود بمجموعات (للقراءة) */
    fun group(code: String, size: Int = 5): String = code.chunked(size).joinToString("-")

    // ---------- رمز الهاتف ----------
    fun deviceCodeFromId(androidId: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest((androidId + "|bazar").toByteArray(Charsets.UTF_8))
        return base32Encode(d.copyOf(6))
    }

    /** يقبل الرمز بأي تنسيق (شرطات/مسافات/أحرف صغيرة) ويعيده قانونياً أو null. */
    fun normalizeDeviceCode(input: String): String? {
        val c = clean(input)
        if (c.length != 10) return null
        return base32Encode(base32Decode(c).copyOf(6))
    }

    // ---------- الحمولة والتوقيع ----------
    fun buildPayload(type: LicenseType, deviceCode: String, issueDay: Int, days: Int): ByteArray {
        val tag = base32Decode(deviceCode).copyOf(6)
        val out = ByteArray(PAYLOAD_LEN)
        out[0] = 1
        out[1] = type.code.toByte()
        System.arraycopy(tag, 0, out, 2, 6)
        out[8] = (issueDay shr 8).toByte(); out[9] = issueDay.toByte()
        out[10] = (days shr 8).toByte(); out[11] = days.toByte()
        return out
    }

    fun parsePayload(bytes: ByteArray): LicensePayload? {
        if (bytes.size != PAYLOAD_LEN || bytes[0].toInt() != 1) return null
        val type = LicenseType.fromCode(bytes[1].toInt()) ?: return null
        val tag = base32Encode(bytes.copyOfRange(2, 8))
        val issue = ((bytes[8].toInt() and 0xff) shl 8) or (bytes[9].toInt() and 0xff)
        val days = ((bytes[10].toInt() and 0xff) shl 8) or (bytes[11].toInt() and 0xff)
        return LicensePayload(type, tag, issue, days)
    }

    /** يولّد كود تفعيل موقَّعاً (يستعمله المالك فقط بعد فك مفتاحه الخاص). */
    fun generateCode(privatePkcs8: ByteArray, type: LicenseType, deviceCode: String, issueDay: Int, days: Int): String {
        val payload = buildPayload(type, deviceCode, issueDay, if (type == LicenseType.PERPETUAL) 0 else days)
        val key = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(privatePkcs8))
        val sig = Signature.getInstance("SHA256withECDSA")
        sig.initSign(key)
        sig.update(payload)
        return base32Encode(payload + derToRaw(sig.sign()))
    }

    /** يتحقق من توقيع الكود ويعيد محتواه، أو null إن كان غير صحيح/معدَّلاً. */
    fun parseAndVerify(code: String, publicX509: ByteArray): LicensePayload? {
        return try {
            val bytes = base32Decode(clean(code))
            if (bytes.size < PAYLOAD_LEN + SIG_LEN) return null
            val payload = bytes.copyOfRange(0, PAYLOAD_LEN)
            val sig = bytes.copyOfRange(PAYLOAD_LEN, PAYLOAD_LEN + SIG_LEN)
            val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(publicX509))
            val v = Signature.getInstance("SHA256withECDSA")
            v.initVerify(pub)
            v.update(payload)
            if (!v.verify(rawToDer(sig))) null else parsePayload(payload)
        } catch (e: Exception) {
            null
        }
    }

    fun evaluate(payload: LicensePayload?, thisDeviceCode: String, today: Int, lastSeenDay: Int): LicenseStatus {
        if (payload == null) return LicenseStatus.NotActivated
        if (payload.deviceCode != thisDeviceCode) return LicenseStatus.WrongDevice
        if (lastSeenDay > 0 && today < lastSeenDay - 1) return LicenseStatus.ClockTampered
        val last = payload.lastValidDay ?: return LicenseStatus.Valid(payload, null)
        return if (today > last) LicenseStatus.Expired(payload) else LicenseStatus.Valid(payload, last - today)
    }

    // ---------- تحويل توقيع ECDSA بين DER و (r||s) ----------
    private fun fixed32(b: ByteArray): ByteArray {
        val t = BigInteger(1, b).toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else it }
        return ByteArray(32 - t.size) + t
    }

    fun derToRaw(der: ByteArray): ByteArray {
        var i = 2
        if ((der[1].toInt() and 0x80) != 0) i = 2 + (der[1].toInt() and 0x7f)
        require(der[i].toInt() == 0x02)
        val rl = der[i + 1].toInt() and 0xff
        val r = der.copyOfRange(i + 2, i + 2 + rl)
        val j = i + 2 + rl
        require(der[j].toInt() == 0x02)
        val sl = der[j + 1].toInt() and 0xff
        val s = der.copyOfRange(j + 2, j + 2 + sl)
        return fixed32(r) + fixed32(s)
    }

    fun rawToDer(raw: ByteArray): ByteArray {
        val r = BigInteger(1, raw.copyOfRange(0, 32)).toByteArray()
        val s = BigInteger(1, raw.copyOfRange(32, 64)).toByteArray()
        val len = r.size + s.size + 4
        val out = ByteArray(len + 2)
        out[0] = 0x30; out[1] = len.toByte()
        out[2] = 0x02; out[3] = r.size.toByte()
        System.arraycopy(r, 0, out, 4, r.size)
        val p = 4 + r.size
        out[p] = 0x02; out[p + 1] = s.size.toByte()
        System.arraycopy(s, 0, out, p + 2, s.size)
        return out
    }

    // ---------- المفتاح الخاص المشفّر (حجرة المالك) ----------
    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(Key(password, "HmacSHA256"))
        mac.update(salt)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val t = u.copyOf()
        for (n in 1 until iterations) {
            u = mac.doFinal(u)
            for (k in t.indices) t[k] = (t[k].toInt() xor u[k].toInt()).toByte()
        }
        return t
    }

    private fun aad(email: String) = email.trim().lowercase().toByteArray(Charsets.UTF_8)

    /** الصيغة: [1][iter u32][salt 16][iv 12][ciphertext+tag] */
    fun encryptOwnerBlob(
        privatePkcs8: ByteArray, email: String, password: String,
        iterations: Int = KDF_ITERATIONS, random: SecureRandom = SecureRandom()
    ): ByteArray {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = pbkdf2(password.toByteArray(Charsets.UTF_8), salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, Key(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad(email))
        val ct = cipher.doFinal(privatePkcs8)
        val iterBytes = byteArrayOf(
            (iterations shr 24).toByte(), (iterations shr 16).toByte(), (iterations shr 8).toByte(), iterations.toByte()
        )
        return byteArrayOf(1) + iterBytes + salt + iv + ct
    }

    /** يعيد المفتاح الخاص (PKCS#8) أو null إن كان البريد/الكلمة خاطئين. */
    fun decryptOwnerBlob(blob: ByteArray, email: String, password: String): ByteArray? {
        return try {
            if (password.isEmpty() || blob.size < 1 + 4 + 16 + 12 + 16 || blob[0].toInt() != 1) return null
            val iterations = ((blob[1].toInt() and 0xff) shl 24) or ((blob[2].toInt() and 0xff) shl 16) or
                ((blob[3].toInt() and 0xff) shl 8) or (blob[4].toInt() and 0xff)
            if (iterations < 1 || iterations > 5_000_000) return null
            val salt = blob.copyOfRange(5, 21)
            val iv = blob.copyOfRange(21, 33)
            val ct = blob.copyOfRange(33, blob.size)
            val key = pbkdf2(password.toByteArray(Charsets.UTF_8), salt, iterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, Key(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad(email))
            cipher.doFinal(ct)
        } catch (e: Exception) {
            null
        }
    }

    // ---------- كلمة سر المستخدم (حساب محلي) ----------
    fun hashPassword(password: String, salt: ByteArray): ByteArray =
        pbkdf2(password.toByteArray(Charsets.UTF_8), salt, 60_000)
}
