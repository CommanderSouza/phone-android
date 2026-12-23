// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class FileNamesTest {
    private val at = LocalDateTime.of(2026, 1, 2, 3, 4, 5)

    private fun name(pattern: String = FileNames.DEFAULT, name: String = "Ana Silva", number: String = "+5535999990000", incoming: Boolean = true) =
        FileNames.format(pattern, at, name, number, incoming)

    @Test
    fun `the default pattern`() {
        assertEquals("20260102_030405_Ana Silva_+5535999990000_in", name())
        assertEquals("20260102_030405_+5535999990000_out", name(name = "+5535999990000", incoming = false))
        assertEquals("20260102_030405_in", name(name = "", number = ""))
    }

    @Test
    fun `parts of the date`() {
        assertEquals("2026-01-02 03h04m05", name("{date:year}-{date:month}-{date:day} {date:hours}h{date:minutes}m{date:seconds}"))
    }

    @Test
    fun `nothing leaves the folder or breaks the file system`() {
        assertEquals("A_B_C_in", name("{caller_name}_{direction}", name = "../A/B\\C:\n"))
        assertEquals("20260102_030405", name("{caller_name}", name = "", number = ""))
        assertEquals("20260102_030405", name(" . "))
    }

    @Test
    fun `tags in a name and unknown tags stay as they are`() {
        assertEquals("{date}_{sim_slot}", name("{caller_name}_{sim_slot}", name = "{date}"))
    }

    @Test
    fun `long names are cut between letters`() {
        val long = name("{caller_name}", name = "\uD83D\uDE00".repeat(100))
        assertTrue(long.toByteArray().size <= 200)
        assertEquals("\uD83D\uDE00".repeat(50), long)
    }
}
