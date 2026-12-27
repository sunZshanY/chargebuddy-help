package com.powerbank.finder

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.powerbank.finder.databinding.ActivityMainBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

abstract class FinderActivity : AppCompatActivity() {
    protected lateinit var binding: ActivityMainBinding
    private lateinit var locationHelper: LocationHelper
    private lateinit var batteryMonitor: BatteryMonitor
    protected var search: Job? = null
    private var promptOpen = false
    private var waitingPermission = false
    protected var urgent = false
    private var pendingBattery: Int? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!waitingPermission) return@registerForActivityResult
        waitingPermission = false
        if (locationHelper.hasPermission()) locate()
        else if (shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION))
            empty("未授权定位。你可以随时重新查找。")
        else empty("请在应用权限中允许使用位置，然后重新查找。", "打开权限设置") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        locationHelper = LocationHelper(this)
        batteryMonitor = BatteryMonitor(this)
        updateLayout(resources.configuration)
        binding.stationList.layoutManager = LinearLayoutManager(this)
        batteryMonitor.onBatteryChanged = { level, charging ->
            binding.tvBattery.text = if (charging) "⚡ $level%" else "$level%"
        }
        batteryMonitor.onLowBattery = { level ->
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && hasWindowFocus())
                askLocation(level)
            else pendingBattery = level
        }
        batteryMonitor.start()
        binding.btnSettings.setOnClickListener { help() }
        binding.btnRefresh.setOnClickListener { askLocation() }
        waitingPermission = savedInstanceState?.getBoolean("waiting") == true
        urgent = savedInstanceState?.getBoolean("urgent") == true
        empty("查看附近的充电宝")
        if (!waitingPermission) askLocation()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("waiting", waitingPermission)
        outState.putBoolean("urgent", urgent)
    }

    override fun onResume() {
        super.onResume()
        resumeMap()
        pendingBattery?.let { pendingBattery = null; askLocation(it) }
    }

    override fun onPause() {
        pauseMap()
        super.onPause()
    }

    override fun onStop() {
        if (search?.isActive == true) {
            search?.cancel()
            empty("查找已暂停，请重新定位。")
        }
        super.onStop()
    }

    protected open fun resumeMap() = Unit
    protected open fun pauseMap() = Unit
    protected open fun destroyMap() = Unit
    protected open suspend fun sdkLocation(): Location? = null
    protected abstract suspend fun findNearby(fix: Location)

    override fun onDestroy() {
        search?.cancel()
        destroyMap()
        batteryMonitor.stop()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLayout(newConfig)
    }

    private fun updateLayout(config: Configuration) {
        val wide = config.screenWidthDp >= 720 ||
            (config.screenWidthDp >= 550 && config.screenHeightDp < 460)
        val gap = (14 * resources.displayMetrics.density).toInt()
        binding.panes.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        fun pane(weight: Float) = if (wide) LinearLayout.LayoutParams(0, -1, weight)
            else LinearLayout.LayoutParams(-1, 0, weight)
        binding.mapPanel.layoutParams = pane(if (wide) 1.65f else 1f)
        binding.listPanel.layoutParams = pane(1f).apply {
            marginStart = gap
            marginEnd = gap
            if (!wide) topMargin = gap
        }
    }

    private fun help() {
        MaterialAlertDialogBuilder(this)
            .setTitle("充电宝救援 2.0")
            .setMessage("点击定位附近，允许一次定位。也可以选择「按地点查找」，输入城市和地标。导航时会把搜索起点和站点发送给你选择的高德或百度地图，未安装时打开网页版。实际库存和价格请以门店为准。\n\n仅在你同意后获取当前位置。地图服务商会处理位置、设备及网络信息以提供搜索和地图服务。可随时在系统设置中撤销位置权限。")
            .setPositiveButton("知道了", null)
            .setNeutralButton("高德隐私政策") { _, _ -> privacy() }.show()
    }

    protected fun privacy() {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://lbs.amap.com/pages/privacy/"))) }
    }

    protected fun empty(message: String, label: String = "定位附近", action: () -> Unit = { askLocation() }) {
        destroyMap()
        binding.mapView.isVisible = false
        binding.emptyPanel.isVisible = true
        binding.emptyText.text = message
        binding.btnAction.text = label
        binding.heroCard.setOnClickListener { action() }
        binding.btnAction.setOnClickListener { action() }
        binding.btnRefresh.isEnabled = true
        binding.btnLocalRoute.isVisible = false
        binding.btnMap.isVisible = BuildConfig.MAP_ENABLED
        binding.actionRow.isVisible = BuildConfig.MAP_ENABLED
        binding.btnLocalRoute.setOnClickListener(null)
        binding.btnMap.text = "按地点查找"
        binding.btnMap.setOnClickListener { choosePlace() }
        binding.stationList.adapter = null
        binding.stationTitle.text = "附近充电宝"
        binding.tvSource.text = "搜索范围 5 公里"
        if (!BuildConfig.MAP_ENABLED) {
            binding.stationTitle.text = "使用方法"
            binding.instructions.text = "①  允许一次定位。\n\n②  自动打开高德地图或浏览器，查看附近的充电宝。\n\n③  选择站点并步行导航，到店扫码前确认价格和库存。"
        }
        binding.guide.isVisible = true
        binding.stationList.isVisible = false
    }

    protected open fun choosePlace() = Unit

    protected fun askLocation(level: Int? = null) {
        if (promptOpen || waitingPermission || isFinishing) return
        promptOpen = true
        val reason = when {
            level == null -> ""
            level < 0 -> "省电模式已开启。"
            else -> "电量剩余 $level%。"
        }
        val usage = if (BuildConfig.MAP_ENABLED)
            "系统和高德地图 SDK 将使用位置、设备和网络信息，定位并查找 5 公里内的充电宝。也可以暂不授权，按地点查找。"
        else "将获取一次手机位置，打开高德地图或浏览器搜索附近的充电宝。"
        MaterialAlertDialogBuilder(this)
            .setTitle("使用当前位置查找充电宝？")
            .setMessage(reason + usage + "不会在后台持续定位。")
            .setPositiveButton("同意并查找") { _, _ ->
                search?.cancel()
                urgent = level != null
                if (locationHelper.hasPermission()) locate()
                else {
                    waitingPermission = true
                    permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
            .setNegativeButton("暂不使用", null)
            .setNeutralButton("高德隐私政策") { _, _ -> privacy() }
            .setOnDismissListener { promptOpen = false }.show()
    }

    private fun locate() {
        if (!locationHelper.enabled()) {
            empty("请开启手机定位，然后重新查找。", "开启定位") {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            return
        }
        search = lifecycleScope.launch {
            empty("正在获取当前位置…", "取消") {
                search?.cancel()
                empty("已取消定位")
            }
            binding.btnRefresh.isEnabled = false
            try {
                val fix = locationHelper.locate { sdkLocation() }
                if (fix == null || !locationHelper.hasPermission() || !locationHelper.enabled()) {
                    val message = when {
                        !locationHelper.hasPermission() -> "请允许使用位置，或按地点查找。"
                        !locationHelper.enabled() -> "系统定位已关闭，请开启后重试。"
                        !BuildConfig.NATIVE_MAP && BuildConfig.MAP_ENABLED && !locationHelper.hasRadioProvider() ->
                            "Waydroid 未收到位置信号。请按地点查找，选择附近地标作为导航起点。"
                        else -> "未能定位，请检查网络和精确位置权限，或按地点查找。"
                    }
                    empty(message, "重新定位")
                    return@launch
                }
                findNearby(fix)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                empty("查找失败，请检查网络和定位权限。", "重新定位")
            } catch (_: LinkageError) {
                empty("当前设备无法加载地图组件。", "重新定位")
            }
        }
    }

}
