package com.godeck.launcher

import android.app.Application
import kotlinx.coroutines.launch
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.godeck.launcher.data.GameRepository
import com.godeck.launcher.data.Settings
import com.godeck.launcher.data.SteamGridDb
import com.godeck.launcher.data.Updater
import com.godeck.launcher.data.CloudSync
import com.godeck.launcher.data.community.GameExtrasRepository
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder

class GoDeckApp : Application(), SingletonImageLoader.Factory {
    lateinit var settings: Settings
        private set
    lateinit var repo: GameRepository
        private set
    lateinit var updater: Updater
        private set
    lateinit var sync: CloudSync
        private set
    lateinit var extras: GameExtrasRepository
        private set

    override fun onCreate() {
        super.onCreate()
        // Before anything is saved this launch: whether GoDeck had been used here already.
        com.godeck.launcher.ui.screens.Onboarding.noteExistingData(this)
        settings = Settings(this)
        com.godeck.launcher.data.community.RedditWeb.init(this)
        val sgdb = SteamGridDb { settings.value.sgdbApiKey }
        repo = GameRepository(this, settings, sgdb, com.godeck.launcher.data.SteamStore(), listOf(com.godeck.launcher.data.GeForceNow(this), com.godeck.launcher.data.XboxCloud(this)))
        updater = Updater(this, settings)

        // Reddit artwork comes from the Arctic Shift archive; no Reddit app ID is used.
        extras = GameExtrasRepository(this) { "" }
        sync = CloudSync(this, settings, repo, extras)
        // Background update checks (with a notification when a new version is out).
        com.godeck.launcher.data.UpdateNotifier.cleanUp(this)
        // While GoDeck is running, also check every hour.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            while (true) {
                updater.autoCheck()
                kotlinx.coroutines.delay(60L * 60 * 1000)
            }
        }
    }

    private val imageHttp by lazy {
        okhttp3.OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 64; maxRequestsPerHost = 24 })
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                val req = chain.request()
                chain.proceed(
                    if (req.header("User-Agent") != null) req
                    else req.newBuilder().header("User-Agent", com.godeck.launcher.data.community.BROWSER_UA_PUBLIC).build(),
                )
            }
            .build()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // Artwork grids load dozens of images from one host (Reddit, Steam); OkHttp's
                // default of 5 requests per host queued them up, so allow many more at once.
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { imageHttp }))
                // Animated GIFs / WebPs (community artwork).
                if (android.os.Build.VERSION.SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
            }
            .crossfade(220)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache {
                // Artwork is cached on disk so the library works offline after the first load.
                DiskCache.Builder()
                    .directory(cacheDir.resolve("artwork"))
                    .maxSizeBytes(512L * 1024 * 1024)
                    .build()
            }
            .build()
}
