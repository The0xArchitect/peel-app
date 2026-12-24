package app.peel.stickers

import android.content.Context
import android.database.Cursor
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The .wastickers files in assets come from the bot's own code: peel-bot/tests/make_samples.py. */
@RunWith(AndroidJUnit4::class)
class PackTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = PackStore(context)
    private val base = Uri.parse("content://app.peel.stickers.stickercontentprovider")

    @Before
    @After
    fun clean() {
        File(context.filesDir, "packs").deleteRecursively()
    }

    private fun sample(name: String): ByteArray =
        InstrumentationRegistry.getInstrumentation().context.assets.open("$name.wastickers").readBytes()

    private fun query(vararg path: String): List<Map<String, String?>> {
        val uri = path.fold(base.buildUpon()) { b, p -> b.appendPath(p) }.build()
        return context.contentResolver.query(uri, null, null, null, null)!!.use { cursor: Cursor ->
            List(cursor.count) { row ->
                cursor.moveToPosition(row)
                cursor.columnNames.associateWith { cursor.getString(cursor.getColumnIndexOrThrow(it)) }
            }
        }
    }

    private fun asset(pack: String, file: String): ByteArray {
        val uri = base.buildUpon().appendPath("stickers_asset").appendPath(pack).appendPath(file).build()
        return context.contentResolver.openAssetFileDescriptor(uri, "r")!!.createInputStream().use { it.readBytes() }
    }

    /** The checks in WhatsApp's StickerPackValidator, made through the provider as WhatsApp does. */
    private fun validateLikeWhatsApp(id: String) {
        val pack = query("metadata", id).single()
        val animated = pack["animated_sticker_pack"] == "1"
        assertTrue(Regex("[\\w-.,'\\s]+").matches(id) && !id.contains("..") && id.length <= 128)
        for (column in listOf("sticker_pack_name", "sticker_pack_publisher")) assertTrue(pack[column]!!.length in 1..128)
        assertTrue(pack["image_data_version"]!!.isNotEmpty())

        val tray = asset(id, pack["sticker_pack_icon"]!!)
        val icon = BitmapFactory.decodeByteArray(tray, 0, tray.size)
        assertTrue(tray.size <= 50 * 1024 && icon.width in 24..512 && icon.height in 24..512)

        val stickers = query("stickers", id)
        assertTrue(stickers.size in 3..30)
        for (sticker in stickers) {
            assertTrue(sticker["sticker_emoji"]!!.split(",").size in 1..3)
            val bytes = asset(id, sticker["sticker_file_name"]!!)
            assertTrue(bytes.size <= (if (animated) 500 else 100) * 1024)
            if (Build.VERSION.SDK_INT >= 28) {
                val image = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
                assertEquals(512, image.intrinsicWidth)
                assertEquals(512, image.intrinsicHeight)
                assertEquals(animated, image is AnimatedImageDrawable)
            }
        }
    }

    @Test
    fun whatsAppCanReadPacksMadeByTheBot() {
        assertEquals("Sample.animated", store.import(sample("animated").inputStream()).id)
        store.import(sample("static").inputStream())
        assertEquals(setOf("Sample.animated", "Sample.static"), query("metadata").map { it["sticker_pack_identifier"] }.toSet())
        validateLikeWhatsApp("Sample.animated")
        validateLikeWhatsApp("Sample.static")
        assertEquals("😀", query("stickers", "Sample.animated")[0]["sticker_emoji"])
    }

    @Test
    fun importingAgainReplacesThePack() {
        store.import(sample("static").inputStream())
        val changed = rebuild(sample("static")) { name, data ->
            if (name == "pack.json") JSONObject(String(data)).put("name", "Renamed").put("version", "2").toString().toByteArray() else data
        }
        store.import(changed.inputStream())
        assertEquals(listOf("Renamed"), store.list().map { it.name })
        assertEquals("2", query("metadata", "Sample.static").single()["image_data_version"])
        store.delete("Sample.static")
        assertTrue(query("metadata").isEmpty() && query("stickers", "Sample.static").isEmpty())
    }

    @Test
    fun onlyListedFilesAreServed() {
        store.import(sample("static").inputStream())
        for (file in listOf("pack.json", "../Sample.static/01.webp", "nope.webp")) {
            assertThrows(FileNotFoundException::class.java) { asset("Sample.static", file) }
        }
        assertNull(store.file("..", "01.webp"))
    }

    @Test
    fun hostileOrBrokenFilesAreRefusedAndLeaveNothingBehind() {
        store.import(sample("static").inputStream())
        val outside = File(context.filesDir, "evil.webp")
        fun manifest(change: JSONObject.() -> Unit) = rebuild(sample("static")) { name, data ->
            if (name == "pack.json") JSONObject(String(data)).apply(change).toString().toByteArray() else data
        }
        val bad = mapOf(
            "not a zip" to "hello".toByteArray(),
            "empty" to ByteArray(0),
            "cut short" to sample("static").copyOf(4000),
            "id leaves folder" to manifest { put("id", "../../evil") },
            "id is dots" to manifest { put("id", "..") },
            "tray leaves folder" to manifest { put("tray", "../x.png") },
            "missing sticker" to manifest { getJSONArray("stickers").getJSONObject(0).put("file", "99.webp") },
            "too few" to manifest { getJSONArray("stickers").remove(0) },
            "no emoji" to manifest { getJSONArray("stickers").getJSONObject(0).getJSONArray("emojis").remove(0) },
            "oversized" to rebuild(sample("static")) { name, data -> if (name == "01.webp") ByteArray(50_000_000) else data },
            "not an image" to rebuild(sample("static")) { name, data -> if (name == "01.webp") ByteArray(900) else data },
            "entry leaves folder" to zip(entries(sample("static")) + ("../../evil.webp" to ByteArray(10))),
            "many entries" to zip((1..500).associate { "a$it.webp" to ByteArray(1) }),
        )
        for ((why, bytes) in bad) {
            assertThrows(why, BadPackException::class.java) { store.import(ByteArrayInputStream(bytes)) }
            assertEquals(why, listOf("Sample.static"), File(context.filesDir, "packs").list()!!.toList())
        }
        assertTrue(!outside.exists() && !File(context.dataDir, "evil.webp").exists())
        validateLikeWhatsApp("Sample.static")
    }

    private fun entries(file: ByteArray): Map<String, ByteArray> = buildMap {
        ZipInputStream(file.inputStream()).use { zip ->
            while (true) put((zip.nextEntry ?: break).name, zip.readBytes())
        }
    }

    private fun rebuild(file: ByteArray, change: (String, ByteArray) -> ByteArray) =
        zip(entries(file).mapValues { (name, data) -> change(name, data) })

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
            }
        }
    }.toByteArray()
}
