package io.github.gptniang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import kotlin.math.max

internal class PetStore(private val context: Context) {
    val preferences = context.getSharedPreferences("pet", Context.MODE_PRIVATE)
    private val image = AtomicFile(File(context.filesDir, "custom-character.png"))

    val size: Int get() = preferences.getInt(SIZE, PetState.DEFAULT_SIZE)
        .coerceIn(PetState.MIN_SIZE, PetState.MAX_SIZE)
    val hasCustomImage: Boolean get() = image.baseFile.isFile
    val powerMode: PetState.PowerMode
        get() = if (preferences.getBoolean(LOW_POWER, PetState.defaultsToLowPower(Build.MODEL))) {
            PetState.PowerMode.LOW_POWER
        } else {
            PetState.PowerMode.STANDARD
        }

    fun setSize(value: Int) {
        preferences.edit().putInt(SIZE, value).apply()
    }

    fun setLowPower(enabled: Boolean) {
        preferences.edit().putBoolean(LOW_POWER, enabled).apply()
    }

    fun loadCustomImage(): Bitmap? = synchronized(imageLock) {
        try {
            image.openRead().use { BitmapFactory.decodeStream(it) }
        } catch (_: IOException) {
            null
        }
    }

    fun importImage(uri: Uri) {
        val pending = File.createTempFile("pet-import", ".image", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法读取所选文件。")
            input.use { source ->
                pending.outputStream().use { destination ->
                    val buffer = ByteArray(16 * 1024)
                    var copied = 0
                    while (true) {
                        val length = source.read(buffer)
                        if (length < 0) break
                        copied += length
                        if (copied > PetState.MAX_IMPORT_BYTES) {
                            throw IOException("图片文件不能超过 16 MB。")
                        }
                        destination.write(buffer, 0, length)
                    }
                }
            }

            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(pending.path, options)
            if (!PetState.allowedImage(options.outMimeType, options.outWidth, options.outHeight)) {
                throw IOException("请选择有效的 PNG 或 WebP 图片，最大 4800 万像素。")
            }
            val largest = max(options.outWidth, options.outHeight)
            var sample = 1
            while ((largest.toLong() + sample - 1) / sample > PetState.TEXTURE_EDGE) sample *= 2
            val bitmap = BitmapFactory.decodeFile(pending.path, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: throw IOException("图片解码失败。")
            try {
                synchronized(imageLock) {
                    val output = image.startWrite()
                    try {
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                            throw IOException("无法保存图片。")
                        }
                        image.finishWrite(output)
                    } catch (failure: Exception) {
                        image.failWrite(output)
                        throw failure
                    }
                    notifyImageChanged()
                }
            } finally {
                bitmap.recycle()
            }
        } finally {
            pending.delete()
        }
    }

    fun restoreImage() {
        synchronized(imageLock) {
            image.delete()
            notifyImageChanged()
        }
    }

    private fun notifyImageChanged() {
        val revision = preferences.getInt(IMAGE, 0)
        preferences.edit().putInt(IMAGE, revision + 1).apply()
    }

    companion object {
        const val SIZE = "size"
        const val IMAGE = "image"
        const val LOW_POWER = "low_power"
        const val X = "position_x"
        const val Y = "position_y"
        private val imageLock = Any()
    }
}
