package com.ambient.launcher.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ambient.launcher.ui.components.WeatherIcon
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientType
import com.ambient.launcher.weather.WeatherSnapshot

/** "Dec 14 · ☼ 24°" */
@Composable
fun DateWeatherLine(
    date: String,
    weather: WeatherSnapshot?,
    temperature: String?,
    modifier: Modifier = Modifier,
    /** False folds the weather away (the song takes its place); it animates both ways. */
    weatherVisible: Boolean = true,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicText(date, style = AmbientType.dateEmphasis)
        if (weather != null && temperature != null) {
            AnimatedVisibility(weatherVisible) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Separator()
                    WeatherIcon(weather.kind, weather.isDay, Modifier.size(17.dp), AmbientColors.textSecondary)
                    Spacer(Modifier.width(6.dp))
                    BasicText(temperature, style = AmbientType.dateRegular)
                }
            }
        }
    }
}

@Composable
internal fun Separator() {
    BasicText(" · ", style = AmbientType.dateRegular.copy(color = AmbientColors.separator), modifier = Modifier.padding(horizontal = 3.dp))
}
