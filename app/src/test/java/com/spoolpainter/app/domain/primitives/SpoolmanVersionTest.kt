package com.spoolpainter.app.domain.primitives

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpoolmanVersionTest {

    @Test
    fun `0_27 and newer support native tags`() {
        listOf("0.27.0", "0.27.1", "0.27", "0.28.0", "1.0.0", "v0.27.1", "0.27.0-rc1", " 0.27.1 ").forEach {
            assertTrue(it, SpoolmanVersion.supportsNativeTags(it))
        }
    }

    @Test
    fun `older, missing or unparsable versions fail closed`() {
        listOf("0.26.1", "0.22.1", "0.9.9", null, "", "  ", "unknown", "edge", "v").forEach {
            assertFalse("$it", SpoolmanVersion.supportsNativeTags(it))
        }
    }

    @Test
    fun `parse stops at the first non-numeric segment`() {
        assertEquals(listOf(0, 27, 0), SpoolmanVersion.parse("0.27.0-rc1"))
        assertEquals(listOf(0, 27, 1), SpoolmanVersion.parse("v0.27.1"))
        assertNull(SpoolmanVersion.parse("dev"))
    }
}
