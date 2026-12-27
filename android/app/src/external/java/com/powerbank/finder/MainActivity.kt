package com.powerbank.finder

import android.location.Location
import com.powerbank.finder.map.MapNavigator

class MainActivity : FinderActivity() {
    override suspend fun findNearby(fix: Location) {
        empty("已请求高德搜索附近的充电宝。", "重新定位")
        MapNavigator.search(this, fix.latitude, fix.longitude)
    }
}
