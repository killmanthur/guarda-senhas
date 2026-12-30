package br.app.guardasenhas

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/** Área de transferência. O Android não deixa ler o que há nela em segundo plano, então a limpeza não confere antes. */
object Clipboard {
    const val CLEAR_SECONDS = 30
    private const val JOB = 1

    // Constante pública só no Android 13+; os teclados já a respeitam antes disso.
    private const val IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"
    private val handler = Handler(Looper.getMainLooper())

    fun copy(context: Context, text: String) {
        val app = context.applicationContext
        cancelClear(app)
        app.clipboard.setPrimaryClip(ClipData.newPlainText(app.getString(R.string.app_name), text))
    }

    /** Escondida na prévia do Android e do histórico do teclado, e apagada em [CLEAR_SECONDS] segundos. */
    fun copyPassword(context: Context, password: String) {
        val app = context.applicationContext
        cancelClear(app)
        val clip = ClipData.newPlainText(app.getString(R.string.app_name), password)
        clip.description.extras = PersistableBundle().apply { putBoolean(IS_SENSITIVE, true) }
        app.clipboard.setPrimaryClip(clip)

        val delay = CLEAR_SECONDS * 1000L
        handler.postDelayed({ clear(app) }, delay)
        // Em segundo plano, o Android pode congelar ou encerrar o app antes disso. O agendamento o acorda, com
        // alguns segundos de atraso.
        app.jobs.schedule(
            JobInfo.Builder(JOB, ComponentName(app, ClearClipboardJob::class.java))
                .setMinimumLatency(delay).setOverrideDeadline(delay).build(),
        )
    }

    fun clear(context: Context) {
        cancelClear(context)
        context.clipboard.clearPrimaryClip()
    }

    private fun cancelClear(context: Context) {
        handler.removeCallbacksAndMessages(null)
        context.jobs.cancel(JOB)
    }

    private val Context.clipboard get() = getSystemService(ClipboardManager::class.java)
    private val Context.jobs get() = getSystemService(JobScheduler::class.java)
}

class ClearClipboardJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Clipboard.clear(applicationContext)
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}
