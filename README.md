# 充电宝救援 ChargeBuddy 2.0

## Android 安装和使用

在下载页获取 `ChargeBuddy-2.0.apk`。适用于 Android 7.0 及以上。用户无需电脑、服务器地址或开发者密钥。打开应用，选择「同意并查找」，在系统提示中允许使用位置。用户拒绝时不读取位置。电量下降到 20%、10%、5% 或进入省电模式时，应用会先询问是否查找。

手机安装包内置高德地图。授权后会尝试系统融合定位、网络定位和 GPS，必要时调用高德单次定位。定位成功后，自动搜索 5 公里内的充电宝，按直线距离显示站点。也可选择「暂不使用」→「按地点查找」，输入城市和地标并选择搜索起点。点击站点查看地址，步行导航可选高德地图或百度地图，未安装对应 App 时使用浏览器打开网页版。步行导航会把本次搜索起点和所选站点发送给所选地图。手动搜索时起点就是所选地标。充电宝柜机是否可借、营业时间和价格以到店信息为准。不会显示模拟库存或虚构路线。

普通 ARM 手机使用 `ChargeBuddy-2.0.apk`。x86 Waydroid 使用 `ChargeBuddy-2.0-Waydroid.apk`。兼容版和手机地图组件加载超时时，使用高德返回的实际坐标绘制站点方位示意图。编号与列表一致，站点重叠时可从列表进入详情。

如果定位失败，请先检查系统定位开关以及应用的位置权限。仅授予大致位置时，搜索中心可能偏离实际位置，请在需要时打开精确位置。部分 Waydroid 环境没有 GPS、基站或可用的网络定位服务，融合定位也可能没有信号。这时请用「按地点查找」选择身边的地标。

## 开发者发布配置

- 正式包名为 `com.powerbank.finder.charge`，版本 2.0，内部版本号 33。新包与旧调试版可以共存。
- 本次正式证书 SHA1 为 `69:42:B3:CE:1F:63:28:67:EF:AE:A9:34:75:94:30:F0:B4:28:E3:C5`。请单独安全备份本机 `android/signing/` 目录，密码文件和证书禁止公开。后续正式升级必须使用同一证书并递增版本号。
- 在[高德应用管理](https://console.amap.com/dev/key/app)添加 Android 平台 Key，绑定上述包名及发布版 SHA1。填入本机 `android/release.properties` 的 `amapAndroidKey=` 后重新构建，即启用原生地图及站点搜索。未配置时使用高德 App 或浏览器跳转。Web 服务 Key 只放在网页后端。
- 在[百度地图开放平台](https://lbsyun.baidu.com/apiconsole/key/create)创建 Android SDK Key（同样绑定上述包名及发布版 SHA1），填入 `android/release.properties` 的 `baiduAndroidKey=` 并重新构建即完成百度 Key 配置。站点导航已内置「百度步行导航」入口（URI 跳转，无需 Key）；Key 用于后续接入百度 SDK 或 Web 服务时启用。
- 构建使用 JDK 17、Android SDK 34、Gradle 8.7。运行 `gradle -p android :app:assembleRelease`，签名产物位于 `android/app/build/outputs/apk/release/app-release.apk`。复制到 `frontend/downloads/ChargeBuddy-2.0.apk` 更新下载页。构建 Waydroid 兼容包时添加 `-Pwaydroid`，再将同一输出路径的 APK 另存为 `ChargeBuddy-2.0-Waydroid.apk`。原生地图渲染、系统定位和导航交接需在 ARM 手机上验收。
- 源码包不含开发者配置和签名材料。新开发者可先构建 `:app:assembleDebug`。独立发行时须使用自己的签名和与之匹配的 Android Key。

## 项目主页与在线地图

[项目主页](http://127.0.0.1:8029/app/) 提供项目介绍、界面截图、[下载中心](http://127.0.0.1:8029/app/#download)和 [GitHub 仓库](https://github.com/sunZshanY/chargebuddy-help)入口。移动端屏幕展示的是移动网页版，深色截图来自 Waydroid。主页可以静态打开，不申请定位。发布下载页时需同步复制两个 APK 和源码 ZIP，APK 默认不由 Git 跟踪。

### 启动在线地图

在项目根目录新建 `backend/.env`，写入 `AMAP_KEY=你的高德Web服务Key`。服务端负责坐标转换、附近地点和高德静态底图。浏览器只在用户同意后获取位置，请使用 HTTPS 或本机地址。可选写入 `BAIDU_AK=你的百度Web服务AK`，供 `backend/scraper.py` 在 `MAP_PROVIDER=baidu` 时抓取百度 POI。

```bash
python3 -m venv .venv
.venv/bin/python -m pip install -r backend/requirements.txt
.venv/bin/uvicorn --app-dir backend app:app --host 127.0.0.1 --port 8029 --no-access-log
```

访问 [在线地图](http://127.0.0.1:8029/app/finder.html)。输入城市、地标或街道后选择起点，也可以单次授权定位。地图可拖动和缩放，点击聚合标记选择门店。站点详情可选择高德或百度步行导航，使用本次搜索起点。收藏的站点保存在当前浏览器中。此命令仅在本机开放服务。公开部署时请使用 HTTPS、访问限流并避免记录用户坐标。

## 其他工程

旧版库存接口和 C++ 路线实验保留给兼容客户端，Android 2.0 和当前网页不使用这些模拟数据。

### iOS 客户端（Swift）

1. 新建 iOS App 工程（SwiftUI，iOS 17+），把 `ios/PowerBankFinder/` 下源码加入。
2. Build Settings 配置：
   - `Objective-C Bridging Header` → `PowerBankFinder-Bridging-Header.h`
   - `Header Search Paths` → 添加仓库根的 `native/include`
   - 将 `native/src/{route,route_c_api,jsonlite}.cpp` 加入 target 的 Compile Sources
3. 模拟器运行（`ApiClient.baseURL` 指向 `http://127.0.0.1:8000`）。
   - 真机请改为宿主机局域网 IP（可在运行时通过 `UserDefaults["baseURL"]` 覆盖）。
   - `Info.plist` 已开启 `NSAllowsArbitraryLoads`，允许局域网明文 HTTP。

要点：
- `BatteryMonitor.swift`：`UIDevice.batteryLevelDidChangeNotification`，下穿 20%/10%/5% 或低电量模式触发兜底。
- `LocationManager.swift`：`CLLocationManager` 授权与定位。
- `RouteBridge.swift`：通过桥接头调用 C 接口 `route_path`；`MapPolyline` 绘制路线。
