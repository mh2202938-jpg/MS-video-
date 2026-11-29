package com.example

import com.example.downloader.DownloadQualityOption
import com.example.downloader.SocialVideoLinkResolver
import com.example.downloader.VideoDownloadManager
import com.example.downloader.VideoPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadQualityResolverTest {

    @Test
    fun extractQualityOptionsFromHtml_extractsBothFacebookHdAndSd() {
        val html = """
            <html><body>
            {"browser_native_hd_url":"https:\/\/video.fbcdn.net\/v\/hd_720.mp4?efg=abc","browser_native_sd_url":"https:\/\/video.fbcdn.net\/v\/sd_360.mp4?efg=def"}
            </body></html>
        """.trimIndent()

        val options = SocialVideoLinkResolver.extractQualityOptionsFromHtml(html, VideoPlatform.FACEBOOK)
        assertEquals(2, options.size)
        assertTrue(options[0].label.contains("HD"))
        assertTrue(options[0].mediaUrl.contains("hd_720.mp4"))
        assertTrue(options[1].label.contains("SD"))
        assertTrue(options[1].mediaUrl.contains("sd_360.mp4"))
    }

    @Test
    fun extractTwitterQualitiesFromJson_extractsMultipleMp4ResolutionsSortedHighToLow() {
        val json = """
            {
              "text": "Sample X Video",
              "mediaDetails": [{
                "video_info": {
                  "variants": [
                    {"content_type":"video/mp4","bitrate":256000,"url":"https://video.twimg.com/ext_tw_video/1/pu/vid/480x270/a.mp4"},
                    {"content_type":"application/x-mpegURL","url":"https://video.twimg.com/ext_tw_video/1/pl/m.m3u8"},
                    {"content_type":"video/mp4","bitrate":2176000,"url":"https://video.twimg.com/ext_tw_video/1/pu/vid/1280x720/c.mp4"},
                    {"content_type":"video/mp4","bitrate":832000,"url":"https://video.twimg.com/ext_tw_video/1/pu/vid/854x480/b.mp4"}
                  ]
                }
              }]
            }
        """.trimIndent()

        val result = SocialVideoLinkResolver.extractTwitterQualitiesFromJson(json)
        assertTrue(result != null)
        val options = result!!.first
        assertEquals(3, options.size)
        assertEquals(720, options[0].resolutionHeight)
        assertEquals(480, options[1].resolutionHeight)
        assertEquals(240, options[2].resolutionHeight)
    }

    @Test
    fun extractVimeoQualitiesFromConfigJson_returnsAllProgressiveResolutions() {
        val json = """
            {
              "video": {"title": "Ocean Sunset"},
              "request": {
                "files": {
                  "progressive": [
                    {"height": 360, "quality": "360p", "url": "https://vod.vimeo.com/360.mp4"},
                    {"height": 1080, "quality": "1080p", "url": "https://vod.vimeo.com/1080.mp4"},
                    {"height": 720, "quality": "720p", "url": "https://vod.vimeo.com/720.mp4"}
                  ]
                }
              }
            }
        """.trimIndent()

        val result = SocialVideoLinkResolver.extractVimeoQualitiesFromConfigJson(json)
        assertTrue(result != null)
        val options = result!!.first
        assertEquals(3, options.size)
        assertEquals(1080, options[0].resolutionHeight)
        assertEquals(720, options[1].resolutionHeight)
        assertEquals(360, options[2].resolutionHeight)
        assertEquals("Ocean Sunset", result.second)
    }

    @Test
    fun inferResolutionHeightFromUrl_detectsWxHAndStandardSuffixes() {
        assertEquals(1080, SocialVideoLinkResolver.inferResolutionHeightFromUrl("https://cdn.site/video_1080p.mp4"))
        assertEquals(720, SocialVideoLinkResolver.inferResolutionHeightFromUrl("https://v.redd.it/abc/DASH_720.mp4"))
        assertEquals(720, SocialVideoLinkResolver.inferResolutionHeightFromUrl("https://video.twimg.com/vid/avc1/1280x720/x.mp4"))
        assertEquals(480, SocialVideoLinkResolver.inferResolutionHeightFromUrl("https://cdn.site/clip-480p.webm"))
    }

    @Test
    fun audioDownloadOption_sanitizesM4aFilenameAndSetsAudioFlag() {
        val audioOpt = DownloadQualityOption(
            id = "opt_audio_m4a",
            label = "Audio Only (M4A)",
            resolutionHeight = 0,
            mediaUrl = "https://cdn.site/sample.mp4",
            mimeType = "audio/mp4",
            badge = "AUDIO",
            isDirectServerVariant = false,
            isAudioOnly = true
        )
        assertTrue(audioOpt.isAudioOnly)
        assertEquals("My Song_Audio.m4a", VideoDownloadManager.sanitizeFileName("My Song_Audio", "m4a"))
        assertEquals("My_Song_Audio.m4a", VideoDownloadManager.sanitizeFileName("My:Song_Audio", "m4a"))
        assertEquals("Track.m4a", VideoDownloadManager.sanitizeFileName("Track.m4a", "m4a"))
    }
}
