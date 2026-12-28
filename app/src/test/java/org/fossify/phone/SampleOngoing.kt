// SPDX-License-Identifier: GPL-3.0-or-later
package org.fossify.phone

import android.net.Uri
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import org.fossify.phone.helpers.CallManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** Made-up calls that ring or go on, as Android's telecom service would hand them over. */
object SampleOngoing {
    private const val CAN_ALL = Call.Details.CAPABILITY_HOLD or Call.Details.CAPABILITY_SUPPORT_HOLD or Call.Details.CAPABILITY_MUTE or
        Call.Details.CAPABILITY_SEPARATE_FROM_CONFERENCE or Call.Details.CAPABILITY_DISCONNECT_FROM_CONFERENCE

    private var made = 0

    fun call(number: String, state: Int, seconds: Int = 84, account: PhoneAccountHandle? = null, capabilities: Int = CAN_ALL, properties: Int = 0): Call {
        val type = Class.forName("android.telecom.ParcelableCall\$ParcelableCallBuilder")
        val builder = type.getConstructor().newInstance()
        fun set(name: String, value: Any?, parameter: Class<*>) = type.getMethod(name, parameter).invoke(builder, value)
        val id = "sample${made++}"
        set("setId", id, String::class.java)
        set("setState", state, Int::class.java)
        set("setHandle", Uri.fromParts("tel", number, null), Uri::class.java)
        set("setCapabilities", capabilities, Int::class.java)
        set("setProperties", properties, Int::class.java)
        set("setAccountHandle", account, PhoneAccountHandle::class.java)
        set("setConnectTimeMillis", System.currentTimeMillis() - seconds * 1000L, Long::class.java)
        for (list in listOf("setCannedSmsResponses", "setChildCallIds", "setConferenceableCallIds")) set(list, emptyList<String>(), List::class.java)
        val parcelable = type.getMethod("createParcelableCall").invoke(builder)
        val details = Call.Details::class.java.getMethod("createFromParcelableCall", parcelable.javaClass).invoke(null, parcelable)

        // It takes every order, and does nothing.
        val binder = Class.forName("com.android.internal.telecom.IInCallAdapter")
        val adapter = Class.forName("android.telecom.InCallAdapter").getDeclaredConstructor(binder).apply { isAccessible = true }
            .newInstance(ReflectionHelpers.createNullProxy(binder))
        val call = ReflectionHelpers.callConstructor(
            Call::class.java, from(Class.forName("android.telecom.Phone") as Class<Any>, null), from(String::class.java, id),
            from(adapter.javaClass, adapter), from(String::class.java, "org.fossify.phone"), from(Int::class.java, 36),
        )
        ReflectionHelpers.setField(call, "mDetails", details)
        ReflectionHelpers.setField(call, "mState", state)
        ReflectionHelpers.setField(call, "mChildrenCached", true)
        return call
    }

    fun conference(vararg calls: Call): Call {
        val conference = call("", Call.STATE_ACTIVE, 372, capabilities = CAN_ALL or Call.Details.CAPABILITY_MANAGE_CONFERENCE, properties = Call.Details.PROPERTY_CONFERENCE)
        ReflectionHelpers.getField<MutableList<Call>>(conference, "mChildren").addAll(calls)
        return conference
    }

    fun use(vararg calls: Call) {
        clear()
        calls.forEach(CallManager::onCallAdded)
    }

    fun clear() {
        ReflectionHelpers.getStaticField<MutableList<Call>>(CallManager::class.java, "calls").clear()
        ReflectionHelpers.setStaticField(CallManager::class.java, "call", null)
    }
}
