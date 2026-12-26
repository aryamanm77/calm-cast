package app.calmcast.audio

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object BundledEnglish {
    private const val ROOT = "vosk-model-small-en-us-0.15/"
    private const val SHA256 = "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
    private const val SIZE = 70_898_967L
    private val lock = Mutex()

    // Keep the working copy in place until the native recognizer has closed.
    suspend fun use(context: Context, action: suspend () -> Unit) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (!ready(context.model())) unpack(context)
                action()
            }
        }

    suspend fun remove(context: Context): Boolean =
        withContext(Dispatchers.IO) {
            if (!lock.tryLock()) return@withContext false
            try {
                context.model().deleteRecursively()
            } finally {
                lock.unlock()
            }
        }

    private fun ready(root: File) =
        File(root, "am/final.mdl").length() == 15_962_575L &&
            File(root, "graph/Gr.fst").length() == 24_013_795L &&
            File(root, "graph/HCLr.fst").length() == 22_416_994L &&
            File(root, "conf/model.conf").isFile &&
            root.walkTopDown().filter { it.isFile }.sumOf { it.length() } == SIZE

    private suspend fun unpack(context: Context) {
        val temp = File(context.filesDir, "installing")
        temp.deleteRecursively()
        check(context.filesDir.usableSpace > SIZE && temp.mkdir())
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = ByteArray(65536)
            context.assets.open("english.zip").buffered().use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(bytes)
                    if (n < 0) break
                    digest.update(bytes, 0, n)
                }
            }
            check(digest.digest().joinToString("") { "%02x".format(it) } == SHA256)
            var total = 0L
            ZipInputStream(context.assets.open("english.zip").buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(entry.name.startsWith(ROOT))
                    if (entry.isDirectory) continue
                    val out = File(temp, entry.name.removePrefix(ROOT))
                    require(out.canonicalPath.startsWith(temp.canonicalPath + "/"))
                    out.parentFile!!.mkdirs()
                    out.outputStream().use { file ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = zip.read(bytes)
                            if (n < 0) break
                            total += n
                            check(total <= SIZE)
                            file.write(bytes, 0, n)
                        }
                    }
                }
            }
            check(ready(temp))
            currentCoroutineContext().ensureActive()
            val target = context.model()
            if (target.exists()) check(target.deleteRecursively())
            check(temp.renameTo(target))
        } finally {
            temp.deleteRecursively()
        }
    }
}
