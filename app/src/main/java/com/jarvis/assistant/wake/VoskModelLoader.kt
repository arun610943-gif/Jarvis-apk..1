package com.jarvis.assistant.wake

import android.content.Context
import android.content.res.AssetManager
import org.vosk.Model
import java.io.File
import java.io.FileOutputStream

/**
 * Recursively copies assets/model-en-us to filesDir/vosk-model-en-us once
 * using a .unpacked_v1 marker, then instantiates the offline Vosk Model.
 */
object VoskModelLoader {

    private const val ASSET_DIR = "model-en-us"
    private const val DEST_DIR_NAME = "vosk-model-en-us"
    private const val MARKER_FILE = ".unpacked_v1"

    @Volatile private var cachedModel: Model? = null

    fun load(context: Context): Model? {
        cachedModel?.let { return it }
        synchronized(this) {
            cachedModel?.let { return it }
            val destDir = File(context.applicationContext.filesDir, DEST_DIR_NAME)
            val marker = File(destDir, MARKER_FILE)

            if (!marker.exists()) {
                if (destDir.exists()) {
                    destDir.deleteRecursively()
                }
                destDir.mkdirs()
                val ok = copyAssetDir(context.applicationContext.assets, ASSET_DIR, destDir)
                if (!ok) return null
                marker.writeText("ok")
            }

            return try {
                Model(destDir.absolutePath).also { cachedModel = it }
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun copyAssetDir(assets: AssetManager, assetPath: String, destDir: File): Boolean {
        return try {
            val entries = assets.list(assetPath) ?: return false
            if (entries.isEmpty()) {
                copyAssetFile(assets, assetPath, destDir)
            } else {
                destDir.mkdirs()
                for (name in entries) {
                    val childAsset = "$assetPath/$name"
                    val childDest = File(destDir, name)
                    val subEntries = assets.list(childAsset)
                    if (subEntries != null && subEntries.isNotEmpty()) {
                        if (!copyAssetDir(assets, childAsset, childDest)) return false
                    } else {
                        if (!copyAssetFile(assets, childAsset, childDest)) return false
                    }
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun copyAssetFile(assets: AssetManager, assetPath: String, destFile: File): Boolean {
        return try {
            destFile.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
