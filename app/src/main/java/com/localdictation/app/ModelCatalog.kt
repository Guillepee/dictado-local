package com.localdictation.app

import java.io.File
import java.util.Locale

/** Data only. All executables are bundled and individually adapted in the application. */
internal data class ModelPackage(
    val id: String,
    val engineId: String,
    val languages: List<String>,
    val download: ModelDownload?,
    val sizeMb: Double?
) {
    val custom: Boolean get() = download == null
    val title: String get() = if (custom) "Modelo personalizado (TinyASR)" else
        languages.sortedBy { if (it == "es") "" else ModelCatalog.languageName(it) }
            .joinToString(" · ") { ModelCatalog.languageName(it) }
    val storageName: String get() = if (id == ModelCatalog.DEFAULT_ID) "asr.tzf" else "asr-$id.tzf"
    fun files(root: File) = ModelFiles(File(root, storageName), File(root, "vad.onnx"))

    fun compatibleLanguage(requested: String?): String {
        val normalized = requested.orEmpty().trim().lowercase(Locale.ROOT)
        if (custom) return normalized.takeIf { ModelCatalog.validLanguage(it) } ?: "es"
        return normalized.takeIf { it in languages } ?: "es".takeIf { it in languages } ?: languages.first()
    }
}

internal object ModelCatalog {
    const val DEFAULT_ID = "en-es-it-pt"
    const val CUSTOM_ID = "custom"
    const val ACTIVE_KEY = "active_model_package"
    const val LANGUAGE_KEY = "language"
    private fun official(id: String, sizeMb: Double, sha: String): ModelPackage =
        ModelPackage(id, "tinyasr", id.split('-'), ModelDownload("TinyASR ($id)", "$id.tzf.gz", sha), sizeMb)

    // Source: TelegramMessenger/TinyASR, checkpoints/manifest.json runtime_sha256.
    // Model sizes are approximate compressed MB from its official models directory.
    val official = listOf(
        official("am", 36.7, "51a75b6df8bdc1b1d220015c5a9849499dfe63b8e1c59b7e9d4fa5777f6bb827"),
        official("ar", 31.3, "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3"),
        official("be", 36.8, "550c75a2e67f7d9a8f9a294a30d174ea3d4e6823035ce7905581f034c406f744"),
        official("bg-sr-hr-bs-sl-mk", 36.8, "5a0818f88129b4ca15a6e5684901329a056661d9b8b8025d69ac8bb242d9d189"),
        official("bn", 35.8, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791"),
        official("el", 35.8, "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361"),
        official("en-es-it-pt", 32.2, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"),
        official("en-fa", 30.1, "026ec5da9f9eede7619f2c18e1fe2766a389dd6368f998572d2edc7cb9e36411"),
        official("en-km", 30.1, "3c967ecf85208ef859f8610084df306b844f01a82f072aeda1413f960774d590"),
        official("en-ru-uk", 33.4, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"),
        official("fa", 35.8, "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f"),
        official("fr-de", 32.3, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226"),
        official("gu-bn-pa-si-or-as", 38.3, "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d"),
        official("he", 37.8, "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365"),
        official("hi-mr-ur", 31.8, "e3e961db0dfb0fc7508b70015280a1e7aae97d5a458840ca08b7d475e59a94ed"),
        official("hu-fi-et", 37.8, "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353"),
        official("id-ms", 31.3, "5f4dc3a9a59b4ffbac3dfcef3cbd487c1859cb3967f38c1400e7a85230ae7eac"),
        official("ja", 38.8, "a45ae9ceefd835f445129186d305162ee40a2c7603b2c8bd762e4a51cbb303d7"),
        official("ka-hy", 36.8, "28977ea8f4dae34968e1bc8f717dc8c34773fdbad97e5991c4fa369e22e5d73b"),
        official("kk-ky", 37.8, "9af0bc3bb49824d7c5e02a9f81118b19d5d8984af75479a8ab18e8e0ccc7bd12"),
        official("ko", 37.8, "90628502ceb88b0d06f7d47a0d01f2a2c5be7ff5df940050c8a58837396a24f0"),
        official("ku", 36.8, "142e1985f19571e75761fecd7d40d27d67f6c21090e4245cdebbb28205b08ae8"),
        official("lt-lv", 36.8, "908d833e27a77289c20ff114b9567e45836d33eb7b79af037df649906b7d6991"),
        official("mn", 36.7, "4ad0c074a4996f2e7de27a96504b5967fb53dc218b1c701c7c7b34d87f50f295"),
        official("my", 35.8, "d0deec7b8c745e5f66424c3b98e745d300b0c5f881372a040216dfcbdffda7ce"),
        official("nl-sv-no-da-is-af", 38.3, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234"),
        official("pl-cs-sk", 31.8, "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd"),
        official("ro-sq", 36.8, "3ded1e7a2330cf38ebabbf1521d90f91ab6f3c32fbf01be009910fc190546d91"),
        official("ta-te-kn-ml", 38.7, "650a602c38c3472f0edc7aed79419fa059dc1b8887dc2e49e2333503add04853"),
        official("tg", 36.7, "362f72d70df36b7c7dfeb78b440165d2c3035468dcb39eed0997aa371ebe2f69"),
        official("th-lo", 36.8, "0293cfe94a3a344c308365e348570427d6436f7bcc737da961d69eedc4c2b7d8"),
        official("tk", 36.8, "17c8a03f92f6a80f3d20536fea81b685b8fe801f7b2226c767cf0f27fb27c967"),
        official("tr-az", 31.3, "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78"),
        official("tt-ba", 37.8, "3417ec872ce7cd9fff0935534a01d788d05b66d5c3e1b6c84f2b46d020442052"),
        official("uz", 34.2, "28593eb4d94907077162a508c3953913e25ee1ae7e1c49888812e86e4a955546"),
        official("vi", 36.8, "57435cb0ccc03aabd571b15fe550dcb5474f7abc75d4e7f541aaa7d5cf6d25fe"),
        official("yue", 39.7, "8e7cce5aed5c546930259bb7f0eb5073b72194c2a403775b5b30e00c32fec29e"),
        official("zh", 37.2, "533cd1ccf30fc6f4e0308dfa81f80f0323bacc51a927c1850a24e7a8e176bb59")
    )
    val custom = ModelPackage(CUSTOM_ID, "tinyasr", emptyList(), null, null)
    val packages = official + custom
    val default = requireNotNull(official.find { it.id == DEFAULT_ID })

    fun resolve(id: String?): ModelPackage = packages.find { it.id == id } ?: default
    fun languageName(language: String): String {
        if (language == "yue") return "Cantonés"
        return Locale.forLanguageTag(language).getDisplayLanguage(Locale("es"))
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("es")) else it.toString() }
    }
    fun validLanguage(value: String) = value.matches(Regex("[a-z]{2,3}(-[a-z0-9]{2,8}){0,2}"))
    fun languageKey(profile: ModelPackage) = "model_language_" + profile.id
}

internal data class ModelSelection(val profile: ModelPackage, val files: ModelFiles, val language: String) {
    val ready: Boolean get() = files.acoustic.isFile && files.vad.isFile
}

/** Model file writes must never overlap capture/inference. Multiple reads use the engine cache's
 * existing exclusive native leases. Switching a preference does not modify existing files. */
internal class ModelOperationGate {
    private var readers = 0
    private var writer = false

    @Synchronized fun read(): AutoCloseable? {
        if (writer) return null
        readers++
        return token { readers-- }
    }
    @Synchronized fun write(): AutoCloseable? {
        if (writer || readers > 0) return null
        writer = true
        return token { writer = false }
    }
    private fun token(release: () -> Unit): AutoCloseable = object : AutoCloseable {
        private var closed = false
        override fun close() {
            synchronized(this@ModelOperationGate) {
                if (!closed) { closed = true; release() }
            }
        }
    }
}

internal object ModelAccess {
    val gate = ModelOperationGate()
}
