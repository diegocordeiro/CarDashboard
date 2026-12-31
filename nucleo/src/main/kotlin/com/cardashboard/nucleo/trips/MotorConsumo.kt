package com.cardashboard.nucleo.trips

import com.cardashboard.nucleo.calculo.AvaliadorEtanol
import com.cardashboard.nucleo.calculo.CalculadoraConsumo
import com.cardashboard.nucleo.calculo.ConfiancaEtanol
import com.cardashboard.nucleo.calculo.JanelaInstantanea
import com.cardashboard.nucleo.calculo.Mistura
import com.cardashboard.nucleo.calculo.Tanque
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.Carro
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.Formula
import com.cardashboard.nucleo.contratos.Leitura
import com.cardashboard.nucleo.contratos.OrigemMistura
import com.cardashboard.nucleo.contratos.Painel
import com.cardashboard.nucleo.contratos.TipoTrip
import com.cardashboard.nucleo.contratos.Trip
import kotlin.math.abs

/** Tudo que precisa sobreviver ao fechamento do app, por carro. */
data class EstadoCarro(
    val a: Trip = Trip(),
    val b: Trip = Trip(),
    val geral: Trip = Trip(),
    val tanque: Tanque = Tanque(),
    val ultimoMotorMs: Long? = null,
    /** Verdadeiro depois do primeiro tanque cheio: a partir daí o trip B mede um tanque inteiro. */
    val temReferencia: Boolean = false,
    val parciaisL: Double = 0.0,
    val confiancaEtanol: ConfiancaEtanol = ConfiancaEtanol.A_CONFIRMAR,
    val etanolLidoPct: Double? = null,
    val conferenciaEtanol: ConferenciaEtanol? = null,
    /** Tudo que o app já mediu. Ao contrário do geral, nenhum botão zera. */
    val rodado: Trip = geral,
    /** Nulo só em estados gravados por versões antigas. */
    val medido: Medido? = null,
    /** Valor de [Medido.brutoL] no último tanque cheio. */
    val referenciaBrutoL: Double? = null,
<<<<<<< HEAD
)

/** Contadores que nunca zeram e permitem refazer a conta quando uma informação do motorista muda. */
data class Medido(
    /** Litros antes da calibração. */
    val brutoL: Double = 0.0,
    /** Ar que virou combustível: litros × [Mistura.arPorLitro] da mistura usada na hora. */
    val ar: Double = 0.0,
    /** Litros que não dependem da mistura estimada: vazão direta ou etanol lido do carro. */
    val diretoL: Double = 0.0,
=======
    /** O motorista ajustou a mistura do tanque depois do último abastecimento. */
    val etanolManual: Boolean = false,
>>>>>>> trips/correcoes
)

/** Contadores que nunca zeram e permitem refazer a conta quando uma informação do motorista muda. */
data class Medido(
    /** Litros já calibrados, para conferir se os contadores acompanharam tudo o que rodou. */
    val litros: Double = 0.0,
    /** Litros antes da calibração. */
    val brutoL: Double = 0.0,
    /** Ar que virou combustível: litros × [Mistura.arPorLitro] da mistura usada na hora. */
    val ar: Double = 0.0,
    /** Litros que não dependem dos abastecimentos: vazão direta, etanol lido do carro ou ajustado pelo motorista. */
    val diretoL: Double = 0.0,
) {
    operator fun plus(o: Medido) = Medido(litros + o.litros, brutoL + o.brutoL, ar + o.ar, diretoL + o.diretoL)
    fun menos(o: Medido?) = o?.let { Medido(litros - it.litros, brutoL - it.brutoL, ar - it.ar, diretoL - it.diretoL) }

    /** Quanto [antigos] litros mudam com outra mistura. */
    fun fator(antigos: Double, etanolFracao: Double): Double =
        if (antigos <= 0) 1.0 else ((diretoL + ar / Mistura.arPorLitro(etanolFracao)) / antigos).takeIf { abs(it - 1) > 1e-6 } ?: 1.0
}

data class ConferenciaEtanol(val carroAntes: Double, val estimadoAntes: Double, val kmRodado: Double)

data class ViagemEncerrada(val trip: Trip, val fimMs: Long)

data class Processado(val painel: Painel, val viagem: ViagemEncerrada?)

data class AbastecimentoProcessado(val tanqueEncerrado: Trip?, val calibracaoProposta: Double?, val litrosCalculados: Double, val litrosBomba: Double)

/** [viagens] são as já gravadas que mudaram. [fatorLitros] corrige as leituras gravadas depois do abastecimento. */
data class Correcao(val processado: AbastecimentoProcessado?, val viagens: List<ViagemSalva>, val fatorLitros: Double)

class MotorConsumo(var carro: Carro, var estado: EstadoCarro = EstadoCarro()) {
    init { if (estado.medido == null) estado = estado.copy(medido = Medido()) }

    private val janela = JanelaInstantanea()
    private var anterior: Leitura? = null
    private var vazaoAnterior: Double? = null
    var painel: Painel = montar(EstadoMotor.SEM_DADOS, null, null)
        private set

    private val usaCarro get() = estado.confiancaEtanol == ConfiancaEtanol.CONFIAVEL && estado.etanolLidoPct != null
    private val etanolFracao get() = if (usaCarro) estado.etanolLidoPct!! / 100 else estado.tanque.etanolFracao

    fun processar(l: Leitura): Processado {
        l.etanolPct?.let { estado = estado.copy(etanolLidoPct = it) }
        val vz = CalculadoraConsumo.vazao(l, etanolFracao, carro.cilindradaL, carro.calibracao)
        val ligado = vz.estado != EstadoMotor.DESLIGADO && vz.estado != EstadoMotor.SEM_DADOS
        var encerrada: ViagemEncerrada? = null

        if (ligado) {
            val ultimo = estado.ultimoMotorMs
            if (ultimo != null && l.tMs - ultimo > PAUSA_VIAGEM_MS) encerrada = encerrarViagem(ultimo)
            if (estado.a.inicioMs == 0L) estado = estado.copy(a = estado.a.copy(inicioMs = l.tMs))
            estado = estado.copy(ultimoMotorMs = l.tMs)
        }
<<<<<<< HEAD
        acumular(l, vz.litrosHora, vz.formula == Formula.VAZAO || usaCarro)
=======
        acumular(l, vz.litrosHora, vz.formula == Formula.VAZAO || usaCarro || estado.etanolManual)
>>>>>>> trips/correcoes
        conferirEtanol()

        anterior = l
        vazaoAnterior = vz.litrosHora
        val kmL = if (vz.estado == EstadoMotor.ANDANDO) janela.kmL() else null
        painel = montar(vz.estado, kmL, vz.litrosHora, vz.formula)
        return Processado(painel, encerrada)
    }

    private fun acumular(l: Leitura, vazao: Double?, direto: Boolean) {
        val p = anterior ?: return
        val dt = l.tMs - p.tMs
        if (dt !in 1..FALHA_MS) { janela.limpar(); return } // não inventa dados em falhas
        val horas = dt / 3_600_000.0
        val v1 = l.velocidadeKmH
        val v0 = p.velocidadeKmH
        val vz0 = vazaoAnterior
        // Km e litros entram juntos, senão a média ficaria distorcida.
        if (v0 == null || v1 == null || vz0 == null || vazao == null) return
        val km = (v0 + v1) / 2 * horas * carro.fatorDistancia
        val litros = (vz0 + vazao) / 2 * horas
        janela.somar(l.tMs, km, litros)
        val d = Trip(km, litros, litros * estado.tanque.precoL)
        val m = estado.medido ?: Medido()
        estado = estado.copy(
            a = estado.a + d, b = estado.b + d, geral = estado.geral + d, rodado = estado.rodado + d, tanque = estado.tanque.consumir(litros),
            medido = Medido(
<<<<<<< HEAD
=======
                m.litros + litros,
>>>>>>> trips/correcoes
                m.brutoL + litros / carro.calibracao,
                m.ar + if (direto) 0.0 else litros * Mistura.arPorLitro(estado.tanque.etanolFracao),
                m.diretoL + if (direto) litros else 0.0,
            ),
        )
    }

    private fun encerrarViagem(fimMs: Long): ViagemEncerrada? {
        val t = estado.a
        estado = estado.copy(a = Trip())
        return if (t.km >= KM_MINIMO) ViagemEncerrada(t, fimMs) else null
    }

    /** Aplica um abastecimento. A calibração é só uma proposta; quem aceita é o motorista. */
    fun abastecer(a: Abastecimento): AbastecimentoProcessado {
        require(a.litros > 0 && a.precoL >= 0 && a.etanolPct in 0.0..100.0)
        val antes = estado
        val bomba = antes.parciaisL + a.litros
        val proposta = if (a.encheu && antes.temReferencia && antes.b.litros >= 5) {
            // Compara com os litros sem calibração, para não calibrar o que já estava calibrado.
            val medido = antes.referenciaBrutoL?.let { (antes.medido?.brutoL ?: 0.0) - it } ?: (antes.b.litros / carro.calibracao)
            (bomba / medido).takeIf { it in 0.6..1.6 }
        } else null
        val conferencia = antes.etanolLidoPct?.let { ConferenciaEtanol(it, antes.tanque.etanolFracao * 100, antes.rodado.km) }
        estado = antes.copy(
            tanque = antes.tanque.abastecer(a, carro.tanqueL),
            b = if (a.encheu) Trip(inicioMs = a.tMs) else antes.b,
            temReferencia = antes.temReferencia || a.encheu,
            parciaisL = if (a.encheu) 0.0 else bomba,
            conferenciaEtanol = conferencia,
            referenciaBrutoL = if (a.encheu) antes.medido?.brutoL else antes.referenciaBrutoL,
<<<<<<< HEAD
=======
            etanolManual = false,
>>>>>>> trips/correcoes
        )
        atualizarPainel()
        return AbastecimentoProcessado(antes.b.takeIf { a.encheu }, proposta, antes.b.litros, bomba)
    }

    /**
     * Desfaz o último abastecimento, registrado em [tMs]. [novo] o substitui.
<<<<<<< HEAD
     * O que rodou depois dele continua valendo, com os litros e o custo refeitos para o combustível e o preço certos.
=======
     * O que rodou depois dele é refeito para o combustível e o preço certos, como se o registro sempre tivesse sido esse.
>>>>>>> trips/correcoes
     */
    fun corrigirAbastecimento(antes: EstadoCarro, novo: Abastecimento?, tMs: Long, gravadas: List<ViagemSalva> = emptyList()): Correcao {
        val agora = estado
        val depois = rodadoDesde(antes)
        val medidas = agora.medido?.menos(antes.medido)?.takeIf { abs(it.litros - depois.litros) < 1e-6 * maxOf(1.0, depois.litros) }
        estado = antes
<<<<<<< HEAD
        var r = novo?.let { abastecer(it) }
        val f = fatorLitros(antes.medido, agora.medido, depois.litros, estado.tanque.etanolFracao)
        val certo = estado.tanque.precoL
        val errado = agora.tanque.precoL
        /** [parteL] são os litros do trip gastos depois do abastecimento. */
        fun refazer(t: Trip, parteL: Double) =
            t.copy(litros = t.litros + parteL * (f - 1), custo = (t.custo + parteL * (f * certo - errado)).coerceAtLeast(0.0))
        // Um trip que começou depois está todo no trecho; um que começou antes contém o trecho todo.
        fun refazer(t: Trip) = refazer(t, minOf(t.litros, depois.litros))

        val semMedidas = antes.referenciaBrutoL == null
        if (semMedidas) r = r?.copy(calibracaoProposta = null)
        val brutoAntes = antes.medido?.brutoL ?: 0.0
        val medido = agora.medido ?: Medido()
        estado = estado.copy(
            a = refazer(agora.a), geral = refazer(agora.geral), rodado = refazer(agora.rodado),
            b = estado.b + Trip(depois.km, depois.litros * f, depois.litros * f * certo),
            tanque = estado.tanque.consumir(depois.litros * f),
            medido = medido.copy(brutoL = brutoAntes + (medido.brutoL - brutoAntes) * f),
            referenciaBrutoL = if (semMedidas) null else estado.referenciaBrutoL,
            ultimoMotorMs = agora.ultimoMotorMs, etanolLidoPct = agora.etanolLidoPct, confiancaEtanol = agora.confiancaEtanol,
        )
        atualizarPainel()
        if (f == 1.0 && abs(certo - errado) < 1e-9) return Correcao(r, emptyList(), f)

        // Das viagens gravadas, no máximo uma já estava em andamento no abastecimento. Só a parte final dela muda.
        val (inteiras, cortadas) = gravadas.filter { it.fimMs > tMs }.partition { it.comecoMs >= tMs }
        val resto = depois.litros - minOf(agora.a.litros, depois.litros) - inteiras.sumOf { it.trip.litros }
        return Correcao(
            r,
            inteiras.map { it.copy(trip = refazer(it.trip, it.trip.litros)) } +
                cortadas.map { it.copy(trip = refazer(it.trip, resto.coerceIn(0.0, it.trip.litros))) },
            f,
        )
    }

    /** Quanto os litros mudam com a mistura certa. Sem os contadores, de versões antigas, ficam como estão. */
    private fun fatorLitros(antes: Medido?, agora: Medido?, litros: Double, etanolFracao: Double): Double {
        if (antes == null || agora == null || litros <= 0) return 1.0
        val certos = agora.diretoL - antes.diretoL + (agora.ar - antes.ar) / Mistura.arPorLitro(etanolFracao)
        return (certos / litros).takeIf { abs(it - 1) > 1e-6 } ?: 1.0
=======
        // Sem saber quanto a bomba de antes mediu sem calibração, não propõe nada: a proposta poderia calibrar duas vezes.
        val r = novo?.let { abastecer(it) }?.let { if (antes.referenciaBrutoL == null) it.copy(calibracaoProposta = null) else it }
        val certo = estado
        val f = medidas?.fator(depois.litros, certo.tanque.etanolFracao) ?: 1.0
        val preco = certo.tanque.precoL
        val errado = agora.tanque.precoL
        /** [parteL] são os litros do trip gastos depois do abastecimento. */
        fun refazer(t: Trip, parteL: Double) = parteL.coerceIn(0.0, t.litros).let { p ->
            t.copy(litros = t.litros + p * (f - 1), custo = (t.custo + p * (f * preco - errado)).coerceAtLeast(0.0))
        }
        /** Uma viagem que já estava em andamento só muda na parte rodada depois do abastecimento. */
        fun refazerViagem(t: Trip) = refazer(t, if (t.inicioMs == antes.a.inicioMs) t.litros - antes.a.litros else t.litros)

        val zerouB = agora.b.inicioMs != antes.b.inicioMs && agora.b.inicioMs != tMs
        estado = certo.copy(
            a = refazerViagem(agora.a), geral = refazer(agora.geral, depois.litros), rodado = refazer(agora.rodado, depois.litros),
            b = if (zerouB) refazer(agora.b, agora.b.litros) else certo.b + Trip(depois.km, depois.litros * f, depois.litros * f * preco),
            temReferencia = certo.temReferencia && !zerouB,
            tanque = certo.tanque.consumir(depois.litros * f).let { if (agora.etanolManual) it.copy(etanolFracao = agora.tanque.etanolFracao) else it },
            etanolManual = agora.etanolManual || certo.etanolManual,
            medido = if (medidas == null) agora.medido else antes.medido!! + medidas.copy(litros = medidas.litros * f, brutoL = medidas.brutoL * f),
            referenciaBrutoL = certo.referenciaBrutoL.takeIf { medidas != null },
            // A confiança na leitura do carro volta ao que era: a conferência é refeita com a estimativa certa.
            ultimoMotorMs = agora.ultimoMotorMs, etanolLidoPct = agora.etanolLidoPct,
        )
        atualizarPainel()
        val mudou = f != 1.0 || abs(preco - errado) > 1e-9
        return Correcao(r, if (mudou) gravadas.filter { it.fimMs > tMs }.map { it.copy(trip = refazerViagem(it.trip)) } else emptyList(), f)
>>>>>>> trips/correcoes
    }

    /** O trip B só entra para estados gravados antes do contador [EstadoCarro.rodado], em que ele começa igual ao geral. */
    private fun rodadoDesde(antes: EstadoCarro): Trip {
        val total = estado.rodado - antes.rodado
        val peloB = if (estado.b.inicioMs != antes.b.inicioMs) estado.b else estado.b - antes.b
        return if (peloB.km > total.km) peloB else total
    }

    fun zerar(tipo: TipoTrip, tMs: Long): Trip {
        val era = painel.trip(tipo)
        val novo = Trip(inicioMs = if (tipo == TipoTrip.A) 0 else tMs)
        definir(tipo) { novo }
        // Sem o tanque inteiro medido, não dá para calibrar no próximo tanque cheio.
        if (tipo == TipoTrip.B) estado = estado.copy(temReferencia = false)
        atualizarPainel()
        return era
    }

    fun desfazerZerar(tipo: TipoTrip, era: Trip, tinhaReferencia: Boolean) {
        definir(tipo) { era + it }
        if (tipo == TipoTrip.B) estado = estado.copy(temReferencia = tinhaReferencia)
        atualizarPainel()
    }

    fun ajustarEtanol(pct: Double) {
        estado = estado.copy(tanque = estado.tanque.copy(etanolFracao = pct.coerceIn(0.0, 100.0) / 100), etanolManual = true)
        atualizarPainel()
    }

    fun atualizarPainel(semDados: Boolean = false) {
        painel = if (semDados) montar(EstadoMotor.SEM_DADOS, null, null)
        else montar(painel.estado, painel.kmL, painel.litrosHora, painel.formula)
    }

    private fun definir(tipo: TipoTrip, f: (Trip) -> Trip) {
        estado = when (tipo) {
            TipoTrip.A -> estado.copy(a = f(estado.a))
            TipoTrip.B -> estado.copy(b = f(estado.b))
            TipoTrip.GERAL -> estado.copy(geral = f(estado.geral))
        }
    }

    /** Depois de 10 km com o combustível novo, compara a leitura do carro com a estimativa. */
    private fun conferirEtanol() {
        val c = estado.conferenciaEtanol ?: return
        val lido = estado.etanolLidoPct ?: return
        if (estado.rodado.km - c.kmRodado < 10) return
        estado = estado.copy(
            confiancaEtanol = AvaliadorEtanol.avaliar(estado.confiancaEtanol, c.carroAntes, lido, c.estimadoAntes, estado.tanque.etanolFracao * 100),
            conferenciaEtanol = null,
        )
    }

    private fun montar(e: EstadoMotor, kmL: Double?, lh: Double?, formula: Formula = Formula.NENHUMA): Painel {
        val media = estado.b.takeIf { it.litros >= 1 }?.mediaKmL ?: estado.geral.takeIf { it.litros >= 1 }?.mediaKmL
        val lido = estado.etanolLidoPct?.takeIf { estado.confiancaEtanol != ConfiancaEtanol.DESCARTADO }
        val estimado = estado.tanque.etanolFracao * 100
        return Painel(
            estado = e, kmL = kmL, litrosHora = lh, formula = formula, a = estado.a, b = estado.b, geral = estado.geral,
            etanolPct = etanolFracao * 100, origemMistura = if (usaCarro) OrigemMistura.CARRO else OrigemMistura.ESTIMATIVA,
            etanolLidoPct = lido, misturaDivergente = lido != null && abs(lido - estimado) > 10,
            autonomiaKm = estado.tanque.litros?.let { l -> media?.times(l) }, litrosTanque = estado.tanque.litros,
        )
    }

    companion object {
        const val PAUSA_VIAGEM_MS = 30 * 60_000L
        const val FALHA_MS = 5_000L
        /** Abaixo disso é manobra, não viagem. */
        const val KM_MINIMO = 0.1
    }
}
