package com.lastwave.app.data.soundcloud

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SoundCloudApiParsingTest {

    @Test
    fun `parseSoundCloudTrack extracts metadata, artwork, preview flag, and transcodings`() {
        val json = """
            {
              "id": 987654321,
              "title": "Sunset Dub",
              "permalink_url": "https://soundcloud.com/producer/sunset-dub",
              "artwork_url": "https://i1.sndcdn.com/artworks-111-large.jpg",
              "duration": 185000,
              "policy": "SNIP",
              "track_authorization": "eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9.token",
              "user": { "id": 55, "username": "Producer X", "avatar_url": "https://i1.sndcdn.com/avatars-55-large.jpg" },
              "media": {
                "transcodings": [
                  {
                    "url": "https://api-v2.soundcloud.com/media/soundcloud:tracks:987654321/abc/stream/hls",
                    "preset": "opus_0_0",
                    "snipped": true,
                    "quality": "sq",
                    "format": { "protocol": "hls", "mime_type": "audio/ogg; codecs=\"opus\"" }
                  }
                ]
              }
            }
        """.trimIndent()

        val track = parseSoundCloudTrackJson(json)
        assertThat(track).isNotNull()
        assertThat(track!!.id).isEqualTo(987654321L)
        assertThat(track.title).isEqualTo("Sunset Dub")
        assertThat(track.artist).isEqualTo("Producer X")
        assertThat(track.artistId).isEqualTo(55L)
        assertThat(track.highResArtworkUrl).isEqualTo("https://i1.sndcdn.com/artworks-111-t500x500.jpg")
        assertThat(track.isPreview).isTrue()
        assertThat(track.trackAuthorization).isEqualTo("eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9.token")
        assertThat(track.transcodings).hasSize(1)
        assertThat(track.transcodings.first().protocol).isEqualTo("hls")
    }

    @Test
    fun `parseSoundCloudStreamCollection separates original posts and reposts`() {
        val json = """
            {
              "collection": [
                {
                  "type": "track",
                  "created_at": "2026-12-01T10:00:00Z",
                  "user": { "username": "Artist One" },
                  "track": {
                    "id": 101,
                    "title": "Original Track",
                    "permalink_url": "https://soundcloud.com/a/original",
                    "duration": 200000,
                    "user": { "username": "Artist One" }
                  }
                },
                {
                  "type": "track-repost",
                  "created_at": "2026-12-01T09:00:00Z",
                  "user": { "username": "Curator DJ" },
                  "track": {
                    "id": 202,
                    "title": "Reposted Gem",
                    "permalink_url": "https://soundcloud.com/b/reposted",
                    "duration": 240000,
                    "user": { "username": "Artist Two" }
                  }
                }
              ]
            }
        """.trimIndent()

        val items = parseSoundCloudStreamCollection(json)
        assertThat(items).hasSize(2)
        assertThat(items[0].isRepost).isFalse()
        assertThat(items[0].track.id).isEqualTo(101L)
        assertThat(items[1].isRepost).isTrue()
        assertThat(items[1].reposterName).isEqualTo("Curator DJ")
        assertThat(items[1].track.artist).isEqualTo("Artist Two")
    }

    @Test
    fun `selectBestSoundCloudTranscoding prefers non-snipped progressive, then hls opus, then hls mp3`() {
        val snippedProg = SoundCloudTranscoding(
            url = "https://cdn/snipped",
            preset = "mp3_0_1",
            protocol = "progressive",
            mimeType = "audio/mpeg",
            snipped = true,
        )
        val hlsMp3 = SoundCloudTranscoding(
            url = "https://cdn/hls-mp3",
            preset = "mp3_0_1",
            protocol = "hls",
            mimeType = "audio/mpeg",
            snipped = false,
        )
        val hlsOpus = SoundCloudTranscoding(
            url = "https://cdn/hls-opus",
            preset = "opus_0_0",
            protocol = "hls",
            mimeType = "audio/ogg; codecs=\"opus\"",
            snipped = false,
        )
        val progMp3 = SoundCloudTranscoding(
            url = "https://cdn/prog-mp3",
            preset = "mp3_0_1",
            protocol = "progressive",
            mimeType = "audio/mpeg",
            snipped = false,
        )

        assertThat(selectBestSoundCloudTranscoding(listOf(snippedProg, hlsMp3, hlsOpus, progMp3)))
            .isEqualTo(progMp3)
        assertThat(selectBestSoundCloudTranscoding(listOf(snippedProg, hlsMp3, hlsOpus)))
            .isEqualTo(hlsOpus)
        assertThat(selectBestSoundCloudTranscoding(listOf(snippedProg, hlsMp3)))
            .isEqualTo(hlsMp3)
        assertThat(selectBestSoundCloudTranscoding(listOf(snippedProg)))
            .isEqualTo(snippedProg)
        assertThat(selectBestSoundCloudTranscoding(emptyList())).isNull()
    }

    @Test
    fun `rankSoundCloudTranscodings prefers aac_160k over broken audio mpegurl abr_sq`() {
        val abr404 = SoundCloudTranscoding(
            url = "https://cdn/abr",
            preset = "abr_sq",
            protocol = "hls",
            mimeType = "audio/mpegurl",
            quality = "sq",
            snipped = false,
        )
        val aac96 = SoundCloudTranscoding(
            url = "https://cdn/aac96",
            preset = "aac_96k",
            protocol = "hls",
            mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            quality = "lq",
            snipped = false,
        )
        val aac160 = SoundCloudTranscoding(
            url = "https://cdn/aac160",
            preset = "aac_160k",
            protocol = "hls",
            mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            quality = "sq",
            snipped = false,
        )

        val ranked = rankSoundCloudTranscodings(listOf(abr404, aac96, aac160))
        assertThat(ranked).containsExactly(aac160, aac96, abr404).inOrder()
    }

    @Test
    fun `parseSoundCloudUserJson parses profile, banner visual, counts, and verified badge`() {
        val json = """
            {
              "id": 884422,
              "username": "Kaytranada",
              "full_name": "Louis Kevin Celestin",
              "avatar_url": "https://i1.sndcdn.com/avatars-884422-large.jpg",
              "description": "Producer & DJ",
              "followers_count": 512000,
              "track_count": 94,
              "playlist_count": 12,
              "permalink_url": "https://soundcloud.com/kaytranada",
              "verified": true,
              "visuals": {
                "visuals": [
                  { "visual_url": "https://i1.sndcdn.com/visuals-884422-banner.jpg" }
                ]
              }
            }
        """.trimIndent()

        val user = parseSoundCloudUserJson(json)
        assertThat(user).isNotNull()
        assertThat(user!!.id).isEqualTo(884422L)
        assertThat(user.username).isEqualTo("Kaytranada")
        assertThat(user.highResAvatarUrl).isEqualTo("https://i1.sndcdn.com/avatars-884422-t500x500.jpg")
        assertThat(user.bannerUrl).isEqualTo("https://i1.sndcdn.com/visuals-884422-banner.jpg")
        assertThat(user.followersCount).isEqualTo(512000)
        assertThat(user.trackCount).isEqualTo(94)
        assertThat(user.verified).isTrue()
        assertThat(parseSoundCloudUserId("sc_user:884422")).isEqualTo(884422L)
        assertThat(parseSoundCloudUserId("UCabc123")).isNull()
    }
}
