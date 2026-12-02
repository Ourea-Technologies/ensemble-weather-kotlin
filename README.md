# ensemble-weather-kotlin

Official Kotlin SDK for the [Ourea](https://oureawx.com) probabilistic weather API.

[![CI](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/actions/workflows/ci.yml?query=branch%3Amain)
[![Security](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/actions/workflows/security.yml/badge.svg?branch=main)](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/actions/workflows/security.yml?query=branch%3Amain)
[![Maven Central](https://img.shields.io/maven-central/v/com.oureawx/ensemble-weather-kotlin)](https://central.sonatype.com/artifact/com.oureawx/ensemble-weather-kotlin)
[![JVM 11+ / Android 24+](https://img.shields.io/badge/JVM-11%2B%20%7C%20Android%20API%2024%2B-informational)](#supported-versions)
[![License: BSD-2-Clause](https://img.shields.io/badge/license-BSD--2--Clause-blue)](LICENSE)
[![Docs](https://img.shields.io/badge/docs-docs.oureawx.com-informational)](https://docs.oureawx.com/kotlin)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/Ourea-Technologies/ensemble-weather-kotlin/badge)](https://scorecard.dev/viewer/?uri=github.com/Ourea-Technologies/ensemble-weather-kotlin)

Ensemble forecasts for the contiguous United States, blended from up to five
weather models, with every hour's full distribution. Coroutines throughout:
every call is a `suspend` function, lists are `Flow`s, and cancelling the caller
cancels the request. The only dependencies are kotlinx-coroutines and
kotlinx-serialization.

## Install

```kotlin
dependencies {
    implementation("com.oureawx:ensemble-weather-kotlin:0.1.0")
}
```

## Quickstart

A forecast at any coordinates in the forecast domain (CONUS), with a free API
key. Create an account at https://oureawx.com/register, then make a key at
https://oureawx.com/account, and set it:

```sh
export OUREA_API_KEY=ow_...
```

This is [`examples/PointForecast.kt`](examples/PointForecast.kt), which CI runs
on every change:

```kotlin
// A forecast at coordinates with an elevation: the top of Mt. Hood's Palmer
// snowfield, which no named location covers, with a free API key. Make one at
// https://oureawx.com/account and set OUREA_API_KEY; without one this says so.

import com.oureawx.ensembleweather.kotlin.Client
import com.oureawx.ensembleweather.kotlin.lengthLabel
import com.oureawx.ensembleweather.kotlin.temperatureLabel

suspend fun main() {
    val key = System.getenv("OUREA_API_KEY") // free API key, 1,000 coordinate forecasts a month
    if (key.isNullOrBlank()) {
        println("PointForecast: set OUREA_API_KEY to your free API key to run this example.")
        return
    }
    val ourea = Client { apiKey = key }
    val forecast = ourea.getPointForecast(lat = 45.3735, lon = -121.6959, elevationM = 2600.0) { maxHours = 48 }

    val point = forecast.point
    if (point != null) {
        println(
            "Forecast at ${point.lat}, ${point.lon} (${point.elevation} ${forecast.units.lengthLabel}, from ${point.elevationSource})",
        )
    }
    for (hour in forecast.series.timeseries
        .orEmpty()
        .take(6)) {
        val t = hour.ensemble.temperature
        println("  ${hour.validTime}  median ${t.median} ${forecast.units.temperatureLabel}, ${hour.conditionText}")
    }
}
```

A free key gets **1,000 forecasts by coordinates per UTC calendar month**.
Past that, the call throws `RateLimitException` with `code ==
"MONTHLY_QUOTA_EXCEEDED"` (a 429) until 00:00 UTC on the 1st; its `retryAfter`
is the time until then. A Pro key is unmetered.

### No key: named locations

No signup and no key: forecasts for named locations (ski areas, passes, towns)
are open to anonymous calls. This is
[`examples/Quickstart.kt`](examples/Quickstart.kt):

```kotlin
// Quickstart: an anonymous forecast for Mt. Hood Meadows, Oregon (no API key).
// Prints the next 24 hours' temperature as a p10-p90 range, and the chance of
// at least 6 in (15 cm) of snow in the next 24 hours.
import com.oureawx.ensembleweather.kotlin.Client
import com.oureawx.ensembleweather.kotlin.Variable
import com.oureawx.ensembleweather.kotlin.atLeast
import com.oureawx.ensembleweather.kotlin.inches
import com.oureawx.ensembleweather.kotlin.temperatureLabel
import com.oureawx.ensembleweather.kotlin.within
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.hours

suspend fun main() {
    val ourea = Client()
    val forecast =
        ourea.getForecast("or/mt-hood-meadows") {
            chance(Variable.Snowfall atLeast 6.inches within 24.hours)
        }

    println("${forecast.location.name}: temperature over the next 24 h (p10 to p90)")
    val hours = forecast.series.timeseries.orEmpty()
    for (hour in hours.take(25)) {
        val range = hour.ensemble.temperature.p10ToP90 ?: continue
        println("  ${hour.validTime}  ${range.low} to ${range.high} ${forecast.units.temperatureLabel}")
    }

    val snow = forecast.probabilities?.firstOrNull()
    val chance = snow?.value
    if (snow != null && chance != null) {
        val percent = (chance * 100).roundToInt()
        println("Chance of 6 in (15 cm) or more of snow in the next 24 h: $percent% (${snow.members} members)")
    } else {
        println("The chance of 6 in of snow is not available for this window yet.")
    }
}
```

On the JVM (11+) that is all. **On Android**, pass the HTTP client you already
have (Android has no `java.net.http`); see [Android](#android).

## Authentication

Pass a key in the builder, or set the `OUREA_API_KEY` environment variable:

```kotlin
val ourea = Client { apiKey = "ow_..." } // or: OUREA_API_KEY=ow_... in the environment
```

|                                                      | Anonymous                  | Free key                   | Pro key                                                               |
| ---------------------------------------------------- | -------------------------- | -------------------------- | --------------------------------------------------------------------- |
| Named-location forecasts, current conditions, alerts | 10-day horizon, latest run | 10-day horizon, latest run | 15-day horizon, past runs, per-model breakdowns, all member variables |
| Forecasts at any coordinates (`getPointForecast`)    | no                         | 1,000 a month              | yes, unmetered                                                        |
| Current conditions and alerts at coordinates         | no                         | no                         | yes                                                                   |
| Search and catalog                                   | yes                        | yes                        | yes, larger list budgets                                              |

A free key's 1,000 forecasts by coordinates are per UTC calendar month and
shared by the account's keys; past them the API answers
`429 MONTHLY_QUOTA_EXCEEDED` until the month turns. A key on a Plus or Founder
account is a free key for this allowance. Get a key: create an account at
https://oureawx.com/register, then make a key at https://oureawx.com/account.
See [pricing](https://oureawx.com/pricing). Search, catalog details and
attribution are always sent **without** the key, even when you have one, so every
caller shares one edge-cache entry; catalog list pages and forecasts are sent
with it. Set `sendKeyOnOpenRoutes = true` to attribute every request to your key.
The key is never logged, never in an error or `toString`, and never sent to
another host on a redirect. In an app, keep your key on your server.

## Probabilities, not single numbers

Every forecast value is a distribution (`Quantiles`: `mean`, `p10`, `p25`,
`p50`, `p75`, `p90`, `min`, `max`). Ask the server for the probabilities and
totals you need:

```kotlin
// The chance of a threshold over a window, answered with its reference class.
val f =
    ourea.getForecast("or/mt-hood-meadows") {
        chance(
            Variable.Snowfall atLeast 12.inches within 72.hours,
            Variable.Temperature atMost 32.fahrenheit within (6.hours..18.hours) using Aggregation.All,
        )
        total(Variable.Snowfall totalWithin 72.hours)
    }
for (p in f.probabilities.orEmpty()) {
    println("${p.variable} ${p.op} ${p.threshold} h${p.windowStartHours}-${p.windowEndHours}: ${p.value} (${p.members} members)")
}

// A storm total: the distribution of each member's own total over the window.
val storm = f.windowTotals?.first()?.quantiles // null when the run does not cover the window

// Quantiles: only the ranges the server serves, by name.
val spread = f.series.timeseries?.first()?.ensemble?.temperature?.p10ToP90
```

The SDK never sums, averages or interpolates quantiles, and never derives a
probability from them: the server computes every probability and window total
from the full ensemble (summing hourly quantiles gives a wrong storm total).
A threshold in another unit (`6.inches` on a metric request) is converted
exactly before sending; response values are always in the request's units.
Answers are matched to your terms by the `term` the server echoes and come back
in the order you asked; a `null` probability is never 0, and its `nullReason`
says why (`window_not_covered`, `too_few_members`, `variable_unavailable`). Wind
direction is circular: each hour's `ensemble.windDirection` is a `CircularStats`
(mean, spread and the clockwise 50 % and 90 % sectors, whose `to` may be less
than `from`), not quantiles. More at
[docs.oureawx.com/concepts/probabilities](https://docs.oureawx.com/concepts/probabilities).

## More examples

| Example                                                   | Shows                                                                   |
| --------------------------------------------------------- | ----------------------------------------------------------------------- |
| [`PointForecast.kt`](examples/PointForecast.kt)           | the quickstart above: a forecast at coordinates with elevation (free key from `OUREA_API_KEY`) |
| [`Quickstart.kt`](examples/Quickstart.kt)                 | a named location, anonymous (no key)                                    |
| [`ChanceOfSnow.kt`](examples/ChanceOfSnow.kt)             | several `chance` terms in one call, with their windows and member counts |
| [`StormTotal.kt`](examples/StormTotal.kt)                 | `total` window distributions for precipitation and snowfall             |
| [`SearchAndCatalog.kt`](examples/SearchAndCatalog.kt)     | search, then page through the catalog as a `Flow`                       |
| [`CurrentAndAlerts.kt`](examples/CurrentAndAlerts.kt)     | current conditions and active alerts for a location                     |
| [`ErrorHandling.kt`](examples/ErrorHandling.kt)           | `PRO_REQUIRED` on a Pro-only option (`models = true`), recognising `MONTHLY_QUOTA_EXCEEDED`, an out-of-coverage error; reading rate-limit state |
| [`Units.kt`](examples/Units.kt)                           | the same forecast in metric and imperial                                |
| [`SnowReport.kt`](examples/SnowReport.kt)                 | `explore` rankings, the season to date and the snowpack forecast        |

Run them all against a local mock of the API with `./gradlew runExamples`, or
serve the mock with `./gradlew :mock-server:run` and point an example at it with
`OUREA_BASE_URL=http://127.0.0.1:8787`.

## Operations

One method per API operation (BEHAVIOR.md section 3); every list also has a `Flow`
that follows the cursor.

| Method                                                        | Operation                                                  |
| ------------------------------------------------------------- | ---------------------------------------------------------- |
| `getForecast("or/mt-hood-meadows")`, `getPointForecast(lat, lon)` | `getLocationForecast`, `getPointForecast`              |
| `getCurrent(location)`, `getPointCurrent(lat, lon)`           | `getCurrentConditions`, `getCurrentByCoordinates`          |
| `getAlerts(location)`, `getPointAlerts(lat, lon)`             | `getLocationAlerts`, `getAlertsByCoordinates`              |
| `getNearby(location)`, `getPointNearby(lat, lon)`             | `getNearbyLocations`, `getNearbyByCoordinates`             |
| `searchLocations(q)` (open route)                             | `searchLocations`                                          |
| `getLocationsPage(state)`, `locations(state)`                 | `getAllLocations`, `getLocations`                          |
| `getCatalogLocationsPage()`, `catalogLocations()`, `getCatalogLocation(slug)` | `listCatalogLocations`, `getCatalogLocation` |
| `getCatalogStationsPage()`, `catalogStations()`, `getCatalogStation(slug)` | `listCatalogStations`, `getCatalogStation`      |
| `getRuns()`, `runs()`                                         | `getAvailableRuns`                                         |
| `explore(metric)`, `exploreItems(metric)`                     | `explore`: places ranked by a metric (`ExploreMetric.Snow5d`) |
| `getComposition()` (open route)                               | `getComposition`: the blend's models and members           |
| `getSeason(location)`                                         | `getLocationSeason`: observed season-to-date precipitation |
| `getSnowTrend(location)` (Plus or Pro)                        | `getLocationSnowTrend`: each recent run's daily snowfall   |
| `getSnowpack(location)`, `getSnowpackPlume(location)` (beta)  | `getLocationSnowpack`, `getLocationSnowpackPlume`          |
| `getAlertOutlines()`, `getAvalancheZones()` (GeoJSON)         | `getAlertOutlines`, `getAvalancheZones`                    |
| `getAttribution()` (open route)                               | `getAttribution`                                           |

`members = Members.Plume` on a forecast returns the plume view
(`series.plume`: each model's members in columns) instead of the hourly series.
`near` (`LatLon`) and `bbox` (`BoundingBox`) are numbers the SDK checks and
sends with literal commas. The two GeoJSON bodies keep the API's keys and their
geometry untouched (`coordinates` is the raw JSON), so they go straight to a map
library.

## Names that differ from the API's JSON

A JSON field whose name repeats a word of its own type has a shorter name here,
the same in every Ourea SDK (BEHAVIOR.md section 3.0); its reference doc starts
with "(JSON `wire`)". Every other field is its JSON name in camelCase.

| Type                                                   | JSON                                               | Kotlin                                      |
| ------------------------------------------------------ | -------------------------------------------------- | ------------------------------------------- |
| `ForecastResponse`                                     | `forecast`, `elevation_forecasts`                  | `series`, `elevations`                      |
| `CurrentResponse`                                      | `current`                                          | `now`                                       |
| `CurrentConditions`                                    | `condition`, `condition_text`, `condition_icon`    | `code`, `text`, `icon`                      |
| `CurrentStation`, `MemberForecast`                     | `station_id`, `member_id`                          | `id`                                        |
| `ProbabilityResult`                                    | `probability`                                      | `value`                                     |
| `ProbabilityThresholds`                                | `daily_precipitation_probability`, `daily_precipitation_occurrence_probability`, `daily_snow_probability` | `dailyPrecipitation`, `dailyPrecipitationOccurrence`, `dailySnow` |
| `WindowTotal`                                          | `window_start_hours`, `window_end_hours`           | `startHours`, `endHours`                    |
| `ModelMembers` (an hour's `members[]`)                 | `members`                                          | `items`                                     |
| `MemberPlume`                                          | `members`                                          | `pool`                                      |
| `AlertsResponse`                                       | `alerts`, `alert_count`                            | `items`, `count`                            |
| `LocationsResponse`, `RunsResponse`                    | `locations`, `runs`                                | `items`                                     |
| `NearbyLocationsResponse`                              | `location`, `locations`                            | `origin`, `items`                           |
| `NearbyPointResponse`                                  | `locations`                                        | `items`                                     |
| `ElevationForecast`, `ElevationSummary`, `SnowTrendElevation` | `elevation`                                 | `height`                                    |
| `PublicCatalogElevation`                               | `elevation_m`                                      | `heightM`                                   |
| `PublicCatalogStation`, `PublicCatalogStationDetail`   | `source_station_id`, `station_status`, `station_url` | `sourceId`, `status`, `url`               |
| `PublicCatalogNearbyStation`                           | `station_status`                                   | `status`                                    |
| `CatalogTemplateSummary`                               | `template_variant`                                 | `variant`                                   |
| `CatalogResolvedEntry`                                 | `resolved_locale`                                  | `locale`                                    |
| `SensorObservation`                                    | `observation_time`                                 | `observedAt`                                |
| `PassHour`                                             | `snow_level_above_pass`                            | `snowLevelMargin`                           |
| `PassStatusSegment`                                    | `status`, `status_text`                            | `state`, `text`                             |
| `AvalancheForecast`                                    | `forecast_url`                                     | `url`                                       |
| `SeasonTotal`                                          | `total`                                            | `amount`                                    |
| `SnowTrendDay`                                         | `snow`                                             | `amount`                                    |

Two names follow Kotlin rather than the JSON: `default` is `isDefault`, and an
alert outline's `class` is `alertClass`. GeoJSON is never renamed: an avalanche
zone's `properties.forecast_url` is `AvalancheZoneProperties.forecastUrl`.

## Errors, retries and rate limits

Every error is an `OureaException`, a sealed hierarchy you can catch by
type or `when` over. HTTP errors are `ApiException`s carrying `status`, `code`
(verbatim, even when new), `message`, `requestId`, `rateLimit`, `docUrl` (the
code's entry on the docs errors page) and, on a 400 about one parameter, `param`;
the `PRO_REQUIRED` an anonymous coordinate request gets may name a
`nearestLocation` that answers without a key:

| Type                        | When                                                                 |
| --------------------------- | -------------------------------------------------------------------- |
| `AuthenticationException`   | invalid or missing key (401)                                         |
| `PermissionException`       | your plan does not allow it: `PRO_REQUIRED`, `PLUS_REQUIRED` (403)   |
| `NotFoundException`         | no such location or route (404, 410)                                 |
| `InvalidRequestException`   | the server rejected a parameter (400)                                |
| `OutsideCoverageException`  | `OUTSIDE_COVERAGE` (404): the point is outside the domain            |
| `RateLimitException`        | over a budget (429), including `MONTHLY_QUOTA_EXCEEDED`; `retryAfter` says how long to wait |
| `UnavailableException`      | the server could not answer (5xx)                                    |
| `ConnectionException`       | no response: DNS, TLS, reset, or the 30 s per-attempt timeout        |
| `ResponseFormatException`   | a 2xx body the SDK cannot read, or an answer missing a term you asked |
| `UsageException`            | refused before sending: an invalid term, location, `near` or `bbox`  |

```kotlin
try {
    ourea.getPointForecast(lat = 51.5, lon = -0.1)
} catch (e: OutsideCoverageException) {
    println("${e.code}: ${e.message}")
}
```

Connection errors (except TLS verification failures), 429, 502, 503 and 504 are
retried up to `maxRetries` (default 2) times, waiting exactly `Retry-After` (sent
on 429, 503 and 504) when the server sends one of 60 s or less (more than that is thrown at once, so a
`MONTHLY_QUOTA_EXCEEDED`, whose `Retry-After` runs to the end of the month, is not waited out), else
full-jitter backoff from 0.5 s up to 8 s. Nothing else is retried. Cancelling the
calling coroutine cancels the request and any wait.

Each response has a `meta` with its `rateLimit` (`limit`, `remaining`,
`resetSeconds`, `policy` from the `RateLimit-*` headers), `requestId` and
`revalidated`; `ourea.rateLimit` is a `StateFlow` of the latest. Read them rather
than hard-coding limits. Repeated calls revalidate a local ETag cache (on by
default; `cache = null` turns it off, or pass your own `ResponseCache`), so an
unchanged forecast costs a `304`.

## Android

The SDK is Android-friendly (minSdk 24): no JVM-only API in its public surface,
and Animal Sniffer checks the library against the Android API 24 signatures.
Android has no `java.net.http`, so pass a transport built on your own OkHttp or
Ktor; the SDK does the rest (canonical URLs, redirects, retries, cache):

```kotlin
// OkHttp 5 (com.squareup.okhttp3:okhttp-coroutines)
class OkHttpTransport(private val client: OkHttpClient) : HttpTransport {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        val okRequest = Request.Builder().url(request.url).apply {
            request.headers.forEach { (name, value) -> header(name, value) }
        }.build()
        return client.newCall(okRequest).executeAsync().use { response ->
            HttpResponse(response.code, response.headers.toMultimap(), HttpTransport.readBounded(response.body.byteStream()))
        }
    }
}

val ourea = Client {
    transport = OkHttpTransport(OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build())
}
```

```kotlin
// Ktor (any engine), with followRedirects = false
class KtorTransport(private val client: HttpClient) : HttpTransport {
    override suspend fun execute(request: HttpRequest): HttpResponse {
        val response = client.get(request.url) { request.headers.forEach { (name, value) -> header(name, value) } }
        return HttpResponse(
            response.status.value,
            response.headers.entries().associate { it.key to it.value },
            HttpTransport.readBounded(response.bodyAsChannel().toInputStream()),
        )
    }
}
```

A transport must not follow redirects, must not disable TLS verification, and
must not log the `X-API-Key` header (with OkHttp's `HttpLoggingInterceptor`, call
`redactHeader("X-API-Key")`). The full contract is on `HttpTransport`.

## Documentation

- Guides and concepts: [docs.oureawx.com](https://docs.oureawx.com)
- This SDK's guide: [docs.oureawx.com/kotlin](https://docs.oureawx.com/kotlin)
- API reference (Dokka): [javadoc.io](https://javadoc.io/doc/com.oureawx/ensemble-weather-kotlin), or `./gradlew dokkaGenerate` locally (`build/dokka/html`)
- The OpenAPI spec this SDK targets (API v1, contract 1.0.0): [ensemble-weather-spec](https://github.com/Ourea-Technologies/ensemble-weather-spec/blob/main/openapi/v1/openapi.yaml), pinned in [`spec/`](spec/README.md)

## Supported versions

JVM 11, 17, 21 and 25 (tested in CI), and Android API 24 or newer with your own
`HttpTransport`. Kotlin 2.4 for building against it. This is version 0.x; the API
may change before 1.0.

## Contributing and community

This SDK is open source and we want it to be the best weather SDK in Kotlin. Bug
reports, feature requests, docs fixes and pull requests are all welcome,
including small ones.

- **Report a bug:** open a [bug report](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/issues/new?template=bug_report.yml).
- **Request a feature** or an API capability: open a [feature request](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/issues/new?template=feature_request.yml).
- **Ask a question or share what you built:** [GitHub Discussions](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/discussions).
- **Contribute code or docs:** start with [CONTRIBUTING.md](CONTRIBUTING.md) and the [`good first issue`](https://github.com/Ourea-Technologies/ensemble-weather-kotlin/labels/good%20first%20issue) label.
- **Security issues:** never in public issues; see [SECURITY.md](SECURITY.md).

Licensed under [BSD-2-Clause](LICENSE), Copyright (c) 2026 Ourea Technologies.
