package com.railpulse.traintracker.data.model

import android.content.Context
import org.json.JSONArray

object StationCatalog {
    private val fallbackStations: List<Station> = listOf(
        Station("NDLS", "New Delhi", "Delhi"),
        Station("CSMT", "Chhatrapati Shivaji Maharaj Terminus", "Maharashtra"),
        Station("MMCT", "Mumbai Central", "Maharashtra"),
        Station("HWH", "Howrah Junction", "West Bengal"),
        Station("SBC", "KSR Bengaluru", "Karnataka"),
        Station("MAS", "MGR Chennai Central", "Tamil Nadu"),
        Station("PNBE", "Patna Junction", "Bihar"),
        Station("LKO", "Lucknow Charbagh", "Uttar Pradesh"),
        Station("JP", "Jaipur Junction", "Rajasthan"),
        Station("ADI", "Ahmedabad Junction", "Gujarat"),
        Station("PUNE", "Pune Junction", "Maharashtra"),
        Station("SC", "Secunderabad Junction", "Telangana"),
        Station("BPL", "Bhopal Junction", "Madhya Pradesh"),
        Station("CNB", "Kanpur Central", "Uttar Pradesh")
    )

    @Volatile
    private var loadedStations: List<Station> = fallbackStations

    val stations: List<Station>
        get() = loadedStations

    fun init(context: Context) {
        if (loadedStations.size > fallbackStations.size) return
        synchronized(this) {
            if (loadedStations.size > fallbackStations.size) return
            runCatching {
                val jsonText = context.assets.open("stations.json")
                    .bufferedReader()
                    .use { it.readText() }
                val arr = JSONArray(jsonText)
                val parsed = ArrayList<Station>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    parsed.add(
                        Station(
                            code = obj.getString("c"),
                            name = obj.getString("n"),
                            city = obj.optString("s", "")
                        )
                    )
                }
                if (parsed.isNotEmpty()) {
                    loadedStations = parsed
                }
            }
        }
    }

    fun search(query: String, limit: Int = 80): List<Station> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return loadedStations.take(limit)

        val exactCode = mutableListOf<Station>()
        val startsWithCode = mutableListOf<Station>()
        val startsWithName = mutableListOf<Station>()
        val containsMatch = mutableListOf<Station>()

        for (st in loadedStations) {
            val codeLower = st.code.lowercase()
            val nameLower = st.name.lowercase()
            val cityLower = st.city.lowercase()
            when {
                codeLower == q -> exactCode.add(st)
                codeLower.startsWith(q) -> startsWithCode.add(st)
                nameLower.startsWith(q) -> startsWithName.add(st)
                codeLower.contains(q) || nameLower.contains(q) || cityLower.contains(q) ->
                    containsMatch.add(st)
            }
        }

        return (exactCode + startsWithCode + startsWithName + containsMatch).take(limit)
    }

    fun findByCode(code: String): Station? =
        loadedStations.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }
}
