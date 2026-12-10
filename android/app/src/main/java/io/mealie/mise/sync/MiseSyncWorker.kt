package io.mealie.mise.sync

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import io.mealie.mise.data.MiseRepository
import io.mealie.mise.widget.ShoppingListWidget
import io.mealie.mise.widget.TonightDinnerWidget
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class MiseSyncWorker(
    private val appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = MiseRepository(appContext)
        if (!repo.hasCredentials()) return Result.success()

        repo.syncAll()
        // Cache up to 150 unsynced recipe details per periodic background run
        repo.downloadAllDetailsOffline(limit = 150)

        // Pre-warm Coil disk cache for recipe thumbnails so images work offline too
        runCatching {
            val imageLoader = Coil.imageLoader(appContext)
            val recipes = repo.observeRecipes().first()
            recipes.take(150).forEach { rec ->
                val url = repo.recipeImageUrl(rec.id, rec.imageVersion) ?: return@forEach
                val req = ImageRequest.Builder(appContext)
                    .data(url)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
                imageLoader.enqueue(req)
            }
        }

        // Refresh Glance home screen widgets with the latest synced data
        runCatching { TonightDinnerWidget().updateAll(appContext) }
        runCatching { ShoppingListWidget().updateAll(appContext) }

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "mise_periodic_offline_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<MiseSyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
