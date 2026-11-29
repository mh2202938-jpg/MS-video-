package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.UserPreferencesRepository
import com.example.data.VideoRecordEntity
import com.example.data.VideoTitleFormatter
import com.example.i18n.AppLanguage
import com.example.i18n.stringsFor
import com.example.music.VideoDisplayMode
import com.example.share.AppShareManager
import com.example.ui.theme.AppThemePreset
import com.example.viewmodel.MsPlayerViewModel
import com.example.viewmodel.VideoSortOption
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppPreferencesAndPerformanceTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences("ms_player_sync_flags", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("ms_player_app_share_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun repositoryPersistsVideoSortDisplayModeTabThemeAndLanguageOnColdStart() = runBlocking {
        val repo1 = UserPreferencesRepository(app)
        repo1.setVideoSortOption(VideoSortOption.NAME.name)
        repo1.setVideoDisplayMode(VideoDisplayMode.GRID)
        repo1.setVideoHomeTab(2)
        repo1.setThemePreset(AppThemePreset.MIDNIGHT_CYAN)
        repo1.setLanguage(AppLanguage.BENGALI)

        // Simulate full app restart by creating a new repository & reading initial snapshot synchronously
        val repo2 = UserPreferencesRepository(app)
        val snapshot = repo2.initialPreferencesSnapshot()

        assertEquals(VideoSortOption.NAME.name, snapshot.videoSortOptionCode)
        assertEquals(VideoDisplayMode.GRID, snapshot.videoDisplayMode)
        assertEquals(2, snapshot.videoHomeTab)
        assertEquals(AppThemePreset.MIDNIGHT_CYAN, snapshot.themePreset)
        assertEquals(AppLanguage.BENGALI, snapshot.language)
    }

    @Test
    fun viewModelRestoresSavedSortOptionAndTabImmediately() = runBlocking {
        val vm1 = MsPlayerViewModel(app)
        vm1.setSortOption(VideoSortOption.NAME)
        vm1.setVideoDisplayMode(VideoDisplayMode.FOLDERS)
        vm1.setVideoHomeTab(1)

        // Recreate ViewModel as happens on fresh cold launch
        val vm2 = MsPlayerViewModel(app)
        assertEquals(VideoSortOption.NAME, vm2.sortOption.value)
        assertEquals(VideoDisplayMode.FOLDERS, vm2.preferences.value.videoDisplayMode)
        assertEquals(1, vm2.videoHomeTab.value)
    }

    @Test
    fun videoTitleFormatterCachedSortingOrdersEpisodesNaturally() {
        val v10 = VideoRecordEntity(uri = "content://v/10", title = "Show Episode 10.mp4", folderName = "Movies")
        val v2 = VideoRecordEntity(uri = "content://v/2", title = "Show Episode 2.mp4", folderName = "Movies")
        val v1 = VideoRecordEntity(uri = "content://v/1", title = "Show Episode 1.mp4", folderName = "Movies")

        val sortedFirstPass = listOf(v10, v2, v1).sortedWith(VideoTitleFormatter.naturalEpisodeComparator)
        val sortedSecondPass = listOf(v2, v10, v1).sortedWith(VideoTitleFormatter.naturalEpisodeComparator)

        assertEquals(listOf("content://v/1", "content://v/2", "content://v/10"), sortedFirstPass.map { it.uri })
        assertEquals(sortedFirstPass.map { it.uri }, sortedSecondPass.map { it.uri })
        assertEquals("Show • EP 02", VideoTitleFormatter.parse(v2.title).displayTitle)
    }

    @Test
    fun shareInviteLinkWorksForFriendMessagingWithoutSavedPublicLink() {
        val manager = AppShareManager(app)
        assertEquals("", manager.state.value.shareLink)

        val openedShareSheet = manager.shareInviteLink()
        assertTrue("Messaging a friend should work even with no saved APK link", openedShareSheet)
    }

    @Test
    fun localizationProvidesTranslatedStringsForBengaliAndHindi() {
        val en = stringsFor(AppLanguage.ENGLISH)
        val bn = stringsFor(AppLanguage.BENGALI)
        val hi = stringsFor(AppLanguage.HINDI)

        // Ensure Bengali & Hindi have translated labels across More, Settings Check Update, Transfer & Share
        assertNotEquals(en.moreTitle, bn.moreTitle)
        assertNotEquals(en.checkUpdateTitle, bn.checkUpdateTitle)
        assertNotEquals(en.shareMessageFriendButton, bn.shareMessageFriendButton)
        assertNotEquals(en.fileTransferTitle, bn.fileTransferTitle)
        assertNotEquals(en.settingsCatAppearance, bn.settingsCatAppearance)
        assertNotEquals(en.viewGridLabel, bn.viewGridLabel)

        assertNotEquals(en.moreTitle, hi.moreTitle)
        assertNotEquals(en.checkUpdateTitle, hi.checkUpdateTitle)
        assertNotEquals(en.shareMessageFriendButton, hi.shareMessageFriendButton)
        assertNotEquals(en.fileTransferTitle, hi.fileTransferTitle)
    }
}
