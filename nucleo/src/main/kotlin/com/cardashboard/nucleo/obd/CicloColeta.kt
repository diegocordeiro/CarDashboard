package com.cardashboard.nucleo.obd

import com.cardashboard.nucleo.contratos.Leitura
import com.cardashboard.nucleo.trips.MotorConsumo
import java.io.IOException

enum class Fase { PROCURANDO, LENDO, ESPERA }

/** O que o ciclo precisa do celular. Nos testes, um carro simulado com relógio virtual. */
interface AmbienteColeta {
    /** Falso quando o serviço está sendo encerrado. */
    val ativo: Boolean

    /** Relógio que nunca volta, em milissegundos. */
    fun agora(): Long

    /** Data e hora das leituras. */
    fun relogio(): Long

    /** Pausa de até [ms]. Pode voltar antes se algo indicar que o motorista está no carro. */
    fun dormir(ms: Long)

    @Throws(IOException::class)
    fun conectar(): Canal
    fun desconectar()

    /** Verdadeiro com o Android Auto na tela do carro. */
    fun centralLigada(): Boolean

    /** Tempo desde a última leitura com motor ligado, mesmo que o app tenha reiniciado. Nulo se nunca houve. */
    fun desdeMotorMs(): Long?
    fun mudou(fase: Fase, erro: IOException? = null)

    /** Entrega uma leitura e devolve se o motor está ligado. */
    fun leitura(l: Leitura): Boolean

    /** Chance de executar o teste de sensores, que usa a mesma conexão. */
    fun entreLeituras(cliente: ClienteElm, leitor: String) = Unit
}

/**
 * Conecta, lê e espera o motor voltar. Continua ativo enquanto a viagem ainda pode ser retomada (RF-07),
 * para que nenhuma pausa dentro desse prazo dependa de abrir o app.
 */
class CicloColeta(private val amb: AmbienteColeta) {
    private val inicio = amb.agora()

    fun executar() {
        var erro: IOException? = null
        var semLeitor = amb.agora()
        while (amb.ativo) {
            amb.mudou(Fase.PROCURANDO, erro)
            try {
                val cliente = ClienteElm(amb.conectar())
                val leitor = cliente.iniciar()
                erro = null
                conversar(cliente, leitor)
                semLeitor = amb.agora()
            } catch (e: IOException) {
                if (erro == null) semLeitor = amb.agora()
                erro = e
            } finally {
                amb.desconectar()
            }
            if (!amb.ativo || podeParar()) return
            // Rápido logo depois de uma queda (RF-02) e com a central ligada; espaçado com o motorista longe (RNF-08).
            amb.dormir(if (amb.centralLigada() || amb.agora() - semLeitor < 2 * MINUTO) 5_000 else 30_000)
        }
    }

    /** Só para quando a viagem já não pode ser retomada e a central está desligada. */
    private fun podeParar(): Boolean {
        if (amb.centralLigada()) return false
        val motor = amb.desdeMotorMs()
        return amb.agora() - inicio > PROCURA_INICIAL_MS && (motor == null || motor > MotorConsumo.PAUSA_VIAGEM_MS + 5 * MINUTO)
    }

    private fun conversar(cliente: ClienteElm, leitor: String) {
        // O leitor pode responder com o carro desligado; nesse caso espera, sem insistir nem reconectar.
        var declarados = cliente.declarados()
        while (amb.ativo) {
            if (declarados.isNotEmpty()) {
                val coletor = Coletor(cliente, declarados, amb::relogio)
                if (Pid.ETANOL.codigo !in declarados) coletor.etanolFabricante = cliente.etanolFabricante()
                amb.mudou(Fase.LENDO)
                lerAteDesligar(cliente, coletor, leitor)
                if (!amb.ativo) return
            }
            amb.mudou(Fase.ESPERA)
            if (!esperarMotor(cliente)) return
            if (declarados.isEmpty()) declarados = cliente.declarados()
        }
    }

    private fun lerAteDesligar(cliente: ClienteElm, coletor: Coletor, leitor: String) {
        var semMotorDesde: Long? = null
        while (amb.ativo) {
            amb.entreLeituras(cliente, leitor)
            val ligado = amb.leitura(coletor.ler())
            val desde = if (ligado) null else semMotorDesde ?: amb.agora()
            semMotorDesde = desde
            if (desde != null && amb.agora() - desde > MINUTO) return
        }
    }

    /**
     * Com o motor desligado, pergunta só a tensão, que o leitor mede sem acordar o carro (RNF-07).
     * A tensão sozinha não basta: alguns alternadores carregam pouco. Por isso ela serve de indício, e quem
     * confirma é a rotação. Com a central ligada o carro já está acordado, e a rotação é consultada sempre.
     */
    private fun esperarMotor(cliente: ClienteElm): Boolean {
        var menor = cliente.tensao()
        if (menor != null && menor >= 13.0 && motorLigado(cliente)) return true
        while (amb.ativo && !podeParar()) {
            amb.dormir(if (amb.centralLigada()) 10_000 else 15_000)
            if (!amb.ativo) return false
            val v = cliente.tensao()
            val subiu = v != null && menor != null && v - menor >= 0.2
            if (v == null || subiu || amb.centralLigada()) {
                if (motorLigado(cliente)) return true
                if (subiu) menor = v // foi outra coisa; só pergunta de novo se subir mais
            }
            if (v != null && (menor == null || v < menor)) menor = v
        }
        return false
    }

    private fun motorLigado(cliente: ClienteElm) = (cliente.ler(Pid.RPM) ?: 0.0) >= 300

    private companion object {
        const val MINUTO = 60_000L
        const val PROCURA_INICIAL_MS = 10 * MINUTO
    }
}
