package com.cardashboard.app.servico

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.dados.Notas
import com.cardashboard.app.dados.Rascunho
import com.cardashboard.nucleo.contratos.EstadoMotor
import java.time.LocalTime
import java.util.concurrent.Executors

/**
 * Confere avisos e backup ao fim da viagem e, com o carro parado, algumas vezes por dia (RF-28 e RF-30).
 * Um prazo em dias vence mesmo sem o carro andar.
 */
class Rotina : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        val ctx = applicationContext
        naFila {
            // De madrugada, ninguém quer ser avisado de uma revisão.
            if (LocalTime.now().hour in 8..20) tentar { Avisador.manutencao(ctx) }
            tentar { Backup.automatico(ctx) }
            tentar { Notas.limpar(ctx, Central.banco.manutencao.notasUsadas() + Rascunho.ler(Central.config.rascunhoServico)?.notas.orEmpty()) }
            jobFinished(p, false)
        }
        return true
    }

    override fun onStopJob(p: JobParameters) = false

    companion object {
        private const val ID = 1
        private const val PERIODO_MS = 6 * 3_600_000L
        private val fila = Executors.newSingleThreadExecutor()

        /** Um de cada vez e fora da linha principal: um backup pode demorar. */
        fun naFila(f: () -> Unit) = fila.execute(f)

        fun agendar(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(ID) == null) js.schedule(JobInfo.Builder(ID, ComponentName(ctx, Rotina::class.java)).setPeriodic(PERIODO_MS).setPersisted(true).build())
        }

        /** O motor desligou: é a hora de avisar, e o backup leva a viagem que acabou. */
        fun fimDaViagem(ctx: Context) = ctx.applicationContext.let { c -> naFila { tentar { Avisador.manutencao(c) }; tentar { Backup.automatico(c) } } }

        fun appAberto(ctx: Context) = ctx.applicationContext.let { c -> naFila { tentar { Backup.automatico(c) } } }

        val dirigindo get() = Central.conexao == Conexao.CONECTADO && Central.painel.estado.let { it != EstadoMotor.DESLIGADO && it != EstadoMotor.SEM_DADOS }

        private fun tentar(f: () -> Unit) = try { f() } catch (e: Exception) { Diario.anotar("Falha na rotina: ${e.stackTraceToString().take(1_500)}") }
    }
}
