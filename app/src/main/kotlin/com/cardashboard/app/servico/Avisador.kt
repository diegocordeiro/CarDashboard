package com.cardashboard.app.servico

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.R
import com.cardashboard.app.telas.MainActivity
import com.cardashboard.nucleo.manutencao.Avisos

/** Notificações de manutenção e de backup parado, só no celular. O que avisar e quando fica em [Avisos], com testes. */
object Avisador {
    private const val MANUTENCAO = "manutencao"
    private const val BACKUP = "backup"
    private const val ID = 2

    private fun nm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)

    /** Falso se o motorista desligou as notificações do app ou só as de manutenção. */
    fun permitido(ctx: Context): Boolean = nm(ctx).areNotificationsEnabled() && nm(ctx).getNotificationChannel(MANUTENCAO)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Confere todos os carros reais: um prazo em dias vence mesmo em um carro que não está em uso. */
    fun manutencao(ctx: Context) {
        // Sem permissão, nada fica marcado como avisado: o aviso sai quando o motorista permitir.
        if (!permitido(ctx) || Rotina.dirigindo) return
        for (carro in Central.banco.carros()) if (carro.nome != Central.CARRO_SIMULADO) {
            val itens = Oficina(carro).itens
            val avisadas = Central.banco.manutencao.avisadas(carro.id)
            Avisos.novo(itens, avisadas)?.let { a ->
                mostrar(ctx, MANUTENCAO, "Manutenção", carro.id, a.titulo, a.texto, MainActivity.MANUTENCAO) {
                    setSubText(carro.nome)
                    addAction(Notification.Action.Builder(null, "Ver peças", abrir(ctx, MainActivity.MANUTENCAO, carro.id)).build())
                    addAction(Notification.Action.Builder(null, "Registrar", abrir(ctx, MainActivity.REGISTRAR, carro.id)).build())
                }
            }
            val agora = Avisos.etapas(itens)
            if (agora != avisadas) Central.banco.manutencao.guardarAvisadas(carro.id, agora)
        }
    }

    /** Depois de registrar um serviço, o aviso que estava na tela não vale mais. */
    fun tirar(ctx: Context, carro: Long) = nm(ctx).cancel("$MANUTENCAO:$carro", ID)

    fun backupParado(ctx: Context, desde: String) =
        mostrar(ctx, BACKUP, "Backup", 0, "O backup está parado desde $desde", "Toque para ver o motivo e escolher de novo onde guardar.", MainActivity.BACKUP)

    fun tirarBackup(ctx: Context) = nm(ctx).cancel("$BACKUP:0", ID)

    private fun abrir(ctx: Context, acao: String, carro: Long) = PendingIntent.getActivity(
        ctx, carro.toInt(), Intent(ctx, MainActivity::class.java).setAction(acao).putExtra(MainActivity.CARRO, carro),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun mostrar(ctx: Context, canal: String, nomeCanal: String, id: Long, titulo: String, texto: String, destino: String, mais: Notification.Builder.() -> Unit = {}) {
        nm(ctx).createNotificationChannel(NotificationChannel(canal, nomeCanal, NotificationManager.IMPORTANCE_DEFAULT))
        val n = Notification.Builder(ctx, canal).setSmallIcon(R.drawable.ic_medidor).setContentTitle(titulo).setContentText(texto).setStyle(Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir(ctx, destino, id)).setAutoCancel(true).setLocalOnly(true).apply(mais).build()
        nm(ctx).notify("$canal:$id", ID, n)
        Diario.anotar("Aviso: $titulo")
    }
}
