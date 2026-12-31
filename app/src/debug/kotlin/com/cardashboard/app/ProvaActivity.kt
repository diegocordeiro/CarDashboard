package com.cardashboard.app

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContentResolver
import android.graphics.Bitmap
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.SizeF
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.cardashboard.app.carro.CartaoService
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.dados.Vista
import com.cardashboard.app.painel.Conteudo
import com.cardashboard.app.painel.Desenho
import com.cardashboard.nucleo.contratos.*

/** Mostra o widget em outro processo, como o launcher e o Android Auto. */
class ProvaWidget : ProvaActivity()

open class ProvaActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private fun log(s: String) { Log.i("PROVA", s) }
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        when (intent.getStringExtra("o")) { "imagens" -> imagens(); "widget" -> widget(); "banco" -> banco(); else -> cartao() }
    }
    private fun linha(l: LinearLayout, a: Int, vararg b: Pair<Bitmap, String>) {
        val x = LinearLayout(this).apply { setPadding(8, 4, 8, 4) }
        b.forEach { (bmp, t) -> x.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(ImageView(context).apply { setImageBitmap(bmp); adjustViewBounds = true; setPadding(4, 4, 4, 0) }); addView(TextView(context).apply { text = t; textSize = 9f; setTextColor(-1) }) }, LinearLayout.LayoutParams(0, a, 1f)) }
        l.addView(x)
    }
    private fun imagens() {
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF262A31.toInt()); setPadding(0, 90, 0, 0) }
        val base = Painel(EstadoMotor.ANDANDO, 12.4, 3.0, Formula.MAP, Trip(42.1, 3.9, 24.0, 1), Trip(263.0, 27.4, 170.0, 1), Trip(4079.0, 412.0, 2550.0, 1), autonomiaKm = 293.0, litrosTanque = 30.6, ar = ArAdmissao(41.0, 29.0, 58.0, 44.0))
        if (intent.getStringExtra("p") == "1") {
            val c = Conteudo(base, 58.0, "Sem dados do carro")
            Vista.entries.forEach { v -> linha(l, 300, *c.blocos(v).map { Desenho.bloco(this, it) to it.legenda }.toTypedArray()) }
            linha(l, 330, *Vista.entries.map { Desenho.cartao(this, c.medidorCartao(it), it.nome) to "${c.titulo(it)} | ${c.texto(it)}" }.toTypedArray())
        } else {
            val casos = listOf("parado" to base.copy(estado = EstadoMotor.PARADO, kmL = null, litrosHora = 0.9), "corte" to base.copy(estado = EstadoMotor.CORTE, kmL = null, litrosHora = 0.0), "desligado" to base.copy(estado = EstadoMotor.DESLIGADO, kmL = null, litrosHora = null), "novo" to Painel(), "cheio" to Painel(estado = EstadoMotor.ANDANDO, kmL = 9.0, litrosTanque = 58.0), "grande" to base.copy(kmL = 27.9, a = Trip(1234.0, 101.0, 0.0, 1), geral = Trip(123456.0, 12345.0, 9.0, 1), autonomiaKm = 1010.0, ar = ArAdmissao(-3.2, -12.0, 104.0, -0.3)))
            casos.forEach { (n, p) -> val c = Conteudo(p, if (n == "novo") null else 58.0, "Leitor desconectado"); linha(l, 235, *(c.blocos(Vista.VIAGEM) + c.blocos(Vista.TANQUE).take(1) + c.blocos(Vista.TOTAL).drop(1).take(3) + c.blocos(Vista.AR).take(3)).map { Desenho.bloco(this, it) to it.legenda }.toTypedArray()); log("$n: " + c.blocos(Vista.TANQUE)[0].legenda + " | " + c.resumo(Vista.TANQUE).unidade + " | " + Vista.entries.joinToString(" / ") { "${c.titulo(it)} | ${c.texto(it)}" }) }
        }
        setContentView(l)
    }
    private fun alimentar() { val t = System.currentTimeMillis(); for (i in 0..8) Central.processar(Leitura(t - 8000 + i * 1000L, 70.0, 2000.0, mafGs = 12.0, lambda = 1.0, arC = 38.0 + i, cargaPct = 40.0, estadoInjecao = 2), false) }
    private fun banco() {
        val b = com.cardashboard.app.dados.Banco(applicationContext); val agora = System.currentTimeMillis()
        b.salvarViagem(1, "B", Trip(100.0, 10.0, 50.0, agora - 9, kmSemPreco = 40.0), agora); val v = b.viagens(1, "B", 1)[0]
        b.atualizarViagem(v.copy(trip = v.trip.copy(custo = 60.0, kmSemPreco = 25.0))); val w = b.viagens(1, "B", 1)[0]
        log("B gravado ${v.trip.custoPorKm} esperado ${50.0 / 60} atualizado ${w.trip.custoPorKm} esperado ${60.0 / 75}"); b.excluirTanque(1, agora)
        log("B antigos " + b.viagens(1, "B").joinToString { "${it.trip.km}/${it.trip.kmSemPreco}/${it.trip.custoPorKm}" } + " total semPreco=${b.estado(1)?.geral?.kmSemPreco}")
        b.close(); setContentView(TextView(this).apply { text = "banco" })
    }
    private lateinit var host: AppWidgetHost // em campo: o sistema só guarda uma referência fraca
    private fun widget() {
        alimentar()
        host = AppWidgetHost(this, 7); host.startListening(); val g = AppWidgetManager.getInstance(this); val cn = ComponentName(this, ConsumoWidget::class.java)
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF777777.toInt()); setPadding(20, 90, 20, 0) }
        val d = resources.displayMetrics.density
        for ((w, a) in listOf(274 to 296, 160 to 160, 340 to 230)) {
            val id = host.allocateAppWidgetId(); val ok = g.bindAppWidgetIdIfAllowed(id, cn); log("widget $w x $a ligado=$ok")
            val v = host.createView(this, id, g.getAppWidgetInfo(id)); v.setPadding(0, 0, 0, 0)
            v.updateAppWidgetSize(Bundle(), if (w == 160) listOf(SizeF(160f, 160f)) else listOf(SizeF(160f, 160f), SizeF(w.toFloat(), a.toFloat()))) // o tamanho atual não é o primeiro da lista
            l.addView(v, LinearLayout.LayoutParams((w * d).toInt(), (a * d).toInt()).apply { bottomMargin = 24 })
        }
        setContentView(l); h.postDelayed({ ConsumoWidget.atualizar(this) }, 500)
        val visto = arrayOfNulls<String>(3)
        var n = 0
        h.post(object : Runnable { override fun run() {
            if (n++ % 100 == 0) log("vivo ${(0..2).map { descricao(l.getChildAt(it))?.take(8) }}")
            for (i in 0..2) { val d = descricao(l.getChildAt(i))?.substringBefore(':'); if (d != visto[i]) { visto[i] = d; log("tela$i $d") } }
            h.postDelayed(this, 30)
        } })
    }
    private fun descricao(v: android.view.View): String? { if (v is ImageView && v.id == R.id.imagem) return v.contentDescription?.toString(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) descricao(v.getChildAt(i))?.let { return it }; return null }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { if (e.action == 1) log("toque ${e.x.toInt()} ${e.y.toInt()}"); return super.dispatchTouchEvent(e) }
    private lateinit var b: MediaBrowser
    private fun cartao() {
        alimentar()
        b = MediaBrowser(this, ComponentName(this, CartaoService::class.java), object : MediaBrowser.ConnectionCallback() {
            override fun onConnected() {
                b.subscribe(b.root, object : MediaBrowser.SubscriptionCallback() {
                    override fun onChildrenLoaded(id: String, f: MutableList<MediaBrowser.MediaItem>) {
                        f.forEach { i ->
                            val u = i.description.iconUri; val ok = runCatching { ImageView(this@ProvaActivity).run { setImageURI(u); drawable.intrinsicWidth } }
                            log("aba ${i.description.title} icone=$u $ok")
                            b.subscribe(i.mediaId!!, object : MediaBrowser.SubscriptionCallback() { override fun onChildrenLoaded(p: String, c: MutableList<MediaBrowser.MediaItem>) { log("  $p: " + c.joinToString { "${it.mediaId}=${it.description.title}(${it.description.iconBitmap?.width})" }) } })
                        }
                    }
                })
                val m = MediaController(this@ProvaActivity, b.sessionToken)
                fun ver(q: String) { val x = m.metadata; log("$q -> ${Central.config.vista} | ${x?.getString("android.media.metadata.TITLE")} | ${x?.getString("android.media.metadata.ARTIST")} | " + m.playbackState?.customActions?.joinToString { "${it.name}:${resources.getResourceEntryName(it.icon)}" } + " estado=${m.playbackState?.state}") }
                val passos = listOf("inicio" to {}, "trocar" to { m.transportControls.sendCustomAction("trocar", null) }, "trocar" to { m.transportControls.sendCustomAction("trocar", null) }, "ar" to { m.transportControls.sendCustomAction("ar", null) }, "ar" to { m.transportControls.sendCustomAction("ar", null) }, "ar" to { m.transportControls.sendCustomAction("ar", null) }, "trocar" to { m.transportControls.sendCustomAction("trocar", null) }, "trocar" to { m.transportControls.sendCustomAction("trocar", null) }, "bloco TANQUE" to { m.transportControls.playFromMediaId("TANQUE/2", null) }, "pausar" to { m.transportControls.pause() }, "tocar" to { m.transportControls.play() })
                passos.forEachIndexed { i, (n, f) -> h.postDelayed({ f(); h.postDelayed({ ver(n) }, 500) }, 1000L + i * 900) }
            }
            override fun onConnectionFailed() { log("falhou") }
        }, null); b.connect()
        setContentView(TextView(this).apply { text = "cartão" })
    }
}
