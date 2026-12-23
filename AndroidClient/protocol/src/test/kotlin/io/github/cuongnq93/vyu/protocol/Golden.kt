package io.github.cuongnq93.vyu.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** The golden vectors AndroidClient/tools/golden/generate.sh wrote from Sources/StreamProtocol. */
object Golden {
    fun load(name: String): JsonElement {
        val stream = Golden::class.java.getResourceAsStream("/golden/$name")
            ?: error("golden/$name is missing: run AndroidClient/tools/golden/generate.sh")
        return stream.use { Json.parseToJsonElement(it.reader(Charsets.UTF_8).readText()) }
    }
}

/** "parameterSets" → "PARAMETER_SETS": a Swift case name as a Kotlin constant. */
fun upperSnake(camel: String): String = camel.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").uppercase()
