package org.fossify.phone.views

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.core.content.withStyledAttributes
import org.fossify.commons.helpers.LOWER_ALPHA
import org.fossify.phone.R
import org.fossify.phone.databinding.ViewCallButtonBinding

/** A button of the call page: a symbol over its name, tonal, and filled while what it stands for is on. */
class CallButton(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val binding = ViewCallButtonBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        val padding = resources.getDimensionPixelSize(R.dimen.small_margin)
        setPadding(padding, 0, padding, 0)
        context.withStyledAttributes(attrs, R.styleable.CallButton) {
            setIcon(getResourceId(R.styleable.CallButton_android_src, 0))
            binding.callButtonLabel.text = getText(R.styleable.CallButton_android_text)
        }
    }

    fun setIcon(@DrawableRes icon: Int) = binding.callButtonIcon.setImageResource(icon)

    fun setOn(on: Boolean) = if (on) {
        setColors(R.color.escale_primary, R.color.escale_on_primary)
    } else {
        setColors(R.color.escale_secondary_container, R.color.escale_on_secondary_container)
    }

    fun setColors(@ColorRes background: Int, @ColorRes content: Int) {
        val color = context.getColor(content)
        backgroundTintList = ColorStateList.valueOf(context.getColor(background))
        binding.callButtonIcon.imageTintList = ColorStateList.valueOf(color)
        binding.callButtonLabel.setTextColor(color)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        alpha = if (enabled) 1f else LOWER_ALPHA
    }
}
