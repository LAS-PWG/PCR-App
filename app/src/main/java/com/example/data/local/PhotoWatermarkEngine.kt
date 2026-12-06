package com.example.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.domain.model.FinalInspectionRecord
import com.example.domain.model.ProjectBatch
import com.example.domain.model.ProjectSite
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class WatermarkDetails(
    val poleNumber: String,
    val siteCode: String,
    val batchNumber: String,
    val pcaNumber: String,
    val locationLabel: String,
    val tagTitle: String,
    val statusLabel: String,
    val inspectorName: String,
    val timestamp: String = PhotoWatermarkEngine.nowFormatted()
)

object PhotoWatermarkEngine {

    fun nowFormatted(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    fun todayDateFormatted(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun createCameraCaptureUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Pair(uri, file)
    }

    fun copyPickedImageToAppStorage(context: Context, sourceUri: Uri, prefix: String): File? {
        return try {
            val dir = File(context.filesDir, "watermarked_photos").apply { mkdirs() }
            val destFile = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
            val bitmap = decodeScaledOrientedBitmap(context, sourceUri, 1600) ?: return null
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            bitmap.recycle()
            destFile
        } catch (_: Exception) {
            null
        }
    }

    fun createWatermarkedPhoto(
        context: Context,
        sourceUri: Uri,
        details: WatermarkDetails
    ): File? {
        return try {
            val baseBitmap = decodeScaledOrientedBitmap(context, sourceUri, 1600) ?: return null
            val mutable = baseBitmap.copy(Bitmap.Config.ARGB_8888, true)
            if (mutable !== baseBitmap) baseBitmap.recycle()

            val canvas = Canvas(mutable)
            val width = mutable.width.toFloat()
            val height = mutable.height.toFloat()

            val bannerHeight = (height * 0.19f).coerceIn(130f, 260f)
            val topY = height - bannerHeight

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(214, 10, 26, 42)
                style = Paint.Style.FILL
            }
            canvas.drawRect(RectF(0f, topY, width, height), bgPaint)

            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(245, 158, 11)
                style = Paint.Style.FILL
            }
            canvas.drawRect(RectF(0f, topY, 14f, height), accentPaint)
            canvas.drawRect(RectF(0f, topY, width, topY + 4f), accentPaint)

            val titleSize = (bannerHeight * 0.21f).coerceIn(22f, 44f)
            val bodySize = (bannerHeight * 0.16f).coerceIn(17f, 34f)
            val metaSize = (bannerHeight * 0.145f).coerceIn(15f, 30f)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(251, 191, 36)
                textSize = titleSize
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = bodySize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(203, 213, 225)
                textSize = metaSize
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            }

            val leftX = 32f
            val line1 = "PCRS • POLE ${details.poleNumber} | ${details.tagTitle.uppercase()} (${details.statusLabel.uppercase()})"
            val line2 = "SITE: ${details.siteCode}  •  BATCH: ${details.batchNumber}  •  PCA: ${details.pcaNumber}"
            val line3 = "LOC: ${details.locationLabel}  |  BY: ${details.inspectorName}"
            val line4 = "DATE/TIME: ${details.timestamp}"

            canvas.drawText(ellipsizeText(line1, titlePaint, width - 56f), leftX, topY + bannerHeight * 0.26f, titlePaint)
            canvas.drawText(ellipsizeText(line2, bodyPaint, width - 56f), leftX, topY + bannerHeight * 0.50f, bodyPaint)
            canvas.drawText(ellipsizeText(line3, metaPaint, width - 56f), leftX, topY + bannerHeight * 0.72f, metaPaint)
            canvas.drawText(ellipsizeText(line4, metaPaint, width - 56f), leftX, topY + bannerHeight * 0.91f, metaPaint)

            val outDir = File(context.filesDir, "watermarked_photos").apply { mkdirs() }
            val safePole = details.poleNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val safeStage = details.tagTitle.replace(Regex("[^A-Za-z0-9_-]"), "_")
            val fileStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(outDir, "PCRS_${safePole}_${safeStage}_${fileStamp}.jpg")

            FileOutputStream(outFile).use { stream ->
                mutable.compress(Bitmap.CompressFormat.JPEG, 90, stream)
            }
            mutable.recycle()
            outFile
        } catch (_: Exception) {
            null
        }
    }

    fun exportFinalInspectionReportCsv(
        context: Context,
        project: ProjectSite?,
        batch: ProjectBatch?,
        records: List<FinalInspectionRecord>,
        reportTitle: String = "Pole Inspection Report",
        filePrefix: String = "Pole_Inspection_Report"
    ): Pair<Uri, File>? {
        return try {
            val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeBatch = (batch?.batchNumber ?: "ALL").replace(Regex("[^A-Za-z0-9_.-]"), "_")
            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val csvFile = File(exportDir, "${filePrefix}_${safeBatch}_${stamp}.csv")

            val content = buildString {
                appendLine("\"${csvEscape(reportTitle)}\"")
                appendLine("\"Rev: 2022Jan25\"")
                appendLine("\"Project\",\"${csvEscape(project?.siteName ?: batch?.siteCode.orEmpty())}\"")
                appendLine("\"Batch No\",\"${csvEscape(batch?.batchNumber.orEmpty())}\"")
                appendLine("\"This certifies that the following poles were inspected on the indicated dates. All the poles with errors were reported to the Power Group at most a day after they were erected.\"")
                appendLine()
                appendLine("\"No.\",\"A-B/L\",\"B-B/L\",\"Unit A\",\"Unit B\",\"A: Pole Number on Plate\",\"B: Center Between Lots (Y/N)\",\"C: Outside Property Line (Y/N)\",\"D: Vertical (Y/N)\",\"E: Anchor Rod Center Between Lots (Y/N)\",\"F: Alley Arm Parallel (Y/N)\",\"G: Pole Erection Date\",\"H: Date Inspected\",\"Remarks\",\"Drive Photo Link\"")
                records.forEachIndexed { idx, rec ->
                    appendLine(
                        listOf(
                            (idx + 1).toString(),
                            rec.locationLotA,
                            rec.locationLotB,
                            rec.unitConstructedA,
                            rec.unitConstructedB,
                            rec.platePoleNumber.ifBlank { rec.poleNumber },
                            rec.isCenterBetweenLots.code,
                            rec.isOutsidePropertyLine.code,
                            rec.isVertical.code,
                            rec.isAnchorRodCentered.code,
                            rec.isAlleyArmParallel.code,
                            rec.poleErectionDate,
                            rec.dateInspected,
                            rec.remarks,
                            rec.photoUrl
                        ).joinToString(",") { "\"${csvEscape(it)}\"" }
                    )
                }
            }
            csvFile.writeText(content)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", csvFile)
            Pair(uri, csvFile)
        } catch (_: Exception) {
            null
        }
    }

    private fun csvEscape(raw: String): String {
        val clean = raw.replace("\"", "\"\"")
        return if (clean.isNotEmpty() && clean[0] in listOf('=', '+', '-', '@')) "'$clean" else clean
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "...") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "..."
    }

    private fun decodeScaledOrientedBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        val rawW = boundsOpts.outWidth
        val rawH = boundsOpts.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        while (rawW / sampleSize > maxDim * 2 || rawH / sampleSize > maxDim * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f

        val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
        if (rotationDegrees == 0f && scale >= 0.99f) return decoded

        val matrix = Matrix().apply {
            if (scale < 0.99f) postScale(scale, scale)
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
        }
        val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        if (transformed !== decoded) decoded.recycle()
        return transformed
    }
}
