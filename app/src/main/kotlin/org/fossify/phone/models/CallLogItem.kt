package org.fossify.phone.models

sealed class CallLogItem {
    data class Date(
        val timestamp: Long,
        val dayCode: String,
    ) : CallLogItem()

    fun getItemId(): Int {
        return when (this) {
            // From the local day, as the calls are grouped: two local days can share one UTC day.
            is Date -> -dayCode.filter(Char::isDigit).toInt()
            is RecentCall -> id
        }
    }
}
