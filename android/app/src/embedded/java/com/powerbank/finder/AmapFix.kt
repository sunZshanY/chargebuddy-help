package com.powerbank.finder

import android.content.Context
import android.location.Location
import com.amap.api.location.AMapLocationClient
import com.amap.api.location.AMapLocationClientOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Called only after explicit consent and Android location permission. */
internal suspend fun amapFix(context: Context): Location? {
    var client: AMapLocationClient? = null
    try {
        AMapLocationClient.updatePrivacyShow(context, true, true)
        AMapLocationClient.updatePrivacyAgree(context, true)
        AMapLocationClientOption.setLocationProtocol(AMapLocationClientOption.AMapLocationProtocol.HTTPS)
        val locator = AMapLocationClient(context)
        client = locator
        locator.setLocationOption(AMapLocationClientOption().apply {
            setLocationMode(AMapLocationClientOption.AMapLocationMode.Hight_Accuracy)
            setOnceLocation(true)
            setNeedAddress(false)
            setLocationCacheEnable(false)
            setHttpTimeOut(8_000L)
        })
        return suspendCancellableCoroutine { cont ->
            locator.setLocationListener { fix ->
                val usable = fix?.takeIf {
                    it.errorCode == 0 && System.currentTimeMillis() - it.time in -2_000L..30_000L
                }
                if (cont.isActive) cont.resume(usable)
            }
            locator.startLocation()
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        return null
    } catch (_: LinkageError) {
        return null
    } finally {
        runCatching { client?.stopLocation() }
        runCatching { client?.onDestroy() }
    }
}
