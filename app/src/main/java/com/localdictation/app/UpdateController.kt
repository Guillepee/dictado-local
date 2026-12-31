package com.localdictation.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class UpdateController(private val activity: Activity) {
    private val service = GitHubUpdates(activity)
    private val executor = Executors.newSingleThreadExecutor()
    private var dialog: AlertDialog? = null
    private var operation: AtomicBoolean? = null
    @Volatile private var destroyed = false

    fun close() {
        destroyed = true
        operation?.set(true)
        dialog?.dismiss()
        executor.shutdownNow()
    }

    fun show() {
        if (destroyed || dialog?.isShowing == true) return
        val panel = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
        }
        val status = TextView(activity).apply {
            text = "Versión instalada: " + service.installed.versionName
            panel.addView(this)
        }
        val check = Button(activity).apply { text = "Buscar actualizaciones"; panel.addView(this) }
        val download = Button(activity).apply { text = "Descargar actualización"; visibility = View.GONE; panel.addView(this) }
        val install = Button(activity).apply { text = "Instalar actualización"; visibility = View.GONE; panel.addView(this) }
        var available: AvailableUpdate? = null
        fun lock(locked: Boolean) { check.isEnabled = !locked; download.isEnabled = !locked; install.isEnabled = !locked }
        val d = AlertDialog.Builder(activity).setTitle("Actualizaciones").setView(panel)
            .setNegativeButton("Cerrar", null).create()
        dialog = d
        fun isCurrent() = !destroyed && dialog === d && d.isShowing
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
                        // A user may have reopened the dialog while cancellation finished.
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
        check.setOnClickListener {
            available = null; download.visibility = View.GONE; install.visibility = View.GONE
            work("Buscando en GitHub…", { service.latest() }) { release ->
                available = release
                status.text = if (release == null) "Ya tenés la última versión." else
                    "Disponible: " + release.tag + " (" + ((release.size + 1048575) / 1048576) + " MB aprox.)"
                download.visibility = if (release == null) View.GONE else View.VISIBLE
            }
        }
        download.setOnClickListener {
            val release = available ?: return@setOnClickListener
            install.visibility = View.GONE
            work("Descargando…", { cancel ->
                service.download(release, { cancel.get() || destroyed }) { percent ->
                    activity.runOnUiThread { if (isCurrent() && !cancel.get()) status.text = "Descargando… $percent%" }
                }
            }) {
                status.text = "APK verificado. Confirmá la instalación en Android."
                install.visibility = View.VISIBLE
            }
        }
        install.setOnClickListener {
            if (!activity.packageManager.canRequestPackageInstalls()) {
                status.text = "Permití instalar aplicaciones desde Dictado Local y volvé para tocar Instalar actualización."
                runCatching { activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.packageName))) }.onFailure {
                    status.text = "No se pudo abrir el permiso de instalación."
                }
                return@setOnClickListener
            }
            work("Verificando APK…", { service.verifyArchive(service.apk, available?.tag) }) {
                val uri = Uri.parse("content://" + activity.packageName + ".updates/update.apk")
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    clipData = ClipData.newRawUri("Actualización", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { activity.startActivity(intent) }.onFailure {
                    status.text = "No se pudo abrir el instalador de Android."
                }
            }
        }
        d.setOnDismissListener { operation?.set(true); if (dialog === d) dialog = null }
        if (operation != null) { lock(true); status.text = "Terminando la operación anterior…" }
        d.show()
    }

}
