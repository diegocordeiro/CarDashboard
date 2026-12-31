package com.cardashboard.app.telas

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.cardashboard.app.Central
import com.cardashboard.app.dados.AbastecimentoSalvo
import com.cardashboard.app.painel.Formato
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.CustoCombustivel
import com.cardashboard.nucleo.trips.DiaDeViagens
import com.cardashboard.nucleo.trips.Historico
import com.cardashboard.nucleo.trips.TanqueUsado
import com.cardashboard.nucleo.trips.ViagemSalva
import com.cardashboard.nucleo.trips.porExtenso
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Histórico de viagens e de tanques (RF-14, RF-17 e RF-19). */
class TelaViagens(t: MainActivity) : Tela(t) {
    private val zona: ZoneId = ZoneId.systemDefault()
    private val hoje: LocalDate = LocalDate.now(zona)
    private val montada = situacao()
    private var aoVivo: () -> Unit = {}

    override fun montar(): View = tela.run {
        coluna(18) {
            cheio(titulo("Viagens"))
            cheio(linha(4) {
                background = forma(context, Tema.CARTAO); setPadding(dp(4), dp(4), dp(4), dp(4))
                listOf("Viagens", "Tanques").forEachIndexed { i, s ->
                    peso(texto(s, 18f, if (i == secao) Tema.fundo else Tema.suave, true).apply {
                        gravity = Gravity.CENTER; minHeight = dp(48); isClickable = true; isFocusable = true; isSelected = i == secao
                        if (i == secao) background = forma(context, Tema.texto, 10)
                        setOnClickListener { secao = i; recarregar() }
                    })
                }
            })
            if (secao == 0) viagens(this) else tanques(this)
        }
    }

    /** Números mudam no lugar. A lista só é remontada quando uma viagem ou um tanque começa ou termina. */
    override fun atualizar() { if (situacao() != montada) tela.recarregar() else aoVivo() }

    private fun situacao(): List<Any> = listOf(Central.carro.id, LocalDate.now(ZoneId.systemDefault()), Central.painel.a.inicioMs, Central.painel.b.inicioMs, emAndamento())
    private fun emAndamento() = Historico.emAndamento(Central.painel.a, Central.ultimoMotorMs, System.currentTimeMillis())
    private fun data(ms: Long) = Instant.ofEpochMilli(ms).atZone(zona).toLocalDate()

    // Viagens

    private fun viagens(l: LinearLayout) = tela.run {
        val id = Central.carro.id
        val esteMes = YearMonth.from(hoje)
        val mes = minOf(mesEscolhido ?: esteMes, esteMes)
        fun inicio(m: YearMonth) = m.atDay(1).atStartOfDay(zona).toInstant().toEpochMilli()
        fun noMes(ms: Long) = YearMonth.from(data(ms)) == mes

        // Quem sai no dia 31 e passa da meia-noite continua vendo a viagem no topo. Ela só soma no mês em que começou.
        val andando = emAndamento() && mes == esteMes
        val somaAtual = emAndamento() && noMes(Central.painel.a.inicioMs)
        val semGravar = Historico.encerradaSemGravar(Central.painel.a, Central.ultimoMotorMs, System.currentTimeMillis())
        val lista = listOfNotNull(semGravar?.takeIf { noMes(it.comecoMs) }) + Central.banco.viagensEntre(id, inicio(mes), inicio(mes.plusMonths(1)))
        val primeiroMes = listOfNotNull(Central.banco.primeiraViagemMs(id), semGravar?.comecoMs).minOrNull()?.let { YearMonth.from(data(it)) } ?: esteMes
        val soma = Historico.total(lista.map { it.trip })

        val gasto = numero("", "gastos", tam = 26f); val km = numero("", "km rodados", tam = 26f); val media = numero("", "km/L médio", Tema.laranja, 26f)
        l.cheio(cartao(14) {
            setPadding(dp(14), dp(14), dp(14), dp(18))
            cheio(linha {
                addView(seta("‹", "Mês anterior", mes > primeiroMes) { mesEscolhido = mes.minusMonths(1); recarregar() })
                peso(texto(Historico.nomeDoMes(mes, esteMes), 20f, forte = true).apply { gravity = Gravity.CENTER; isAccessibilityHeading = true })
                addView(seta("›", "Próximo mês", mes < esteMes) { mesEscolhido = mes.plusMonths(1).takeIf { it < esteMes }; recarregar() })
            })
            cheio(linha { listOf(gasto, km, media).forEach { alinhar(it, Gravity.CENTER_HORIZONTAL); peso(it) } })
        })

        val sub = texto("", 16f, Tema.CLARO); val kmL = texto("", 26f, forte = true)
        if (andando) l.cheio(linha(12) {
            background = tocavel(forma(context, Tema.SELECAO, 16, Tema.azul)); setPadding(dp(16), dp(16), dp(16), dp(16)); isClickable = true; isFocusable = true
            setOnClickListener { irParaAba(0) }
            peso(coluna(4) { addView(texto("Em andamento", 18f, forte = true)); addView(sub) }); addView(kmL)
        })
        aoVivo = {
            val a = Central.painel.a; val total = if (somaAtual) soma + a else soma
            por(gasto, if (total.litros > 0 && total.custo <= 0) "–" else Formato.reais(total.custo, 0)); por(km, Formato.curto(total.km)); por(media, Formato.n(total.mediaKmL))
            sub.text = resumo("Desde ${hora(a.inicioMs)}", a); kmL.text = comUnidade(Formato.n(a.mediaKmL), "km/L", Tema.CLARO)
        }

        val encerrados = Central.banco.viagens(id, "B")
        Historico.porDia(lista, zona).forEach { l.cheio(dia(it, encerrados)) }
        if (lista.isEmpty() && !andando) l.cheio(texto(if (mes == esteMes && primeiroMes == esteMes) "Sua primeira viagem aparece aqui assim que o carro andar." else "Nenhuma viagem neste mês.", 17f, Tema.suave))
    }

    private fun dia(d: DiaDeViagens, tanques: List<ViagemSalva>) = tela.run {
        coluna(8) {
            cheio(linha(12) {
                peso(texto(Historico.nomeDoDia(d.dia, hoje), 18f, forte = true).apply { isAccessibilityHeading = true })
                if (d.total.custo > 0) addView(texto(Formato.reais(d.total.custo), 16f, Tema.suave))
            })
            cheio(lista(d.viagens) { v ->
                val c = Historico.comparar(v.trip, Historico.tanqueDe(v.comecoMs, tanques, Central.painel.b))
                item(
                    if (v.trip.inicioMs > 0) "${hora(v.trip.inicioMs)} às ${hora(v.fimMs)}" else "Até ${hora(v.fimMs)}", resumo(null, v.trip), v.trip.mediaKmL,
                    c?.avaliacao?.let { "${it.sinal}${it.texto}" }, c?.avaliacao?.cor ?: Tema.suave, c != null,
                ) { abrir { TelaViagem(tela, v, c) } }
            })
        }
    }

    // Tanques

    private fun tanques(l: LinearLayout) = tela.run {
        val salvos = Central.banco.abastecimentos(Central.carro.id)
        val todos = Historico.tanques(Central.banco.viagens(Central.carro.id, "B"), Central.painel.b, salvos.map { it.dados }, System.currentTimeMillis())
        val anteriores = todos.filter { !it.emUso }
        if (salvos.isNotEmpty() || Central.painel.b.km >= 0.1) l.cheio(emUso(todos.first(), salvos))

        val custos = Historico.custos(todos, Central.carro.tanqueL)
        l.cheio(if (custos.size >= 2) comparacao(custos) else vazio("Etanol ou gasolina?", if (Central.carro.tanqueL == null) "Informe a capacidade do tanque em Ajustes para comparar." else "A comparação aparece quando você rodar um tanque inteiro com cada um."))

        if (anteriores.isEmpty()) {
            l.cheio(vazio("Tanques anteriores", if (salvos.any { it.dados.encheu }) "Este tanque entra aqui quando você encher o próximo." else "Registre um tanque cheio para começar a medir."))
            l.cheio(botao("Registrar abastecimento", true) { abrir { TelaAbastecer(tela, null) } })
        } else l.cheio(coluna(8) {
            cheio(texto("Tanques anteriores", 18f, forte = true).apply { isAccessibilityHeading = true })
            cheio(lista(anteriores) { t ->
                val x = t.viagem.trip
                item(t.nome, "${periodo(t, true)} · ${Formato.curto(x.km)} km", x.mediaKmL, if (x.custo > 0) "${Formato.reais(x.custoPorKm)} por km" else null, Tema.suave, false) { abrir { TelaTanque(tela, t.viagem.fimMs) } }
            })
        })
    }

    private fun periodo(t: TanqueUsado, curto: Boolean) = Historico.periodo(t.viagem.trip.inicioMs.takeIf { it > 0 }?.let(::data), data(t.viagem.fimMs), hoje, curto)

    private fun emUso(t: TanqueUsado, salvos: List<AbastecimentoSalvo>) = tela.run {
        val sub = texto("", 16f, Tema.CLARO); val kmL = texto("", 26f, forte = true)
        val nivel = ProporcaoView(this, Tema.verde, Tema.fundo).apply { background = forma(context, Tema.fundo, 5); clipToOutline = true }
        val resta = texto("", 18f, Tema.verde, true); val litros = texto("", 16f, Tema.CLARO)
        aoVivo = {
            val p = Central.painel; val cap = Central.carro.tanqueL; val tem = p.litrosTanque
            sub.text = resumo(p.b.inicioMs.takeIf { it > 0 }?.let { "Desde ${diaMes(it)}" }, p.b); kmL.text = comUnidade(Formato.n(p.b.mediaKmL), "km/L", Tema.CLARO)
            nivel.visibility = if (tem != null && cap != null) View.VISIBLE else View.GONE
            if (tem != null && cap != null) { nivel.fracao = tem / cap; litros.text = "${Formato.n(tem, 0)} de ${Formato.n(cap, 0)} L" } else litros.text = ""
            resta.text = Formato.autonomia(p)?.let { "Dá para mais uns $it km" }
                ?: if (cap == null) "Informe a capacidade do tanque em Ajustes para ver a autonomia." else if (tem == null) "Registre um tanque cheio para ver a autonomia." else "A autonomia aparece depois de alguns km."
        }
        coluna {
            background = forma(context, Tema.SELECAO, 16, Tema.azul); setPadding(dp(2), dp(2), dp(2), dp(2))
            cheio(coluna(14) {
                background = tocavel(null); setPadding(dp(14), dp(14), dp(14), dp(14)); isClickable = true; isFocusable = true
                setOnClickListener { abrir { TelaTanque(tela, null) } }
                cheio(linha(12) { peso(coluna(4) { addView(texto("Tanque em uso", 18f, forte = true)); addView(sub) }); addView(kmL) })
                cheio(coluna(8) { cheio(nivel, dp(18)); cheio(linha(12) { peso(resta); addView(litros) }) })
            })
            t.abastecimentos.firstOrNull()?.let { a ->
                val salvo = salvos.firstOrNull { it.dados == a && it.antes != null }
                cheio(divisoria(0xFF2F5775.toInt(), 14))
                cheio(linha(12) {
                    setPadding(dp(14), 0, dp(14), 0); minimumHeight = dp(48)
                    peso(texto("Abasteceu ${litrosBomba(a)} a ${Formato.reais(a.precoL)}", 16f, Tema.CLARO))
                    if (salvo != null) addView(link("Corrigir") { abrir { TelaAbastecer(tela, salvo) } })
                })
            }
        }
    }

    private fun comparacao(c: List<CustoCombustivel>) = tela.run {
        val menor = c.first()
        val empate = c.last().por100Km < menor.por100Km * 1.01
        cartao(14) {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            cheio(coluna(2) {
                addView(texto(if (empate) "O custo está quase igual" else "${menor.combustivel.porExtenso.replaceFirstChar { it.uppercase() }} está compensando", 20f, forte = true).apply { isAccessibilityHeading = true })
                addView(texto("Custo para rodar 100 km nos seus tanques", 16f, Tema.suave))
            })
            c.chunked(2).forEach { par ->
                cheio(linha(10) {
                    par.forEach { x ->
                        val ganha = x == menor && !empate
                        peso(coluna(6) {
                            background = if (ganha) forma(context, 0xFF17382F.toInt(), 12, Tema.verde) else forma(context, Tema.LINHA, 12)
                            setPadding(dp(14), dp(14), dp(14), dp(14))
                            addView(texto(x.combustivel.porExtenso.replaceFirstChar { it.uppercase() }, 18f, forte = true)); addView(texto(Formato.reais(x.por100Km), 25f, forte = true))
                            addView(texto(if (ganha) "▲ Mais barato" else if (x == menor) "Mais barato" else "${Formato.reais(x.por100Km - menor.por100Km)} a mais", 16f, if (ganha) Tema.verde else Tema.suave, true))
                        })
                    }
                    if (par.size == 1) peso(View(context))
                })
            }
        }
    }

    // Peças da lista

    private fun <T> lista(itens: List<T>, f: (T) -> View) = tela.run {
        coluna {
            background = forma(context, Tema.CARTAO, 16)
            itens.forEachIndexed { i, x -> if (i > 0) cheio(divisoria(Tema.BOTAO, 0)); cheio(f(x)) }
        }
    }

    private fun item(titulo: String, sub: String, kmL: Double?, nota: String?, cor: Int, forte: Boolean, acao: () -> Unit) = tela.run {
        linha(12) {
            background = tocavel(null); setPadding(dp(16), dp(14), dp(16), dp(14)); isClickable = true; isFocusable = true; setOnClickListener { acao() }
            peso(coluna(4) { addView(texto(titulo, 18f, forte = true)); addView(texto(sub, 16f, Tema.suave)) })
            addView(coluna(4) { addView(texto("", 26f, forte = true).apply { text = comUnidade(Formato.n(kmL), "km/L") }); nota?.let { addView(texto(it, 16f, cor, forte)) }; alinhar(this, Gravity.END) })
        }
    }

    private fun vazio(titulo: String, sub: String) = tela.run {
        coluna(6) { background = forma(context, Tema.fundo, 16, Tema.BOTAO); setPadding(dp(16), dp(16), dp(16), dp(16)); addView(texto(titulo, 19f, forte = true)); addView(texto(sub, 17f, Tema.suave)) }
    }

    private fun seta(s: String, descricao: String, ativa: Boolean, acao: () -> Unit) = tela.botaoSeta(s, descricao, Tema.LINHA, acao).apply { isEnabled = ativa; alpha = if (ativa) 1f else 0.35f }
    /** Em uma coluna, cada texto ocupa a largura toda; quem alinha é o próprio texto. */
    private fun alinhar(v: View, lado: Int) { val g = v as ViewGroup; for (i in 0 until g.childCount) (g.getChildAt(i) as TextView).gravity = lado }
    private fun por(v: View, s: String) { ((v as ViewGroup).getChildAt(0) as TextView).text = s }
    private fun resumo(antes: String?, t: Trip) = listOfNotNull(antes, "${Formato.curto(t.km)} km", if (t.custo > 0) Formato.reais(t.custo) else null).joinToString(" · ")

    private companion object { /** Sobrevivem à remontagem da tela. Mês nulo é o atual. */ var secao = 0; var mesEscolhido: YearMonth? = null }
}
