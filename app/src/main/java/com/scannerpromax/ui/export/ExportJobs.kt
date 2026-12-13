package com.scannerpromax.ui.export

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Progreso de una exportación (0..1 y texto). */
internal data class ExportProgress(val value: Float, val message: String)

/**
 * Exportaciones que siguen aunque se salga de la pantalla (B35). El trabajo corre en un ámbito de la aplicación (empieza
 * al instante) y un trabajo de WorkManager lo acompaña como servicio en primer plano: notificación con el progreso y
 * «Cancelar», y Android no mata la app mientras exporta. Si el proceso muere igualmente, la exportación se pierde (el
 * documento no cambia: basta con volver a exportar).
 */
internal object ExportJobs {
    private const val TAG = "ExportJobs"
    const val CHANNEL_ID = "export"
    private const val WORK_PREFIX = "export-"
    internal const val K_DOC = "doc"

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val progress = ConcurrentHashMap<String, MutableStateFlow<ExportProgress?>>()
    private val titles = ConcurrentHashMap<String, String>()
    /** Documentos con la pantalla Exportar visible (sin notificación de «terminado»). */
    val visible: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun job(docId: String): Job? = jobs[docId]?.takeIf { it.isActive }
    fun progressFlow(docId: String): MutableStateFlow<ExportProgress?> = progress.getOrPut(docId) { MutableStateFlow(null) }
    fun title(docId: String): String = titles[docId] ?: "Documento"

    /** Lanza [body] para [docId] (null si ya hay una exportación en curso de ese documento). */
    fun start(context: Context, docId: String, title: String, body: suspend () -> Unit): Job? {
        if (job(docId) != null) return null
        titles[docId] = title
        val j = scope.launch(start = CoroutineStart.LAZY) {
            var ok = false
            try {
                body()
                ok = true
            } finally {
                jobs.remove(docId)
                if (ok && docId !in visible) notifyDone(context.applicationContext, title)
            }
        }
        jobs[docId] = j
        j.start()
        runCatching {
            val req = OneTimeWorkRequestBuilder<ExportKeeperWorker>()
                .setInputData(Data.Builder().putString(K_DOC, docId).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(WORK_PREFIX + docId, ExistingWorkPolicy.REPLACE, req)
        }.onFailure { Log.w(TAG, "No se pudo programar el acompañante en primer plano", it) }
        return j
    }

    fun cancel(docId: String) { jobs[docId]?.cancel() }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Exportaciones", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notifyDone(context: Context, title: String) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, title.hashCode(), it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("«$title» exportado")
            .setContentText("La exportación terminó")
            .setAutoCancel(true)
            .apply { if (open != null) setContentIntent(open) }
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(("done" + title).hashCode(), n) }
    }
}

/** Mantiene la app en primer plano mientras dura la exportación de un documento y la cancela desde la notificación. */
class ExportKeeperWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val docId = inputData.getString(ExportJobs.K_DOC).orEmpty()

    override suspend fun doWork(): Result {
        val job = ExportJobs.job(docId) ?: return Result.success()
        ExportJobs.ensureChannel(applicationContext)
        runCatching { setForeground(info(ExportJobs.progressFlow(docId).value)) }
        return try {
            while (job.isActive && !isStopped) {
                runCatching { setForeground(info(ExportJobs.progressFlow(docId).value)) }
                delay(1000)
            }
            Result.success()
        } catch (c: CancellationException) {
            // «Cancelar» en la notificación (WorkManager cancela este trabajo): se cancela ESA exportación (si este trabajo
            // lo sustituye otro por una exportación nueva del mismo documento, la nueva no se toca: ya no está activa la vieja).
            job.cancel()
            throw c
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        ExportJobs.ensureChannel(applicationContext)
        return info(ExportJobs.progressFlow(docId).value)
    }

    private fun info(p: ExportProgress?): ForegroundInfo {
        val cancel = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val pct = ((p?.value ?: 0f) * 100).toInt().coerceIn(0, 100)
        val n = NotificationCompat.Builder(applicationContext, ExportJobs.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Exportando «${ExportJobs.title(docId)}»")
            .setContentText(p?.message ?: "Preparando…")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, pct, p == null)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancelar", cancel)
            .build()
        val nid = ("export" + docId).hashCode()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ForegroundInfo(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(nid, n)
    }
}
