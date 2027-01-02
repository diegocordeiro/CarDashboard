package com.cardashboard.app.painel

import com.cardashboard.app.R
import com.cardashboard.app.dados.Vista
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.OrigemMistura
import com.cardashboard.nucleo.contratos.Painel
import kotlin.math.roundToInt

val Vista.icone: Int get() = when (this) { Vista.VIAGEM -> R.drawable.ic_viagem; Vista.TANQUE -> R.drawable.ic_tanque; Vista.TOTAL -> R.drawable.ic_total; Vista.AR -> R.drawable.ic_ar }

/** O papel de cada número decide a cor, sempre a mesma em todas as telas do carro. */
enum class Papel { NORMAL, AGORA, CORTE, MEDIA, RESTA, AR }

/** Medidor de 0 a 1. [marca] é a média de consumo na mesma escala. */
data class Medidor(val nivel: Float, val papel: Papel, val marca: Float? = null)

/** Um bloco do app aberto na central. A [legenda] é escrita pelo Android Auto, embaixo da imagem. */
data class Bloco(val rotulo: String, val numero: String, val unidade: String, val legenda: String, val papel: Papel = Papel.NORMAL, val medidor: Medidor? = null)

/** O que cabe no widget: um número grande, um medidor e até três valores. */
data class Resumo(val numero: String, val unidade: String, val papel: Papel, val medidor: Medidor?, val valores: List<Triple<String, String, Papel>>)

/** Monta o texto de cada vista. Os desenhos ficam em [Desenho]. */
class Conteudo(private val p: Painel, private val capacidadeL: Double?, semDados: String) {
    private val d = Destaque(p, semDados)
    private val resta = Formato.autonomia(p)
    val semConsumo get() = d.numero == "–"
    private fun escala(v: Double, maximo: Double) = (v / maximo).coerceIn(0.0, 1.0).toFloat()

    /** Usa o número já arredondado, para o desenho só mudar quando o texto muda. */
    private fun agora(mediaKmL: Double?): Medidor {
        val v = if (p.estado == EstadoMotor.ANDANDO) p.kmL else if (d.porHora) p.litrosHora else null
        return Medidor(
            if (d.corte) 1f else escala((v ?: 0.0).let { (it * 10).roundToInt() / 10.0 }, d.maximo), if (d.corte) Papel.CORTE else Papel.AGORA,
            mediaKmL?.takeIf { d.mostraMedia }?.let { escala((it * 10).roundToInt() / 10.0, d.maximo) },
        )
    }
    private val tanque: Medidor? get() { val tem = p.litrosTanque ?: return null; val cap = capacidadeL ?: return null; return Medidor(escala(tem.roundToInt().toDouble(), cap), Papel.RESTA) }
    private val nivelL: String? get() { val tem = p.litrosTanque ?: return null; val cap = capacidadeL ?: return null; return "${Formato.n(tem, 0)} de ${Formato.n(cap, 0)} L" }
    /** O etanol no tanque. O til marca a estimativa pelos abastecimentos; sem ele, quem informou foi o carro (RF-15). */
    private val etanol get() = (if (p.origemMistura == OrigemMistura.CARRO) "" else "~") + "${Formato.n(p.etanolPct, 0)}% de etanol"
    private val ar get() = p.ar.agoraC?.let { Medidor(escala(it.roundToInt().toDouble(), AR_MAXIMO), Papel.AR) }
    /** O que falta para haver autonomia: a capacidade, um tanque cheio ou alguns km. */
    private val faltaTanque get() = if (capacidadeL == null) "falta a capacidade" else if (p.litrosTanque == null) "falta tanque cheio" else null
    private fun graus(v: Double?) = v?.roundToInt()?.toString() ?: "–"

    /** Mesma margem de 5% da avaliação das viagens (RF-19). */
    private fun comparado(media: Double?): String {
        val v = p.kmL?.takeIf { p.estado == EstadoMotor.ANDANDO } ?: return d.situacao ?: "consumo agora"
        if (media == null) return "consumo agora"
        return when { v >= media * 1.05 -> "acima da média"; v <= media * 0.95 -> "abaixo da média"; else -> "na média" }
    }

    fun blocos(v: Vista): List<Bloco> = when (v) {
        Vista.VIAGEM -> listOf(
            Bloco("agora", d.numero, d.unidade, comparado(p.a.mediaKmL), Papel.NORMAL, agora(p.a.mediaKmL)),
            Bloco("média", Formato.n(p.a.mediaKmL), "km/L", "da viagem", Papel.MEDIA),
            Bloco("rodou", Formato.curto(p.a.km), "km", "na viagem"),
            if (resta != null) Bloco("resta", resta, "km", "gastou ${Formato.curto(p.a.litros)} L", Papel.RESTA) else Bloco("gastou", Formato.curto(p.a.litros), "litros", "na viagem"),
        )
        Vista.TANQUE -> listOf(
            Bloco("resta", resta ?: "–", "km", faltaTanque ?: nivelL!!, Papel.RESTA, tanque),
            Bloco("média", Formato.n(p.b.mediaKmL), "km/L", etanol, Papel.MEDIA),
            Bloco("rodou", Formato.curto(p.b.km), "km", "neste tanque"),
            Bloco("gastou", Formato.curto(p.b.litros), "litros", "neste tanque"),
        )
        Vista.TOTAL -> listOf(
            Bloco("média", Formato.n(p.geral.mediaKmL), "km/L", "desde o início", Papel.MEDIA),
            Bloco("rodou", Formato.curto(p.geral.km), "km", "no total"),
            Bloco("gastou", Formato.curto(p.geral.litros), "litros", "no total"),
            Bloco("custo", if (p.geral.custo > 0) Formato.n(p.geral.custoPorKm, 2) else "–", "R$ por km", if (p.geral.custo > 0) "no total" else "sem preço"),
        )
        Vista.AR -> listOf(
            Bloco("agora", graus(p.ar.agoraC), "°C", "fora do carro", Papel.NORMAL, ar ?: Medidor(0f, Papel.AR)),
            Bloco("mínima", graus(p.ar.minC), "°C", "na viagem"),
            Bloco("máxima", graus(p.ar.maxC), "°C", "na viagem"),
            Bloco("média", graus(p.ar.mediaC), "°C", "na viagem"),
        )
    }

    fun resumo(v: Vista): Resumo = when (v) {
        Vista.VIAGEM -> Resumo(
            d.numero, if (d.numero == "–") d.situacao ?: "km/L agora" else d.unidade + (d.situacao?.let { ", ${it.lowercase()}" } ?: " agora"), Papel.NORMAL, agora(p.a.mediaKmL),
            listOf(Triple(Formato.n(p.a.mediaKmL), "média", Papel.MEDIA), Triple(Formato.curto(p.a.km), "km", Papel.NORMAL), if (resta != null) Triple(resta, "autonomia", Papel.RESTA) else Triple(Formato.curto(p.a.litros), "litros", Papel.NORMAL)),
        )
        Vista.TANQUE -> Resumo(
            resta ?: "–", if (resta != null) "km restantes" else when (faltaTanque) { null -> "autonomia após alguns km"; "falta a capacidade" -> "Informe a capacidade em Ajustes"; else -> "Registre um tanque cheio" }, Papel.RESTA, tanque ?: Medidor(0f, Papel.RESTA),
            listOfNotNull(Triple(Formato.n(p.b.mediaKmL), "média", Papel.MEDIA), Triple(Formato.curto(p.b.km), "km", Papel.NORMAL),
                if (nivelL != null) Triple("${Formato.n(p.litrosTanque, 0)} L", "de ${Formato.n(capacidadeL, 0)} L", Papel.NORMAL) else Triple(Formato.curto(p.b.litros), "litros", Papel.NORMAL)),
        )
        Vista.TOTAL -> Resumo(
            Formato.n(p.geral.mediaKmL), "km/L no total", Papel.MEDIA, Medidor(escala(p.geral.mediaKmL ?: 0.0, 20.0), Papel.MEDIA),
            listOf(Triple(Formato.curto(p.geral.km), "km", Papel.NORMAL), Triple(Formato.curto(p.geral.litros), "litros", Papel.NORMAL)),
        )
        Vista.AR -> Resumo(
            graus(p.ar.agoraC) + if (p.ar.agoraC == null) "" else "°", "temperatura externa", Papel.NORMAL, ar ?: Medidor(0f, Papel.AR),
            listOf(Triple(graus(p.ar.minC) + "°", "mínima", Papel.NORMAL), Triple(graus(p.ar.maxC) + "°", "máxima", Papel.NORMAL)).map { if (it.first == "–°") it.copy(first = "–") else it },
        )
    }

    /** Medidor da imagem do cartão, a mesma régua do consumo em todos os trips. */
    fun medidorCartao(v: Vista): Medidor = if (v == Vista.AR) ar ?: Medidor(0f, Papel.AR) else agora(v.trip?.let(p::trip)?.mediaKmL)

    /** Título e texto do cartão. O mais importante vem primeiro, porque a central corta textos longos. */
    fun titulo(v: Vista): String = when {
        v == Vista.AR -> p.ar.agoraC?.let { "${graus(it)} °C lá fora" } ?: "Externa sem leitura"
        semConsumo -> d.situacao ?: "Sem dados do carro"
        else -> "${d.numero} ${d.unidade}"
    }
    fun texto(v: Vista): String {
        val t = v.trip?.let(p::trip)
        return when {
            t == null -> if (p.ar.maxC == null) "temperatura externa" else "máx. ${graus(p.ar.maxC)} °C na viagem"
            v == Vista.TANQUE && resta != null -> "resta $resta km · média ${Formato.n(t.mediaKmL)}"
            else -> "média ${Formato.n(t.mediaKmL)} · ${Formato.curto(t.km)} km"
        }
    }

    companion object { /** Fim da escala da temperatura, em °C. */ const val AR_MAXIMO = 50.0 }
}
