package com.cardashboard.nucleo.trips

import com.cardashboard.nucleo.calculo.AvaliadorEtanol
import com.cardashboard.nucleo.calculo.CalculadoraConsumo
import com.cardashboard.nucleo.calculo.ConfiancaEtanol
import com.cardashboard.nucleo.calculo.JanelaInstantanea
import com.cardashboard.nucleo.calculo.Mistura
import com.cardashboard.nucleo.calculo.Tanque
import com.cardashboard.nucleo.contratos.Abastecimento
import com.cardashboard.nucleo.contratos.ArExterno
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
    /** O motorista ajustou a mistura do tanque depois do último abastecimento. */
    val etanolManual: Boolean = false,
    /** Temperatura externa na viagem atual. */
    val ar: FaixaAr? = null,
)

/** A média é no tempo: [somaCs] é temperatura × segundos. */
data class FaixaAr(val minC: Double, val maxC: Double, val somaCs: Double = 0.0, val segundos: Double = 0.0) {
    fun mais(c: Double, s: Double) = FaixaAr(minOf(minC, c), maxOf(maxC, c), somaCs + c * s, segundos + s)
    val mediaC get() = if (segundos > 0) somaCs / segundos else null
}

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
    /** A última leitura com velocidade e vazão, de onde a conta continua. */
    private var completa: Leitura? = null
    private var vazaoCompleta = 0.0
    private var arAgoraC: Double? = null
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
            medirAr(l)
        }
        // Uma falha isolada não apaga a temperatura; o carro todo calado, sim.
        arAgoraC = l.externaC.takeIf { l.rpm != null || l.velocidadeKmH != null }
        acumular(l, vz.litrosHora, vz.formula == Formula.VAZAO || usaCarro || estado.etanolManual)
        conferirEtanol()

        anterior = l
        val kmL = if (vz.estado == EstadoMotor.ANDANDO) janela.kmL() else null
        painel = montar(vz.estado, kmL, vz.litrosHora, vz.formula)
        return Processado(painel, encerrada)
    }

    /** Só com o motor ligado: um carro parado ao sol não diz nada sobre a viagem. */
    private fun medirAr(l: Leitura) {
        val c = l.externaC ?: return
        val dt = l.tMs - (anterior?.tMs ?: l.tMs)
        estado = estado.copy(ar = (estado.ar ?: FaixaAr(c, c)).mais(c, if (dt in 1..FALHA_MS) dt / 1000.0 else 0.0))
    }

    private fun acumular(l: Leitura, vazao: Double?, direto: Boolean) {
        val v1 = l.velocidadeKmH
        // Km e litros entram juntos, senão a média ficaria distorcida. Com uma resposta perdida, espera a próxima leitura completa.
        if (v1 == null || vazao == null) return
        val p = completa
        val vz0 = vazaoCompleta
        completa = l
        vazaoCompleta = vazao
        val v0 = p?.velocidadeKmH ?: return
        val dt = l.tMs - p.tMs
        if (dt !in 1..FALHA_MS) { janela.limpar(); return } // não inventa dados em falhas
        val horas = dt / 3_600_000.0
        val km = (v0 + v1) / 2 * horas * carro.fatorDistancia
        val litros = (vz0 + vazao) / 2 * horas
        janela.somar(l.tMs, km, litros)
        val preco = estado.tanque.precoL
        val d = Trip(km, litros, litros * preco, kmSemPreco = if (preco > 0) 0.0 else km)
        val m = estado.medido ?: Medido()
        estado = estado.copy(
            a = estado.a + d, b = estado.b + d, geral = estado.geral + d, rodado = estado.rodado + d, tanque = estado.tanque.consumir(litros),
            medido = Medido(
                m.litros + litros,
                m.brutoL + litros / carro.calibracao,
                m.ar + if (direto) 0.0 else litros * Mistura.arPorLitro(estado.tanque.etanolFracao),
                m.diretoL + if (direto) litros else 0.0,
            ),
        )
    }

    private fun encerrarViagem(fimMs: Long): ViagemEncerrada? {
        val t = estado.a
        estado = estado.copy(a = Trip(), ar = null)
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
            etanolManual = false,
        )
        atualizarPainel()
        return AbastecimentoProcessado(antes.b.takeIf { a.encheu }, proposta, antes.b.litros, bomba)
    }

    /**
     * Desfaz o último abastecimento, registrado em [tMs]. [novo] o substitui.
     * O que rodou depois dele é refeito para o combustível e o preço certos, como se o registro sempre tivesse sido esse.
     */
    fun corrigirAbastecimento(antes: EstadoCarro, novo: Abastecimento?, tMs: Long, gravadas: List<ViagemSalva> = emptyList()): Correcao {
        val agora = estado
        val depois = rodadoDesde(antes)
        val medidas = agora.medido?.menos(antes.medido)?.takeIf { abs(it.litros - depois.litros) < 1e-6 * maxOf(1.0, depois.litros) }
        estado = antes
        // Sem saber quanto a bomba de antes mediu sem calibração, não propõe nada: a proposta poderia calibrar duas vezes.
        val r = novo?.let { abastecer(it) }?.let { if (antes.referenciaBrutoL == null) it.copy(calibracaoProposta = null) else it }
        val certo = estado
        val f = medidas?.fator(depois.litros, certo.tanque.etanolFracao) ?: 1.0
        val preco = certo.tanque.precoL
        val errado = agora.tanque.precoL
        /** [parte] é o que o trip rodou e gastou depois do abastecimento. */
        fun refazer(t: Trip, parte: Trip) = minOf(parte.litros, t.litros).let { p ->
            t.copy(
                litros = t.litros + p * (f - 1), custo = (t.custo + p * (f * preco - errado)).coerceAtLeast(0.0),
                // Excluir o primeiro abastecimento deixa o trecho sem preço de novo.
                kmSemPreco = if (preco > 0 || errado <= 0) t.kmSemPreco else t.kmSemPreco + minOf(parte.km, t.km),
            )
        }
        /** Uma viagem que já estava em andamento só muda na parte rodada depois do abastecimento. */
        fun refazerViagem(t: Trip) = refazer(t, if (t.inicioMs == antes.a.inicioMs) t - antes.a else t)

        val zerouB = agora.b.inicioMs != antes.b.inicioMs && agora.b.inicioMs != tMs
        estado = certo.copy(
            a = refazerViagem(agora.a), geral = refazer(agora.geral, depois), rodado = refazer(agora.rodado, depois),
            b = if (zerouB) refazer(agora.b, agora.b) else certo.b + Trip(depois.km, depois.litros * f, depois.litros * f * preco, kmSemPreco = if (preco > 0) 0.0 else depois.km),
            temReferencia = certo.temReferencia && !zerouB,
            tanque = certo.tanque.consumir(depois.litros * f).let { if (agora.etanolManual) it.copy(etanolFracao = agora.tanque.etanolFracao) else it },
            etanolManual = agora.etanolManual || certo.etanolManual,
            medido = if (medidas == null) agora.medido else antes.medido!! + medidas.copy(litros = medidas.litros * f, brutoL = medidas.brutoL * f),
            referenciaBrutoL = certo.referenciaBrutoL.takeIf { medidas != null },
            // A confiança na leitura do carro volta ao que era: a conferência é refeita com a estimativa certa.
            ultimoMotorMs = agora.ultimoMotorMs, etanolLidoPct = agora.etanolLidoPct, ar = agora.ar,
        )
        atualizarPainel()
        val mudou = f != 1.0 || abs(preco - errado) > 1e-9
        return Correcao(r, if (mudou) gravadas.filter { it.fimMs > tMs }.map { it.copy(trip = refazerViagem(it.trip)) } else emptyList(), f)
    }

    /** O trip B só entra para estados gravados antes do contador [EstadoCarro.rodado], em que ele começa igual ao geral. */
    private fun rodadoDesde(antes: EstadoCarro): Trip {
        val total = estado.rodado - antes.rodado
        val peloB = if (estado.b.inicioMs != antes.b.inicioMs) estado.b else estado.b - antes.b
        // A folga evita que o arredondamento escolha o B quando os dois rodaram o mesmo.
        return if (peloB.km > total.km + 1e-6) peloB else total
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
        if (semDados) arAgoraC = null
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
            ar = ArExterno(arAgoraC, estado.ar?.minC, estado.ar?.maxC, estado.ar?.mediaC),
        )
    }

    companion object {
        const val PAUSA_VIAGEM_MS = 30 * 60_000L
        const val FALHA_MS = 5_000L
        /** Abaixo disso é manobra, não viagem. */
        const val KM_MINIMO = 0.1
    }
}
