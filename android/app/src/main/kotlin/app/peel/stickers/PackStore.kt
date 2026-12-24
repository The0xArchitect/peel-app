package app.peel.stickers

import android.content.Context
import android.graphics.BitmapFactory
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** The message is shown to the user. */
class BadPackException(message: String) : Exception(message)

data class Sticker(val file: String, val emojis: List<String>)

data class Pack(
    val id: String,
    val name: String,
    val publisher: String,
    val animated: Boolean,
    val version: String,
    val tray: String,
    val stickers: List<Sticker>,
)

/**
 * Packs live in filesDir/packs/<id>/, each with its pack.json. WhatsApp reads them
 * through [StickerContentProvider] while the Flutter side isn't running, so this is
 * the only place that knows about them.
 */
class PackStore(context: Context) {
    private val root = File(context.filesDir, "packs")

    /** Newest first. */
    fun list(): List<Pack> =
        root.listFiles { file -> file.isDirectory && ID.matches(file.name) }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .mapNotNull { read(it) }

    fun get(id: String): Pack? = if (ID.matches(id)) read(File(root, id)) else null

    /** A file of a pack, or null unless the pack lists it. */
    fun file(id: String, name: String): File? {
        val pack = get(id) ?: return null
        if (name != pack.tray && pack.stickers.none { it.file == name }) return null
        return File(File(root, id), name).takeIf { it.isFile }
    }

    fun delete(id: String) {
        if (ID.matches(id)) synchronized(LOCK) { File(root, id).deleteRecursively() }
    }

    /** Files can come from anywhere, so nothing is trusted until it has been checked. */
    fun import(input: InputStream): Pack = synchronized(LOCK) {
        root.mkdirs()
        // Left over from an import that was interrupted. Ids can't start with a dot.
        root.listFiles { file -> file.name.startsWith(".") }?.forEach { it.deleteRecursively() }
        val incoming = File(root, ".incoming").apply { mkdirs() }
        try {
            unpack(input, incoming)
            val pack = read(incoming) ?: throw BadPackException("This isn't a Peel sticker pack.")
            check(pack, incoming)
            val target = File(root, pack.id)
            val previous = File(root, ".previous")
            if (target.exists() && !target.renameTo(previous)) throw IOException("could not replace ${pack.id}")
            if (!incoming.renameTo(target)) {
                previous.renameTo(target)
                throw IOException("could not save ${pack.id}")
            }
            previous.deleteRecursively()
            target.setLastModified(System.currentTimeMillis())
            pack
        } finally {
            incoming.deleteRecursively()
        }
    }

    private fun unpack(input: InputStream, folder: File) {
        try {
            ZipInputStream(input).use { zip ->
                var count = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > MAX_ENTRIES) throw BadPackException("This file holds too many items.")
                    // Newer Android versions refuse these themselves, with a ZipException.
                    if (".." in entry.name) throw BadPackException("This file isn't safe to open.")
                    if (entry.name == MANIFEST || FILE.matches(entry.name)) {
                        File(folder, entry.name).writeBytes(zip.readAtMost(MAX_ANIMATED_BYTES))
                    }
                }
            }
        } catch (error: ZipException) {
            throw BadPackException("This isn't a sticker pack, or the file is damaged.")
        }
    }

    private fun InputStream.readAtMost(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) return out.toByteArray()
            out.write(buffer, 0, read)
            if (out.size() > limit) throw BadPackException("A sticker in this pack is too large for WhatsApp.")
        }
    }

    private fun read(folder: File): Pack? = try {
        val json = JSONObject(File(folder, MANIFEST).readText())
        val stickers = json.getJSONArray("stickers")
        Pack(
            id = json.getString("id"),
            name = json.getString("name"),
            publisher = json.getString("publisher"),
            animated = json.getBoolean("animated"),
            version = json.getString("version"),
            tray = json.getString("tray"),
            stickers = List(stickers.length()) { i ->
                val sticker = stickers.getJSONObject(i)
                val emojis = sticker.getJSONArray("emojis")
                Sticker(sticker.getString("file"), List(emojis.length()) { emojis.getString(it) })
            },
        )
    } catch (error: IOException) {
        null
    } catch (error: JSONException) {
        null
    }

    /** WhatsApp's own rules, checked here so a problem shows up at import. */
    private fun check(pack: Pack, folder: File) {
        val textsFit = listOf(pack.name, pack.publisher, pack.version).all { it.isNotBlank() && it.length <= MAX_TEXT }
        if (!ID.matches(pack.id) || !textsFit) throw BadPackException("This pack's details are damaged.")
        if (pack.stickers.size !in 3..30) throw BadPackException("WhatsApp packs need 3 to 30 stickers.")

        val tray = File(folder, pack.tray)
        if (!FILE.matches(pack.tray) || !tray.isFile || tray.length() > MAX_TRAY_BYTES || side(tray) !in 24..512) {
            throw BadPackException("This pack's icon is damaged.")
        }
        val limit = if (pack.animated) MAX_ANIMATED_BYTES else MAX_STATIC_BYTES
        pack.stickers.forEachIndexed { i, sticker ->
            val file = File(folder, sticker.file)
            val fine = FILE.matches(sticker.file) && file.isFile && file.length() <= limit && side(file) == 512 &&
                sticker.emojis.size in 1..3 && sticker.emojis.all { it.isNotBlank() }
            if (!fine) throw BadPackException("Sticker ${i + 1} doesn't meet WhatsApp's rules.")
        }
    }

    /** Width of a square image, or -1. */
    private fun side(file: File): Int {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return if (bounds.outWidth == bounds.outHeight) bounds.outWidth else -1
    }

    private companion object {
        val LOCK = Any()
        const val MANIFEST = "pack.json"
        const val MAX_ENTRIES = 64
        const val MAX_TEXT = 128
        const val MAX_TRAY_BYTES = 50 * 1024
        const val MAX_STATIC_BYTES = 100 * 1024
        const val MAX_ANIMATED_BYTES = 500 * 1024

        // Neither can hold a slash or start with a dot, so neither can leave its folder.
        val ID = Regex("[A-Za-z0-9_-][A-Za-z0-9._-]{0,126}")
        val FILE = Regex("[A-Za-z0-9_-]{1,64}\\.(webp|png)")
    }
}
