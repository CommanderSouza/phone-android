package org.fossify.phone.extensions

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import androidx.appcompat.content.res.AppCompatResources
import org.fossify.commons.escale.avatarColors
import org.fossify.phone.R

/** The person stands in the middle half of the circle. */
private const val INSET_PARTS = 4

/** For a [caller] with no name to take a letter from, which is a number or [unknown]; null for one with a name. */
fun Context.getPersonIcon(caller: String, unknown: Boolean, size: Int = resources.getDimensionPixelSize(R.dimen.list_icon_size_medium)): Drawable? {
    if (!unknown && caller.firstOrNull()?.isLetter() == true) return null
    val colors = avatarColors(caller)
    val circle = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(colors.background)
    }
    val person = AppCompatResources.getDrawable(this, R.drawable.ic_person_vector)!!.mutate()
    person.setTint(colors.content)
    return LayerDrawable(arrayOf(circle, person)).apply {
        setLayerSize(0, size, size)
        val inset = size / INSET_PARTS
        setLayerInset(1, inset, inset, inset, inset)
    }
}
