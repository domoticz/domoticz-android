package nl.hnogames.domoticz.ui.device.card

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import androidx.annotation.ColorInt
import com.google.android.material.motion.MotionUtils

/**
 * Draws one rectangle from the start edge to [fraction] of the width, mirrored in RTL. It is the level fill of a
 * card and sits behind the card content; the card's rounded content clipping rounds its corners.
 */
class LevelFillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var animator: ValueAnimator? = null

    /** The fraction currently drawn; differs from the target while animating. */
    var displayedFraction: Float = 0f
        private set

    /** The fraction being shown or animated to. */
    var targetFraction: Float = 0f
        private set

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setFillColor(@ColorInt color: Int) {
        if (paint.color != color) {
            paint.color = color
            invalidate()
        }
    }

    /** Shows [fraction] (clamped); [animate] eases there from the displayed value, otherwise it jumps. */
    fun setFraction(fraction: Float, animate: Boolean) {
        val target = LevelFillMath.clamp(fraction)
        animator?.cancel()
        animator = null
        targetFraction = target
        if (!animate || !isAttachedToWindow || target == displayedFraction) {
            displayedFraction = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(displayedFraction, target).apply {
            duration = MotionUtils.resolveThemeDuration(context, com.google.android.material.R.attr.motionDurationMedium2, DEFAULT_DURATION_MS).toLong()
            interpolator = MotionUtils.resolveThemeInterpolator(context, com.google.android.material.R.attr.motionEasingStandard, PathInterpolator(0.4f, 0f, 0.2f, 1f))
            addUpdateListener {
                displayedFraction = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val span = LevelFillMath.span(width.toFloat(), displayedFraction, layoutDirection == LAYOUT_DIRECTION_RTL)
        if (!span.isEmpty) canvas.drawRect(span.left, 0f, span.right, height.toFloat(), paint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        // a cancelled animation must not leave a half-way fill behind
        displayedFraction = targetFraction
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DEFAULT_DURATION_MS = 300
    }
}
