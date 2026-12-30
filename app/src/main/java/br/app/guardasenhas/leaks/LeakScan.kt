package br.app.guardasenhas.leaks

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import br.app.guardasenhas.vault.Leak
import br.app.guardasenhas.vault.Vault
import br.app.guardasenhas.vault.VaultDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Confere as senhas em segundo plano. Uma checagem por vez, dividida entre o app e o preenchimento automático. */
object LeakScan {
    data class State(val running: Boolean = false, val failed: Boolean = false)

    private class Run(val waiting: MutableSet<String>) {
        lateinit var job: Job
    }

    private const val PARALLEL = 4
    private val service = PwnedPasswords()

    // Não é da tela: no preenchimento, ela fecha antes de a checagem acabar.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var current: Run? = null

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    /** Quem desiste de esperar segue na hora: a conexão termina sozinha, sem tocar no cofre. */
    suspend fun check(hash: String): Leak =
        scope.async { Leak(hash, service.count(hash), System.currentTimeMillis()) }.await()

    /** Mantém o cofre aberto só até acabar. */
    fun start(hashes: Set<String>): Unit = synchronized(this) {
        if (hashes.isEmpty()) return
        current?.let {
            it.waiting += hashes
            return
        }
        val database = Vault.share() ?: return
        val run = Run(LinkedHashSet(hashes))
        current = run
        _state.value = State(running = true)
        run.job = scope.launch { work(run, database) }
        // Vale até para uma checagem cancelada antes de começar.
        run.job.invokeOnCompletion { Vault.close() }
    }

    /** Ao trancar o cofre. O que falta fica para a próxima vez. */
    fun stop(): Unit = synchronized(this) {
        current?.job?.cancel()
        finish(current, State())
    }

    private suspend fun work(run: Run, database: VaultDatabase) {
        val dao = database.entries()
        try {
            do {
                coroutineScope {
                    repeat(PARALLEL) {
                        launch { while (true) dao.saveLeak(check(next(run) ?: break)) }
                    }
                }
                dao.forgetOldLeaks()
            } while (!finishIfEmpty(run))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("GuardaSenhas", "Falha ao conferir senhas: ${e.javaClass.name}")
            synchronized(this) { finish(run, State(failed = true)) }
        }
    }

    private fun next(run: Run): String? = synchronized(this) {
        run.waiting.firstOrNull()?.also { run.waiting -= it }
    }

    private fun finishIfEmpty(run: Run): Boolean = synchronized(this) {
        if (run.waiting.isEmpty()) finish(run, State())
        run.waiting.isEmpty()
    }

    private fun finish(run: Run?, state: State) {
        if (current !== run) return
        current = null
        _state.value = state
    }
}

/** Não confere nada: só pede ao Android para não congelar o app até a checagem acabar. */
class LeakScanJob : JobService() {
    private val scope = MainScope()
    private var waiting: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        waiting = scope.launch {
            LeakScan.state.first { !it.running }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        waiting?.cancel()
        LeakScan.stop()
        return false
    }

    companion object {
        private const val JOB = 2

        fun keepAlive(context: Context) {
            context.getSystemService(JobScheduler::class.java).schedule(
                JobInfo.Builder(JOB, ComponentName(context, LeakScanJob::class.java)).setOverrideDeadline(0).build(),
            )
        }
    }
}
