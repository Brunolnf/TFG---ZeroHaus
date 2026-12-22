package com.example.zerohaus

import com.example.zerohaus.ui.theme.Typography
import org.junit.Assert.assertTrue
import org.junit.Test

class TipografiaTest {

    /** OutlinedTextField interpola dos estilos: con em y sp mezclados la app se cierra. */
    @Test
    fun `los 15 estilos llevan el interlineado en em`() {
        val estilos = with(Typography) {
            listOf(
                displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
                titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall,
                labelLarge, labelMedium, labelSmall
            )
        }
        assertTrue(estilos.all { it.lineHeight.isEm })
    }
}
