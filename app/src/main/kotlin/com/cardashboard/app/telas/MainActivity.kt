package com.cardashboard.app.telas

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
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
import com.cardashboard.app.Oficina
import com.cardashboard.app.carro.ConsumoWidget
import com.cardashboard.app.dados.Rascunho
import com.cardashboard.app.servico.ColetaService

/** Uma tela: monta suas views e atualiza os números quando o carro manda dados. */
abstract class Tela(val tela: MainActivity) {
    abstract fun montar(): View
    open fun atualizar() = Unit
    /** Telas com campos não são remontadas sozinhas, para não perder o que está digitado. */
    open val temCampos = false
    /** O que fica sempre à vista, abaixo da parte que rola. */
    open fun rodape(): View? = null
    /** Um formulário ocupa a tela toda, para ninguém trocar de aba no meio. */
    open val semAbas = false
    /** Chamado ao voltar. Falso segura a saída, para o motorista confirmar. */
    open fun podeSair() = true
    /** O app saiu da frente e pode ser fechado pelo Android. */
    open fun guardar() = Unit
    /** O que outro app devolveu para [MainActivity.pedir]. Só é chamado quando deu certo. */
    open fun recebeu(pedido: Int, dados: Intent?) = Unit
    /** O motorista voltou do outro app sem escolher nada. */
    open fun desistiu() = Unit
    /** Com um nome, a tela volta a abrir se o Android fechar o app enquanto outro está na frente. */
    open val marca: String? = null
}

class MainActivity : Activity() {
    private lateinit var corpo: ScrollView
    private lateinit var rodape: FrameLayout
    private lateinit var abas: LinearLayout
    private var atual: Tela? = null
    private val pilha = ArrayDeque<() -> Tela>()
    /** Onde cada tela de baixo estava, para voltar ao mesmo ponto da lista. */
    private val rolagens = ArrayDeque<Int>()
    private var aba = 0
    private var teclado = false
    private val aoVoltar = OnBackInvokedCallback { pedirVoltar() }
    private var voltarLigado = false
    private var densidade = 0
    private val ouvinte: () -> Unit = { atual?.atualizar() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        densidade = resources.configuration.densityDpi
        window.decorView.setBackgroundColor(Tema.fundo)
        // Do Android 15 em diante já é assim: as barras e o teclado são descontados aqui.
        @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 35) window.setDecorFitsSystemWindows(false)
        corpo = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; defaultFocusHighlightEnabled = false }
        rodape = FrameLayout(this)
        abas = coluna {}
        val raiz = coluna { gravity = Gravity.CENTER_HORIZONTAL; addView(corpo, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); cheio(rodape); cheio(abas) }
        raiz.setOnApplyWindowInsetsListener { v, i ->
            val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            teclado = i.isVisible(WindowInsets.Type.ime()); mostrarAbas()
            WindowInsets.CONSUMED
        }
        setContentView(raiz)
        irParaAba(s?.getInt("aba") ?: 0)
        if (s == null) abrirPedido(intent) else reabrir(s.getString("marca"))
        if (!ColetaService.temPermissao(this)) requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onSaveInstanceState(s: Bundle) { super.onSaveInstanceState(s); s.putInt("aba", aba); s.putString("marca", atual?.marca) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); intent = i; abrirPedido(i) }
    override fun onStart() {
        super.onStart()
        Central.ouvir(ouvinte); ouvinte(); montarAbas()
        if (Central.config.conectarSozinho) ColetaService.iniciar(this, "app aberto")
    }
    override fun onStop() { atual?.guardar(); Central.pararDeOuvir(ouvinte); ConsumoWidget.atualizar(this); super.onStop() }

    /** Abrir ou fechar o Fold só muda a largura: a tela e o que está digitado continuam. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        if (c.densityDpi != densidade) {
            densidade = c.densityDpi
            montarAbas()
            if (atual?.temCampos != true) { recarregar(); return }
        }
        for (v in listOf((corpo.getChildAt(0) as? ViewGroup)?.getChildAt(0), rodape.getChildAt(1))) v?.let { it.layoutParams = it.layoutParams.apply { width = largura() } }
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, r: IntArray) { if (Central.config.conectarSozinho) ColetaService.iniciar(this, "app aberto") }

    // Outros apps: câmera, escolha de arquivos e notificações

    fun pedir(i: Intent, pedido: Int, falta: String) {
        try { startActivityForResult(i, pedido) } catch (_: ActivityNotFoundException) { atual?.desistiu(); avisar("Não foi possível abrir", falta) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(pedido: Int, resultado: Int, dados: Intent?) { if (resultado == RESULT_OK) atual?.recebeu(pedido, dados) else atual?.desistiu() }

    /** Toque em uma notificação. Um aviso antigo, reaberto pela lista de apps recentes, não conta. Um serviço pela metade fica guardado. */
    private fun abrirPedido(i: Intent) {
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0 || i.action !in listOf(MANUTENCAO, REGISTRAR, BACKUP)) return
        atual?.guardar()
        val carro = Central.banco.carros().firstOrNull { it.id == i.getLongExtra(CARRO, 0) }
        if (i.action == BACKUP) { irParaAba(3); abrir { TelaBackup(this) }; return }
        TelaManutencao.secao = 0
        irParaAba(2, carro?.id)
        if (i.action == REGISTRAR) registrarServico(carro ?: Central.carro)
    }

    /** O Android fechou o app enquanto a câmera ou o seletor de arquivos estava na frente. */
    private fun reabrir(marca: String?) {
        if (marca == TelaBackup.MARCA) return abrir { TelaBackup(this) }
        if (marca != null && marca.startsWith(TelaServico.MARCA)) Rascunho.ler(Central.config.rascunho(marca.removePrefix(TelaServico.MARCA)))?.let(::abrirServico)
    }

    // Abas

    fun irParaAba(i: Int, carro: Long? = null) {
        aba = i; pilha.clear(); rolagens.clear()
        pilha += { when (i) { 0 -> TelaAgora(this); 1 -> TelaViagens(this); 2 -> TelaManutencao(this, carro); else -> TelaAjustes(this) } }
        mostrar()
    }

    private fun montarAbas() {
        val aviso = Oficina(Central.carro).temAviso
        abas.removeAllViews()
        abas.cheio(divisoria(Tema.LINHA, 0))
        abas.cheio(linha {
            listOf("Agora", "Viagens", "Manutenção", "Ajustes").forEachIndexed { n, nome ->
                val ponto = n == 2 && aviso
                peso(linha {
                    gravity = Gravity.CENTER; isSelected = n == aba; isClickable = true; isFocusable = true; minimumHeight = dp(56); background = tocavel(null)
                    setOnClickListener { if (atual?.podeSair() != false) irParaAba(n) }
                    // O espaço dos dois lados mantém o nome no meio, com ou sem o ponto.
                    addView(View(context), dp(12), 1)
                    addView(texto(nome, 16f, if (n == aba) Tema.azul else Tema.suave, true).apply { maxLines = 1; if (ponto) contentDescription = "$nome, há aviso" })
                    addView(View(context).apply { if (ponto) background = forma(context, Tema.laranja, 5) }, LinearLayout.LayoutParams(dp(10), dp(10)).apply { leftMargin = dp(2); bottomMargin = dp(18) })
                }, if (n == 2) 1.4f else 0.88f)
            }
        })
        mostrarAbas()
    }

    /** Com o teclado aberto, o espaço das abas fica para o que está sendo preenchido. */
    private fun mostrarAbas() { abas.visibility = if (teclado || atual?.semAbas == true) View.GONE else View.VISIBLE }

    // Telas

    fun abrir(t: () -> Tela) { rolagens += corpo.scrollY; pilha += t; mostrar() }
    fun pedirVoltar() { if (atual?.podeSair() != false) voltar() }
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
        rodape.removeAllViews()
        t.rodape()?.let { v ->
            rodape.addView(View(this).apply { setBackgroundColor(Tema.LINHA) }, FrameLayout.LayoutParams(MATCH_PARENT, dp(1)))
            rodape.addView(coluna { setPadding(dp(20), dp(12), dp(20), dp(14)); cheio(v) }, FrameLayout.LayoutParams(largura(), WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        }
        t.atualizar()
        montarAbas()
        val precisa = pilha.size > 1
        if (precisa != voltarLigado) {
            if (precisa) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, aoVoltar)
            else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(aoVoltar)
            voltarLigado = precisa
        }
    }

    /** Na tela grande do Fold, o conteúdo fica centralizado em vez de esticado. */
    private fun largura() = minOf(resources.displayMetrics.widthPixels, dp(600))

    fun cabecalho(titulo: String, sair: String = "Voltar"): View = linha(12) {
        peso(titulo(titulo)); addView(texto(sair, 18f, Tema.azul, true).apply { minHeight = dp(48); gravity = Gravity.CENTER; isClickable = true; isFocusable = true; setOnClickListener { pedirVoltar() } })
    }

    companion object {
        // O que uma notificação pede para abrir.
        const val MANUTENCAO = "com.cardashboard.app.MANUTENCAO"
        const val REGISTRAR = "com.cardashboard.app.REGISTRAR"
        const val BACKUP = "com.cardashboard.app.BACKUP"
        const val CARRO = "carro"
    }
}
