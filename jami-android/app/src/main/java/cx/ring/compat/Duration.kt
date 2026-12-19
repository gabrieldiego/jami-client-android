package cx.ring.compat

import android.icu.text.MeasureFormat
import android.icu.text.MeasureFormat.FormatWidth
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.os.Build
import android.text.format.DateUtils
import androidx.annotation.RequiresApi
import java.util.Locale

// API 23 has no android.icu classes. Keep ICU types out of the caller's
// signatures and show a clock duration instead of bundling ICU on the tablet.
internal fun formatDuration(millis: Long, wide: Boolean): CharSequence =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
        formatIcuDuration(millis, wide)
    } else {
        DateUtils.formatElapsedTime(millis.coerceAtLeast(0) / DateUtils.SECOND_IN_MILLIS)
    }

@RequiresApi(Build.VERSION_CODES.N)
private fun formatIcuDuration(millis: Long, wide: Boolean): CharSequence {
    val width = if (wide) FormatWidth.WIDE else FormatWidth.SHORT
    val formatter = MeasureFormat.getInstance(Locale.getDefault(), width)
    return when {
        millis >= DateUtils.HOUR_IN_MILLIS -> {
            val hours = ((millis + DateUtils.HOUR_IN_MILLIS / 2) / DateUtils.HOUR_IN_MILLIS).toInt()
            formatter.format(Measure(hours, MeasureUnit.HOUR))
        }
        millis >= DateUtils.MINUTE_IN_MILLIS -> {
            val minutes = ((millis + DateUtils.MINUTE_IN_MILLIS / 2) / DateUtils.MINUTE_IN_MILLIS).toInt()
            formatter.format(Measure(minutes, MeasureUnit.MINUTE))
        }
        else -> {
            val seconds = ((millis + DateUtils.SECOND_IN_MILLIS / 2) / DateUtils.SECOND_IN_MILLIS).toInt()
            formatter.format(Measure(seconds, MeasureUnit.SECOND))
        }
    }
}
