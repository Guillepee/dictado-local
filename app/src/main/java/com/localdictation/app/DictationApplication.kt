package com.localdictation.app

import android.app.Application
import android.content.ComponentCallbacks2

/** Cache lifetime belongs to the process, not to a particular Activity or dictation. */
class DictationApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("dictation", MODE_PRIVATE)
        TinyAsrModelCache.configure(prefs.getInt(ModelCacheSettings.PREF_KEY, ModelCacheSettings.DEFAULT_SECONDS))
    }
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // UI_HIDDEN is normal for dictating elsewhere. Only pressure/background events evict.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level in ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW..ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) {
            TinyAsrModelCache.invalidate()
        }
    }
    @Deprecated("Memory pressure callback")
    override fun onLowMemory() {
        super.onLowMemory()
        TinyAsrModelCache.invalidate()
    }
}
