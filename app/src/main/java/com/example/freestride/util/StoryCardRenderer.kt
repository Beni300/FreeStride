package com.example.freestride.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.freestride.R
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.model.SportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max

object StoryCardRenderer {

    private const val WIDTH = 1080
    private const val HEIGHT = 1920

    suspend fun renderAndShareStoryCard(
        context: Context,
        activity: ActivityEntity,
        rawCoords: List<Pair<Double, Double>>,
        privacyZones: List<PrivacyZoneEntity>,
        useMiles: Boolean,
        isLiquidGlass: Boolean
    ): Boolean {
        val shareIntent = withContext(Dispatchers.IO) {
            runCatching {
                val clippedCoords = PrivacyZoneClipper.clipCoordinates(rawCoords, privacyZones)
                val bitmap = renderBitmap(context, activity, clippedCoords, useMiles, isLiquidGlass)
                val outFile = try {
                    val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
                    File(sharedDir, "freestride_story_${activity.id}.png").also { file ->
                        FileOutputStream(file).use { stream ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
                        }
                    }
                } finally {
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }.getOrNull()
        } ?: return false

        return withContext(Dispatchers.Main) {
            runCatching {
                val chooser = Intent.createChooser(
                    shareIntent,
                    context.getString(R.string.action_share_story_card)
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
        }
    }

    private fun renderBitmap(
        context: Context,
        activity: ActivityEntity,
        coords: List<Pair<Double, Double>>,
        useMiles: Boolean,
        isLiquidGlass: Boolean
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Deep obsidian gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(
                    Color.parseColor("#0B0D11"),
                    Color.parseColor("#0E1013"),
                    Color.parseColor("#161B24")
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // Ambient glow behind route
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLiquidGlass) Color.argb(46, 198, 255, 0) else Color.argb(40, 56, 189, 248)
        }
        canvas.drawCircle(WIDTH * 0.5f, 820f, 360f, glowPaint)

        // Card container
        val cardRect = RectF(72f, 180f, WIDTH - 72f, HEIGHT - 200f)
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isLiquidGlass) Color.argb(180, 26, 30, 38) else Color.parseColor("#1F2228")
        }
        canvas.drawRoundRect(cardRect, 64f, 64f, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            shader = LinearGradient(
                cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
                Color.argb(90, 255, 255, 255),
                Color.argb(20, 198, 255, 0),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(cardRect, 64f, 64f, borderPaint)

        // Kinetic F-Wing logo
        val logoDrawable = ContextCompat.getDrawable(context, R.drawable.ic_freestride_logo)
        logoDrawable?.setBounds(132, 248, 232, 348)
        logoDrawable?.draw(canvas)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 54f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
        }
        canvas.drawText("FreeStride", 256f, 316f, brandPaint)

        val sport = SportType.fromString(activity.sportType)
        val routeGlow = if (sport.isWinterSport) Color.argb(110, 59, 158, 255) else Color.argb(100, 198, 255, 0)
        val routeCore = if (sport.isWinterSport) Color.parseColor("#E8F4FF") else Color.parseColor("#C6FF00")
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#AEB8C5")
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(
            "${sport.displayName.uppercase(Locale.getDefault())}  •  ${FormatUtils.formatShortDate(activity.startTimeMillis)}",
            132f,
            420f,
            datePaint
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(activity.title.take(26), 132f, 496f, titlePaint)

        // Glowing route polyline box
        val routeBox = RectF(132f, 560f, WIDTH - 132f, 1180f)
        if (coords.size >= 2) {
            val minLat = coords.minOf { it.first }
            val maxLat = coords.maxOf { it.first }
            val minLon = coords.minOf { it.second }
            val maxLon = coords.maxOf { it.second }
            val latSpan = max(maxLat - minLat, 0.0001)
            val lonSpan = max(maxLon - minLon, 0.0001)
            val scale = minOf((routeBox.width() - 80f) / lonSpan.toFloat(), (routeBox.height() - 80f) / latSpan.toFloat())
            val offX = routeBox.centerX() - (lonSpan.toFloat() * scale) / 2f
            val offY = routeBox.centerY() - (latSpan.toFloat() * scale) / 2f

            val path = Path()
            coords.forEachIndexed { idx, (lat, lon) ->
                val x = offX + (lon - minLon).toFloat() * scale
                val y = offY + (maxLat - lat).toFloat() * scale
                if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 28f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = routeGlow
            }
            val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 11f
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                color = routeCore
            }
            canvas.drawPath(path, halo)
            canvas.drawPath(path, core)
        }

        // Big Hero Metrics
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#AEB8C5")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val speedUnit = if (useMiles) "mph" else "km/h"
        val speedVal = if (useMiles) activity.maxSpeedMps * 2.236936 else activity.maxSpeedMps * 3.6
        val distText = FormatUtils.formatDistance(activity.distanceMeters, useMiles)
        val eleText = FormatUtils.formatElevation(
            if (sport.isWinterSport && activity.verticalDropMeters > 0.0) activity.verticalDropMeters else activity.elevationGainMeters,
            useMiles
        )
        val timeText = FormatUtils.formatDuration(activity.durationMillis)
        val maxSpeedText = String.format(Locale.getDefault(), "%.1f %s", speedVal, speedUnit)

        canvas.drawText(context.getString(R.string.label_distance).uppercase(Locale.getDefault()), 132f, 1300f, labelPaint)
        canvas.drawText(distText, 132f, 1384f, valuePaint)

        canvas.drawText(context.getString(R.string.label_time).uppercase(Locale.getDefault()), 570f, 1300f, labelPaint)
        canvas.drawText(timeText, 570f, 1384f, valuePaint)

        canvas.drawText(
            (if (sport.isWinterSport) context.getString(R.string.label_vertical_drop) else context.getString(R.string.label_elev_gain))
                .uppercase(Locale.getDefault()),
            132f,
            1500f,
            labelPaint
        )
        canvas.drawText(eleText, 132f, 1584f, valuePaint)

        canvas.drawText(context.getString(R.string.label_max_speed).uppercase(Locale.getDefault()), 570f, 1500f, labelPaint)
        canvas.drawText(maxSpeedText, 570f, 1584f, valuePaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C6FF00")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        canvas.drawText(context.getString(R.string.story_card_footer), 132f, 1666f, footerPaint)

        return bitmap
    }
}
