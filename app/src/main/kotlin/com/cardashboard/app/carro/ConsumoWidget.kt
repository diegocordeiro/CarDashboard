package com.cardashboard.app.carro

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import com.cardashboard.app.Central
import com.cardashboard.app.R
import com.cardashboard.app.painel.Desenho

/** Widget comum do Android. O Android Auto deve aceitá-lo quando o recurso de widgets for liberado (RF-13). */
class ConsumoWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, gerente: AppWidgetManager, ids: IntArray) = atualizar(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == TROCAR) { Central.config.tripCartao = Central.config.tripCartao.proximo(); atualizar(ctx) }
    }

    companion object {
        private const val TROCAR = "com.cardashboard.app.TROCAR_TRIP"

        fun atualizar(ctx: Context) {
            val gerente = AppWidgetManager.getInstance(ctx)
            val ids = gerente.getAppWidgetIds(ComponentName(ctx, ConsumoWidget::class.java))
            if (ids.isEmpty()) return
            val claro = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
            val tipo = Central.config.tripCartao
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            v.setImageViewBitmap(R.id.imagem, Desenho.painel(ctx, Central.painel, tipo, claro))
            val m = Central.painel.trip(tipo).mediaKmL
            v.setContentDescription(R.id.imagem, "Consumo, ${tipo.nome}, média ${com.cardashboard.app.painel.Formato.n(m)} km por litro. Toque para trocar.")
            v.setOnClickPendingIntent(R.id.imagem, PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ConsumoWidget::class.java).setAction(TROCAR), PendingIntent.FLAG_IMMUTABLE))
            gerente.updateAppWidget(ids, v)
        }
    }
}
