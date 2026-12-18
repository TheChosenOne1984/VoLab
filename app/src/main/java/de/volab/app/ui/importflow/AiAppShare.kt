package de.volab.app.ui.importflow

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.PersistableBundle
import androidx.core.content.FileProvider
import de.volab.app.domain.ai.AiApps
import java.io.File

/** An installed AI chat app that can receive the photo or text. */
data class AiAppTarget(val packageName: String, val label: String, val icon: Drawable?)

/**
 * Hands the redacted photo (or the recognised text) plus the instruction to an AI chat app the parent picked.
 * Only apps from [AiApps.KNOWN] are offered; Android shows us only those (manifest `<queries>`), so VoLab
 * cannot see which other apps are installed.
 */
object AiAppShare {
    private const val DIR = "ai_share"

    private fun authority(context: Context) = "${context.packageName}.share"

    /** Installed AI apps that accept this kind of content, in the order of [AiApps.KNOWN]. */
    fun installed(context: Context, image: Boolean): List<AiAppTarget> {
        val pm = context.packageManager
        return AiApps.KNOWN.mapNotNull { known ->
            val probe = Intent(Intent.ACTION_SEND).setType(if (image) "image/jpeg" else "text/plain").setPackage(known.packageName)
            val info = pm.queryIntentActivities(probe, 0).firstOrNull() ?: return@mapNotNull null
            AiAppTarget(
                known.packageName,
                // The app's name, not the share target's label (Gemini calls that "Add to Chat").
                info.activityInfo.applicationInfo.loadLabel(pm).toString().ifBlank { known.name },
                runCatching { info.loadIcon(pm) }.getOrNull(),
            )
        }
    }

    /** Writes the redacted JPEG to a private cache folder that only the chosen app gets read access to. */
    fun writeImage(context: Context, jpeg: ByteArray): File {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        return File(dir, "vokabeln.jpg").apply { writeBytes(jpeg) }
    }

    /** Removes shared files (when the import screen closes). */
    fun clear(context: Context) {
        File(context.cacheDir, DIR).deleteRecursively()
    }

    fun intent(context: Context, target: AiAppTarget, prompt: String, image: File?): Intent {
        require(AiApps.isKnown(target.packageName))
        val intent = Intent(Intent.ACTION_SEND).setPackage(target.packageName).putExtra(Intent.EXTRA_TEXT, prompt)
        if (image != null) {
            val uri = FileProvider.getUriForFile(context, authority(context), image)
            intent.setType("image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri(null, uri)
        } else {
            intent.setType("text/plain")
        }
        return intent.addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
    }

    /** Puts the instruction on the clipboard as well (some apps take only the photo). Marked as not sensitive. */
    fun copyPrompt(context: Context, label: String, prompt: String) {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        cm.setPrimaryClip(
            ClipData.newPlainText(label, prompt).apply {
                description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) }
            },
        )
    }

    fun pasteText(context: Context): String? {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }
}
