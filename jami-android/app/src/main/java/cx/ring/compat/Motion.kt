package cx.ring.compat

import android.animation.ValueAnimator
import android.os.Build

// Legacy devices can render the final conversation layout immediately.
internal fun messageAnimationsEnabled(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ValueAnimator.areAnimatorsEnabled()
