package com.monkopedia.ralkalest

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream

/** Cuts a base64 JPEG to [shape], its height over its width. */
internal fun cropPicture(jpeg: String, shape: Double): String {
    val bytes = Base64.decode(jpeg, Base64.DEFAULT)
    val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return jpeg
    val height = Math.round(whole.width * shape).toInt()
    if (height !in 1 until whole.height) return jpeg
    val out = ByteArrayOutputStream()
    Bitmap.createBitmap(whole, 0, 0, whole.width, height).compress(Bitmap.CompressFormat.JPEG, 70, out)
    return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
