package com.powerbank.finder.map

import android.content.Context
import android.location.Location
import com.amap.api.location.AMapLocation
import com.amap.api.maps.CoordinateConverter
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.model.LatLng
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.ServiceSettings
import com.amap.api.services.poisearch.PoiSearchV2
import com.powerbank.finder.model.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object MapSearchService {
    data class Nearby(val center: LatLng, val stations: List<Station>, val origin: String)

    // Both lookup paths require an explicit user action before SDK initialization.
    private fun initialize(context: Context) {
        MapsInitializer.updatePrivacyShow(context, true, true)
        MapsInitializer.updatePrivacyAgree(context, true)
        ServiceSettings.updatePrivacyShow(context, true, true)
        ServiceSettings.updatePrivacyAgree(context, true)
        MapsInitializer.setProtocol(MapsInitializer.HTTPS)
        ServiceSettings.getInstance().setProtocol(ServiceSettings.HTTPS)
    }

    data class Place(val center: LatLng, val title: String, val address: String)

    suspend fun places(context: Context, input: String): List<Place> {
        initialize(context)
        return withContext(Dispatchers.IO) {
            val query = PoiSearchV2.Query(input, "", "").apply { setPageSize(6) }
            PoiSearchV2(context, query).searchPOI()?.pois.orEmpty().mapNotNull { point ->
                val coord = point.latLonPoint ?: return@mapNotNull null
                val title = point.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val address = listOf(point.cityName, point.adName, point.snippet)
                    .filterNotNull().filter { it.isNotBlank() }.distinct().joinToString(" ")
                Place(LatLng(coord.latitude, coord.longitude), title, address)
            }.distinctBy { it.center }
        }
    }

    suspend fun byPlace(context: Context, place: Place) = around(context, place.center, place.title)

    suspend fun search(context: Context, location: Location): Nearby {
        initialize(context)
        val center = if (location is AMapLocation && location.coordType == AMapLocation.COORD_TYPE_GCJ02) {
            LatLng(location.latitude, location.longitude)
        } else withContext(Dispatchers.IO) {
            CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS)
                .coord(LatLng(location.latitude, location.longitude)).convert()
                ?: error("Coordinate conversion failed")
        }
        return around(context, center, if (location.accuracy > 200f) "大致位置" else "当前位置")
    }

    private suspend fun around(context: Context, center: LatLng, origin: String): Nearby =
        withContext(Dispatchers.IO) {
            val query = PoiSearchV2.Query("充电宝", "", "").apply {
                setPageSize(25)
                setPageNum(1)
                setDistanceSort(true)
            }
            val search = PoiSearchV2(context, query)
            search.bound = PoiSearchV2.SearchBound(LatLonPoint(center.latitude, center.longitude), 5000, true)
            val distances = FloatArray(1)
            val stations = search.searchPOI().pois.orEmpty().mapNotNull { place ->
                val pt = place.latLonPoint ?: return@mapNotNull null
                val title = place.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Location.distanceBetween(center.latitude, center.longitude, pt.latitude, pt.longitude, distances)
                if (distances[0] !in 0f..5000f) return@mapNotNull null
                Station(title, pt.latitude, pt.longitude, distances[0].toDouble(), place.snippet.orEmpty())
            }.distinctBy { Triple(it.name, it.lat, it.lng) }.sortedBy { it.distanceM }
            Nearby(center, stations, origin)
        }
}
