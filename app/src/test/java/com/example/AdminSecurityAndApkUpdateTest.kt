package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.admin.AdminAuthResult
import com.example.admin.AdminFileCategory
import com.example.admin.AdminFileShareManager
import com.example.admin.AdminPasswordLength
import com.example.admin.AdminSecurityManager
import com.example.admin.AdminSessionTimeout
import com.example.admin.AdminSharedFileItem
import com.example.notice.NoticeApkUpdateDownloader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdminSecurityAndApkUpdateTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ms_player_admin_security_vault", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("ms_player_admin_file_share_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun searchTrigger_matchesExactAdminDashboardOnlyAndIgnoresNormalQueries() {
        val security = AdminSecurityManager(context)
        assertTrue(security.matchesSearchTrigger("admin dashboard"))
        assertTrue(security.matchesSearchTrigger("  Admin   Dashboard  "))
        assertFalse(security.matchesSearchTrigger("admin"))
        assertFalse(security.matchesSearchTrigger("dashboard"))
        assertFalse(security.matchesSearchTrigger("admin dashboard extra"))
        assertFalse(security.matchesSearchTrigger("my movie video"))
        assertFalse(security.matchesSearchTrigger(""))
    }

    @Test
    fun passwordPolicy_enforcesAlphanumericAnd4_6_8Lengths() {
        // 4 characters
        assertNull(AdminSecurityManager.validatePasswordPolicy("MS26", AdminPasswordLength.LEN_4))
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("1234", AdminPasswordLength.LEN_4)) // numbers only
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("ABCD", AdminPasswordLength.LEN_4)) // letters only
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("MS2026", AdminPasswordLength.LEN_4)) // wrong length

        // 6 characters
        assertNull(AdminSecurityManager.validatePasswordPolicy("MS2026", AdminPasswordLength.LEN_6))
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("123456", AdminPasswordLength.LEN_6))
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("ABCDEF", AdminPasswordLength.LEN_6))

        // 8 characters
        assertNull(AdminSecurityManager.validatePasswordPolicy("Admin786", AdminPasswordLength.LEN_8))
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("12345678", AdminPasswordLength.LEN_8))
        assertNotNull(AdminSecurityManager.validatePasswordPolicy("MSPlayer", AdminPasswordLength.LEN_8))
    }

    @Test
    fun saltedHashStorage_noHardcodedPasswordAndNoPlaintextPersisted() {
        val security = AdminSecurityManager(context)
        assertFalse(security.state.value.isPasswordConfigured)

        // Setup owner password
        val setup = security.setupInitialPassword("MS2026", "MS2026", AdminPasswordLength.LEN_6)
        assertTrue(setup is AdminAuthResult.Success)
        assertTrue(security.state.value.isPasswordConfigured)
        assertTrue(security.state.value.isAuthenticated)

        // Update search trigger keyword to custom phrase
        val kwUpdate = security.updateSearchTriggerKeyword("MS2026", "maruf secret 99")
        assertTrue(kwUpdate is AdminAuthResult.Success)

        // Inspect raw SharedPreferences -> neither password nor keyword may exist in plaintext!
        val rawPrefs = context.getSharedPreferences("ms_player_admin_security_vault", Context.MODE_PRIVATE).all
        val serializedValues = rawPrefs.values.joinToString(" | ")
        assertFalse("Plaintext password leaked!", serializedValues.contains("MS2026"))
        assertFalse("Plaintext custom keyword leaked!", serializedValues.contains("maruf secret 99"))
        assertFalse("Plaintext default keyword leaked!", serializedValues.contains("admin dashboard"))

        // Old trigger no longer matches; custom trigger matches!
        assertFalse(security.matchesSearchTrigger("admin dashboard"))
        assertTrue(security.matchesSearchTrigger("maruf secret 99"))
    }

    @Test
    fun loginVerification_wrongAttemptsTriggerProgressiveCooldownAndCorrectUnlocks() {
        val security = AdminSecurityManager(context)
        val t0 = 1_700_000_000_000L
        assertTrue(security.setupInitialPassword("MS2026", "MS2026", AdminPasswordLength.LEN_6, nowMs = t0) is AdminAuthResult.Success)
        security.logout()
        assertFalse(security.state.value.isAuthenticated)

        // 3 wrong attempts -> 30s cooldown
        assertTrue(security.verifyLogin("AB1234", nowMs = t0 + 1000L) is AdminAuthResult.Error)
        assertTrue(security.verifyLogin("CD5678", nowMs = t0 + 2000L) is AdminAuthResult.Error)
        val third = security.verifyLogin("EF9012", nowMs = t0 + 3000L) as AdminAuthResult.Error
        assertEquals(30L, third.cooldownRemainingSec)

        // During cooldown even correct password is blocked
        val blocked = security.verifyLogin("MS2026", nowMs = t0 + 10_000L) as AdminAuthResult.Error
        assertTrue(blocked.cooldownRemainingSec > 0L)
        assertFalse(security.state.value.isAuthenticated)

        // After cooldown expires -> correct password unlocks
        val ok = security.verifyLogin("MS2026", nowMs = t0 + 35_000L)
        assertTrue(ok is AdminAuthResult.Success)
        assertTrue(security.state.value.isAuthenticated)
    }

    @Test
    fun sessionTimeoutAndLogout_enforceExpiryAndLockOnExit() {
        val security = AdminSecurityManager(context)
        val t0 = 1_700_000_000_000L
        security.setupInitialPassword("Ad78", "Ad78", AdminPasswordLength.LEN_4, nowMs = t0)
        security.updateSessionTimeout(AdminSessionTimeout.MIN_5, nowMs = t0)

        assertTrue(security.refreshSessionValidity(nowMs = t0 + 4L * 60_000L))
        assertFalse(security.refreshSessionValidity(nowMs = t0 + 6L * 60_000L))
        assertFalse(security.state.value.isAuthenticated)

        // Lock on exit
        assertTrue(security.verifyLogin("Ad78", nowMs = t0 + 7L * 60_000L) is AdminAuthResult.Success)
        security.updateSessionTimeout(AdminSessionTimeout.LOCK_ON_EXIT, nowMs = t0 + 7L * 60_000L)
        assertTrue(security.state.value.isAuthenticated)
        security.onDashboardExited()
        assertFalse(security.state.value.isAuthenticated)
    }

    @Test
    fun apkUpdateDownloader_validatesUrlsNormalizesDriveRejectsHtmlAndVerifiesPackageAndVersionCode() {
        // URL validation
        assertNull(NoticeApkUpdateDownloader.validateApkDownloadUrl("https://drive.google.com/file/d/1abcDEF1234567890/view"))
        assertNotNull(NoticeApkUpdateDownloader.validateApkDownloadUrl(""))
        assertNotNull(NoticeApkUpdateDownloader.validateApkDownloadUrl("ftp://example.com/app.apk"))
        assertNotNull(NoticeApkUpdateDownloader.validateApkDownloadUrl("http://localhost/app.apk"))

        // Google Drive share link normalization
        val normalized = NoticeApkUpdateDownloader.normalizeApkDownloadUrl(
            "https://drive.google.com/file/d/1XyZ9876543210abcDEF/view?usp=sharing"
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1XyZ9876543210abcDEF&export=download&confirm=t",
            normalized
        )

        // HTML / Drive confirmation detection & rejection
        val htmlBytes = "<!DOCTYPE html><html><title>Google Drive - Virus scan warning</title></html>".toByteArray()
        assertTrue(NoticeApkUpdateDownloader.isHtmlPayload(htmlBytes, htmlBytes.size, "text/html"))
        assertFalse(NoticeApkUpdateDownloader.hasApkZipMagicHeader(htmlBytes, htmlBytes.size))

        val zipMagic = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
        assertFalse(NoticeApkUpdateDownloader.isHtmlPayload(zipMagic, zipMagic.size, "application/vnd.android.package-archive"))
        assertTrue(NoticeApkUpdateDownloader.hasApkZipMagicHeader(zipMagic, zipMagic.size))

        // Google Drive confirm form extraction
        val driveHtml = """<form id="download-form" action="https://drive.usercontent.google.com/download" method="get"><input type="hidden" name="id" value="FILE123"><input type="hidden" name="export" value="download"><input type="hidden" name="confirm" value="t"></form>"""
        val confirmUrl = NoticeApkUpdateDownloader.extractGoogleDriveConfirmUrl(driveHtml, "https://drive.google.com/uc?id=FILE123")
        assertNotNull(confirmUrl)
        assertTrue(confirmUrl!!.contains("confirm=t"))
        assertTrue(confirmUrl.contains("id=FILE123"))

        // Strict APK package & versionCode verification
        val validOutcome = NoticeApkUpdateDownloader.evaluateApkMetadata(
            apkPackageName = "com.aistudio.msplayer.vdkxmr",
            apkVersionCode = 10,
            apkVersionName = "2.8",
            installedVersionCode = 9
        )
        assertTrue(validOutcome.isValid)

        val wrongPkg = NoticeApkUpdateDownloader.evaluateApkMetadata(
            apkPackageName = "com.fake.otherapp",
            apkVersionCode = 12,
            apkVersionName = "3.0",
            installedVersionCode = 9
        )
        assertFalse(wrongPkg.isValid)

        val olderOrSameVersion = NoticeApkUpdateDownloader.evaluateApkMetadata(
            apkPackageName = "com.aistudio.msplayer.vdkxmr",
            apkVersionCode = 9,
            apkVersionName = "2.7",
            installedVersionCode = 9
        )
        assertFalse(olderOrSameVersion.isValid)
    }

    @Test
    fun adminFileShareManager_persistsAndValidatesItemsAcrossRestart() {
        val manager = AdminFileShareManager(context)
        val badUrl = manager.saveItem(
            AdminSharedFileItem(
                fileName = "notice.json",
                category = AdminFileCategory.NOTICE_JSON,
                shareLink = "not-a-valid-url"
            )
        )
        assertTrue(badUrl.isFailure)

        val saved = manager.saveItem(
            AdminSharedFileItem(
                fileName = "MS-Player-2.8.apk",
                category = AdminFileCategory.APK_UPDATE,
                shareLink = "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWx/view"
            )
        )
        assertTrue(saved.isSuccess)

        val restarted = AdminFileShareManager(context)
        assertEquals(1, restarted.items.value.size)
        assertEquals("MS-Player-2.8.apk", restarted.items.value[0].fileName)
        assertEquals(AdminFileCategory.APK_UPDATE, restarted.items.value[0].category)
    }
}
