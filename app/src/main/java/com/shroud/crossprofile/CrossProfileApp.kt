package com.shroud.crossprofile

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.shroud.crossprofile.ai.AIProviderManager
import com.shroud.crossprofile.core.preferences.AppPreferences
import com.shroud.crossprofile.core.security.SecureCredentialStore
import com.shroud.crossprofile.core.util.ImageUtils
import com.shroud.crossprofile.data.db.CrossProfileDatabase
import com.shroud.crossprofile.data.repository.HistoryRepository
import com.shroud.crossprofile.osint.GlobalOsintResolver
import com.shroud.crossprofile.pipeline.IdentificationPipeline
import com.shroud.crossprofile.platform.SocialPlatformDetector
import com.shroud.crossprofile.screening.OnDeviceModelManager
import com.shroud.crossprofile.screening.OnDeviceScreenshotScreener

class CrossProfileApp : Application() {

    lateinit var credentialStore: SecureCredentialStore
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var database: CrossProfileDatabase
        private set

    lateinit var historyRepository: HistoryRepository
        private set

    lateinit var providerManager: AIProviderManager
        private set

    lateinit var platformDetector: SocialPlatformDetector
        private set

    lateinit var modelManager: OnDeviceModelManager
        private set

    lateinit var screenshotScreener: OnDeviceScreenshotScreener
        private set

    lateinit var osintResolver: GlobalOsintResolver
        private set

    lateinit var pipeline: IdentificationPipeline
        private set

    override fun onCreate() {
        super.onCreate()
        ImageUtils.cleanupTempFiles(cacheDir)
        createNotificationChannels()

        credentialStore = SecureCredentialStore(this)
        preferences = AppPreferences(this)
        database = CrossProfileDatabase.getInstance(this)
        historyRepository = HistoryRepository(database.identificationDao())
        providerManager = AIProviderManager(credentialStore, preferences)
        platformDetector = SocialPlatformDetector(this)
        modelManager = OnDeviceModelManager(this)
        screenshotScreener = OnDeviceScreenshotScreener(modelManager)
        osintResolver = GlobalOsintResolver()
        pipeline = IdentificationPipeline(
            context = this,
            providerManager = providerManager,
            platformDetector = platformDetector,
            preferences = preferences,
            historyRepository = historyRepository,
            screenshotScreener = screenshotScreener,
            osintResolver = osintResolver
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_CAPTURE,
                getString(R.string.channel_capture_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.channel_capture_desc) },
            NotificationChannel(
                CHANNEL_BUBBLE,
                getString(R.string.channel_bubble_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.channel_bubble_desc) },
            NotificationChannel(
                CHANNEL_PIPELINE,
                getString(R.string.channel_pipeline_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.channel_pipeline_desc) }
        )
        nm.createNotificationChannels(channels)
    }

    companion object {
        const val CHANNEL_CAPTURE = "crossprofile_capture"
        const val CHANNEL_BUBBLE = "crossprofile_bubble"
        const val CHANNEL_PIPELINE = "crossprofile_pipeline"
    }
}
