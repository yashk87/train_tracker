package com.railpulse.traintracker.data.model

object StationCatalog {
    val stations: List<Station> = listOf(
        Station("NDLS", "New Delhi", "Delhi"),
        Station("CSMT", "Chhatrapati Shivaji Maharaj Terminus", "Mumbai"),
        Station("MMCT", "Mumbai Central", "Mumbai"),
        Station("HWH", "Howrah Junction", "Kolkata"),
        Station("SBC", "KSR Bengaluru", "Bengaluru"),
        Station("MAS", "MGR Chennai Central", "Chennai"),
        Station("PNBE", "Patna Junction", "Patna"),
        Station("LKO", "Lucknow Charbagh", "Lucknow"),
        Station("JP", "Jaipur Junction", "Jaipur"),
        Station("ADI", "Ahmedabad Junction", "Ahmedabad"),
        Station("PUNE", "Pune Junction", "Pune"),
        Station("HYB", "Hyderabad Deccan", "Hyderabad"),
        Station("SC", "Secunderabad Junction", "Hyderabad"),
        Station("BPL", "Bhopal Junction", "Bhopal"),
        Station("CNB", "Kanpur Central", "Kanpur"),
        Station("BSB", "Varanasi Junction", "Varanasi"),
        Station("GHY", "Guwahati", "Guwahati"),
        Station("BBS", "Bhubaneswar", "Bhubaneswar"),
        Station("ERS", "Ernakulam Junction", "Kochi"),
        Station("NGP", "Nagpur Junction", "Nagpur")
    )

    fun search(query: String): List<Station> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return stations
        return stations.filter {
            it.code.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.city.lowercase().contains(q)
        }
    }

    fun findByCode(code: String): Station? =
        stations.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }
}
