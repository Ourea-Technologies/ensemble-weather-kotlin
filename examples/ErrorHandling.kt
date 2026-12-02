// SPDX-License-Identifier: BSD-2-Clause
// Catching errors by type and code, then reading the rate-limit state rather
// than hard-coding limits. Runs with or without OUREA_API_KEY (a free API key,
// 1,000 coordinate forecasts a month).
package examples.errorhandling

import com.oureawx.ensembleweather.kotlin.ApiException
import com.oureawx.ensembleweather.kotlin.ConnectionException
import com.oureawx.ensembleweather.kotlin.EnsembleWeather
import com.oureawx.ensembleweather.kotlin.OutsideCoverageException
import com.oureawx.ensembleweather.kotlin.PermissionException
import com.oureawx.ensembleweather.kotlin.RateLimitException

suspend fun main() {
    val ourea = EnsembleWeather() // reads OUREA_API_KEY, if set

    // A Pro-only option: per-model breakdowns. A free key or no key gets
    // 403 PRO_REQUIRED; a Pro key gets the forecast.
    try {
        ourea.getForecast("or/mt-hood-meadows") { models = true }
        println("Models: served (a Pro key).")
    } catch (e: PermissionException) {
        println("Needs Pro (${e.code}): ${e.message}")
    }

    // A forecast by coordinates. A free key has 1,000 a month; past that the API
    // answers 429 MONTHLY_QUOTA_EXCEEDED until 00:00 UTC on the 1st, and
    // retryAfter says how long that is (the SDK throws at once rather than wait
    // days). With no key it is PRO_REQUIRED, which may name a nearby location
    // that needs no key.
    try {
        ourea.getPointForecast(lat = 45.33, lon = -121.67)
        println("Coordinates: served.")
    } catch (e: RateLimitException) {
        if (e.code == "MONTHLY_QUOTA_EXCEEDED") {
            println("Monthly coordinate allowance used up; resets in ${e.retryAfter}.")
        } else {
            println("Rate limited; retry after ${e.retryAfter}.")
        }
    } catch (e: PermissionException) {
        val near = e.nearestLocation
        if (near != null) {
            println("No key: try ${near.url} (${near.slug}, ${near.distanceKm} km away).")
        } else {
            println("No key (${e.code}): ${e.message}")
        }
    }

    // Coordinates outside the forecast domain (CONUS).
    try {
        ourea.getPointForecast(lat = 51.5, lon = -0.1)
    } catch (e: OutsideCoverageException) {
        println("Outside coverage (${e.code}): ${e.message}")
    } catch (e: PermissionException) {
        println("No key: PRO_REQUIRED comes first (${e.code}).")
    } catch (e: RateLimitException) {
        println("Rate limited (${e.code}); retry after ${e.retryAfter}")
    } catch (e: ApiException) {
        println("API error ${e.status} ${e.code}: ${e.message} (request ${e.requestId})")
    } catch (e: ConnectionException) {
        println("No response: ${e.message}")
    }

    val forecast = ourea.getForecast("or/mt-hood-meadows")
    val limits = forecast.meta.rateLimit ?: ourea.rateLimit.value
    if (limits == null) {
        println("No rate-limit headers on this response (an edge-cacheable one carries none).")
    } else {
        println(
            "Rate limit: ${limits.remaining} of ${limits.limit} left, whole again in ${limits.resetSeconds} s (${limits.policy})",
        )
    }
}
