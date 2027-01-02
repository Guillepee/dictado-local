package com.localdictation.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class UpdateController(private val activity: Activity) {
    private val service = GitHubUpdates(activity)
    private val executor = Executors.newSingleThreadExecutor()
    private var dialog: AlertDialog? = null
    private var operation: AtomicBoolean? = null
    private var permissionResult: (() -> Unit)? = null
    private var pendingInstaller: (() -> Unit)? = null
    private var resumed = false
    @Volatile private var destroyed = false

    private companion object {
        const val INSTALL_PERMISSION_REQUEST = 4201
    }

    fun close() {
        destroyed = true
        permissionResult = null
        pendingInstaller = null
        operation?.set(true)
        dialog?.dismiss()
        executor.shutdownNow()
    }

    fun onResume() {
        resumed = true
        val callback = pendingInstaller
        pendingInstaller = null
        callback?.invoke()
    }

    fun onPause() {
        resumed = false
    }

    fun onActivityResult(requestCode: Int): Boolean {
        if (requestCode != INSTALL_PERMISSION_REQUEST) return false
        val callback = permissionResult
        permissionResult = null
        callback?.invoke()
        return true
    }

    @Suppress("DEPRECATION")
    fun show() {
        if (destroyed || dialog?.isShowing == true) return
        val design = VoiceDesign(activity)
        val panel = design.panel(vertical = VoiceDesign.Space.M)
        val status = design.text("Versión instalada: " + service.installed.versionName, VoiceDesign.TextRole.BODY)
        panel.addView(status)
        val progress = android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(design.blue)
            progressTintList = android.content.res.ColorStateList.valueOf(design.blue)
            visibility = View.GONE
        }
        panel.addView(progress, LinearLayout.LayoutParams(-1, -2).apply { topMargin = design.dp(12) })
        val check = design.button("Volver a buscar").apply { visibility = View.GONE }
        val update = design.button("Actualizar ahora", VoiceDesign.Action.PRIMARY).apply { visibility = View.GONE }
        design.addAction(panel, check)
        design.addAction(panel, update)
        var available: AvailableUpdate? = null
        var downloaded: AvailableUpdate? = null
        val d = design.dialog().setTitle("Actualizaciones").setView(panel)
            .setNegativeButton("Cerrar", null).create()
        dialog = d
        fun isCurrent() = !destroyed && dialog === d && d.isShowing

        fun lock(locked: Boolean) {
            progress.visibility = if (locked) View.VISIBLE else View.GONE
            if (locked) { progress.isIndeterminate = true; progress.progress = 0 }
            check.isEnabled = !locked
            update.isEnabled = !locked
            check.visibility = if (available == null && !locked) View.VISIBLE else View.GONE
        }

        fun <T> work(text: String, action: (AtomicBoolean) -> T, done: (T) -> Unit) {
            if (operation != null) return
            val cancel = AtomicBoolean(false)
            operation = cancel
            lock(true)
            status.text = text
            executor.execute {
                val result = runCatching { action(cancel) }
                activity.runOnUiThread {
                    if (operation === cancel) operation = null
                    if (!isCurrent()) {
                        // A reopened dialog waits until the abandoned task has actually finished.
                        if (!destroyed && dialog?.isShowing == true) { dialog?.dismiss(); show() }
                        return@runOnUiThread
                    }
                    lock(false)
                    if (!cancel.get()) result.onSuccess(done).onFailure {
                        status.text = if (it is IllegalStateException || it is IllegalArgumentException)
                            it.message ?: "No se pudo completar la operación."
                        else "No se pudo completar la operación. Revisá tu conexión a Internet."
                    }
                }
            }
        }

        fun findUpdate() {
            available = null
            downloaded = null
            update.visibility = View.GONE
            work("Buscando en GitHub…", { service.latest() }) { release ->
                available = release
                status.text = if (release == null) "Ya tenés la última versión." else
                    "Disponible: " + release.tag + " (" + ((release.size + 1048575) / 1048576) + " MB aprox.)"
                check.visibility = if (release == null) View.VISIBLE else View.GONE
                update.visibility = if (release == null) View.GONE else View.VISIBLE
            }
        }

        fun openInstaller() {
            val uri = Uri.parse("content://" + activity.packageName + ".updates/update.apk")
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                clipData = ClipData.newRawUri("Actualización", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            status.text = "APK verificado. Confirmá la instalación en Android."
            runCatching { activity.startActivity(intent) }.onFailure {
                status.text = "No se pudo abrir el instalador de Android. Podés reintentar."
            }
        }

        fun downloadAndInstall(release: AvailableUpdate) {
            if (!isCurrent()) return
            val reuse = downloaded == release && service.apk.isFile
            downloaded = null
            work(if (reuse) "Verificando APK…" else "Descargando…", { cancel ->
                if (reuse) {
                    service.verifyArchive(service.apk, release.tag)
                } else {
                    service.download(release, { cancel.get() || destroyed }) { percent ->
                        activity.runOnUiThread {
                            if (isCurrent() && !cancel.get()) {
                                status.text = "Descargando… $percent%"
                                progress.isIndeterminate = false
                                progress.progress = percent.coerceIn(0, 100)
                            }
                        }
                    }
                }
            }) {
                // A downloaded APK is never opened until download() has verified its size,
                // SHA-256, package, version and signing certificate.
                downloaded = release
                val launch: () -> Unit = {
                    if (isCurrent()) {
                        lock(false)
                        if (activity.packageManager.canRequestPackageInstalls()) {
                            openInstaller()
                        } else {
                            status.text = "El permiso de instalación cambió. Tocá Actualizar ahora para continuar."
                        }
                    }
                }
                if (resumed) launch() else {
                    lock(true)
                    status.text = "APK verificado. La instalación se abrirá al volver a Voice."
                    pendingInstaller = launch
                }
            }
        }

        check.setOnClickListener { findUpdate() }
        update.setOnClickListener {
            val release = available ?: return@setOnClickListener
            if (activity.packageManager.canRequestPackageInstalls()) {
                downloadAndInstall(release)
            } else {
                // Permission is requested before downloading, and the original user action
                // resumes automatically if Android grants it.
                lock(true)
                status.text = "Permití instalar aplicaciones desde Voice en Android."
                permissionResult = {
                    if (isCurrent()) {
                        if (activity.packageManager.canRequestPackageInstalls()) {
                            downloadAndInstall(release)
                        } else {
                            lock(false)
                            status.text = "No se concedió el permiso de instalación. Podés reintentar."
                        }
                    }
                }
                runCatching {
                    activity.startActivityForResult(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + activity.packageName)), INSTALL_PERMISSION_REQUEST)
                }.onFailure {
                    permissionResult = null
                    lock(false)
                    status.text = "No se pudo abrir el permiso de instalación."
                }
            }
        }

        d.setOnDismissListener {
            if (dialog === d) {
                permissionResult = null
                pendingInstaller = null
                operation?.set(true)
                dialog = null
            }
        }
        d.show()
        if (operation != null) {
            lock(true)
            status.text = "Terminando la operación anterior…"
        } else {
            findUpdate()
        }
    }
}
