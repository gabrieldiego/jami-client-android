package cx.ring.adapters

import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

internal fun View.applyMessageBubbleCorners(
    @DrawableRes templateResId: Int,
    uniformCorners: Boolean
): GradientDrawable {
    val bubble = background.mutate() as GradientDrawable
    // Marshmallow can only set radii. Keep the attachment's XML corners.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return bubble
    val template = ContextCompat.getDrawable(context, templateResId) as GradientDrawable

    // Some Android versions try to clone a null array for uniform corners.
    val radii = if (uniformCorners) null else template.cornerRadii
    if (radii == null) {
        bubble.cornerRadius = template.cornerRadius
    } else {
        bubble.cornerRadii = radii
    }
    return bubble
}
