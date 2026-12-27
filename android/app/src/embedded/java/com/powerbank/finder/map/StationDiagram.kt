package com.powerbank.finder.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.powerbank.finder.R
import com.powerbank.finder.model.Station
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/** North-up local projection for devices without the native renderer. No road or route data. */
class StationDiagram(
    context: Context,
    nearby: MapSearchService.Nearby,
    private val onStation: (Station) -> Unit
) : FrameLayout(context) {
    private val dp = resources.displayMetrics.density
    private val primary = context.getColor(R.color.primary)
    private val ink = context.getColor(R.color.on_primary)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = dp
        textSize = 13 * resources.displayMetrics.scaledDensity
        color = primary
    }
    private val span = (nearby.stations.maxOf { it.distanceM } / 500).let {
        (kotlin.math.ceil(it).toInt().coerceAtLeast(1) * 500)
    }
    private val stations = nearby.stations
    private val points = nearby.stations.map { station ->
        val east = (station.lng - nearby.center.longitude) *
            cos(Math.toRadians(nearby.center.latitude)) * 111320
        val north = (station.lat - nearby.center.latitude) * 111320
        Pair(east / span, north / span)
    }
    private val pin = (34 * dp).roundToInt()
    private val radius get() = (min(width, height) / 2f - 42 * dp).coerceAtLeast(1f)

    init {
        setWillNotDraw(false)
        nearby.stations.forEachIndexed { index, station ->
            addView(TextView(context).apply {
                text = (index + 1).toString()
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(if (index == 0) ink else primary)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (index == 0) primary else context.getColor(R.color.tint))
                    setStroke(dp.roundToInt(), primary)
                }
                contentDescription = "${index+1} · ${station.name}"
            }, 0, LayoutParams(pin, pin))
        }
    }

    private fun select(indices: List<Int>) {
        if (indices.size == 1) return onStation(stations[indices.first()])
        val names = indices.map { "${it + 1} · ${stations[it].name}" }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("这一带的充电宝")
            .setItems(names) { _, i -> onStation(stations[indices[i]]) }
            .setNegativeButton("返回", null).show()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        // Anchor each group to the nearest station in the group, so hidden pins stay selectable.
        val groups = mutableMapOf<Int, MutableList<Int>>()
        points.forEachIndexed { i, (east, north) ->
            val anchor = groups.keys.firstOrNull { k ->
                val (x, y) = points[k]
                kotlin.math.hypot(east - x, north - y) * radius < pin * 1.1
            } ?: i
            groups.getOrPut(anchor) { mutableListOf() }.add(i)
        }
        points.forEachIndexed { index, (east, north) ->
            val view = getChildAt(childCount - index - 1) as TextView
            val group = groups[index]
            view.visibility = if (group == null) INVISIBLE else VISIBLE
            if (group == null) return@forEachIndexed
            val label = if (group.size == 1) (index + 1).toString() else "×${group.size}"
            if (view.text != label) view.text = label
            view.contentDescription = if (group.size == 1) "${index+1} · ${stations[index].name}"
                else "查看这一带的 ${group.size} 个站点"
            view.setOnClickListener { select(group) }
            val x = (width / 2.0 + east * radius - pin / 2.0).roundToInt()
            val y = (height / 2.0 - north * radius - pin / 2.0).roundToInt()
            view.layout(x, y, x + pin, y + pin)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = width / 2f
        val y = height / 2f
        paint.style = Paint.Style.STROKE
        paint.alpha = 65
        for (i in 1..4) canvas.drawCircle(x, y, radius * i / 4f, paint)
        canvas.drawLine(x - radius, y, x + radius, y, paint)
        canvas.drawLine(x, y - radius, x, y + radius, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(x, y, dp * 14, paint)
        paint.alpha = 255
        canvas.drawCircle(x, y, dp * 7, paint)
        canvas.drawText("站点方位示意图", dp * 16, dp * 25, paint)
        canvas.drawText("北 ↑", width - dp * 48, dp * 25, paint)
        canvas.drawText("中心为起点 · 外圈 ${span} 米", dp * 16, height - dp * 14, paint)
    }
}
