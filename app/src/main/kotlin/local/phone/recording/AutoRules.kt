// SPDX-License-Identifier: GPL-3.0-or-later
package local.phone.recording

import kotlinx.serialization.Serializable

/** Whose calls to record. */
enum class Who { Everyone, Unknown, ExceptChosen, OnlyChosen }

/** A contact in a rule: [key] is its lookup key in Android's contacts, or [PRIVATE] and its id in the Contacts app. */
@Serializable
data class ChosenContact(val key: String, val name: String) {
    companion object {
        const val PRIVATE = "private:"
    }
}

/** The rules for the calls of one direction. */
data class DirectionRules(val on: Boolean = false, val who: Who = Who.Everyone, val chosen: List<ChosenContact> = emptyList()) {
    val usesChosen get() = who == Who.ExceptChosen || who == Who.OnlyChosen
}

/** Which calls are recorded on their own. The rules are ShizuCallRecorder's (its RecordingDecisionEngine). */
data class AutoRules(
    val incoming: DirectionRules = DirectionRules(),
    val outgoing: DirectionRules = DirectionRules(),
    val ignoreHidden: Boolean = true,
) {
    fun of(isIncoming: Boolean) = if (isIncoming) incoming else outgoing

    /**
     * @param number Empty when the caller hides it.
     * @param isContact Whether anybody in the contacts has the number.
     * @param isChosen Whether one of them is among the rule's chosen contacts.
     */
    fun wants(isIncoming: Boolean, number: String, isContact: Boolean, isChosen: Boolean): Boolean {
        val rules = of(isIncoming)
        return when {
            !rules.on -> false
            isIncoming && number.isBlank() && ignoreHidden -> false
            else -> when (rules.who) {
                Who.Everyone -> true
                Who.Unknown -> !isContact
                Who.ExceptChosen -> !isChosen
                Who.OnlyChosen -> isChosen
            }
        }
    }
}
