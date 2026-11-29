package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.notice.AppNoticeManager
import com.example.notice.NoticeRepeatMode
import com.example.notice.NoticeType
import com.example.notice.RemoteAppNotice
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
class AppNoticeManagerTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("ms_player_notice_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun parseNoticeJson_parsesLiveGoogleDrivePayloadAccurately() {
        val raw = """
            {
              "noticeId": "notice_001",
              "enabled": true,
              "title": "Welcome to MS Player",
              "message": "MS Player-এর পক্ষ থেকে সবাইকে স্বাগতম!",
              "type": "announcement",
              "publishedAt": "2026-11-27",
              "buttonText": "OK"
            }
        """.trimIndent()

        val parsed = AppNoticeManager.parseNoticeJson(raw)
        assertNotNull(parsed)
        assertEquals("notice_001", parsed!!.noticeId)
        assertTrue(parsed.enabled)
        assertEquals("Welcome to MS Player", parsed.title)
        assertEquals("MS Player-এর পক্ষ থেকে সবাইকে স্বাগতম!", parsed.message)
        assertEquals("announcement", parsed.type)
        assertEquals("2026-11-27", parsed.publishedAt)
        assertEquals("OK", parsed.buttonText)
        assertEquals(NoticeRepeatMode.FIXED, parsed.repeatMode)
        assertEquals(3, parsed.maxRepeatCount)
        assertEquals(24L * 60L, parsed.repeatIntervalMinutes)
    }

    @Test
    fun parseNoticeJson_parsesAdvancedUpdateAndRepeatFieldsAndRoundTrips() {
        val raw = """
            {
              "noticeId": "upd_v10",
              "enabled": true,
              "title": "MS Player v2.8 Ready",
              "message": "Faster engine & fixes",
              "type": "update",
              "latestVersion": "2.8",
              "versionCode": 10,
              "downloadUrl": "https://drive.google.com/file/d/1AbCdEfGhIjKlMnOpQrStUvWx/view?usp=sharing",
              "buttonText": "Download Update",
              "repeatMode": "fixed",
              "maxRepeatCount": 5,
              "repeatIntervalHours": 6
            }
        """.trimIndent()

        val parsed = AppNoticeManager.parseNoticeJson(raw)
        assertNotNull(parsed)
        assertEquals("2.8", parsed!!.latestVersion)
        assertEquals(10, parsed.versionCode)
        assertTrue(parsed.hasDownloadUpdate)
        assertEquals(5, parsed.maxRepeatCount)
        assertEquals(360L, parsed.repeatIntervalMinutes)

        val serialized = AppNoticeManager.toNoticeJson(parsed)
        val reparsed = AppNoticeManager.parseNoticeJson(serialized)
        assertNotNull(reparsed)
        assertEquals(parsed.noticeId, reparsed!!.noticeId)
        assertEquals(parsed.latestVersion, reparsed.latestVersion)
        assertEquals(parsed.versionCode, reparsed.versionCode)
        assertEquals(parsed.downloadUrl, reparsed.downloadUrl)
        assertEquals(parsed.maxRepeatCount, reparsed.maxRepeatCount)
        assertEquals(parsed.repeatIntervalMinutes, reparsed.repeatIntervalMinutes)
    }

    @Test
    fun shouldShowNotice_onlyShowsNewEnabledNoticesLegacyOverload() {
        val enabled = AppNoticeManager.parseNoticeJson(
            """{"noticeId":"notice_001","enabled":true,"title":"Hi","message":"Hello"}"""
        )!!
        val disabled = enabled.copy(enabled = false)

        assertTrue(AppNoticeManager.shouldShowNotice(enabled, emptySet()))
        assertFalse(AppNoticeManager.shouldShowNotice(enabled, setOf("notice_001")))
        assertFalse(AppNoticeManager.shouldShowNotice(disabled, emptySet()))

        val nextNotice = enabled.copy(noticeId = "notice_002")
        assertTrue(AppNoticeManager.shouldShowNotice(nextNotice, setOf("notice_001")))
    }

    @Test
    fun repeatCountAndInterval_tempDismissRepeatsAndPersistsAcrossRestart() {
        val manager = AppNoticeManager(context)
        val notice = RemoteAppNotice(
            noticeId = "promo_repeat_3",
            enabled = true,
            title = "Daily Tip",
            message = "Swipe up for 200% boost!",
            type = NoticeType.ANNOUNCEMENT.wireValue,
            repeatMode = NoticeRepeatMode.FIXED,
            maxRepeatCount = 3,
            repeatIntervalMinutes = 60L // 1 hour
        )
        val t0 = 1_700_000_000_000L
        val oneHour = 60L * 60_000L

        // 1st display
        manager.applyEvaluatedRemoteNotice(notice, nowMs = t0, installedVersionCode = 9)
        assertNotNull(manager.state.value.pendingNotice)

        // User presses X / Back (temporary dismiss -> NOT acknowledged)
        manager.dismissNoticeTemporarily(notice.noticeId, nowMs = t0)
        assertNull(manager.state.value.pendingNotice)

        // 30 min later -> still inside 1h interval, must NOT show duplicate popup
        manager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 30L * 60_000L, installedVersionCode = 9)
        assertNull(manager.state.value.pendingNotice)

        // Simulate app restart with a fresh AppNoticeManager instance after 1h -> 2nd display
        val restartedManager = AppNoticeManager(context)
        val persistedRec = restartedManager.getLocalRecord(notice.noticeId)
        assertNotNull(persistedRec)
        assertEquals(1, persistedRec!!.shownCount)
        assertFalse(persistedRec.acknowledged)

        restartedManager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + oneHour, installedVersionCode = 9)
        assertNotNull(restartedManager.state.value.pendingNotice)
        restartedManager.dismissNoticeTemporarily(notice.noticeId, nowMs = t0 + oneHour)

        // 3rd display after another 1h
        restartedManager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 2 * oneHour, installedVersionCode = 9)
        assertNotNull(restartedManager.state.value.pendingNotice)
        restartedManager.dismissNoticeTemporarily(notice.noticeId, nowMs = t0 + 2 * oneHour)

        // 4th attempt after 3h -> limit of 3 reached, must NOT show again
        restartedManager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 3 * oneHour, installedVersionCode = 9)
        assertNull(restartedManager.state.value.pendingNotice)

        // New noticeId starts completely fresh
        val newNotice = notice.copy(noticeId = "promo_repeat_new")
        restartedManager.applyEvaluatedRemoteNotice(newNotice, nowMs = t0 + 3 * oneHour, installedVersionCode = 9)
        assertNotNull(restartedManager.state.value.pendingNotice)
    }

    @Test
    fun importantNotice_xOrBackRepeatsUntilAcknowledgePermanentlyStops() {
        val manager = AppNoticeManager(context)
        val important = RemoteAppNotice(
            noticeId = "imp_01",
            enabled = true,
            title = "Important Notice",
            message = "Please read carefully.",
            type = NoticeType.IMPORTANT.wireValue,
            repeatMode = NoticeRepeatMode.UNTIL_ACKNOWLEDGED,
            repeatIntervalMinutes = 60L
        )
        val t0 = 1_700_000_000_000L
        val hr = 60L * 60_000L

        // Dismiss via X/Back 4 times -> must keep coming back every interval
        for (i in 0 until 4) {
            val now = t0 + i * hr
            manager.applyEvaluatedRemoteNotice(important, nowMs = now, installedVersionCode = 9)
            assertNotNull("Expected repeat #$i", manager.state.value.pendingNotice)
            manager.dismissNoticeTemporarily(important.noticeId, nowMs = now)
        }

        // 5th time -> user taps Acknowledge -> stops permanently even across restart
        manager.applyEvaluatedRemoteNotice(important, nowMs = t0 + 4 * hr, installedVersionCode = 9)
        assertNotNull(manager.state.value.pendingNotice)
        manager.acknowledgeNotice(important.noticeId, nowMs = t0 + 4 * hr)

        val restarted = AppNoticeManager(context)
        restarted.applyEvaluatedRemoteNotice(important, nowMs = t0 + 100 * hr, installedVersionCode = 9)
        assertNull(restarted.state.value.pendingNotice)
        assertTrue(restarted.getLocalRecord(important.noticeId)!!.acknowledged)
    }

    @Test
    fun updateNotice_autoStopsWhenInstalledVersionCodeMeetsRequiredVersion() {
        val manager = AppNoticeManager(context)
        val updateNotice = RemoteAppNotice(
            noticeId = "upd_10",
            enabled = true,
            title = "Update to v2.8",
            message = "Install new APK",
            type = NoticeType.UPDATE.wireValue,
            latestVersion = "2.8",
            versionCode = 10,
            downloadUrl = "https://example.com/ms-player-2.8.apk",
            repeatMode = NoticeRepeatMode.UNLIMITED,
            repeatIntervalMinutes = 60L
        )
        val t0 = 1_700_000_000_000L

        // On versionCode 9 -> update notice MUST show
        manager.applyEvaluatedRemoteNotice(updateNotice, nowMs = t0, installedVersionCode = 9)
        assertNotNull(manager.state.value.pendingNotice)
        manager.dismissNoticeTemporarily(updateNotice.noticeId, nowMs = t0)

        // Once user updates to versionCode 10 -> update notice MUST stop automatically
        manager.applyEvaluatedRemoteNotice(updateNotice, nowMs = t0 + 120L * 60_000L, installedVersionCode = 10)
        assertNull(manager.state.value.pendingNotice)
        assertTrue(manager.getLocalRecord(updateNotice.noticeId)!!.completed)
    }

    @Test
    fun parseNoticeJson_handlesGoogleDriveHtmlErrorAndMalformedPayloadsGracefully() {
        assertNull(AppNoticeManager.parseNoticeJson("<!DOCTYPE html><html><body>Access Denied</body></html>"))
        assertNull(AppNoticeManager.parseNoticeJson(""))
        assertNull(AppNoticeManager.parseNoticeJson("{broken json"))
        assertNull(AppNoticeManager.parseNoticeJson("""{"noticeId":"","enabled":true,"title":"T","message":"M"}"""))
    }

    @Test
    fun normalizeGoogleDriveFeedUrl_handlesFileIdAndShareLinks() {
        val expected = "https://drive.google.com/uc?export=download&id=1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6"
        assertEquals(
            expected,
            AppNoticeManager.normalizeGoogleDriveFeedUrl("1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6")
        )
        assertEquals(
            expected,
            AppNoticeManager.normalizeGoogleDriveFeedUrl("https://drive.google.com/file/d/1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6/view?usp=sharing")
        )
        assertEquals(
            expected,
            AppNoticeManager.normalizeGoogleDriveFeedUrl("https://drive.google.com/uc?export=download&id=1-J1-fNaUKp3-M_DVa3I1ybzjGVHZj_l6")
        )
    }

    @Test
    fun testMode_isEnabledByDefault_andTogglePersistsAcrossRestart() {
        val manager = AppNoticeManager(context)
        assertTrue(manager.state.value.testModeEnabled)

        manager.setTestModeEnabled(false)
        assertFalse(manager.state.value.testModeEnabled)

        val restartedOff = AppNoticeManager(context)
        assertFalse(restartedOff.state.value.testModeEnabled)

        restartedOff.setTestModeEnabled(true)
        val restartedOn = AppNoticeManager(context)
        assertTrue(restartedOn.state.value.testModeEnabled)
    }

    @Test
    fun testMode_unlimitedWithZeroInterval_showsPerLaunchAndForeground_notTwiceInSameSession() {
        val raw = """
            {
              "noticeId": "test_unlimited_01",
              "enabled": true,
              "title": "Test Mode Notice",
              "message": "Shows on every launch & foreground",
              "type": "announcement",
              "repeatMode": "unlimited",
              "repeatIntervalMinutes": 0
            }
        """.trimIndent()
        val notice = AppNoticeManager.parseNoticeJson(raw)!!
        assertEquals(NoticeRepeatMode.UNLIMITED, notice.repeatMode)
        assertEquals(0L, notice.repeatIntervalMinutes)

        val reparsed = AppNoticeManager.parseNoticeJson(AppNoticeManager.toNoticeJson(notice))!!
        assertEquals(0L, reparsed.repeatIntervalMinutes)

        val manager = AppNoticeManager(context)
        assertTrue(manager.state.value.testModeEnabled)
        val t0 = 1_700_000_000_000L

        // 1. Initial launch shows the notice
        manager.applyEvaluatedRemoteNotice(notice, nowMs = t0, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(manager.state.value.pendingNotice)

        // 2. Dismiss within the same session
        manager.dismissNoticeTemporarily(notice.noticeId, nowMs = t0)
        assertNull(manager.state.value.pendingNotice)

        // 3. Re-check in the same session (even after rotation) MUST NOT show duplicate popup
        manager.onHostStop(isChangingConfigurations = true)
        manager.onHostStart(installedVersionCode = 9)
        manager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 15_000L, installedVersionCode = 9, respectSessionLock = true)
        assertNull(manager.state.value.pendingNotice)

        // 4. Real background -> foreground transition resets session lock even 2 seconds later
        manager.onHostStop(isChangingConfigurations = false)
        manager.onHostStart(installedVersionCode = 9)
        manager.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 17_000L, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(manager.state.value.pendingNotice)
        manager.dismissNoticeTemporarily(notice.noticeId, nowMs = t0 + 17_000L)

        // 5. Cold app relaunch shows again immediately
        val relaunched = AppNoticeManager(context)
        relaunched.applyEvaluatedRemoteNotice(notice, nowMs = t0 + 18_000L, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(relaunched.state.value.pendingNotice)
    }

    @Test
    fun testMode_oldSeenNoticeIdsAndLegacyMigratedRecords_doNotBlockUnlimitedNotice() {
        // Pre-populate legacy seen_notice_ids before AppNoticeManager initializes
        context.getSharedPreferences("ms_player_notice_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("seen_notice_ids", setOf("notice_legacy_001"))
            .commit()

        val manager = AppNoticeManager(context)
        assertTrue(manager.state.value.testModeEnabled)

        val legacyNotice = RemoteAppNotice(
            noticeId = "notice_legacy_001",
            enabled = true,
            title = "Legacy Seen Test",
            message = "Should not be blocked by seen_notice_ids",
            type = NoticeType.ANNOUNCEMENT.wireValue,
            repeatMode = NoticeRepeatMode.UNLIMITED,
            repeatIntervalMinutes = 0L
        )
        val t0 = 1_700_000_000_000L
        manager.applyEvaluatedRemoteNotice(legacyNotice, nowMs = t0, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(manager.state.value.pendingNotice)

        // Even if previously acknowledged on an older version, unlimited + Test Mode still shows
        manager.acknowledgeNotice(legacyNotice.noticeId, nowMs = t0)
        val relaunched = AppNoticeManager(context)
        relaunched.applyEvaluatedRemoteNotice(legacyNotice, nowMs = t0 + 1_000L, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(relaunched.state.value.pendingNotice)
    }

    @Test
    fun testModeOff_restoresOriginalRepeatCountAndIntervalRules() {
        val manager = AppNoticeManager(context)
        manager.setTestModeEnabled(false)

        val fixedZeroIntervalNotice = RemoteAppNotice(
            noticeId = "prod_fixed_01",
            enabled = true,
            title = "Production Notice",
            message = "Follows production limits when Test Mode is OFF",
            type = NoticeType.ANNOUNCEMENT.wireValue,
            repeatMode = NoticeRepeatMode.FIXED,
            maxRepeatCount = 2,
            repeatIntervalMinutes = 0L
        )
        val t0 = 1_700_000_000_000L

        // 1st display works
        manager.applyEvaluatedRemoteNotice(fixedZeroIntervalNotice, nowMs = t0, installedVersionCode = 9)
        assertNotNull(manager.state.value.pendingNotice)
        manager.dismissNoticeTemporarily(fixedZeroIntervalNotice.noticeId, nowMs = t0)

        // With Test Mode OFF, minimum 1-minute interval applies even if JSON says 0
        val restart30s = AppNoticeManager(context)
        restart30s.applyEvaluatedRemoteNotice(fixedZeroIntervalNotice, nowMs = t0 + 30_000L, installedVersionCode = 9)
        assertNull(restart30s.state.value.pendingNotice)

        // After 1 minute -> 2nd display allowed
        restart30s.applyEvaluatedRemoteNotice(fixedZeroIntervalNotice, nowMs = t0 + 60_000L, installedVersionCode = 9)
        assertNotNull(restart30s.state.value.pendingNotice)
        restart30s.dismissNoticeTemporarily(fixedZeroIntervalNotice.noticeId, nowMs = t0 + 60_000L)

        // Max repeat count (2) reached -> stops even after 1 hour
        restart30s.applyEvaluatedRemoteNotice(fixedZeroIntervalNotice, nowMs = t0 + 3_600_000L, installedVersionCode = 9)
        assertNull(restart30s.state.value.pendingNotice)

        // Unlimited notice with 60m interval respects interval when Test Mode is OFF
        val unlimitedProd = RemoteAppNotice(
            noticeId = "prod_unlim_60",
            enabled = true,
            title = "Prod Unlimited",
            message = "Respects 60m interval when Test Mode OFF",
            type = NoticeType.ANNOUNCEMENT.wireValue,
            repeatMode = NoticeRepeatMode.UNLIMITED,
            repeatIntervalMinutes = 60L
        )
        restart30s.applyEvaluatedRemoteNotice(unlimitedProd, nowMs = t0, installedVersionCode = 9)
        assertNotNull(restart30s.state.value.pendingNotice)
        restart30s.dismissNoticeTemporarily(unlimitedProd.noticeId, nowMs = t0)

        val restart10m = AppNoticeManager(context)
        restart10m.applyEvaluatedRemoteNotice(unlimitedProd, nowMs = t0 + 10L * 60_000L, installedVersionCode = 9)
        assertNull(restart10m.state.value.pendingNotice)
        restart10m.applyEvaluatedRemoteNotice(unlimitedProd, nowMs = t0 + 60L * 60_000L, installedVersionCode = 9)
        assertNotNull(restart10m.state.value.pendingNotice)
    }

    @Test
    fun testMode_updateNoticeStillStopsAutomaticallyWhenVersionInstalled() {
        val manager = AppNoticeManager(context)
        assertTrue(manager.state.value.testModeEnabled)

        val updateNotice = RemoteAppNotice(
            noticeId = "upd_test_10",
            enabled = true,
            title = "Update Available",
            message = "Install v2.8",
            type = NoticeType.UPDATE.wireValue,
            latestVersion = "2.8",
            versionCode = 10,
            downloadUrl = "https://example.com/ms-player-2.8.apk",
            repeatMode = NoticeRepeatMode.UNLIMITED,
            repeatIntervalMinutes = 0L
        )
        val t0 = 1_700_000_000_000L

        manager.applyEvaluatedRemoteNotice(updateNotice, nowMs = t0, installedVersionCode = 9, respectSessionLock = true)
        assertNotNull(manager.state.value.pendingNotice)
        manager.dismissNoticeTemporarily(updateNotice.noticeId, nowMs = t0)

        // Once installed version meets required versionCode -> auto-stops even in Test Mode
        val relaunchedUpdated = AppNoticeManager(context)
        relaunchedUpdated.applyEvaluatedRemoteNotice(updateNotice, nowMs = t0 + 1_000L, installedVersionCode = 10, respectSessionLock = true)
        assertNull(relaunchedUpdated.state.value.pendingNotice)
    }
}
