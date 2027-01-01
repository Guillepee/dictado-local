package com.localdictation.app

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ModelCatalogTest {
    @Test fun catalogHasDistinctFilesAndPinnedHashes() {
        val official = ModelCatalog.official
        assertEquals(38, official.size)
        assertEquals(official.size, official.map { it.id }.distinct().size)
        assertEquals(ModelCatalog.packages.size, ModelCatalog.packages.map { it.storageName }.distinct().size)
        official.forEach {
            assertTrue(it.languages.isNotEmpty())
            val download = requireNotNull(it.download)
            assertTrue(download.sha256.matches(Regex("[0-9a-f]{64}")))
            assertEquals(it.id + ".tzf.gz", download.filename)
            assertEquals("tinyasr", it.engineId)
        }
    }
    @Test fun legacyPathsRemainUnchangedAndVadIsShared() {
        val root = File("/private/models")
        assertEquals(File(root, "asr.tzf"), ModelCatalog.default.files(root).acoustic)
        assertEquals(File(root, "vad.onnx"), ModelCatalog.default.files(root).vad)
        assertEquals(File(root, "asr-custom.tzf"), ModelCatalog.custom.files(root).acoustic)
        assertTrue(ModelCatalog.packages.all { it.files(root).vad == File(root, "vad.onnx") })
        assertEquals(ModelCatalog.default, ModelCatalog.resolve(null))
        assertEquals(ModelCatalog.default, ModelCatalog.resolve("unknown"))
    }
    @Test fun modelSelectionAlwaysUsesSupportedLanguage() {
        val default = ModelCatalog.default
        assertEquals("es", default.compatibleLanguage(null))
        assertEquals("en", default.compatibleLanguage("EN"))
        assertEquals("es", default.compatibleLanguage("zh"))
        val frenchGerman = ModelCatalog.resolve("fr-de")
        assertEquals("fr", frenchGerman.compatibleLanguage("es"))
        assertEquals("de", frenchGerman.compatibleLanguage("de"))
        assertEquals("yue", ModelCatalog.custom.compatibleLanguage("yue"))
        assertEquals("es", ModelCatalog.custom.compatibleLanguage("../bad"))
    }
    @Test fun gateBlocksFileWritesUntilEverySessionCloses() {
        val gate = ModelOperationGate()
        val a = gate.read()!!
        val b = gate.read()!!
        assertNull(gate.write())
        a.close(); a.close()
        assertNull(gate.write())
        b.close()
        val writer = gate.write()!!
        assertNull(gate.read())
        assertNull(gate.write())
        writer.close(); writer.close()
        gate.read()!!.use { assertNull(gate.write()) }
        gate.write()!!.close()
    }
}
