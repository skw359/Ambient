package com.ambient.launcher.ui.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ambient.launcher.data.ClockFormat
import com.ambient.launcher.data.DateStyle
import kotlinx.coroutines.awaitCancellation
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Current time, updated by the system's minute tick (ACTION_TIME_TICK) and time/zone changes
 * while the home screen is at least STARTED. There is no polling loop and nothing runs while
 * another app is in front.
 */
@Composable
fun rememberMinuteClock(): State<Long> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(System.currentTimeMillis(), context, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            value = System.currentTimeMillis()
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    value = System.currentTimeMillis()
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
            }
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(receiver, filter)
            }
            try {
                awaitCancellation()
            } finally {
                context.unregisterReceiver(receiver)
            }
        }
    }
}

object TimeText {
    fun clock(now: Long, format: ClockFormat, system24h: Boolean): String {
        val use24 = when (format) {
            ClockFormat.SYSTEM -> system24h
            ClockFormat.H24 -> true
            ClockFormat.H12 -> false
        }
        val t = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault())
        val h = if (use24) t.hour else (t.hour % 12).let { if (it == 0) 12 else it }
        return "$h:${t.minute.toString().padStart(2, '0')}"
    }

    fun datePattern(style: DateStyle, locale: Locale = Locale.getDefault()): String = when (style) {
        DateStyle.SYSTEM -> DateFormat.getBestDateTimePattern(locale, "MMMd")
        DateStyle.WEEKDAY_DAY_MONTH -> "EEEE d MMMM"
        DateStyle.WEEKDAY_MONTH_DAY -> "EEEE, MMMM d"
        DateStyle.SHORT -> DateFormat.getBestDateTimePattern(locale, "EEEMMMd")
    }

    fun date(now: Long, style: DateStyle, locale: Locale = Locale.getDefault()): String = format(now, datePattern(style, locale), locale)

    fun dateWithWeekday(now: Long, style: DateStyle, locale: Locale = Locale.getDefault()): String {
        val pattern = if (style == DateStyle.SYSTEM) DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd") else datePattern(style, locale)
        return format(now, pattern, locale)
    }

    fun remaining(ms: Long): String {
        val minutes = ((ms + 59_999) / 60_000).coerceAtLeast(1)
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0L -> "$m min left"
            m == 0L -> "$h hr left"
            else -> "$h hr $m min left"
        }
    }

    private fun format(now: Long, pattern: String, locale: Locale): String =
        DateTimeFormatter.ofPattern(pattern, locale)
            .format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))

    fun system24h(context: Context) = DateFormat.is24HourFormat(context)
}
