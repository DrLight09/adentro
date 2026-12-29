package io.github.drlight09.adentro.duplicates.ui

import android.util.Base64
import io.github.drlight09.adentro.duplicates.Category
import io.github.drlight09.adentro.duplicates.ENGINE_VERSION
import io.github.drlight09.adentro.duplicates.Signature
import io.github.drlight09.adentro.duplicates.Verdict
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Lo ya calculado, para no repetirlo. Las claves incluyen tamaño y fecha: si un archivo cambia, se
 * vuelve a analizar. Los veredictos se descartan cuando cambian las reglas del motor.
 */
class Store(private val file: File) {
    val hashes = ConcurrentHashMap<String, String>()
    val signatures = ConcurrentHashMap<String, Signature>()
    val verdicts = ConcurrentHashMap<String, Verdict>()
    val ignored: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun pair(a: String, b: String) = if (a < b) "$a|$b" else "$b|$a"

    init {
        runCatching {
            if (file.exists()) file.useLines { lines ->
                var current = false
                lines.forEach { line ->
                    val f = line.split('\t')
                    runCatching {
                        when (f[0]) {
                            "version" -> current = f[1].toInt() == ENGINE_VERSION
                            "H" -> hashes[f[1]] = f[2]
                            "I" -> ignored += f[1]
                            "S" -> if (current) signatures[f[1]] = Signature(f[2].toLong(), Base64.decode(f[3], Base64.NO_WRAP), f[4].toFloat())
                            "V" -> if (current) verdicts[f[1]] = Verdict(Category.valueOf(f[2]), f[4].split('\u001f'), f[3].toLongOrNull(), f[5].toFloat())
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    fun save() {
        val temporary = File(file.path + ".tmp")
        temporary.bufferedWriter().use { out ->
            out.appendLine("version\t$ENGINE_VERSION")
            hashes.forEach { (k, v) -> out.appendLine("H\t$k\t$v") }
            ignored.forEach { out.appendLine("I\t$it") }
            signatures.forEach { (k, s) ->
                out.appendLine("S\t$k\t${s.hash}\t${Base64.encodeToString(s.gray, Base64.NO_WRAP)}\t${s.aspect}")
            }
            verdicts.forEach { (k, v) ->
                val reasons = v.reasons.joinToString("\u001f") { it.replace('\t', ' ').replace('\n', ' ') }
                out.appendLine("V\t$k\t${v.category}\t${v.offsetMs ?: ""}\t$reasons\t${v.score}")
            }
        }
        temporary.renameTo(file)
    }
}
