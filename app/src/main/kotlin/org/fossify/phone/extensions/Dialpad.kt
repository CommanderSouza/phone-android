package org.fossify.phone.extensions

import androidx.core.view.isVisible
import org.fossify.commons.escale.EscaleCards
import org.fossify.phone.databinding.DialpadBinding

private const val COLUMNS = 3

/** The keys that are shown, as one group of cards. */
fun DialpadBinding.drawKeys() {
    val zero = if (dialpadPlusHolder.isVisible) dialpadPlusHolder else dialpad0Holder
    val keys = listOf(
        dialpad1Holder, dialpad2Holder, dialpad3Holder,
        dialpad4Holder, dialpad5Holder, dialpad6Holder,
        dialpad7Holder, dialpad8Holder, dialpad9Holder,
        dialpadAsteriskHolder, zero, dialpadHashtagHolder
    )
    EscaleCards.grid(keys.filter { it.isVisible }, COLUMNS)
}
