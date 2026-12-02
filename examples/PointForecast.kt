// SPDX-License-Identifier: BSD-2-Clause
// A forecast at coordinates with an elevation: the top of Mt. Hood's Palmer
// snowfield, which no named location covers, with a free API key. Make one at
// https://oureawx.com/account and set OUREA_API_KEY; without one this says so.
package examples.pointforecast

import com.oureawx.ensembleweather.kotlin.EnsembleWeather
import com.oureawx.ensembleweather.kotlin.lengthLabel
import com.oureawx.ensembleweather.kotlin.temperatureLabel

suspend fun main() {
    val key = System.getenv("OUREA_API_KEY") // free API key, 1,000 coordinate forecasts a month
    if (key.isNullOrBlank()) {
        println("PointForecast: set OUREA_API_KEY to your free API key to run this example.")
        return
    }
    val ourea = EnsembleWeather { apiKey = key }
    val forecast = ourea.getPointForecast(lat = 45.3735, lon = -121.6959, elevationM = 2600.0) { maxHours = 48 }

    val point = forecast.point
    if (point != null) {
        println(
            "Forecast at ${point.lat}, ${point.lon} (${point.elevation} ${forecast.units.lengthLabel}, from ${point.elevationSource})",
        )
    }
    for (hour in forecast.forecast.timeseries
        .orEmpty()
        .take(6)) {
        val t = hour.ensemble.temperature
        println("  ${hour.validTime}  median ${t.median} ${forecast.units.temperatureLabel}, ${hour.conditionText}")
    }
}
