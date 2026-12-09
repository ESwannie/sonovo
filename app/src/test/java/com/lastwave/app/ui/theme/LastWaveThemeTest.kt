package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LastWaveThemeTest {

    @Test
    fun sonovoDarkScheme_usesWineBrandColorsAndMeetsContrast() {
        val scheme = Md3SchemeBuilder.buildSonovoDarkScheme(amoled = false)

        assertThat(scheme.primary).isEqualTo(Color(0xFFDA728A))
        assertThat(scheme.onPrimary).isEqualTo(Color(0xFF2B0812))
        assertThat(scheme.inversePrimary).isEqualTo(Color(0xFF8E2F45))
        assertThat(scheme.surface).isEqualTo(Color(0xFF0D0D0F))
        assertThat(scheme.background).isEqualTo(Color(0xFF0D0D0F))
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.background)).isAtLeast(4.5)
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.surfaceContainerHighest)).isAtLeast(4.5)
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.onPrimary)).isAtLeast(4.5)
        assertThat(Md3SchemeBuilder.contrast(scheme.onPrimaryContainer, scheme.primaryContainer)).isAtLeast(4.5)
    }

    @Test
    fun sonovoDarkScheme_amoled_pureBlackSurfaces() {
        val scheme = Md3SchemeBuilder.buildSonovoDarkScheme(amoled = true)

        assertThat(scheme.primary).isEqualTo(Color(0xFFDA728A))
        assertThat(scheme.onPrimary).isEqualTo(Color(0xFF2B0812))
        assertThat(scheme.background).isEqualTo(Color.Black)
        assertThat(scheme.surface).isEqualTo(Color.Black)
        assertThat(scheme.surfaceContainerLowest).isEqualTo(Color.Black)
    }

    @Test
    fun sonovoLightScheme_usesLogoWineAndMeetsContrast() {
        val scheme = Md3SchemeBuilder.buildSonovoLightScheme()

        assertThat(scheme.primary).isEqualTo(Color(0xFF8E2F45))
        assertThat(scheme.onPrimary).isEqualTo(Color.White)
        assertThat(scheme.inversePrimary).isEqualTo(Color(0xFFDA728A))
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.background)).isAtLeast(4.5)
        assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.onPrimary)).isAtLeast(4.5)
        assertThat(Md3SchemeBuilder.contrast(scheme.onPrimaryContainer, scheme.primaryContainer)).isAtLeast(4.5)
    }
}
