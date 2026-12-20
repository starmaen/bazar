package com.bazar.app

import com.bazar.app.license.LicenseCore
import com.bazar.app.license.LicenseStatus
import com.bazar.app.license.LicenseType
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseCoreTest {
    // متجه اختبار مُولَّد بـ Python (مفتاح مؤقت للاختبار فقط) للتأكد من توافق الصيغ بين الأداتين
    private val vPub = "3059301306072a8648ce3d020106082a8648ce3d030107034200049b1b1d2180e4b547a8808e43182520bf9490691636e73ec23801e3b521a9f6e06422d1411d53e9b55095f2304c57683fd15553064bbd96eeb503d9f8312d1029"
    private val vBlob = "010001d4c05f775b648292f5da203cbd1ccbdab87f38af5d64278f6ab85987e2744ebe65cb81dc632ae53a140c7d70fa034150b349d6d500e2b7c5f97c61fc81c26920f0e2e050d72736c3a5b3f76ce953ae6cf059292749a39bfaf2bd38e7df5100b1cb7c494d078053c7a47710417e2501dc8f8ff59b1ee7e75d1cfa012643a34383a247a895f9db769358b0e4d110234ce9a0e6dba7403ceb97f8b127778cc4c25795ecae96b3a54843572aee831d8010da3e5c351662fc9118"
    private val vDev = "22RJ5LDT3E"
    private val vTrial = "AEA5NIU6VRZ5SA7IAAHVKQLWIVV7S63QAWAHV37BRHTPLPQODWEH3UXNBALLD6R3RKMQXW5VVLAPLSOKKNQHO2P77ZXSS4IM2YMVALMXSR3IGITBBX7RLAOM44"
    private val vPerm = "AEB5NIU6VRZ5SA7IAAAHIJLEBTOJWFPUXAXKAIOJOG5WZT2BSTG2KJESL3CCQSLLBU3Q4A4T7MZDJLXYHXHIJRAL2MFCQDMQ4AT6LMCUY37ALZC3ASHRAQMZ74"

    @Test
    fun deviceCodeMatchesPythonReference() {
        assertEquals(vDev, LicenseCore.deviceCodeFromId("TESTANDROIDID"))
    }

    @Test
    fun pythonGeneratedCodesVerifyInKotlin() {
        val pub = LicenseCore.hexToBytes(vPub)
        val trial = LicenseCore.parseAndVerify(vTrial, pub)
        assertNotNull(trial)
        assertEquals(LicenseType.TRIAL, trial!!.type)
        assertEquals(vDev, trial.deviceCode)
        assertEquals(1000, trial.issueDay)
        assertEquals(15, trial.durationDays)
        val perm = LicenseCore.parseAndVerify(LicenseCore.group(vPerm, 6), pub) // يقبل الشرطات
        assertNotNull(perm)
        assertTrue(perm!!.perpetual)
    }

    @Test
    fun pythonOwnerBlobDecryptsWithRightCredentialsOnly() {
        val blob = LicenseCore.hexToBytes(vBlob)
        assertNotNull(LicenseCore.decryptOwnerBlob(blob, "OWNER@test.com ", "test-pass-123"))
        assertNull(LicenseCore.decryptOwnerBlob(blob, "owner@test.com", "wrong-pass"))
        assertNull(LicenseCore.decryptOwnerBlob(blob, "other@test.com", "test-pass-123"))
    }

    @Test
    fun ownerKeyFromPythonBlobSignsCodesThatVerify() {
        val priv = LicenseCore.decryptOwnerBlob(LicenseCore.hexToBytes(vBlob), "owner@test.com", "test-pass-123")!!
        val code = LicenseCore.generateCode(priv, LicenseType.YEARLY, vDev, 1200, 365)
        val p = LicenseCore.parseAndVerify(code, LicenseCore.hexToBytes(vPub))
        assertNotNull(p)
        assertEquals(LicenseType.YEARLY, p!!.type)
        assertEquals(1565, p.lastValidDay)
    }

    @Test
    fun tamperedOrForeignCodesAreRejected() {
        val pub = LicenseCore.hexToBytes(vPub)
        val chars = vTrial.toCharArray()
        chars[20] = if (chars[20] == 'A') 'B' else 'A'
        assertNull(LicenseCore.parseAndVerify(String(chars), pub))
        // مفتاح عام آخر
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        assertNull(LicenseCore.parseAndVerify(vTrial, kp.public.encoded))
        assertNull(LicenseCore.parseAndVerify("", pub))
    }

    @Test
    fun freshKeyRoundTripAndBlobEncryption() {
        val kp = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val blob = LicenseCore.encryptOwnerBlob(kp.private.encoded, "a@b.com", "p@ss", iterations = 1000)
        val priv = LicenseCore.decryptOwnerBlob(blob, "a@b.com", "p@ss")
        assertNotNull(priv)
        val dev = LicenseCore.deviceCodeFromId("device-1")
        for (i in 1..20) { // تحويل DER/raw بأطوال مختلفة
            val code = LicenseCore.generateCode(priv!!, LicenseType.TRIAL, dev, 500 + i, 15)
            assertNotNull(LicenseCore.parseAndVerify(code, kp.public.encoded))
        }
    }

    @Test
    fun deviceCodeNormalization() {
        assertEquals(vDev, LicenseCore.normalizeDeviceCode(LicenseCore.group(vDev.lowercase())))
        assertNull(LicenseCore.normalizeDeviceCode("ABC"))
    }

    @Test
    fun statusEvaluation() {
        val pub = LicenseCore.hexToBytes(vPub)
        val trial = LicenseCore.parseAndVerify(vTrial, pub)!! // يوم 1000 + 15
        assertTrue(LicenseCore.evaluate(trial, vDev, 1005, 1004) is LicenseStatus.Valid)
        val last = LicenseCore.evaluate(trial, vDev, 1015, 1015) as LicenseStatus.Valid
        assertEquals(0, last.daysLeft)
        assertTrue(LicenseCore.evaluate(trial, vDev, 1016, 1015) is LicenseStatus.Expired)
        assertTrue(LicenseCore.evaluate(trial, "AAAAAAAAAA", 1005, 0) is LicenseStatus.WrongDevice)
        assertTrue(LicenseCore.evaluate(trial, vDev, 1001, 1010) is LicenseStatus.ClockTampered) // رجوع بالتاريخ
        assertTrue(LicenseCore.evaluate(null, vDev, 1005, 0) is LicenseStatus.NotActivated)
        val perm = LicenseCore.parseAndVerify(vPerm, pub)!!
        assertTrue(LicenseCore.evaluate(perm, vDev, 99999, 0) is LicenseStatus.Valid)
    }
}
