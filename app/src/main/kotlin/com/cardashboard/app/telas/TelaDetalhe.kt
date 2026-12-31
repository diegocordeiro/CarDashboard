package com.cardashboard.app.telas

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.cardashboard.app.Central
import com.cardashboard.app.painel.Formato
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Combustivel
import com.cardashboard.nucleo.contratos.Trip
import com.cardashboard.nucleo.trips.Amostra
import com.cardashboard.nucleo.trips.Avaliacao
import com.cardashboard.nucleo.trips.Comparacao
import com.cardashboard.nucleo.trips.Historico
import com.cardashboard.nucleo.trips.ViagemSalva
import com.cardashboard.nucleo.trips.porExtenso
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val HORA = DateTimeFormatter.ofPattern("H:mm")
private val DIA_MES = DateTimeFormatter.ofPattern("d/MM")
private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
fun hora(ms: Long): String = local(ms).format(HORA)
fun diaMes(ms: Long): String = local(ms).format(DIA_MES)

val Avaliacao.cor get() = when (this) { Avaliacao.ECONOMICA -> Tema.verde; Avaliacao.NA_MEDIA -> Tema.suave; Avaliacao.GASTOU_MAIS -> Tema.CORAL }
val Avaliacao.sinal get() = when (this) { Avaliacao.ECONOMICA -> "▲ "; Avaliacao.NA_MEDIA -> ""; Avaliacao.GASTOU_MAIS -> "▼ " }

/** "46,37 L" ou "47,5 L": as casas da bomba, sem zero sobrando. */
fun litrosBomba(a: Abastecimento) = Formato.n(a.litros, 2).removeSuffix("0") + " L"

/** Uma viagem (RF-19). */
class TelaViagem(t: MainActivity, private val v: ViagemSalva, private val c: Comparacao?) : Tela(t) {
    private val ini = v.trip.inicioMs
    private val carro = Central.carro.id

    override fun montar(): View = tela.run {
        coluna(18) {
            cheio(topo(Historico.nomeDoDia(local(v.comecoMs).toLocalDate(), null), if (ini > 0) "${hora(ini)} às ${hora(v.fimMs)} · ${duracao(v.fimMs - ini)}" else "Até ${hora(v.fimMs)}"))
            val frase = c?.let { if (it.avaliacao == Avaliacao.NA_MEDIA) "Na média do tanque, que é ${Formato.n(it.mediaTanqueKmL)}" else "${it.avaliacao.texto}: ${distancia(it)} da média do tanque, que é ${Formato.n(it.mediaTanqueKmL)}" }
            cheio(destaque(v.trip, c, frase)); cheio(quadros(v.trip))
            if (ini > 0) grafico(Central.banco.amostras(carro, ini, v.fimMs))?.let { cheio(it) }
        }
    }

    private fun grafico(amostras: List<Amostra>): View? = tela.run {
        val dur = (v.fimMs - ini).toDouble()
        val f = Historico.faixas(amostras, ini, v.fimMs)
        if (f != null) {
            val passo = f.minutos * 60_000 / dur
            val barras = f.kmL.mapIndexed { i, x -> Barra(i * passo, ((i + 1) * passo).coerceAtMost(1.0), x) }
            val rotulos = listOfNotNull(0.0 to hora(ini), if (dur >= 180_000) 0.5 to hora(ini + (dur / 2).toLong()) else null, 1.0 to hora(v.fimMs))
            val cada = if (f.minutos == 1) "minuto" else "${f.minutos} minutos"
            return cartaoGrafico("Consumo ao longo da viagem", "km/L a cada $cada. Mais alto é melhor.", "média da viagem", BarrasView(this, barras, v.trip.mediaKmL, rotulos, "Consumo a cada $cada"))
        }
        // Viagens gravadas antes da versão 2 do banco só têm o km/L de cada leitura: continuam em linha.
        val pontos = amostras.filter { it.kmL > 0 }.map { it.tMs to it.kmL }
        if (pontos.size < 2) return null
        cartao(12) {
            cheio(coluna(2) { addView(texto("Consumo ao longo da viagem", 19f, forte = true)); addView(texto("km/L. A linha tracejada é a média da viagem.", 16f, Tema.suave)) })
            cheio(GraficoView(context, pontos, v.trip.mediaKmL), dp(170))
            cheio(linha { peso(texto(hora(pontos.first().first), 14f, Tema.suave).apply { setPadding(dp(30), 0, 0, 0) }); addView(texto(hora(pontos.last().first), 14f, Tema.suave)) })
        }
    }
}

/** Um tanque e seus abastecimentos (RF-14 e RF-19). Sem [fimMs], é o tanque em uso. */
class TelaTanque(t: MainActivity, private val fimMs: Long?) : Tela(t) {
    override fun montar(): View = tela.run {
        val id = Central.carro.id; val zona = ZoneId.systemDefault(); val hoje = LocalDate.now(zona); val agora = System.currentTimeMillis(); val cap = Central.carro.tanqueL
        val salvos = Central.banco.abastecimentos(id)
        val todos = Historico.tanques(Central.banco.viagens(id, "B"), Central.painel.b, salvos.map { it.dados }, agora)
        val t = todos.firstOrNull { !it.emUso && it.viagem.fimMs == fimMs } ?: todos.first()
        val trip = t.viagem.trip; val ini = trip.inicioMs; val fim = t.viagem.fimMs
        coluna(18) {
            val inicio = ini.takeIf { it > 0 }?.let { local(it).toLocalDate() }
            cheio(topo(
                if (t.abastecimentos.isEmpty()) "Tanque" else "Tanque de ${t.nome.lowercase()}",
                (if (t.emUso) inicio?.let { "Em uso desde ${diaMes(ini)}" } ?: "Em uso" else Historico.periodo(inicio, local(fim).toLocalDate(), hoje, false)) + (if (ini > 0) " · ${duracao(fim - ini)}" else ""),
            ))
            val c = Historico.compararTanque(t, todos, cap)
            cheio(destaque(trip, c, c?.let { (if (it.avaliacao == Avaliacao.NA_MEDIA) "Na" else "${distancia(it)} da") + " média dos seus tanques de ${t.nome.lowercase()}, que é ${Formato.n(it.mediaTanqueKmL)}" }))
            cheio(quadros(trip))
            val a = Central.painel.a
            val aberta = Central.ultimoMotorMs?.takeIf { t.emUso && a.km >= 0.1 && a.inicioMs >= ini }?.let { ViagemSalva(0, it, a) }
            Historico.porData(Central.banco.viagensEntre(id, ini, fim) + listOfNotNull(aberta), ini, fim, zona)?.let { d ->
                val n = d.kmL.size; val diario = d.dias == 1; val pulo = (n + 5) / 6
                val rotulos = (0 until n step pulo).map { i -> val x = d.primeiro.plusDays(i.toLong() * d.dias); (i + 0.5) / n to if (diario) "${x.dayOfMonth}" else x.format(DIA_MES) }
                cheio(cartaoGrafico(
                    if (diario) "Consumo por dia" else "Consumo por semana", if (diario) "km/L. Espaço vazio é dia sem viagem." else "km/L. A data é o começo da semana.", "média do tanque",
                    BarrasView(context, d.kmL.mapIndexed { i, x -> Barra(i / n.toDouble(), (i + 1) / n.toDouble(), x) }, trip.mediaKmL, rotulos, if (diario) "Consumo por dia" else "Consumo por semana"),
                ))
            }
            t.abastecimentos.forEach { x -> cheio(posto(x) { salvos.firstOrNull { it.dados == x && it.antes != null } }) }
        }
    }

    private fun posto(a: Abastecimento, corrigivel: () -> com.cardashboard.app.dados.AbastecimentoSalvo?) = tela.run {
        cartao(4) {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            cheio(linha(12) {
                peso(texto("${if (a.encheu) "Abastecimento" else "Abastecimento parcial"} em ${diaMes(a.tMs)}", 18f, forte = true)); addView(texto(Formato.reais(a.litros * a.precoL), 20f, forte = true))
            })
            cheio(texto("${litrosBomba(a)} de ${a.combustivel.porExtenso} a ${Formato.reais(a.precoL)} por litro", 16f, Tema.suave))
            // O percentual gravado no dia, que nunca é recalculado (RF-20).
            if (a.combustivel != Combustivel.ETANOL) cheio(texto("Etanol na gasolina: ${Formato.n(a.etanolPct, 0)}%", 16f, Tema.suave))
            corrigivel()?.let { s -> addView(link("Corrigir ou excluir") { abrir { TelaAbastecer(tela, s) } }) }
        }
    }
}

// Peças dos dois detalhes

private fun distancia(c: Comparacao) = "${kotlin.math.abs(c.diferencaPct)}% ${if (c.diferencaPct > 0) "acima" else "abaixo"}"

private fun duracao(ms: Long): String {
    val m = ms / 60_000
    return when { m < 60 -> "$m min"; m < 24 * 60 -> "${m / 60} h ${m % 60} min"; m < 48 * 60 -> "1 dia"; else -> "${m / 1440} dias" }
}

private fun MainActivity.topo(titulo: String, sub: String) = linha(12) {
    addView(botaoSeta("‹", "Voltar", Tema.CARTAO) { voltar() })
    peso(coluna(2) { addView(texto(titulo, 22f, forte = true).apply { isAccessibilityHeading = true }); addView(texto(sub, 17f, Tema.suave)) })
}

private fun Context.destaque(t: Trip, c: Comparacao?, frase: String?) = coluna(10) {
    addView(texto("", 76f, forte = true).apply { text = comUnidade(Formato.n(t.mediaKmL), "km/L", tam = 0.32f) })
    if (c != null && frase != null) cheio(texto(c.avaliacao.sinal + frase, 19f, if (c.avaliacao == Avaliacao.NA_MEDIA) Tema.texto else c.avaliacao.cor, true))
}

private fun Context.quadros(t: Trip) = coluna(10) {
    fun quadro(l: LinearLayout, rotulo: String, valor: String, unidade: String = "") = l.peso(coluna(4) {
        background = forma(context, Tema.CARTAO); setPadding(dp(16), dp(14), dp(16), dp(14))
        addView(texto(rotulo, 16f, Tema.suave)); addView(texto("", 26f, forte = true).apply { text = comUnidade(valor, unidade) })
    })
    cheio(linha(10) { quadro(this, "Distância", Formato.curto(t.km), "km"); quadro(this, "Combustível", Formato.curto(t.litros), "litros") })
    cheio(linha(10) { quadro(this, "Custo", if (t.custo > 0) Formato.reais(t.custo) else "–"); quadro(this, "Custo por km", if (t.custo > 0) Formato.reais(t.custoPorKm) else "–") })
}

private fun Context.cartaoGrafico(titulo: String, sub: String, media: String, v: View) = cartao(12) {
    setPadding(dp(16), dp(16), dp(16), dp(16))
    fun amostra(l: LinearLayout, cor: Int, altura: Int, s: String) = l.addView(linha(8) { addView(View(context).apply { background = forma(context, cor, 3) }, LinearLayout.LayoutParams(dp(16), dp(altura))); addView(texto(s, 16f, Tema.CLARO)) })
    cheio(coluna(2) { addView(texto(titulo, 19f, forte = true).apply { isAccessibilityHeading = true }); addView(texto(sub, 16f, Tema.suave)) })
    cheio(v, dp(200))
    cheio(coluna(8) { addView(linha(16) { gravity = Gravity.CENTER_VERTICAL; amostra(this, Tema.azul, 16, "acima da média"); amostra(this, Tema.ABAIXO, 16, "abaixo") }); amostra(this, Tema.laranja, 4, media) })
}
