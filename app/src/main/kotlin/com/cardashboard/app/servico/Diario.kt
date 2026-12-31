package com.cardashboard.app.servico

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import com.cardashboard.app.painel.Formato
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.concurrent.Executors

/** Registro local de conexões e falhas (RF-22). Fica no celular e só sai se o motorista compartilhar. */
object Diario {
    private const val LIMITE = 200_000L
    private val fila = Executors.newSingleThreadExecutor()
    private val hora = SimpleDateFormat("dd/MM HH:mm:ss", Formato.BR)
    @Volatile private var arquivo: File? = null
    private var ultimo = ""

    fun iniciar(ctx: Context) {
        arquivo = File(ctx.filesDir, "diario.txt")
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { gravar("O app fechou por erro em ${t.name}: ${e.stackTraceToString().take(4_000)}") } catch (_: Throwable) { }
            anterior?.uncaughtException(t, e)
        }
        anotar("App iniciado, versão ${versao(ctx)}")
    }

    /** Uma falha com o começo do caminho no código. O endereço de um arquivo na nuvem não interessa ao diagnóstico. */
    fun falha(oque: String, e: Exception) = anotar("$oque: " + e.stackTraceToString().lines().take(12).joinToString("\n").replace(Regex("content://\\S+"), "content://…"))

    fun anotar(texto: String) { fila.execute { try { gravar(texto) } catch (_: Exception) { } } }

    @Synchronized private fun gravar(texto: String) {
        val f = arquivo ?: return
        if (texto == ultimo) return
        ultimo = texto
        if (f.length() > LIMITE) f.writeText(f.readText().takeLast((LIMITE / 2).toInt()))
        f.appendText("${hora.format(Date())} $texto\n")
    }

    /** Registro mais o motivo que o próprio Android guardou para cada fechamento recente, inclusive travamentos. */
    @Synchronized fun relatorio(ctx: Context): String = buildString {
        append("CarDashboard ${versao(ctx)}, Android ${android.os.Build.VERSION.RELEASE}, ${android.os.Build.MODEL}\n\n== Fechamentos registrados pelo Android\n")
        val saidas = ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
        if (saidas.isEmpty()) append("nenhum\n")
        for (s in saidas) {
            append("${hora.format(Date(s.timestamp))} ${motivo(s.reason)}: ${s.description ?: ""}\n")
            if (s.reason == ApplicationExitInfo.REASON_ANR) append(linhaPrincipal(s))
        }
        append("\n== Registro do app\n")
        append(arquivo?.takeIf { it.exists() }?.readText() ?: "vazio")
    }

    private fun linhaPrincipal(s: ApplicationExitInfo): String = try {
        s.traceInputStream?.bufferedReader()?.useLines { l ->
            l.dropWhile { !it.startsWith("\"main\"") }.takeWhile { it.isNotBlank() }.take(40).joinToString("\n", postfix = "\n")
        } ?: ""
    } catch (_: Exception) { "" }

    private fun motivo(r: Int) = when (r) {
        ApplicationExitInfo.REASON_ANR -> "TRAVOU (sem resposta)"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "ERRO"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "falta de memória"
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "fechado pelo usuário"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "uso excessivo de recursos"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "atualização do app"
        else -> "outro motivo ($r)"
    }

    private fun versao(ctx: Context) = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
}
