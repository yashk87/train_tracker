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
 * Connects RailPulse to your own 100% free self-hosted Playwright/FastAPI backend
 * (e.g. http://192.168.1.10:8000 on local Wi-Fi or a free cloud host).
 */
class CustomBackendProvider(
    private val baseUrlProvider: suspend () -> String
) : TrainAvailabilityProvider {

    override suspend fun fetchTrainsForDate(
        fromCode: String,
        toCode: String,
        date: LocalDate
    ): FetchResult<List<TrainAvailability>> = withContext(Dispatchers.IO) {
        val baseUrl = baseUrlProvider().trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            return@withContext FetchResult.Error(
                "No Custom Backend URL configured. Enter your backend URL in Settings."
            )
        }

        val from = fromCode.uppercase()
        val to = toCode.uppercase()
        val endpoint = "$baseUrl/api/trains?from=$from&to=$to&date=$date"

        var connection: HttpURLConnection? = null
        try {
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 30_000
            }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                val detail = runCatching { JSONObject(body).optString("detail") }.getOrNull()
                val msg = if (!detail.isNullOrBlank()) detail else "Backend returned HTTP $code"
                return@withContext FetchResult.Error(msg)
            }

            val trains = parseResponse(body, from, to, date.toString())
            if (trains.isEmpty()) {
                FetchResult.Error("No trains returned from backend for $from -> $to on $date.")
            } else {
                FetchResult.Success(trains, sourceLabel = "Self-Hosted Playwright Backend (Free)")
            }
        } catch (e: Exception) {
            FetchResult.Error(
                "Cannot reach backend at $baseUrl (${e.localizedMessage ?: "connection failed"})."
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseResponse(
        jsonText: String,
        fromCode: String,
        toCode: String,
        dateIso: String
    ): List<TrainAvailability> {
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("trains") ?: return emptyList()
        val list = mutableListOf<TrainAvailability>()

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val classesArr = item.optJSONArray("classes")
            val classes = mutableListOf<ClassAvailability>()
            if (classesArr != null) {
                for (c in 0 until classesArr.length()) {
                    val clsObj = classesArr.optJSONObject(c) ?: continue
                    val tc = TrainClass.fromCode(clsObj.optString("trainClass", "SL"))
                    val statusStr = clsObj.optString("status", "NOT_AVAILABLE").uppercase()
                    val status = runCatching { AvailabilityStatus.valueOf(statusStr) }
                        .getOrDefault(AvailabilityStatus.NOT_AVAILABLE)
                    classes.add(
                        ClassAvailability(
                            trainClass = tc,
                            status = status,
                            rawStatusText = clsObj.optString("rawStatusText", status.name),
                            vacantCount = clsObj.optInt("vacantCount", 0),
                            fareInr = clsObj.optInt("fareInr", 0)
                        )
                    )
                }
            }

            list.add(
                TrainAvailability(
                    trainNumber = item.optString("trainNumber", "00000"),
                    trainName = item.optString("trainName", "Express"),
                    trainType = item.optString("trainType", "Express"),
                    fromStation = item.optString("fromStation", fromCode),
                    toStation = item.optString("toStation", toCode),
                    departureTime = item.optString("departureTime", "--:--"),
                    arrivalTime = item.optString("arrivalTime", "--:--"),
                    duration = item.optString("duration", "--"),
                    travelDateIso = item.optString("travelDateIso", dateIso),
                    classes = classes
                )
            )
        }
        return list
    }
}
