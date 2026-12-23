// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRulesTest {
    private fun both(who: Who) = AutoRules(DirectionRules(true, who), DirectionRules(true, who), ignoreHidden = false)

    @Test
    fun `off by default`() {
        assertFalse(AutoRules().wants(isIncoming = true, "123", isContact = true, isChosen = true))
        assertFalse(AutoRules().wants(isIncoming = false, "123", isContact = true, isChosen = true))
    }

    @Test
    fun `each direction has its own rules`() {
        val rules = AutoRules(incoming = DirectionRules(on = true), outgoing = DirectionRules(on = false))
        assertTrue(rules.wants(isIncoming = true, "123", isContact = false, isChosen = false))
        assertFalse(rules.wants(isIncoming = false, "123", isContact = false, isChosen = false))
    }

    @Test
    fun `hidden numbers can be left out`() {
        val rules = AutoRules(incoming = DirectionRules(on = true), ignoreHidden = true)
        assertFalse(rules.wants(isIncoming = true, "", isContact = false, isChosen = false))
        assertTrue(rules.copy(ignoreHidden = false).wants(isIncoming = true, "", isContact = false, isChosen = false))
    }

    @Test
    fun `only unknown numbers`() {
        assertTrue(both(Who.Unknown).wants(isIncoming = true, "123", isContact = false, isChosen = false))
        assertFalse(both(Who.Unknown).wants(isIncoming = false, "123", isContact = true, isChosen = false))
    }

    @Test
    fun `chosen contacts, or everyone but them`() {
        assertTrue(both(Who.OnlyChosen).wants(isIncoming = true, "123", isContact = true, isChosen = true))
        assertFalse(both(Who.OnlyChosen).wants(isIncoming = true, "123", isContact = true, isChosen = false))
        assertFalse(both(Who.OnlyChosen).wants(isIncoming = true, "", isContact = false, isChosen = false))
        assertFalse(both(Who.ExceptChosen).wants(isIncoming = true, "123", isContact = true, isChosen = true))
        assertTrue(both(Who.ExceptChosen).wants(isIncoming = true, "123", isContact = false, isChosen = false))
    }
}
