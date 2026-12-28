package com.example.streamforge

import android.app.Application
import com.example.streamforge.auth.GoogleAuth
import com.example.streamforge.data.PreferencesStore
import com.example.streamforge.download.DownloadManager
import com.example.streamforge.net.AdBlockInterceptor
import com.example.streamforge.net.ApifyDownloaderClient
import com.example.streamforge.net.ClipFetchClient
import com.example.streamforge.net.InnerTube
import com.example.streamforge.net.ProxyConfigManager
import com.example.streamforge.net.RssFeedClient
import com.example.streamforge.net.UniversalMediaExtractor
import com.example.streamforge.plugins.PluginLoader
import com.example.streamforge.torrent.TorrentEngine
import com.example.streamforge.torrent.TorrentStreamServer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Manual DI container wiring all StreamForge + NouTube engines over one AdBlock-filtered OkHttp stack.
 */
class StreamForgeApp : Application() {

    lateinit var adBlockInterceptor: AdBlockInterceptor
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var innerTube: InnerTube
        private set
    lateinit var rssFeedClient: RssFeedClient
        private set
    lateinit var pluginLoader: PluginLoader
        private set
    lateinit var torrentStreamServer: TorrentStreamServer
        private set
    lateinit var torrentEngine: TorrentEngine
        private set
    lateinit var downloadManager: DownloadManager
        private set
    lateinit var googleAuth: GoogleAuth
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var apifyClient: ApifyDownloaderClient
        private set
    lateinit var clipFetchClient: ClipFetchClient
        private set
    lateinit var proxyConfigManager: ProxyConfigManager
        private set
    lateinit var universalMediaExtractor: UniversalMediaExtractor
        private set

    override fun onCreate() {
        super.onCreate()
        adBlockInterceptor = AdBlockInterceptor(this)
        proxyConfigManager = ProxyConfigManager(this)
        okHttpClient = OkHttpClient.Builder()
            .addInterceptor(adBlockInterceptor)
            .proxySelector(proxyConfigManager.proxySelector)
            .proxyAuthenticator(proxyConfigManager.proxyAuthenticator)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        universalMediaExtractor = UniversalMediaExtractor(okHttpClient, adBlockInterceptor)
        pluginLoader = PluginLoader(this, adBlockInterceptor, okHttpClient)
        innerTube = InnerTube(okHttpClient)
        rssFeedClient = RssFeedClient(okHttpClient)
        torrentStreamServer = TorrentStreamServer(okHttpClient, preferredPort = 8888)
        torrentEngine = TorrentEngine(this, okHttpClient, torrentStreamServer)
        downloadManager = DownloadManager(this, okHttpClient, torrentEngine, pluginLoader)
        googleAuth = GoogleAuth(this)
        preferencesStore = PreferencesStore(this)
        apifyClient = ApifyDownloaderClient(this, okHttpClient)
        clipFetchClient = ClipFetchClient(this, okHttpClient)
    }

    override fun onTerminate() {
        torrentStreamServer.stop()
        super.onTerminate()
    }
}
