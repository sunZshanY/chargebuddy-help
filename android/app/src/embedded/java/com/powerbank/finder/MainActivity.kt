package com.powerbank.finder

import android.location.Location
import com.amap.api.location.AMapLocation
import android.widget.EditText
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import com.powerbank.finder.map.StationDiagram
import androidx.lifecycle.lifecycleScope
import com.amap.api.services.core.AMapException
import kotlinx.coroutines.launch
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.LatLngBounds
import com.amap.api.maps.model.MarkerOptions
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.powerbank.finder.map.MapNavigator
import com.powerbank.finder.map.MapSearchService
import com.powerbank.finder.model.Station
import com.powerbank.finder.ui.StationAdapter
import kotlinx.coroutines.CancellationException

class MainActivity : FinderActivity() {
    private lateinit var routeOrigin: MapNavigator.Origin
    private var mapView: MapView? = null
    override fun resumeMap() { mapView?.onResume() }
    override fun pauseMap() { mapView?.onPause() }

    override fun destroyMap() {
        mapView?.let {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) it.onPause()
            it.onDestroy()
        }
        binding.mapView.removeAllViews()
        mapView = null
    }

    override fun choosePlace() {
        val input = EditText(this).apply {
            hint = "例如：上海人民广场"
            setSingleLine(true)
            val inset = (24 * resources.displayMetrics.density).toInt()
            setPadding(inset, inset / 2, inset, inset / 2)
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("按地点查找")
            .setMessage("输入城市和地标。高德地图 SDK 会使用输入内容、设备和网络信息查找附近站点，无需读取手机位置。")
            .setView(input)
            .setNegativeButton("取消", null)
            .setNeutralButton("高德隐私政策") { _, _ -> privacy() }
            .setPositiveButton("同意并搜索", null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isBlank()) {
                input.error = "请输入地点"
                return@setOnClickListener
            }
            dialog.dismiss()
            search?.cancel()
            urgent = false
            search = lifecycleScope.launch {
                empty("正在搜索地点…", "取消") {
                    search?.cancel()
                    empty("已取消查找")
                }
                binding.btnMap.isVisible = false
                binding.actionRow.isVisible = false
                binding.btnRefresh.isEnabled = false
                try {
                    val places = MapSearchService.places(applicationContext, name)
                    if (places.isEmpty()) {
                        empty("没有找到该地点，请补充城市或地标名称。")
                        return@launch
                    }
                    val place = selectPlace(places)
                    if (place == null) {
                        empty("已取消查找")
                        return@launch
                    }
                    binding.emptyText.text = "正在查找附近站点…"
                    val nearby = MapSearchService.byPlace(applicationContext, place)
                    if (nearby.stations.isEmpty()) empty("${nearby.origin} 周边 5 公里内暂无站点。")
                    else display(nearby)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: AMapException) {
                    empty("高德搜索暂不可用（${e.errorCode}），请稍后重试。")
                } catch (_: Exception) {
                    empty("未能搜索地点，请检查网络后重试。")
                } catch (_: LinkageError) {
                    empty("当前设备不支持地图组件。")
                }
            }
        }
    }

    private suspend fun selectPlace(places: List<MapSearchService.Place>): MapSearchService.Place? =
        suspendCancellableCoroutine { result ->
            val options = places.map { "${it.title}\n${it.address}".trim() }.toTypedArray()
            val dialog = MaterialAlertDialogBuilder(this)
                .setTitle("选择搜索起点")
                .setItems(options) { _, i -> if (result.isActive) result.resume(places[i]) }
                .setNegativeButton("取消") { _, _ -> if (result.isActive) result.resume(null) }
                .setOnCancelListener { if (result.isActive) result.resume(null) }
                .show()
            result.invokeOnCancellation { dialog.dismiss() }
        }

    override suspend fun sdkLocation() = amapFix(applicationContext)

    override suspend fun findNearby(fix: Location) {
        binding.emptyText.text = "正在搜索附近的充电宝…"
        val nearby = try {
            MapSearchService.search(applicationContext, fix)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AMapException) {
            fallback(fix, "高德搜索暂不可用（${e.errorCode}）。")
            return
        } catch (_: Exception) {
            fallback(fix, "附近搜索暂不可用，请检查网络或打开高德地图。")
            return
        } catch (_: LinkageError) {
            fallback(fix, "设备不支持内置地图。")
            return
        }
        if (nearby.stations.isEmpty()) fallback(fix, "5 公里内暂无结果")
        else display(nearby)
    }

    private fun fallback(fix: Location, message: String) {
        empty(message, "在高德地图中搜索") {
            MapNavigator.search(this, fix.latitude, fix.longitude,
                fix is AMapLocation && fix.coordType == AMapLocation.COORD_TYPE_GCJ02)
        }
    }

    private fun display(nearby: MapSearchService.Nearby) {
        routeOrigin = MapNavigator.Origin(nearby.center.latitude, nearby.center.longitude, nearby.origin)
        val rows = nearby.stations
        binding.btnRefresh.isEnabled = true
        binding.guide.isVisible = false
        binding.stationList.isVisible = true
        binding.stationTitle.text = "附近充电宝 · ${rows.size}"
        binding.tvSource.text = "${nearby.origin} · 按距离排序 · 库存待确认"
        binding.stationList.adapter = StationAdapter(rows, ::details)
        binding.actionRow.isVisible = true
        binding.btnLocalRoute.isVisible = true
        binding.btnLocalRoute.setOnClickListener { MapNavigator.walk(this, routeOrigin, rows.first()) }
        binding.btnMap.isVisible = true
        binding.btnMap.text = "按地点查找"
        binding.btnMap.setOnClickListener { choosePlace() }
        binding.emptyPanel.isVisible = false
        binding.mapView.isVisible = true
        if (BuildConfig.NATIVE_MAP) showMap(nearby) else showDiagram(nearby)
        if (urgent) details(rows.first())
    }

    private fun showDiagram(nearby: MapSearchService.Nearby) {
        destroyMap()
        binding.mapView.addView(StationDiagram(this, nearby, ::details))
    }

    private fun showMap(nearby: MapSearchService.Nearby) {
        val rows = nearby.stations
        runCatching {
            val view = MapView(this)
            mapView = view
            binding.mapView.addView(view)
            view.onCreate(null)
            view.onResume()
            val map = view.map
            val bounds = LatLngBounds.builder().include(nearby.center)
            map.addMarker(MarkerOptions().position(nearby.center).title(nearby.origin)
                .icon(com.amap.api.maps.model.BitmapDescriptorFactory.defaultMarker(210f)))
            rows.forEachIndexed { index, station ->
                val point = LatLng(station.lat, station.lng)
                bounds.include(point)
                map.addMarker(MarkerOptions().position(point).title("${index+1} · ${station.name}"))
                    ?.setObject(station)
            }
            map.setOnMarkerClickListener { marker ->
                val s = marker.getObject() as? Station
                if (s != null) details(s)
                s != null
            }
            var loaded = false
            map.setOnMapLoadedListener {
                if (view === mapView) {
                    loaded = true
                    map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(),
                        (36 * resources.displayMetrics.density).toInt()))
                }
            }
            view.postDelayed({
                if (!loaded && view === mapView) showDiagram(nearby)
            }, 15000L)
        }.onFailure { showDiagram(nearby) }
    }

    private fun details(s: Station) {
        MaterialAlertDialogBuilder(this)
            .setTitle(s.name)
            .setMessage("${s.address}\n从${routeOrigin.name}出发，直线距离约 ${kotlin.math.round(s.distanceM).toInt()} 米\n库存和收费以到店信息为准。")
            .setPositiveButton("高德步行导航") { _, _ -> MapNavigator.walk(this, routeOrigin, s) }
            .setNeutralButton("百度步行导航") { _, _ -> MapNavigator.walkBaidu(this, routeOrigin, s) }
            .setNegativeButton("返回", null).show()
    }
}
