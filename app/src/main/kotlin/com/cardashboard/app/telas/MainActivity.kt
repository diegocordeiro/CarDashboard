package com.cardashboard.app.telas

import android.Manifest
import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.cardashboard.app.Central
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.servico.ColetaService

/** Uma tela: monta suas views e atualiza os números quando o carro manda dados. */
abstract class Tela(val tela: MainActivity) {
    abstract fun montar(): View
    open fun atualizar() = Unit
    /** Telas com campos não são remontadas sozinhas, para não perder o que está digitado. */
    open val temCampos = false
}

class MainActivity : Activity() {
    private lateinit var corpo: ScrollView
    private lateinit var abas: LinearLayout
    private var atual: Tela? = null
    private val pilha = ArrayDeque<() -> Tela>()
    /** Onde cada tela de baixo estava, para voltar ao mesmo ponto da lista. */
    private val rolagens = ArrayDeque<Int>()
    private var aba = 0
    private val voltar = OnBackInvokedCallback { voltar() }
    private var voltarLigado = false
    private var densidade = 0
    private val ouvinte: () -> Unit = { atual?.atualizar() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        densidade = resources.configuration.densityDpi
        window.decorView.setBackgroundColor(Tema.fundo)
        corpo = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        abas = LinearLayout(this)
        val raiz = coluna { gravity = Gravity.CENTER_HORIZONTAL; addView(corpo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); cheio(abas) }
        raiz.setOnApplyWindowInsetsListener { v, i ->
            val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsets.CONSUMED
        }
        setContentView(raiz)
        irParaAba(s?.getInt("aba") ?: 0)
        if (!ColetaService.temPermissao(this)) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onSaveInstanceState(s: Bundle) { super.onSaveInstanceState(s); s.putInt("aba", aba) }
    override fun onStart() { super.onStart(); Central.ouvir(ouvinte); ouvinte(); if (Central.config.conectarSozinho) ColetaService.iniciar(this, "app aberto") }
    override fun onStop() { Central.pararDeOuvir(ouvinte); ConsumoWidget.atualizar(this); super.onStop() }

    /** Abrir ou fechar o Fold só muda a largura: a tela e o que está digitado continuam. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (c.densityDpi != densidade) {
            densidade = c.densityDpi
            montarAbas()
            if (atual?.temCampos != true) { recarregar(); return }
        }
        (corpo.getChildAt(0) as? ViewGroup)?.getChildAt(0)?.let { v -> v.layoutParams = v.layoutParams.apply { width = largura() } }
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (Central.config.conectarSozinho) ColetaService.iniciar(this, "app aberto") }

    fun irParaAba(i: Int) {
        aba = i; pilha.clear(); rolagens.clear()
        pilha += { when (i) { 0 -> TelaAgora(this); 1 -> TelaViagens(this); else -> TelaAjustes(this) } }
        mostrar()
        montarAbas()
    }

    private fun montarAbas() {
        abas.removeAllViews()
        listOf("Agora", "Viagens", "Ajustes").forEachIndexed { n, nome ->
            abas.addView(texto(nome, 16f, if (n == aba) Tema.azul else Tema.suave, true).apply {
                gravity = Gravity.CENTER; minHeight = dp(56); isSelected = n == aba; isClickable = true; isFocusable = true
                setOnClickListener { irParaAba(n) }
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
    }

    fun abrir(t: () -> Tela) { rolagens += corpo.scrollY; pilha += t; mostrar() }
    fun voltar() { if (pilha.size > 1) { pilha.removeLast(); mostrar(); rolar(rolagens.removeLast()) } else finish() }
    /** Remonta a tela atual depois de uma mudança de dados. */
    fun recarregar() { val y = corpo.scrollY; mostrar(); rolar(y) }
    private fun rolar(y: Int) { corpo.post { corpo.scrollTo(0, y) } }

    private fun mostrar() {
        val t = pilha.last()()
        atual = t
        corpo.removeAllViews()
        val moldura = FrameLayout(this).apply { addView(t.montar().apply { setPadding(dp(20), dp(24), dp(20), dp(24)) }, FrameLayout.LayoutParams(largura(), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL)) }
        corpo.addView(moldura, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        corpo.scrollTo(0, 0)
        t.atualizar()
        val precisa = pilha.size > 1
        if (precisa != voltarLigado) {
            if (precisa) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, voltar)
            else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(voltar)
            voltarLigado = precisa
        }
    }

    /** Na tela grande do Fold, o conteúdo fica centralizado em vez de esticado. */
    private fun largura() = minOf(resources.displayMetrics.widthPixels, dp(600))

    fun cabecalho(titulo: String): View = linha(12) {
        peso(titulo(titulo)); addView(texto("Voltar", 18f, Tema.azul, true).apply { minHeight = dp(48); gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { voltar() } })
    }
}
