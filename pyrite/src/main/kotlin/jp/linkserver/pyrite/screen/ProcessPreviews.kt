package jp.linkserver.pyrite.screen

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.ImageBitmap

/** Application callbacks are shared by all attached transition hosts. */
internal object ProcessPreviews : ComponentCallbacks2 {
    private var hosts = 0
    private var shared: PreviewCache<ImageBitmap>? = null

    fun cache(context: Context): PreviewCache<ImageBitmap> {
        shared?.let { return it }
        val limit = if (context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true) 2 else 4
        return PreviewCache<ImageBitmap>(limit, limit * 10L * 1024 * 1024).also { shared = it }
    }

    fun attach(context: Context) {
        if (hosts++ == 0) context.applicationContext.registerComponentCallbacks(this)
    }

    fun detach(context: Context) {
        if (--hosts == 0) context.applicationContext.unregisterComponentCallbacks(this)
    }

    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            shared?.trim(background = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit
    @Deprecated("Use onTrimMemory")
    override fun onLowMemory() { shared?.trim(background = true) }
}
