package com.powerbank.finder.map

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.powerbank.finder.R
import com.powerbank.finder.model.Station

object MapNavigator {
    private fun open(context: Context, pkg: String, scheme: String, web: String) {
        val native = Intent(Intent.ACTION_VIEW, Uri.parse(scheme)).setPackage(pkg)
        if (runCatching { context.startActivity(native) }.isSuccess) return
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse(web))
        if (runCatching { context.startActivity(browser) }.isFailure) {
            Toast.makeText(context, R.string.navigation_not_found, Toast.LENGTH_LONG).show()
        }
    }

    fun search(context: Context, lat: Double, lng: Double, gcj: Boolean = false) {
        val keyword = Uri.encode("充电宝")
        open(context, "com.autonavi.minimap",
            "androidamap://arroundpoi?sourceApplication=ChargeBuddy&keywords=$keyword" +
                "&lat=$lat&lon=$lng&dev=${if (gcj) 0 else 1}&radius=5000",
            "https://uri.amap.com/search?keyword=$keyword&center=$lng,$lat&radius=5000&coordinate=${if (gcj) "gaode" else "wgs84"}&src=ChargeBuddy")
    }

    // Both the selected search origin and station are in GCJ-02.
    data class Origin(val lat: Double, val lng: Double, val name: String)

    fun walk(context: Context, from: Origin, s: Station) {
        val start = Uri.encode(from.name)
        val end = Uri.encode(s.name)
        open(context, "com.autonavi.minimap",
            "androidamap://route?sourceApplication=ChargeBuddy&slat=${from.lat}&slon=${from.lng}" +
                "&sname=$start&dlat=${s.lat}&dlon=${s.lng}&dname=$end&dev=0&t=2",
            "https://uri.amap.com/navigation?from=${from.lng},${from.lat},$start" +
                "&to=${s.lng},${s.lat},$end&mode=walk&coordinate=gaode&src=ChargeBuddy")
    }

    fun walkBaidu(context: Context, from: Origin, s: Station) {
        fun point(lat: Double, lng: Double, name: String) =
            Uri.encode("latlng:$lat,$lng|name:$name")
        val query = "origin=${point(from.lat, from.lng, from.name)}" +
            "&destination=${point(s.lat, s.lng, s.name)}&mode=walking&coord_type=gcj02&src=ChargeBuddy"
        open(context, "com.baidu.BaiduMap",
            "bdapp://map/direction?$query",
            "https://api.map.baidu.com/direction?$query&output=html")
    }
}
