package com.example.conantcg.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.conantcg.utils.GoogleTranslator
import com.example.conantcg.utils.OfflineTranslationStore
import com.example.conantcg.utils.TranslationQueueStatus
import com.example.conantcg.utils.TranslationQueueStore
import com.example.conantcg.utils.TranslationQueueWork
import kotlinx.coroutines.CancellationException

class TranslationQueueWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        TranslationQueueStore.resetInterrupted(applicationContext)
        if (TranslationQueueStore.isPaused(applicationContext)) return Result.success()
        val item = TranslationQueueStore.claimNext(applicationContext) ?: return Result.success()

        return try {
            val language = item.language
            var meta = OfflineTranslationStore.get(
                applicationContext, item.cardNum, "meta", item.metaSource, language
            )
            if (meta == null) {
                val result = GoogleTranslator.translate(
                    applicationContext, "${item.cardId}_meta", item.metaSource, language
                )
                if (result == item.metaSource || !OfflineTranslationStore.save(
                        applicationContext, item.cardNum, "meta", item.metaSource, language, result
                    )
                ) throw IllegalStateException("คำแปลชื่อ/ประเภท/สีไม่ผ่านการตรวจสอบ")
                meta = OfflineTranslationStore.get(
                    applicationContext, item.cardNum, "meta", item.metaSource, language
                )
            }

            var text = if (item.textSource.isNotBlank()) OfflineTranslationStore.get(
                applicationContext, item.cardNum, "text", item.textSource, language
            ) else "not-needed"
            if (text == null) {
                val result = GoogleTranslator.translate(
                    applicationContext, "${item.cardId}_text", item.textSource, language
                )
                if (result == item.textSource || !OfflineTranslationStore.save(
                        applicationContext, item.cardNum, "text", item.textSource, language, result
                    )
                ) throw IllegalStateException("คำแปลเนื้อหาการ์ดไม่ผ่านการตรวจสอบ")
                text = OfflineTranslationStore.get(
                    applicationContext, item.cardNum, "text", item.textSource, language
                )
            }

            if (meta.isNullOrBlank() || text.isNullOrBlank()) {
                throw IllegalStateException("บันทึกคำแปลไม่ครบ ลองใหม่ได้จากหน้าคิวแปล")
            }
            TranslationQueueStore.setStatus(applicationContext, item.id, TranslationQueueStatus.READY)
            enqueueNextIfNeeded()
            Result.success()
        } catch (cancelled: CancellationException) {
            TranslationQueueStore.setStatus(applicationContext, item.id, TranslationQueueStatus.QUEUED)
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Translation failed for ${item.cardNum}/${item.language}", error)
            TranslationQueueStore.setStatus(
                applicationContext,
                item.id,
                TranslationQueueStatus.FAILED,
                error.message ?: "แปลไม่สำเร็จ"
            )
            enqueueNextIfNeeded()
            Result.success()
        }
    }

    private fun enqueueNextIfNeeded() {
        if (!TranslationQueueStore.isPaused(applicationContext) &&
            TranslationQueueStore.snapshot(applicationContext).queued > 0
        ) {
            TranslationQueueWork.enqueue(applicationContext)
        }
    }

    private companion object {
        const val TAG = "TranslationQueueWorker"
    }
}
