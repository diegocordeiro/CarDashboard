package com.cardashboard.app.carro

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import com.cardashboard.app.Central
import com.cardashboard.app.R
import com.cardashboard.app.dados.Vista
import com.cardashboard.app.painel.Conteudo
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.NOITE

/** Widget comum do Android, que o Android Auto também deve mostrar ao lado do mapa (RF-13). Sempre escuro: claro, ofuscaria à noite no carro. */
class ConsumoWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gerente: AppWidgetManager, ids: IntArray) = atualizar(ctx)
    override fun onAppWidgetOptionsChanged(ctx: Context, gerente: AppWidgetManager, id: Int, opcoes: Bundle) = atualizar(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action != MOSTRAR) return
        android.util.Log.i("PROVA", "W recebeu ${intent.getIntExtra(VISTA, -1)}")
        Central.config.vista = Vista.entries.getOrNull(intent.getIntExtra(VISTA, -1)) ?: Central.config.vista.proxima()
        atualizar(ctx)
    }

    companion object {
        private const val MOSTRAR = "com.cardashboard.app.MOSTRAR_VISTA"
        private const val VISTA = "vista"
        private val ABAS = intArrayOf(R.id.aba0, R.id.aba1, R.id.aba2, R.id.aba3)

        fun atualizar(ctx: Context) {
            val gerente = AppWidgetManager.getInstance(ctx); val t0 = android.os.SystemClock.uptimeMillis()
            gerente.getAppWidgetIds(ComponentName(ctx, ConsumoWidget::class.java)).forEach { id ->
                val t = tamanhos(gerente.getAppWidgetOptions(id))
                gerente.updateAppWidget(id, if (t.size == 1) montar(ctx, t[0]) else RemoteViews(t.associateWith { montar(ctx, it) }))
                android.util.Log.i("PROVA", "W id=$id t=$t vista=${Central.config.vista} +${android.os.SystemClock.uptimeMillis() - t0} ms")
            }
        }

        /** Tamanhos em dp em que o widget pode aparecer: em dobráveis, um para cada tela e posição. */
        private fun tamanhos(o: Bundle): List<SizeF> =
            o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)?.filter { it.width > 0 && it.height > 0 }?.distinct()?.take(8)?.ifEmpty { null }
                ?: listOf(SizeF(o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat(), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()).takeIf { it.width > 0 && it.height > 0 } ?: SizeF(160f, 160f))

        private fun montar(ctx: Context, t: SizeF): RemoteViews {
            val vista = Central.config.vista
            val r = Conteudo(Central.painel, Central.carro.tanqueL, Central.conexao.semDados).resumo(vista)
            // Os quatro botões só entram quando cada um tem pelo menos 48 dp e sobra altura para os números. Sem eles, tocar passa para a próxima vista.
            val abas = t.width - 2 * MARGEM >= 4 * 48 && t.height >= 220
            val largura = t.width - 2 * MARGEM; val altura = t.height - 2 * MARGEM - if (abas) 56 else 0
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setViewVisibility(R.id.abas, if (abas) View.VISIBLE else View.GONE)
            if (abas) Vista.entries.forEachIndexed { i, x -> aba(ctx, v, ABAS[i], x, x == vista) }
            val px = (largura * ctx.resources.displayMetrics.density).coerceIn(240f, 560f)
            v.setImageViewBitmap(R.id.imagem, Desenho.resumo(ctx, r, px.toInt(), (px * (altura / largura).coerceIn(0.4f, 2f)).toInt()))
            v.setContentDescription(R.id.imagem, "${vista.nome}: ${r.numero} ${r.unidade}, " + r.valores.joinToString { "${it.second} ${it.first}" } + if (abas) "" else ". Toque para trocar.")
            v.setOnClickPendingIntent(R.id.imagem, mostrar(ctx, null))
            return v
        }

        private fun aba(ctx: Context, v: RemoteViews, id: Int, x: Vista, ativa: Boolean) {
            v.setColorStateList(id, "setBackgroundTintList", ColorStateList.valueOf(if (ativa) NOITE.texto else 0))
            v.setColorStateList(id, "setImageTintList", ColorStateList.valueOf(if (ativa) NOITE.fundo else NOITE.suave))
            v.setOnClickPendingIntent(id, mostrar(ctx, x))
        }

        private fun mostrar(ctx: Context, x: Vista?) = PendingIntent.getBroadcast(
            ctx, x?.ordinal ?: Vista.entries.size, Intent(ctx, ConsumoWidget::class.java).setAction(MOSTRAR).addFlags(if (java.io.File(ctx.filesDir, "rapido").exists()) Intent.FLAG_RECEIVER_FOREGROUND else 0).putExtra(VISTA, x?.ordinal ?: -1),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private const val MARGEM = 12
    }
}
