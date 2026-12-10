package com.osudroid.android

import android.content.Context
import com.reco1l.verktex.Logger
import java.io.IOException
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/**
 * Checks that the bundled assets gameplay relies on for fairness (Flashlight's) weren't modified.
 */
object AndroidAssetIntegrity {

    private val KEY = "WeLc0MeTo#0su!".encodeUtf8()

    private val HASHES = mapOf(
        "flashlight_cursor.png" to "3b3afff3dab87f214053ded3163ff4e91cc3474e",
        "flashlight_dim_layer.png" to "59dfd45eecdfbeb7a91761a7af4b3e0162d13e9f",
    )

    fun verify(context: Context) = HASHES.all { (name, hash) -> verify(context, name, hash) }

    private fun verify(context: Context, fileName: String, hash: String) = try {
        context.assets.open(fileName).use { it.readBytes().toByteString().hmacSha1(KEY).hex() == hash }
    } catch (e: IOException) {
        Logger.e("AndroidAssetIntegrity", "Failed to check file integrity for $fileName", e)
        false
    }
}
