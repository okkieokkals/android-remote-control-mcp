package com.danielealbano.androidremotecontrolmcp.core.routing

import android.graphics.BitmapFactory
import android.util.Log
import com.danielealbano.androidremotecontrolmcp.services.screencapture.ScreenshotEncoder
import javax.inject.Inject

/**
 * Downscales a shared image and re-encodes it as JPEG base64.
 *
 * Always JPEG at [PUSH_SCREENSHOT_QUALITY], longest width [PUSH_SCREENSHOT_MAX_WIDTH].
 * A decode failure returns null and does not throw.
 */
class ShareImageEncoder
    @Inject
    constructor(
        private val screenshotEncoder: ScreenshotEncoder,
    ) {
        fun toJpegBase64(bytes: ByteArray): String? =
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                val options =
                    BitmapFactory.Options().apply {
                        inSampleSize = inSampleSizeForWidth(bounds.outWidth, PUSH_SCREENSHOT_MAX_WIDTH)
                    }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
                try {
                    val scaled =
                        screenshotEncoder.resizeBitmapProportional(
                            bitmap,
                            PUSH_SCREENSHOT_MAX_WIDTH,
                            PUSH_SCREENSHOT_MAX_HEIGHT,
                        )
                    try {
                        screenshotEncoder.bitmapToScreenshotData(scaled, PUSH_SCREENSHOT_QUALITY).data
                    } finally {
                        if (scaled !== bitmap) scaled.recycle()
                    }
                } finally {
                    bitmap.recycle()
                }
            } catch (
                @Suppress("TooGenericExceptionCaught") e: Exception,
            ) {
                Log.w(SWITCHBOARD_PUSH_TAG, "shared image encode failed: ${e.javaClass.simpleName}")
                null
            }
    }

/** Power-of-two subsample so the decoded width is near [maxWidth] without upscaling. */
internal fun inSampleSizeForWidth(
    width: Int,
    maxWidth: Int,
): Int {
    if (width <= 0 || maxWidth <= 0) return 1
    var sample = 1
    while (sample < MAX_SAMPLE && width / (sample * 2) >= maxWidth) {
        sample *= 2
    }
    return sample
}

private const val MAX_SAMPLE: Int = 32
