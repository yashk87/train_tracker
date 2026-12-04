package com.railpulse.traintracker.data.provider

import com.railpulse.traintracker.data.model.AvailabilityStatus
import com.railpulse.traintracker.data.model.ClassAvailability
import com.railpulse.traintracker.data.model.TrainAvailability
import com.railpulse.traintracker.data.model.TrainClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

/**
 * Pluggable live IRCTC provider using a user-supplied free RapidAPI key
 * (e.g. IRCTC1 on RapidAPI). Falls back cleanly with actionable error messages
 * when the key is missing or free quota is reached.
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
                "No RapidAPI key configured. Add your free key in Settings or switch to Demo Mode."
            )
        }

        val endpoint =
            "https://irctc1.p.rapidapi.com/api/v3/trainBetweenStations" +
                "?fromStationCode=${fromCode.uppercase()}" +
                "&toStationCode=${toCode.uppercase()}" +
                "&dateOfJourney=$date"

        var connection: HttpURLConnection? = null
        try {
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

            if (code == 401 || code == 403) {
                return@withContext FetchResult.Error("Invalid or unauthorized RapidAPI key (HTTP $code).")
            }
            if (code == 429) {
                return@withContext FetchResult.Error("Free RapidAPI quota exceeded (HTTP 429). Try Demo Mode or wait for reset.")
            }
            if (code !in 200..299) {
                return@withContext FetchResult.Error("IRCTC API returned HTTP $code.")
            }

            val trains = parseTrainsResponse(body, fromCode.uppercase(), toCode.uppercase(), date.toString())
            if (trains.isEmpty()) {
                FetchResult.Error("No trains found in API response for $fromCode -> $toCode on $date.")
            } else {
                FetchResult.Success(trains, sourceLabel = "Live IRCTC (RapidAPI)")
            }
        } catch (e: Exception) {
            FetchResult.Error("Network error: ${e.localizedMessage ?: "Unable to reach IRCTC API"}")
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
                            rawStatusText = "CHECK",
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
