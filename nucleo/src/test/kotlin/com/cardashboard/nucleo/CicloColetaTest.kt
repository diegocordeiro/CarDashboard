package com.cardashboard.nucleo

import com.cardashboard.nucleo.contratos.*
import com.cardashboard.nucleo.obd.*
import com.cardashboard.nucleo.trips.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.Locale
import kotlin.math.exp

private const val MIN = 60_000L

/** Carro, leitor, central e celular simulados. O motor funciona 5 min, desliga e religa em [religa]. */
private class Mundo(
    val religa: Long?,
    val fora: LongRange? = null,
    val alternador: Double = 14.1,
    val atrasoEcu: Long = 0,
    val centralComMotor: Boolean = true,
    val centralSempre: Boolean = false,
    val ate: Long = (religa ?: 0) + 10 * MIN,
) : AmbienteColeta {
    var t = 0L
    val motor = MotorConsumo(Carro(1, "x", 58.0))
    val fases = mutableListOf<Fase>()
    val viagens = mutableListOf<ViagemEncerrada>()
    var voltou: Long? = null
    var consultasAoCarroDesligado = 0
    var tentativas = 0

    private fun ligado() = t < 5 * MIN || (religa != null && t >= religa)
    private fun ecu() = t < 5 * MIN || (religa != null && t >= religa + atrasoEcu)
    private fun volts() = if (ligado()) alternador else 12.3 + 0.5 * exp(-(t - 5 * MIN) / 120_000.0)
    private fun perto() = fora == null || t !in fora

    override val ativo get() = t < ate && voltou == null
    override fun agora() = t
    override fun relogio() = 1_000_000_000L + t
    override fun dormir(ms: Long) { t += ms }
    override fun desconectar() = Unit
    override fun centralLigada() = perto() && (centralSempre || (centralComMotor && ligado()))
    override fun desdeMotorMs() = motor.estado.ultimoMotorMs?.let { relogio() - it }
    override fun mudou(fase: Fase, erro: IOException?) { if (fases.lastOrNull() != fase) fases += fase }
    override fun leitura(l: Leitura): Boolean {
        val r = motor.processar(l)
        r.viagem?.let { viagens += it }
        val anda = r.painel.estado == EstadoMotor.ANDANDO
        if (anda && religa != null && t >= religa) voltou = t
        return r.painel.estado !in setOf(EstadoMotor.DESLIGADO, EstadoMotor.SEM_DADOS)
    }

    override fun conectar(): Canal {
        tentativas++
        if (!perto()) { t += 10_000; throw IOException("fora de alcance") }
        t += 1_500
        return object : Canal {
            override fun perguntar(comando: String): String {
                if (!perto()) { t += 5_000; throw IOException("sem resposta") }
                t += 125
                if (comando == "ATRV") return "%.1fV".format(Locale.ROOT, volts())
                if (comando.startsWith("AT")) return "OK"
                if (!ecu()) { t += 1_500; if (t > 7 * MIN) consultasAoCarroDesligado++; return "UNABLE TO CONNECT" }
                return when (comando) {
                    "0100" -> "4100183A8000"; "010C" -> "410C1C20"; "010D" -> "410D3C"; "010B" -> "410B32"
                    "010F" -> "410F50"; "0103" -> "41030200"; "0104" -> "410460"; else -> "NO DATA"
                }
            }
        }
    }
}

class CicloColetaTest {
    private fun pausa(min: Int) = (5 + min) * MIN

    /** Celular fica no carro, ou sai 90 s depois de desligar e volta 20 s antes de ligar. */
    private fun cenarios(min: Int, montar: (LongRange?) -> Mundo) =
        listOf(null, (5 * MIN + 90_000)..(pausa(min) - 20_000)).map(montar)

    private fun Mundo.exigirRetomada(nome: String, limiteS: Long = 30) {
        CicloColeta(this).executar()
        val v = voltou ?: throw AssertionError("$nome: nao voltou a ler. Fases: $fases")
        assertTrue("$nome: demorou ${(v - religa!!) / 1000} s", v - religa!! <= limiteS * 1000)
    }

    @Test fun `RF07 retoma a leitura em qualquer pausa ate 30 min, sem abrir o app`() {
        for (p in 2..29) cenarios(p) { Mundo(pausa(p), it) }.forEachIndexed { i, m ->
            m.exigirRetomada("pausa de $p min, cenario $i")
            assertTrue("a viagem deveria continuar", m.viagens.isEmpty())
        }
    }

    @Test fun `RF07 retoma sem Android Auto, so pelo leitor`() {
        for (p in listOf(3, 12, 29)) cenarios(p) { Mundo(pausa(p), it, centralComMotor = false) }
            .forEach { it.exigirRetomada("pausa de $p min sem central", 45) }
    }

    @Test fun `RF07 percebe o motor com alternador que carrega pouco`() {
        for (p in listOf(3, 8, 12, 20, 29)) for (central in listOf(true, false))
            Mundo(pausa(p), alternador = 12.7, centralComMotor = central).exigirRetomada("12,7 V, pausa de $p min, central $central", 45)
    }

    @Test fun `RF07 com a central ligada retoma mesmo sem a tensao mudar`() =
        Mundo(pausa(20), alternador = 12.3).exigirRetomada("tensao igual")

    @Test fun `RF01 espera o carro que demora a responder depois da partida`() {
        for (p in listOf(3, 12, 29)) cenarios(p) { Mundo(pausa(p), it, atrasoEcu = 20_000) }
            .forEach { it.exigirRetomada("central do motor lenta, pausa de $p min", 50) }
    }

    @Test fun `RF07 depois de 31 min retoma e abre outra viagem`() {
        val m = Mundo(pausa(31))
        m.exigirRetomada("pausa de 31 min")
        assertEquals(1, m.viagens.size)
    }

    @Test fun `RF07 com a central ligada espera alem dos 35 min`() =
        Mundo(pausa(50), centralSempre = true).exigirRetomada("motorista esperando no carro")

    @Test fun `RNF08 para sozinho depois que a viagem nao pode mais ser retomada`() {
        for (fora in listOf(null, (6 * MIN)..Long.MAX_VALUE)) {
            val m = Mundo(null, fora, ate = 300 * MIN)
            CicloColeta(m).executar()
            assertTrue("parou aos ${m.t / MIN} min", m.t / MIN in 39..43)
            assertTrue("${m.tentativas} tentativas", m.tentativas < 80)
        }
    }

    @Test fun `RNF07 com tudo desligado nao consulta o carro`() {
        val m = Mundo(null, ate = 300 * MIN)
        CicloColeta(m).executar()
        assertEquals(0, m.consultasAoCarroDesligado)
    }

    @Test fun `RF04 sem nenhum leitor desiste em pouco mais de 10 min`() {
        val m = Mundo(null, fora = 0L..Long.MAX_VALUE, ate = 300 * MIN)
        CicloColeta(m).executar()
        assertTrue("parou aos ${m.t / MIN} min", m.t / MIN in 10..11)
        assertEquals(listOf(Fase.PROCURANDO), m.fases)
    }
}
