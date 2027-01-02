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
        when (intent.getStringExtra("o")) { "imagens" -> imagens(); "widget" -> widget(); "banco" -> banco(); "manutencao" -> manutencao(); "passou" -> { Central.informarHodometro(1, 70_070.0); setContentView(TextView(this)) }; "emdia" -> emDia(); "ignicao" -> { val f = object : Runnable { override fun run() { Central.mudarConexao(Conexao.CONECTADO); Central.processar(Leitura(System.currentTimeMillis(), 0.0, 0.0, mafGs = 0.0, arC = 45.0, externaC = 30.0), false); Handler(Looper.getMainLooper()).postDelayed(this, 2000) } }; f.run(); setContentView(TextView(this)) }; "dirigindo" -> { val f = object : Runnable { override fun run() { Central.mudarConexao(Conexao.CONECTADO); alimentar(); Handler(Looper.getMainLooper()).postDelayed(this, 5000) } }; f.run(); setContentView(TextView(this)) }; "fim" -> { com.cardashboard.app.servico.Rotina.fimDaViagem(this); setContentView(TextView(this)) }; else -> cartao() }
    }
    private fun linha(l: LinearLayout, a: Int, vararg b: Pair<Bitmap, String>) {
        val x = LinearLayout(this).apply { setPadding(8, 4, 8, 4) }
        b.forEach { (bmp, t) -> x.addView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(ImageView(context).apply { setImageBitmap(bmp); adjustViewBounds = true; setPadding(4, 4, 4, 0) }); addView(TextView(context).apply { text = t; textSize = 9f; setTextColor(-1) }) }, LinearLayout.LayoutParams(0, a, 1f)) }
        l.addView(x)
    }
    private fun imagens() {
        val l = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF262A31.toInt()); setPadding(0, 90, 0, 0) }
        val base = Painel(EstadoMotor.ANDANDO, 12.4, 3.0, Formula.MAP, Trip(42.1, 3.9, 24.0, 1), Trip(263.0, 27.4, 170.0, 1), Trip(4079.0, 412.0, 2550.0, 1), autonomiaKm = 293.0, litrosTanque = 30.6, etanolPct = 34.0, ar = ArExterno(30.0, 27.0, 33.0, 29.6))
        if (intent.getStringExtra("p") == "1") {
            val c = Conteudo(base, 58.0, "Sem dados do carro")
            Vista.entries.forEach { v -> linha(l, 300, *c.blocos(v).map { Desenho.bloco(this, it) to it.legenda }.toTypedArray()) }
            linha(l, 330, *Vista.entries.map { Desenho.cartao(this, c.medidorCartao(it), it.nome) to "${c.titulo(it)} | ${c.texto(it)}" }.toTypedArray())
        } else {
            val casos = listOf("parado" to base.copy(estado = EstadoMotor.PARADO, kmL = null, litrosHora = 0.9), "corte" to base.copy(estado = EstadoMotor.CORTE, kmL = null, litrosHora = 0.0), "desligado" to base.copy(estado = EstadoMotor.DESLIGADO, kmL = null, litrosHora = null), "novo" to Painel(), "cheio" to Painel(estado = EstadoMotor.ANDANDO, kmL = 9.0, litrosTanque = 58.0), "grande" to base.copy(kmL = 27.9, a = Trip(1234.0, 101.0, 0.0, 1), geral = Trip(123456.0, 12345.0, 9.0, 1), autonomiaKm = 1010.0, ar = ArExterno(-3.2, -12.0, 52.0, -0.3)))
            casos.forEach { (n, p) -> val c = Conteudo(p, if (n == "novo") null else 58.0, "Leitor desconectado"); linha(l, 235, *(c.blocos(Vista.VIAGEM) + c.blocos(Vista.TANQUE).take(1) + c.blocos(Vista.TOTAL).drop(1).take(3) + c.blocos(Vista.AR).take(3)).map { Desenho.bloco(this, it) to it.legenda }.toTypedArray()); log("$n: " + c.blocos(Vista.TANQUE)[0].legenda + " | " + c.resumo(Vista.TANQUE).unidade + " | " + Vista.entries.joinToString(" / ") { "${c.titulo(it)} | ${c.texto(it)}" }) }
        }
        setContentView(l)
    }
    // Os dados dos mockups aprovados: 17/07/2027, com 68.960 km.
    private fun d(s: String) = java.time.LocalDate.parse(s)
    private fun ms(x: java.time.LocalDate, h: Int) = x.atTime(h, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun nota(n: String): String {
        val f = java.io.File(com.cardashboard.app.dados.Notas.pasta(this), "$n.jpg"); val bmp = Bitmap.createBitmap(600, 800, Bitmap.Config.ARGB_8888); bmp.eraseColor(-1)
        android.graphics.Canvas(bmp).drawText("NOTA $n", 60f, 200f, android.graphics.Paint().apply { textSize = 80f }); f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }; return f.name
    }
    private fun oleo(p: Double, n: String) = Peca("Óleo do motor", 4, p, n, true, 10_000.0, 12)
    private fun manutencao() {
        val b = Central.banco; val m = b.manutencao
        b.deUmaVez {
            listOf("2026-12" to (180.0 to 115.0), "2027-01" to (1180.0 to 761.0), "2027-02" to (960.0 to 624.0), "2027-03" to (1240.0 to 806.0), "2027-04" to (1050.0 to 672.0), "2027-05" to (1120.0 to 717.0), "2027-06" to (980.0 to 637.0), "2027-07" to (930.0 to 567.0)).forEach { (mes, v) ->
                val de = if (mes == "2026-12") 26 else 1; val ate = if (mes == "2027-07") 17 else d("$mes-01").lengthOfMonth(); val n = ate - de + 1
                (de..ate).forEach { x -> val i = ms(d("$mes-01").withDayOfMonth(x), 7); b.salvarViagem(1, "A", Trip(v.first / n, v.first / n / 9.6, v.second / n, i), i + 40 * 60_000) }
            }
            b.salvarEstado(1, com.cardashboard.nucleo.trips.EstadoCarro(geral = Trip(7640.0, 796.0, 4899.0, ms(d("2026-12-26"), 7)), rodado = Trip(7640.0, 796.0, 4899.0, 0)))
            m.salvarPlano(1, PlanoRevisao(10_000.0, 12, d("2026-12-26"), 61_320.0, false)); m.informar(1, LeituraHodometro(ms(d("2026-12-26"), 6), 61_320.0, 0.0))
            fun s(dia: String, km: Double, r: Boolean, obra: Double, vararg p: Peca) = m.salvarServico(1, Servico(0, d(dia), km, r, obra, p.toList()))
            s("2025-01-10", 39_830.0, true, 276.4, oleo(46.9, nota("a1")), Peca("Filtro de óleo", 1, 34.0, "a1.jpg"), Peca("Filtro de ar", 1, 52.0, "a1.jpg"), Peca("Filtro de cabine", 1, 48.0, nota("a2")))
            s("2025-08-09", 47_200.0, false, 0.0, Peca("Pneus", 4, 590.0, nota("a3"), true, 45_000.0, null))
            s("2025-12-02", 50_210.0, true, 206.4, oleo(49.9, nota("a4")), Peca("Filtro de óleo", 1, 36.0, "a4.jpg"), Peca("Filtro de ar", 1, 54.0, "a4.jpg"), Peca("Velas", 4, 29.0, nota("a5")))
            s("2026-11-14", 59_950.0, true, 286.4, oleo(52.9, nota("a6")), Peca("Filtro de óleo", 1, 39.0, "a6.jpg"), Peca("Filtro de cabine", 1, 58.0, "a6.jpg"), Peca("Fluido de freio", 2, 31.0, nota("a7"), true, null, 24))
            s("2027-01-17", 62_150.0, false, 0.0, Peca("Palhetas", 1, 98.0)); s("2027-03-06", 63_840.0, false, 160.0, Peca("Pastilhas dianteiras", 1, 318.0, nota("a8"), true, 30_000.0, null)); s("2027-05-22", 66_725.0, false, 0.0, Peca("Bateria", 1, 689.0, nota("a9"), true))
        }
        Central.iniciar(this); java.io.File(filesDir, "prova.txt").writeText("hodometro ${Central.hodometroKm} hoje ${java.time.LocalDate.now()} itens ${Oficina(Central.carro).itens.map { it.nome to it.prazo.etapa }}"); setContentView(TextView(this).apply { text = "ok" })
    }
    private fun emDia() { Central.informarHodometro(1, 68_960.0); val o = Oficina(Central.carro); Central.salvarServico(o.carro, Servico(0, o.hoje, 68_960.0, true, 220.0, listOf(oleo(54.9, "a6.jpg")))); setContentView(TextView(this)) }
    private fun alimentar() { val t = System.currentTimeMillis(); for (i in 0..8) Central.processar(Leitura(t - 8000 + i * 1000L, 70.0, 2000.0, mafGs = 12.0, lambda = 1.0, arC = 45.0, externaC = if (i == 0) 27.0 else if (i == 1) 33.0 else 30.0, cargaPct = 40.0, estadoInjecao = 2), false) }
    private fun banco() {
        val b = com.cardashboard.app.dados.Banco(applicationContext); val h = 3600000L; val t0 = 1000 * h; val out = StringBuilder()
        fun diz(x: String) { log(x); out.append(x).append('\n') }
        val agora = System.currentTimeMillis()
        b.salvarViagem(1, "B", Trip(100.0, 10.0, 50.0, agora - 9, kmSemPreco = 40.0), agora); val v = b.viagens(1, "B", 1)[0]
        b.atualizarViagem(v.copy(trip = v.trip.copy(custo = 60.0, kmSemPreco = 25.0))); val w = b.viagens(1, "B", 1)[0]
        diz("B gravado ${v.trip.custoPorKm} esperado ${50.0 / 60} atualizado ${w.trip.custoPorKm} esperado ${60.0 / 75}"); b.excluirTanque(1, agora)
        diz("total do carro 1: semPreco=${b.estado(1)?.geral?.kmSemPreco}")
        fun carro(n: String) = b.salvarCarro(Carro(0, n, 58.0, 2.0, 1.0, 1.0, null))
        fun velho(c: Long, a: Trip, bb: Trip, g: Trip, preco: Double) {
            b.salvarEstado(c, com.cardashboard.nucleo.trips.EstadoCarro(a, bb, g, com.cardashboard.nucleo.calculo.Tanque(30.0, 0.32, preco)))
            val s = b.readableDatabase.rawQuery("SELECT estado FROM carro WHERE id=$c", null).use { it.moveToFirst(); it.getString(0) }.replace(Regex(",\"semPreco\":[0-9.E-]+"), "")
            b.writableDatabase.execSQL("UPDATE carro SET estado=? WHERE id=$c", arrayOf(s))
        }
        fun posto(c: Long, t: Long) = b.salvarAbastecimento(c, Abastecimento(t, 40.0, Combustivel.GASOLINA, 6.0, true, 32.0), com.cardashboard.nucleo.trips.EstadoCarro())
        val c1 = carro("sem preco"); b.salvarViagem(c1, "A", Trip(260.0, 26.0, 0.0, t0), t0 + 4 * h)
        velho(c1, Trip(40.0, 4.0, 0.0, t0 + 9 * h), Trip(300.0, 30.0, 0.0, 0), Trip(300.0, 30.0, 0.0, 0), 0.0)
        b.estado(c1)!!.let { diz("1: a=${it.a.kmSemPreco} (40) b=${it.b.kmSemPreco} (300) total=${it.geral.kmSemPreco} (300) viagem=${b.viagens(c1, "A")[0].trip.kmSemPreco} (260)") }
        // Total zerado, viagem de 200 km com o posto no meio, e mais 200 km.
        val c2 = carro("cortada"); val z = t0 + 50 * h; b.salvarViagem(c2, "A", Trip(400.0, 40.0, 0.0, t0), t0 + 5 * h)
        b.salvarViagem(c2, "A", Trip(200.0, 20.0, 60.0, z + h), z + 3 * h); for (i in 1..200) b.salvarAmostra(c2, z + h + i * h / 100, Trip(1.0, 0.1))
        b.salvarViagem(c2, "A", Trip(200.0, 20.0, 120.0, z + 9 * h), z + 11 * h); posto(c2, z + 2 * h); b.salvarViagem(c2, "B", Trip(360.0, 36.0, 36.0, 0), z + 10 * h)
        velho(c2, Trip(0.0, 0.0, 0.0, 0), Trip(300.0, 30.0, 180.0, z + 2 * h), Trip(400.0, 40.0, 180.0, z), 6.0)
        b.estado(c2)!!.let { diz("2: b=${it.b.kmSemPreco} (0) total=${it.geral.kmSemPreco} (100) R\$/km=${it.geral.custoPorKm} (0.6)") }
        diz("2: viagens " + b.viagens(c2, "A").joinToString { "${it.trip.km}:${it.trip.kmSemPreco}" } + " (200:0, 200:100, 400:400) tanque=${b.viagens(c2, "B")[0].trip.kmSemPreco} (360, limitado pelo proprio tanque)")
        // A viagem cortada ainda em curso.
        val c3 = carro("em curso"); posto(c3, z + 2 * h); for (i in 1..200) b.salvarAmostra(c3, z + h + i * h / 100, Trip(1.0, 0.1))
        velho(c3, Trip(200.0, 20.0, 60.0, z + h), Trip(100.0, 10.0, 60.0, z + 2 * h), Trip(200.0, 20.0, 60.0, 0), 6.0)
        b.estado(c3)!!.let { diz("3: a=${it.a.kmSemPreco} (100) b=${it.b.kmSemPreco} (0) total=${it.geral.kmSemPreco} (100)") }
        // Versão 1: a viagem cortada só tem leituras sem km; primeiro abastecimento parcial.
        val c4 = carro("versao 1"); posto(c4, z + 2 * h); b.salvarViagem(c4, "A", Trip(200.0, 20.0, 55.55, z + h), z + 3 * h); b.salvarViagem(c4, "A", Trip(200.0, 20.0, 111.1, z + 9 * h), z + 11 * h)
        b.writableDatabase.execSQL("UPDATE abastecimento SET preco=5.555 WHERE carro=$c4"); for (i in 1..200) b.writableDatabase.execSQL("INSERT INTO amostra(carro,t,kml) VALUES($c4,${z + h + i * h / 100},10)")
        velho(c4, Trip(), Trip(400.0, 40.0, 166.65, 0), Trip(400.0, 40.0, 166.65, 0), 5.555)
        b.estado(c4)!!.let { diz("4: b=${it.b.kmSemPreco} total=${it.geral.kmSemPreco} (100) R\$/km=${it.geral.custoPorKm} (0.5555) viagens " + b.viagens(c4, "A").joinToString { v -> "${v.trip.kmSemPreco}/${v.trip.custoPorKm}" } + " (0, 100/0.5555)") }
        // Abastecimento excluído e registrado de novo depois de 100 km com preço.
        val c5 = carro("excluido"); b.salvarViagem(c5, "A", Trip(300.0, 30.0, 0.0, z), z + 2 * h); b.salvarViagem(c5, "A", Trip(100.0, 10.0, 55.55, z + 5 * h), z + 6 * h); posto(c5, z + 8 * h)
        b.salvarViagem(c5, "B", Trip(400.0, 40.0, 55.55, 0), z + 8 * h); b.salvarViagem(c5, "A", Trip(300.0, 30.0, 166.65, z + 9 * h), z + 12 * h)
        velho(c5, Trip(), Trip(300.0, 30.0, 166.65, z + 8 * h), Trip(700.0, 70.0, 222.2, 0), 5.555)
        b.estado(c5)!!.let { diz("5: b=${it.b.kmSemPreco} (0) total=${it.geral.kmSemPreco} (300) R\$/km=${it.geral.custoPorKm} (0.5555) tanque=${b.viagens(c5, "B")[0].trip.custoPorKm} (0.5555) viagens " + b.viagens(c5, "A").joinToString { v -> "${v.trip.kmSemPreco}" } + " (0, 0, 300)") }
        // 200 km, mais 100 km zerados à mão, primeiro tanque cheio, 60 km.
        val c6 = carro("zerada"); b.salvarViagem(c6, "A", Trip(200.0, 20.0, 0.0, z), z + 2 * h); posto(c6, z + 8 * h); b.salvarViagem(c6, "B", Trip(300.0, 30.0, 0.0, 0), z + 8 * h)
        velho(c6, Trip(60.0, 6.0, 33.33, z + 8 * h + 5), Trip(60.0, 6.0, 33.33, z + 8 * h), Trip(360.0, 36.0, 33.33, 0), 5.555)
        b.estado(c6)!!.let { diz("6: a=${it.a.kmSemPreco} (0) b=${it.b.kmSemPreco} (0) total=${it.geral.kmSemPreco} (300) R\$/km=${it.geral.custoPorKm} (0.5555)") }
        listOf(c1, c2, c3, c4, c5, c6).forEach(b::excluirCarro)
        java.io.File(filesDir, "banco.txt").writeText(out.toString()); b.close(); setContentView(TextView(this).apply { text = "banco" })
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
