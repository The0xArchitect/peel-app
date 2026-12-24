package app.peel.stickers

import android.content.ContentProvider
import android.content.ContentValues
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/**
 * How WhatsApp reads packs. Its app dictates the paths and column names:
 * https://github.com/WhatsApp/stickers/tree/main/Android
 *
 *   metadata                          every pack
 *   metadata/<pack>                   one pack
 *   stickers/<pack>                   the stickers in a pack
 *   stickers_asset/<pack>/<file>      a sticker or tray icon
 */
class StickerContentProvider : ContentProvider() {
    private val store by lazy { PackStore(context!!) }

    override fun onCreate() = true

    override fun query(
        uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?,
    ): Cursor {
        val path = uri.pathSegments
        val cursor = when {
            path == listOf("metadata") -> packs(store.list())
            path.size == 2 && path[0] == "metadata" -> packs(listOfNotNull(store.get(path[1])))
            path.size == 2 && path[0] == "stickers" -> stickers(store.get(path[1]))
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
        cursor.setNotificationUri(context!!.contentResolver, uri)
        return cursor
    }

    private fun packs(packs: List<Pack>) = MatrixCursor(
        arrayOf(
            "sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
            "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email",
            "sticker_pack_publisher_website", "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website", "image_data_version", "whatsapp_will_not_cache_stickers",
            "animated_sticker_pack",
        ),
    ).apply {
        for (pack in packs) {
            addRow(
                arrayOf<Any>(
                    pack.id, pack.name, pack.publisher, pack.tray, "", "", "", "", "", "",
                    pack.version, 0, if (pack.animated) 1 else 0,
                ),
            )
        }
    }

    private fun stickers(pack: Pack?) =
        MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text")).apply {
            pack?.stickers?.forEach { addRow(arrayOf<Any>(it.file, it.emojis.joinToString(","), "")) }
        }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor {
        val path = uri.pathSegments
        val file = if (mode == "r" && path.size == 3 && path[0] == "stickers_asset") store.file(path[1], path[2]) else null
        file ?: throw FileNotFoundException("No such sticker: $uri")
        return AssetFileDescriptor(
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length(),
        )
    }

    override fun getType(uri: Uri): String {
        val authority = authority(context!!.packageName)
        val path = uri.pathSegments
        return when {
            path == listOf("metadata") -> "vnd.android.cursor.dir/vnd.$authority.metadata"
            path.size == 2 && path[0] == "metadata" -> "vnd.android.cursor.item/vnd.$authority.metadata"
            path.size == 2 && path[0] == "stickers" -> "vnd.android.cursor.dir/vnd.$authority.stickers"
            path.size == 3 && path[0] == "stickers_asset" -> if (path[2].endsWith(".png")) "image/png" else "image/webp"
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) =
        throw UnsupportedOperationException()

    companion object {
        fun authority(packageName: String) = "$packageName.stickercontentprovider"
    }
}
