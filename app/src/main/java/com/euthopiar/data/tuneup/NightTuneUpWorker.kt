package com.euthopiar.data.tuneup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

/** Runs the tune-up once a night. If the device was off, it runs the next time the device is on. */
class NightTuneUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val hour = TuneUp.nightHour(applicationContext) ?: return Result.success()
        // Late usually means that someone just opened the app, so let it finish starting.
        if (!isNight(ZonedDateTime.now(), hour)) delay(120_000)
        if (isStreaming()) return Result.retry()
        TuneUp.getInstance(applicationContext).run(atNight = true)
        // Sets tomorrow's time again, or a late run would make every later run late too.
        schedule(applicationContext, replace = true)
        return Result.success()
    }

    companion object {
        const val NAME = "night_tune_up"

        fun schedule(context: Context, replace: Boolean) {
            val work = WorkManager.getInstance(context)
            val hour = TuneUp.nightHour(context)
            if (hour == null) {
                work.cancelUniqueWork(NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<NightTuneUpWorker>(24, TimeUnit.HOURS)
                .setNextScheduleTimeOverride(nextRun(ZonedDateTime.now(), hour).toInstant().toEpochMilli())
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
                .build()
            work.enqueueUniquePeriodicWork(NAME, if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, request)
        }

        internal fun nextRun(now: ZonedDateTime, hour: Int): ZonedDateTime {
            val today = now.toLocalDate().atTime(hour, 0).atZone(now.zone)
            return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(hour, 0).atZone(now.zone)
        }

        internal fun isNight(now: ZonedDateTime, hour: Int): Boolean {
            val last = nextRun(now, hour).minusDays(1)
            return Duration.between(last, now) < Duration.ofHours(3)
        }
    }
}
