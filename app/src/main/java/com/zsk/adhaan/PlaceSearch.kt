package com.zsk.adhaan

import java.net.URLEncoder

suspend fun searchPlaces(query: String, provider: Provider): List<Place> {
    var results: List<Place> = emptyList()
    val encoded = URLEncoder.encode(query, "UTF-8")
    if (provider == Provider.ALADHAN) {
        val a =
            getJson(
                    "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=8&language=en&format=json"
                )
                .optJSONArray("results")
        results =
            if (a == null) emptyList()
            else
                (0 until a.length()).map { i ->
                    val j = a.getJSONObject(i)
                    Place(
                        name =
                            listOf(
                                    j.getString("name"),
                                    j.optString("admin1"),
                                    j.optString("country"),
                                )
                                .filter { it.isNotBlank() }
                                .distinct()
                                .joinToString(", "),
                        latitude = j.getDouble("latitude"),
                        longitude = j.getDouble("longitude"),
                        timezone = j.getString("timezone"),
                    )
                }
    } else {
        val a = getJson("https://api.myquran.com/v2/sholat/kota/cari/$encoded").optJSONArray("data")
        results =
            if (a == null) emptyList()
            else
                (0 until a.length()).map { i ->
                    val j = a.getJSONObject(i)
                    Place(
                        name = j.getString("lokasi"),
                        latitude = 0.0,
                        longitude = 0.0,
                        timezone = "Asia/Jakarta",
                        provider = Provider.MYQURAN,
                        myQuranId = j.getString("id"),
                    )
                }
    }
    return results
}
