package com.cardashboard.nucleo.trips

import com.cardashboard.nucleo.calculo.AvaliadorEtanol
import com.cardashboard.nucleo.calculo.CalculadoraConsumo
import com.cardashboard.nucleo.calculo.ConfiancaEtanol
import com.cardashboard.nucleo.calculo.JanelaInstantanea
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
)

data class ConferenciaEtanol(val carroAntes: Double, val estimadoAntes: Double, val kmRodado: Double)

data class ViagemEncerrada(val trip: Trip, val fimMs: Long)

data class Processado(val painel: Painel, val viagem: ViagemEncerrada?)

data class AbastecimentoProcessado(val tanqueEncerrado: Trip?, val calibracaoProposta: Double?, val litrosCalculados: Double, val litrosBomba: Double)

class MotorConsumo(var carro: Carro, var estado: EstadoCarro = EstadoCarro()) {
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
        acumular(l, vz.litrosHora)
        conferirEtanol()

        anterior = l
        vazaoAnterior = vz.litrosHora
        val kmL = if (vz.estado == EstadoMotor.ANDANDO) janela.kmL() else null
        painel = montar(vz.estado, kmL, vz.litrosHora, vz.formula)
        return Processado(painel, encerrada)
    }

    private fun acumular(l: Leitura, vazao: Double?) {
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
        estado = estado.copy(a = estado.a + d, b = estado.b + d, geral = estado.geral + d, rodado = estado.rodado + d, tanque = estado.tanque.consumir(litros))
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
            (carro.calibracao * bomba / antes.b.litros).takeIf { it in 0.6..1.6 }
        } else null
        val conferencia = antes.etanolLidoPct?.let { ConferenciaEtanol(it, antes.tanque.etanolFracao * 100, antes.rodado.km) }
        estado = antes.copy(
            tanque = antes.tanque.abastecer(a, carro.tanqueL),
            b = if (a.encheu) Trip(inicioMs = a.tMs) else antes.b,
            temReferencia = antes.temReferencia || a.encheu,
            parciaisL = if (a.encheu) 0.0 else bomba,
            conferenciaEtanol = conferencia,
        )
        atualizarPainel()
        return AbastecimentoProcessado(antes.b.takeIf { a.encheu }, proposta, antes.b.litros, bomba)
    }

    /** Desfaz o último abastecimento, mantendo o que foi rodado depois dele. [novo] o substitui. */
    fun corrigirAbastecimento(antes: EstadoCarro, novo: Abastecimento?): AbastecimentoProcessado? {
        val agora = estado
        val depois = rodadoDesde(antes)
        estado = antes
        val r = novo?.let { abastecer(it) }
        estado = estado.copy(
            a = agora.a, geral = agora.geral, rodado = agora.rodado, b = estado.b + depois,
            tanque = estado.tanque.consumir(depois.litros),
            ultimoMotorMs = agora.ultimoMotorMs, etanolLidoPct = agora.etanolLidoPct, confiancaEtanol = agora.confiancaEtanol,
        )
        atualizarPainel()
        return r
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
        estado = estado.copy(tanque = estado.tanque.copy(etanolFracao = pct.coerceIn(0.0, 100.0) / 100))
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
