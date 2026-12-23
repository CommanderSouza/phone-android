// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class RecordingTest {
    private fun known(uri: String, at: Long, length: Long = 5) = Recording(uri, "$uri.ogg", "Ana", "123", true, at, length)
    private fun file(uri: String, at: Long, length: Long = 7) = Recording(uri, "$uri.ogg", "$uri.ogg", startedAt = at, length = length)

    @Test
    fun `newest first, and the call's details win over the file's`() {
        val list = mergeRecordings(listOf(known("a", 1), known("c", 3)), listOf(file("a", 9), file("b", 2), file("c", 9))) { false }
        assertEquals(listOf("c", "b", "a"), list.map { it.uri })
        assertEquals(listOf("Ana", "b.ogg", "Ana"), list.map { it.name })
        assertEquals(listOf(5L, 7L, 5L), list.map { it.length })
    }

    @Test
    fun `a length nobody wrote down comes from the file`() {
        assertEquals(7L, mergeRecordings(listOf(known("a", 1, length = 0)), listOf(file("a", 1))) { false }.single().length)
    }

    @Test
    fun `a file of ShizuCallRecorder tells its call`() {
        val name = "20260102_030405.678-0300_out_+5535999990000.ogg"
        val at = Instant.parse("2026-01-02T06:04:05.678Z").toEpochMilli()
        assertEquals(Recording("a", name, "", "+5535999990000", false, at), foundRecording("a", name, 9))
        val hidden = foundRecording("a", "20260102_030405.678+0000_in_ (1).m4a", 9)
        assertEquals("" to true, hidden.number to hidden.incoming)
    }

    @Test
    fun `any other file is shown by its name and date`() {
        for (name in listOf("Lecture.m4a", "20261302_030405.678-0300_in_123.ogg", "20260102_030405_Ana_123_in.ogg")) {
            assertEquals(Recording("a", name, name, startedAt = 9), foundRecording("a", name, 9))
        }
    }

    @Test
    fun `deleted files go, files of an older folder stay`() {
        val list = mergeRecordings(listOf(known("gone", 1), known("elsewhere", 2)), emptyList()) { it.uri == "elsewhere" }
        assertEquals(listOf("elsewhere"), list.map { it.uri })
    }
}
