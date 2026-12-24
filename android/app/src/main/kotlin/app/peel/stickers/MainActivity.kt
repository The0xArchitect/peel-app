package app.peel.stickers

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.Executors

class MainActivity : FlutterActivity() {
    private val store by lazy { PackStore(applicationContext) }
    private val whatsApp by lazy { WhatsApp(applicationContext) }
    private val background = Executors.newSingleThreadExecutor()
    private lateinit var channel: MethodChannel

    /** Flutter starts after the intent that opened us arrives, so news waits until it asks. */
    private var flutterReady = false
    private val waiting = mutableListOf<Pair<String, Any>>()
    private var addResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "app.peel.stickers/native")
        channel.setMethodCallHandler(::onCall)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) importFrom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        importFrom(intent)
    }

    override fun onDestroy() {
        background.shutdown()
        super.onDestroy()
    }

    private fun onCall(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "ready" -> {
                flutterReady = true
                waiting.forEach { (method, value) -> channel.invokeMethod(method, value) }
                waiting.clear()
                result.success(null)
            }
            "list" -> background.execute {
                val packs = store.list().map(::describe)
                runOnUiThread { result.success(packs) }
            }
            "delete" -> background.execute {
                store.delete(call.arguments as String)
                runOnUiThread { result.success(null) }
            }
            "pick" -> {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                open(intent, PICK)
                result.success(null)
            }
            "openLink" -> result.success(open(Intent(Intent.ACTION_VIEW, Uri.parse(call.arguments as String)), null))
            "add" -> add(call.arguments as String, result)
            else -> result.notImplemented()
        }
    }

    private fun open(intent: Intent, code: Int?): Boolean = try {
        if (code == null) startActivity(intent) else startActivityForResult(intent, code)
        true
    } catch (error: ActivityNotFoundException) {
        false
    }

    private fun describe(pack: Pack): Map<String, Any> {
        val folder = File(filesDir, "packs/${pack.id}")
        return mapOf(
            "id" to pack.id,
            "name" to pack.name,
            "publisher" to pack.publisher,
            "animated" to pack.animated,
            "tray" to File(folder, pack.tray).path,
            "stickers" to pack.stickers.map { mapOf("path" to File(folder, it.file).path, "emoji" to it.emojis.joinToString("")) },
            "added" to whatsApp.hasPack(pack.id),
        )
    }

    // Adding to WhatsApp

    private fun add(id: String, result: MethodChannel.Result) {
        val intent = store.get(id)?.let(whatsApp::addIntent)
        if (intent == null) {
            result.success(mapOf("status" to "missing"))
            return
        }
        addResult?.success(mapOf("status" to "cancelled"))
        addResult = result
        if (!open(intent, ADD)) finishAdd("missing")
    }

    private fun finishAdd(status: String, reason: String? = null) {
        addResult?.success(mapOf("status" to status, "reason" to reason))
        addResult = null
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            ADD -> {
                val reason = data?.getStringExtra("validation_error")
                when {
                    resultCode == RESULT_OK -> finishAdd("added")
                    reason != null -> finishAdd("rejected", reason)
                    else -> finishAdd("cancelled")
                }
            }
            PICK -> data?.data?.let(::importFrom)
        }
    }

    // Importing

    private fun importFrom(intent: Intent) {
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND ->
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri?.scheme == "content") importFrom(uri)
    }

    private fun importFrom(uri: Uri) = background.execute {
        val (method, value) = try {
            val input = contentResolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())
            "imported" to input.use(store::import).id
        } catch (error: BadPackException) {
            "importFailed" to error.message!!
        } catch (error: Exception) {
            Log.w("Peel", "import failed", error)
            "importFailed" to "Peel couldn't read that file."
        }
        runOnUiThread { if (flutterReady) channel.invokeMethod(method, value) else waiting += method to value }
    }

    private companion object {
        const val ADD = 200
        const val PICK = 201
    }
}
