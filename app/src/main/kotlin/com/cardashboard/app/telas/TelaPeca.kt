package com.cardashboard.app.telas

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.ImageView
import com.cardashboard.app.Central
import com.cardashboard.app.Oficina
import com.cardashboard.app.R
import com.cardashboard.app.dados.Notas
import com.cardashboard.app.dados.Rascunho
import com.cardashboard.app.dados.RascunhoPeca
import com.cardashboard.app.painel.Fontes
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.servico.Diario
import com.cardashboard.nucleo.contratos.Peca
import com.cardashboard.nucleo.contratos.Servico
import com.cardashboard.nucleo.manutencao.Entrada
import com.cardashboard.nucleo.manutencao.Manutencao
import com.cardashboard.nucleo.manutencao.Textos
import kotlin.concurrent.thread

private fun preco(v: Double) = if (v > 0) Formato.n(v, 2).replace(".", "") else ""

fun rascunhoDaPeca(p: Peca, indice: Int, r: Rascunho) = RascunhoPeca(
    indice, p.nome, p.quantidade, preco(p.precoCada), p.nota, p.nota == null || p.nota == r.notaComum, p.acompanhar, p.limiteKm?.let(Textos::numero) ?: "", p.limiteMeses?.toString() ?: "",
)

/** Mostra uma nota em outro app: a galeria ou um leitor de PDF. */
fun MainActivity.abrirNota(nome: String) {
    if (Notas.arquivo(this, nome) == null) return avisar("A nota não está neste celular", "O backup restaurado foi feito sem as notas fiscais.")
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(Notas.uri(this, "notas", nome), if (nome.endsWith(".pdf")) "application/pdf" else "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try { startActivity(i) } catch (_: ActivityNotFoundException) { avisar("Não foi possível abrir", "Instale um app que abra ${if (nome.endsWith(".pdf")) "PDF" else "fotos"}.") }
}

/** Adicionar ou corrigir uma peça do serviço que está sendo preenchido (RF-24, RF-27 e RF-28). */
class TelaPeca(t: MainActivity, private val r: Rascunho) : Tela(t) {
    override val temCampos = true
    override val semAbas = true
    override val marca = MARCA
    private val p = r.peca!!
    /** Nulo ao retomar um rascunho: o que já estava preenchido também não pode sumir sem perguntar. */
    private val inicial = if (r.retomado) null else retrato()
    private val o = Oficina(Central.banco.carros().firstOrNull { it.id == r.carro } ?: Central.carro)
    private val nome = Campo(t, "Peça", p.nome, TipoCampo.NOME) { p.nome = it; pintarNome() }
    private val sugestoes = t.linha(8) {}
    private val substitui = t.linha(8) { addView(context.icone(R.drawable.ic_feito, Tema.verde, 20)) }
    private val substituiTexto = t.texto("", 16f, Tema.CLARO).also { substitui.peso(it) }
    private val quantidade = t.texto("", 24f, forte = true).apply { gravity = Gravity.CENTER }
    private val preco = Campo(t, "Preço de cada (R$)", p.preco, TipoCampo.REAIS) { p.preco = it; somar() }
    private val nota = t.coluna(10) {}
    private val acompanhar = Acompanhar(t, p.acompanhar, p.limiteKm, p.limiteMeses) { a, km, m -> p.acompanhar = a; p.limiteKm = km; p.limiteMeses = m }
    private val total = t.texto("", 24f, forte = true)
    private var guardando = false
    /** A câmera ou o seletor de arquivos está na frente, e o Android pode fechar o app. */
    private var pedindo = false
    /** A última sugestão escolhida preencheu os outros campos. */
    private var trouxe = false

    init { r.retomado = false }

    private fun retrato() = listOf(p.nome, p.quantidade, p.preco, p.nota, p.acompanhar, p.limiteKm, p.limiteMeses)

    override fun montar(): View = tela.run {
        coluna(18) {
            cheio(cabecalho(if (p.indice < 0) "Adicionar peça" else "Corrigir peça", "Cancelar"))
            cheio(coluna(10) { cheio(nome.view); cheio(trilho(sugestoes)); cheio(substitui) })
            cheio(linha(12) {
                gravity = Gravity.BOTTOM
                peso(coluna(6) {
                    cheio(texto("Quantidade", 16f, Tema.suave))
                    cheio(linha {
                        background = forma(context, Tema.fundo, 14, Tema.BORDA)
                        fun passo(icone: Int, descricao: String, d: Int) = ImageView(context).apply {
                            setImageResource(icone); scaleType = ImageView.ScaleType.CENTER; background = tocavel(null); contentDescription = descricao; isClickable = true; isFocusable = true
                            setOnClickListener { p.quantidade = (p.quantidade + d).coerceIn(1, 999); somar() }
                        }
                        addView(passo(R.drawable.ic_menos, "Menos um", -1), dp(52), dp(60)); peso(quantidade); addView(passo(R.drawable.ic_mais, "Mais um", 1), dp(52), dp(60))
                    })
                })
                peso(preco.view)
            })
            cheio(cartao(10) { setPadding(dp(16), dp(14), dp(16), dp(12)); cheio(trecho("Nota fiscal", texto("opcional", 16f, Tema.suave))); cheio(nota) })
            cheio(acompanhar.view)
            if (p.indice >= 0) cheio(botao("Remover do serviço") { r.pecas.removeAt(p.indice); sair() })
            pintarNome(); pintarNota(); somar()
        }
    }

    override fun rodape(): View = tela.run {
        linha(16) {
            addView(coluna(2) { minimumWidth = dp(116); addView(texto("Total", 16f, Tema.suave)); addView(total) })
            peso(botao(if (p.indice < 0) "Adicionar" else "Salvar peça", true) { adicionar() })
        }
    }

    override fun guardar() = guardarRascunho(r, pedindo || r.mudou || retrato() != inicial)

    override fun podeSair(): Boolean {
        if (retrato() == inicial) { r.peca = null; return true }
        tela.avisar("Descartar esta peça?", "O que você preencheu nela será perdido. O resto do serviço continua.", "Descartar", "Continuar") { sair() }
        return false
    }

    private fun sair() { r.peca = null; tela.voltar() }

    // Nome

    private fun pintarNome(): Unit = tela.run {
        sugestoes.removeAllViews()
        val atual = Manutencao.chave(p.nome)
        // Com um nome completo no campo, as outras sugestões continuam à mão.
        val l = Manutencao.sugestoes(o.servicos, p.nome).let { s -> if (s.size == 1 && Manutencao.chave(s[0]) == atual) (s + Manutencao.sugestoes(o.servicos, "")).distinctBy(Manutencao::chave) else s }
        l.forEach { s -> sugestoes.addView(pilula(s, Manutencao.chave(s) == atual, Tema.SELECAO, Tema.azul) { usar(s) }) }
        (sugestoes.parent as? View)?.visibility = if (l.isEmpty()) View.GONE else View.VISIBLE
        val antes = if (atual.isEmpty()) null else Manutencao.substitui(p.nome, Servico(r.id, r.dia, Entrada.km(r.hodometro) ?: o.hodometroKm ?: 0.0, r.revisao), o.servicos)
        substitui.visibility = if (antes == null) View.GONE else View.VISIBLE
        antes?.let { substituiTexto.text = "${if (it.atual) "Substitui a atual, que" else "A anterior"} rodou ${Textos.km(it.km)}." }
    }

    /** Uma peça já usada traz a quantidade, o preço e os limites da última vez. Uma nova só apaga o que a sugestão anterior trouxe. */
    private fun usar(s: String) {
        nome.valor = s
        val u = Manutencao.ultimaPeca(s, o.servicos)
        if (u != null || trouxe) (u ?: Peca(s)).let { p.quantidade = it.quantidade; preco.valor = preco(it.precoCada); acompanhar.por(it); somar() }
        trouxe = u != null
        (sugestoes.parent as? HorizontalScrollView)?.scrollTo(0, 0)
    }

    private fun somar() {
        quantidade.text = "${p.quantidade}"; quantidade.contentDescription = "Quantidade: ${p.quantidade}"
        total.text = Formato.reais(p.quantidade * (preco.reais ?: 0.0))
    }

    // Nota fiscal

    private fun pintarNota(): Unit = tela.run {
        nota.removeAllViews()
        val n = p.nota
        when {
            guardando -> nota.cheio(texto("Guardando a nota…", 17f, Tema.CLARO).apply { minHeight = dp(56); gravity = Gravity.CENTER_VERTICAL })
            n == null -> nota.cheio(linha(10) {
                peso(botaoIcone(R.drawable.ic_camera, "Tirar foto") { fotografar() }); peso(botaoIcone(R.drawable.ic_arquivo, "Foto ou PDF") { escolherArquivo() })
            })
            else -> {
                nota.cheio(linha(14) {
                    addView(ImageView(tela).apply { setImageResource(R.drawable.ic_nota); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, dp(44), dp(56))
                    peso(texto(if (n.endsWith(".pdf")) "PDF" else "Foto", 17f)); addView(link("Abrir") { abrirNota(n) }); addView(link("Remover") { p.nota = null; pintarNota() })
                })
                nota.cheio(CheckBox(this).apply {
                    text = "Usar nas outras peças deste serviço"; textSize = 17f; setTextColor(Tema.texto); typeface = Fontes.media(context); minHeight = dp(48)
                    buttonTintList = ColorStateList.valueOf(Tema.azul); setPadding(dp(8), 0, 0, 0); isChecked = p.notaEmTodas; setOnCheckedChangeListener { _, v -> p.notaEmTodas = v }
                })
            }
        }
    }

    private fun MainActivity.botaoIcone(icone: Int, nome: String, acao: () -> Unit) = linha(8) {
        background = tocavel(forma(context, Tema.BOTAO)); gravity = Gravity.CENTER; minimumHeight = dp(56); setPadding(dp(8), 0, dp(8), 0); isClickable = true; isFocusable = true; setOnClickListener { acao() }
        addView(icone(icone, Tema.texto, 22)); addView(texto(nome, 17f, forte = true))
    }

    private fun fotografar() {
        val destino = Notas.uri(tela, "foto", Notas.FOTO)
        Notas.fotoTemporaria(tela).delete()
        pedindo = true
        tela.pedir(
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, destino).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("", destino) },
            FOTO, "Não achei um app de câmera. Fotografe por fora e use Foto ou PDF.",
        )
    }

    private fun escolherArquivo() {
        pedindo = true
        tela.pedir(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "application/pdf")), ARQUIVO, "Não achei o seletor de arquivos.")
    }

    override fun desistiu() { pedindo = false }

    override fun recebeu(pedido: Int, dados: Intent?) {
        pedindo = false
        val origem: Uri? = dados?.data
        if (pedido == ARQUIVO && origem == null) return
        guardando = true; pintarNota()
        thread {
            val nova = try { if (pedido == FOTO) Notas.guardarFoto(tela) else Notas.guardar(tela, origem!!) } catch (e: Exception) { Diario.falha("Nota fiscal", e); null }
            tela.runOnUiThread {
                guardando = false
                if (nova != null) p.nota = nova
                if (!tela.isDestroyed) { pintarNota(); if (nova == null) tela.avisar("Não consegui guardar a nota", "Use uma foto ou um PDF de até 20 MB e confira o espaço livre no celular.") }
            }
        }
    }

    // Salvar

    private fun adicionar() {
        val valor = if (preco.vazio) 0.0 else preco.reais
        when {
            p.nome.isBlank() -> nome.marcar("Informe a peça")
            valor == null -> preco.marcar("Informe um valor válido")
            guardando -> tela.avisar("Espere um instante", "A nota ainda está sendo guardada.")
            acompanhar.conferir() -> {
                val nova = acompanhar.em(Peca(p.nome.trim().replace(Regex("\\s+"), " "), p.quantidade, valor, p.nota))
                val outras = r.pecas.filterIndexed { i, x -> i != p.indice && x.nota != null && x.nota != p.nota }
                if (p.nota == null || !p.notaEmTodas || p.nota == p.notaAntes || outras.isEmpty()) concluir(nova, trocar = false)
                else tela.avisar("Trocar a nota das outras peças?", "Outras peças deste serviço já têm outra nota fiscal.", "Trocar em todas", "Só nesta", { p.notaEmTodas = false; concluir(nova, trocar = false) }) { concluir(nova, trocar = true) }
            }
        }
    }

    /** Põe a peça no serviço. A nota vai para as que não têm nenhuma e, com [trocar], também para as que têm outra. */
    private fun concluir(nova: Peca, trocar: Boolean) {
        if (p.indice < 0) r.pecas += nova else r.pecas[p.indice] = nova
        val n = nova.nota
        if (n != null && !p.notaEmTodas) { if (r.notaComum == n) r.notaComum = null }
        // Só na primeira vez: depois, uma peça sem nota é porque o motorista tirou.
        else if (n != null && r.notaComum != n) { r.notaComum = n; r.pecas.replaceAll { if (trocar || it.nota == null) it.copy(nota = n) else it } }
        sair()
    }

    companion object { const val MARCA = "peca"; private const val FOTO = 1; private const val ARQUIVO = 2 }
}
