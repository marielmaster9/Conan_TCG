package com.example.conantcg.utils

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.conantcg.worker.TranslationQueueWorker

object TranslationQueueWork {
    const val UNIQUE_WORK_NAME = "conan_translation_queue"

    fun enqueue(context: Context) {
        val request = OneTimeWorkRequestBuilder<TranslationQueueWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun pause(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    fun enqueueNext(context: Context) = enqueue(context)
}
