package com.sureshsoudararajan.yaazh.core.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeGeneratorTest {
    @Test
    fun `buildUpiPaymentUri encodes payee details cleanly`() {
        val uri = QrCodeGenerator.buildUpiPaymentUri("sureshsoundararajan18@ptyes", "Suresh Soundararajan")
        assertEquals("upi://pay?pa=sureshsoundararajan18%40ptyes&pn=Suresh%20Soundararajan&cu=INR", uri)
    }

    @Test
    fun `encodeUtf8 produces valid QR matrix with finder patterns`() {
        val uri = QrCodeGenerator.buildUpiPaymentUri("sureshsoundararajan18@ptyes", "Suresh Soundararajan")
        val matrix = QrCodeGenerator.encodeUtf8(uri)
        assertTrue(matrix.size >= 21)
        // Top-left finder pattern corners and white separator
        assertTrue(matrix[0, 0])
        assertTrue(matrix[6, 0])
        assertTrue(matrix[0, 6])
        assertTrue(matrix[3, 3])
        assertFalse(matrix[7, 0])
    }
}
