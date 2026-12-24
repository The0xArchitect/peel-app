package app.peel.stickers

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** The two WhatsApp apps: which are installed, and which already have a pack. */
class WhatsApp(private val context: Context) {
    private val authority = StickerContentProvider.authority(context.packageName)

    fun installed(): List<String> = PACKAGES.filter {
        try {
            context.packageManager.getApplicationInfo(it, 0).enabled
        } catch (error: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** True once every installed WhatsApp has the pack. */
    fun hasPack(id: String): Boolean = installed().let { apps -> apps.isNotEmpty() && apps.all { hasPack(it, id) } }

    /** Asks WhatsApp to show its "add pack" prompt. Null if WhatsApp isn't installed. */
    fun addIntent(pack: Pack): Intent? {
        val apps = installed()
        if (apps.isEmpty()) return null
        val intent = Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK")
            .putExtra("sticker_pack_id", pack.id)
            .putExtra("sticker_pack_authority", authority)
            .putExtra("sticker_pack_name", pack.name)
        val missing = apps.filterNot { hasPack(it, pack.id) }.ifEmpty { apps }
        return if (missing.size == 1) intent.setPackage(missing[0]) else Intent.createChooser(intent, null)
    }

    private fun hasPack(app: String, id: String): Boolean {
        val uri = Uri.Builder().scheme("content").authority("$app.provider.sticker_whitelist_check")
            .appendPath("is_whitelisted")
            .appendQueryParameter("authority", authority)
            .appendQueryParameter("identifier", id)
            .build()
        return try {
            context.contentResolver.query(uri, null, null, null, null)?.use {
                it.moveToFirst() && it.getInt(it.getColumnIndexOrThrow("result")) == 1
            } ?: false
        } catch (error: RuntimeException) {
            false // An old or unusual WhatsApp. Offering to add the pack again does no harm.
        }
    }

    private companion object {
        val PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")
    }
}
