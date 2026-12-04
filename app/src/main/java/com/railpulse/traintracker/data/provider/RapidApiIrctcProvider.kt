package com.railpulse.traintracker.data.provider

import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.ClassAvailability
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Live IRCTC provider using a user-supplied free RapidAPI key (IRCTC1 on RapidAPI).
 * 1) Fetches all trains between stations for the requested date.
 * 2) Queries live seat availability & fare for each train's classes.
 */
class RapidApiIrctcProvider(
    private val apiKeyProvider: suspend () -> String
) : TrainAvailabilityProvider {

    override suspend fun fetchTrainsForDate(
        fromCode: String,
        toCode: String,
        date: LocalDate
    ): FetchResult<List<TrainAvailability>> = withContext(Dispatchers.IO) {
        val apiKey = apiKeyProvider().trim()
        if (apiKey.isEmpty()) {
            return@withContext FetchResult.Error(
                "No RapidAPI key configured. Add your free RapidAPI IRCTC1 key in Settings."
            )
        }

        val from = fromCode.uppercase()
        val to = toCode.uppercase()
        val endpoint =
            "https://irctc1.p.rapidapi.com/api/v3/trainBetweenStations" +
                "?fromStationCode=$from" +
                "&toStationCode=$to" +
                "&dateOfJourney=$date"

        val response = executeGet(endpoint, apiKey)
        if (response is HttpResult.Error) {
            return@withContext FetchResult.Error(response.message)
        }
        val body = (response as HttpResult.Success).body
        val baseTrains = parseTrainsResponse(body, from, to, date.toString())
        if (baseTrains.isEmpty()) {
            return@withContext FetchResult.Error("No trains found for $from -> $to on $date.")
        }

        // Fetch live seat availability for up to 5 trains (to stay within free-tier rate limits)
        val enrichedTrains = coroutineScope {
            baseTrains.mapIndexed { index, train ->
                async {
                    if (index >= 5 || train.classes.isEmpty()) {
                        train
                    } else {
                        val updatedClasses = train.classes.take(3).map { cls ->
                            async {
                                fetchSeatForClass(
                                    trainNo = train.trainNumber,
                                    fromCode = from,
                                    toCode = to,
                                    date = date.toString(),
                                    trainClass = cls.trainClass,
                                    apiKey = apiKey
                                )
                            }
                        }.awaitAll()
                        val remaining = train.classes.drop(3)
                        train.copy(classes = updatedClasses + remaining)
                    }
                }
            }.awaitAll()
        }

        FetchResult.Success(enrichedTrains, sourceLabel = "Live IRCTC (RapidAPI)")
    }

    private fun fetchSeatForClass(
        trainNo: String,
        fromCode: String,
        toCode: String,
        date: String,
        trainClass: TrainClass,
        apiKey: String
    ): ClassAvailability {
        val url =
            "https://irctc1.p.rapidapi.com/api/v1/checkSeatAvailability" +
                "?classType=${trainClass.code}" +
                "&fromStationCode=$fromCode" +
                "&quota=GN" +
                "&toStationCode=$toCode" +
                "&trainNo=$trainNo" +
                "&dateOfJourney=$date"

        val res = executeGet(url, apiKey)
        if (res !is HttpResult.Success) {
            return ClassAvailability(
                trainClass = trainClass,
                status = AvailabilityStatus.NOT_AVAILABLE,
                rawStatusText = "ERR",
                vacantCount = 0,
                fareInr = 0
            )
        }

        return runCatching {
            val root = JSONObject(res.body)
            val dataArr = root.optJSONArray("data")
            val firstDay = dataArr?.optJSONObject(0)
            val rawStatus = firstDay?.optString("current_status", "N/A")?.trim().orEmpty()
            val fare = firstDay?.optInt("total_fare", 0) ?: 0
            parseStatusText(trainClass, rawStatus, fare)
        }.getOrElse {
            ClassAvailability(trainClass, AvailabilityStatus.NOT_AVAILABLE, "N/A", 0, 0)
        }
    }

    private fun parseStatusText(
        trainClass: TrainClass,
        rawStatus: String,
        fare: Int
    ): ClassAvailability {
        val upper = rawStatus.uppercase()
        val number = Regex("\\d+").find(upper)?.value?.toIntOrNull() ?: 0
        return when {
            upper.contains("AVAILABLE") || upper.startsWith("AVL") || upper.startsWith("CURR") -> {
                ClassAvailability(
                    trainClass = trainClass,
                    status = AvailabilityStatus.AVAILABLE,
                    rawStatusText = if (number > 0) "AVL-$number" else rawStatus,
                    vacantCount = number.coerceAtLeast(1),
                    fareInr = fare
                )
            }
            upper.contains("RAC") -> {
                ClassAvailability(
                    trainClass = trainClass,
                    status = AvailabilityStatus.RAC,
                    rawStatusText = if (number > 0) "RAC-$number" else rawStatus,
                    vacantCount = 0,
                    fareInr = fare
                )
            }
            upper.contains("WL") || upper.contains("REGRET") -> {
                ClassAvailability(
                    trainClass = trainClass,
                    status = AvailabilityStatus.WAITLIST,
                    rawStatusText = if (number > 0) "WL-$number" else rawStatus,
                    vacantCount = 0,
                    fareInr = fare
                )
            }
            else -> {
                ClassAvailability(
                    trainClass = trainClass,
                    status = AvailabilityStatus.NOT_AVAILABLE,
                    rawStatusText = rawStatus.ifEmpty { "N/A" },
                    vacantCount = 0,
                    fareInr = fare
                )
            }
        }
    }

    private sealed interface HttpResult {
        data class Success(val body: String) : HttpResult
        data class Error(val message: String) : HttpResult
    }

    private fun executeGet(endpoint: String, apiKey: String): HttpResult {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("X-RapidAPI-Key", apiKey)
                setRequestProperty("X-RapidAPI-Host", "irctc1.p.rapidapi.com")
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            when {
                code == 401 || code == 403 -> HttpResult.Error("Invalid RapidAPI key (HTTP $code).")
                code == 429 -> HttpResult.Error("Free RapidAPI quota exceeded (HTTP 429).")
                code !in 200..299 -> HttpResult.Error("IRCTC API returned HTTP $code.")
                else -> HttpResult.Success(body)
            }
        } catch (e: Exception) {
            HttpResult.Error("Network error: ${e.localizedMessage ?: "Unable to reach IRCTC API"}")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseTrainsResponse(
        jsonText: String,
        fromCode: String,
        toCode: String,
        dateIso: String
    ): List<TrainAvailability> {
        val root = JSONObject(jsonText)
        val dataArray = root.optJSONArray("data") ?: return emptyList()
        val result = mutableListOf<TrainAvailability>()

        for (i in 0 until dataArray.length()) {
            val item = dataArray.optJSONObject(i) ?: continue
            val trainNumber = item.optString("train_number", "00000")
            val trainName = item.optString("train_name", "Express")
            val trainType = item.optString("train_type", "Express")
            val dep = item.optString("from_std", item.optString("departure_time", "--:--"))
            val arr = item.optString("to_sta", item.optString("arrival_time", "--:--"))
            val duration = item.optString("duration", "--")

            val classTypes = item.optJSONArray("class_type")
            val classes = mutableListOf<ClassAvailability>()
            if (classTypes != null) {
                for (c in 0 until classTypes.length()) {
                    val code = classTypes.optString(c)
                    val tc = TrainClass.fromCode(code)
                    classes.add(
                        ClassAvailability(
                            trainClass = tc,
                            status = AvailabilityStatus.NOT_AVAILABLE,
                            rawStatusText = "PENDING",
                            vacantCount = 0,
                            fareInr = 0
                        )
                    )
                }
            }

            result.add(
                TrainAvailability(
                    trainNumber = trainNumber,
                    trainName = trainName,
                    trainType = trainType,
                    fromStation = fromCode,
                    toStation = toCode,
                    departureTime = dep,
                    arrivalTime = arr,
                    duration = duration,
                    travelDateIso = dateIso,
                    classes = classes
                )
            )
        }
        return result
    }
}
