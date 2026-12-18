package com.lastwave.app.data.local

/** Streaming / download quality tier ids, as stored in settings. */
object StreamingQuality {
    const val DOLBY_ATMOS = 28 // Dolby Atmos Spatial Audio
    const val MAX_HI_RES = 27 // Up to 24-bit / 192 kHz
    const val HI_RES_96 = 7   // Up to 24-bit / 96 kHz
    const val CD_LOSSLESS = 6 // 16-bit / 44.1 kHz FLAC
    const val MP3_320 = 5     // 320 kbps MP3 / AAC High
    const val DATA_SAVER = 4  // 96 kbps HE-AAC Data Saver
    const val YOUTUBE = -1    // YouTube Music standard stream
}
