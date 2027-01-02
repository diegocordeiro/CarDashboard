package com.cardashboard.nucleo

import com.cardashboard.nucleo.calculo.*
import com.cardashboard.nucleo.contratos.*
import com.cardashboard.nucleo.obd.*
import com.cardashboard.nucleo.trips.*
import org.junit.Assert.*
import org.junit.Test

class ObdTest {
    @Test fun `RNF05 bloqueia apagar falhas e qualquer comando fora da lista`() {
        for (c in listOf("04", "14FFFFFF", "2E0052FF", "3101", "1101", "0100;04", "ATMA", "220100", "010", "", "08", "01 0C"))
            assertFalse(c, PoliticaComandos.permitido(c, true))
        val canal = CanalSimulado({ 0L })
        assertThrows(ComandoBloqueado::class.java) { ClienteElm(canal).enviar("04") }
        assertTrue(canal.comandos.isEmpty())
    }

    @Test fun `PB06 leitura do fabricante so com carro parado`() {
        assertFalse(PoliticaComandos.permitido("220052", false))
        assertTrue(PoliticaComandos.permitido("220052", true))
        var enviados = mutableListOf<String>()
        fun cliente(vel: String, etanol: String) = ClienteElm(object : Canal {
            override fun perguntar(comando: String): String { enviados += comando; return if (comando == "010D") vel else etanol }
        })
        assertNull(cliente("410D20>", "62005280>").etanolFabricante())
        assertFalse("220052" in enviados)
        assertEquals(50.2, cliente("410D00>", "62005280>").etanolFabricante()!!, 0.1)
        assertNull(cliente("410D00>", "7F2231>").etanolFabricante())
        assertNull(cliente("NO DATA>", "62005280>").etanolFabricante())
    }

    @Test fun `T07 interpreta respostas reais e ruins`() {
        assertEquals(1726.0, Pid.RPM.valor("41 0C 1A F8\r\r>")!!, 0.0)
        assertEquals(1726.0, Pid.RPM.valor("SEARCHING...\r410C1AF8\r>")!!, 0.0)
        assertEquals(1726.0, Pid.RPM.valor("010C\r410C1AF8\r410C0000\r>")!!, 0.0)
        for (r in listOf("NO DATA\r>", "STOPPED\r>", "?\r>", "410C1A\r>", "UNABLE TO CONNECT\r>", "", "410D20\r>", "BUS INIT: ...ERROR"))
            assertNull(r, Pid.RPM.valor(r))
    }

    @Test fun `RF03 junta os sensores de todos os modulos que respondem`() {
        // O câmbio automático pode responder antes do motor, declarando só velocidade e rotação.
        val c = ClienteElm(object : Canal { override fun perguntar(comando: String) = when (comando) { "0100" -> "410000180000\r4100BE3EA813\r\r>"; "0120" -> "412080000000\r>"; else -> "NO DATA\r>" } })
        assertTrue(c.declarados().containsAll(listOf(0x03, 0x0B, 0x0C, 0x0D, 0x0F, 0x20, 0x21)))
    }

    @Test fun `T08 converte cada PID`() {
        val casos = mapOf(
            Pid.INJECAO to ("41030400" to 4.0), Pid.CARGA to ("4104FF" to 100.0), Pid.CORRECAO_CURTA to ("410680" to 0.0),
            Pid.CORRECAO_LONGA to ("410790" to 12.5), Pid.MAP to ("410B65" to 101.0), Pid.RPM to ("410C0BB8" to 750.0),
            Pid.VELOCIDADE to ("410D3C" to 60.0), Pid.AR to ("410F41" to 25.0), Pid.MAF to ("411005E6" to 15.1),
            Pid.BORBOLETA to ("411133" to 20.0), Pid.NIVEL to ("412F33" to 20.0), Pid.AMBIENTE to ("414646" to 30.0), Pid.LAMBDA to ("41448000" to 1.0),
            Pid.TIPO_COMBUSTIVEL to ("415101" to 1.0), Pid.ETANOL to ("415233" to 20.0), Pid.VAZAO to ("415E0064" to 5.0),
            Pid.DISTANCIA to ("41312710" to 10_000.0), Pid.HODOMETRO to ("41A6000A85C0" to 68_960.0),
        )
        assertEquals(Pid.entries.toSet(), casos.keys)
        casos.forEach { (p, c) -> assertEquals(p.name, c.second, p.valor(c.first)!!, 0.01) }
    }

    @Test fun `RF25 procura o hodometro no ultimo grupo de sensores`() {
        // Cada grupo diz, no último bit, se existe o seguinte.
        val pedidos = mutableListOf<String>()
        fun carro(ate: Int) = ClienteElm(object : Canal {
            override fun perguntar(comando: String): String {
                pedidos += comando
                val base = comando.drop(2).toInt(16)
                return if (base < ate) "41%02X00000001>".format(base) else if (base == ate) "41%02X04000000>".format(base) else "NO DATA>"
            }
        })
        assertTrue(0xA6 in carro(0xA0).declarados())
        assertEquals(listOf("0100", "0120", "0140", "0160", "0180", "01A0"), pedidos)
        // Um carro sem os últimos grupos não recebe consulta a mais.
        pedidos.clear(); assertFalse(0xA6 in carro(0x40).declarados())
        assertEquals(listOf("0100", "0120", "0140"), pedidos)
        for (c in listOf(Pid.DISTANCIA, Pid.HODOMETRO)) assertTrue(PoliticaComandos.permitido(c.comando, false))
    }

    /** O que a ix35 declarou no teste de 1º/1/2027 (specs/prova/resultado.md). */
    private val ix35 = setOf(0x03, 0x04, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0F, 0x11, 0x31, 0x44, 0x46)

    /** Responde como a ix35 parada naquele teste. [externa] recebe o número da consulta à temperatura externa. */
    private class CanalIx35(val externa: (Int) -> String = { "414646" }) : Canal {
        val pedidos = mutableListOf<String>()
        override fun perguntar(comando: String): String {
            pedidos += comando
            return when (comando) {
                "010D" -> "410D00"; "010C" -> "410C0D34"; "0103" -> "41030200"; "010B" -> "410B20"
                "0144" -> "41448000"; "0104" -> "410453"; "010F" -> "410F53"; "0146" -> externa(pedidos.count { it == comando })
                else -> "NO DATA"
            } + "\r\r>"
        }
    }

    @Test fun `RF23 le a temperatura externa sem atrasar os sensores do calculo`() {
        val canal = CanalIx35(); val coletor = Coletor(ClienteElm(canal), ix35, { 0L })
        val voltas = List(46) { val antes = canal.pedidos.size; coletor.ler() to canal.pedidos.drop(antes) }
        // Vale desde a primeira volta, e não se confunde com o ar de admissão.
        voltas.forEach { (l, _) -> assertEquals(30.0, l.externaC!!, 0.0); assertEquals(43.0, l.arC!!, 0.0) }
        assertEquals(voltas.indices.filter { it % 6 == 0 }, voltas.indices.filter { "0146" in voltas[it].second })
        // Toda volta faz as mesmas 5 consultas, e nenhum sensor lento perde a vez.
        voltas.drop(1).forEach { assertEquals(5, it.second.size) }
        voltas.drop(1).map { it.second.last() }.filter { it != "0146" }
            .forEachIndexed { i, c -> assertEquals(listOf("0144", "0104", "010F")[i % 3], c) }
    }

    @Test fun `RF23 pergunta de novo quando uma resposta da temperatura externa se perde`() {
        val canal = CanalIx35 { if (it % 2 == 1) "NO DATA" else "414646" }
        val coletor = Coletor(ClienteElm(canal), ix35, { 0L })
        repeat(31) { assertEquals(30.0, coletor.ler().externaC!!, 0.0) }
        // Se o carro parar de informar, ela some em vez de ficar um valor velho. E não insiste a cada volta.
        val mudo = CanalIx35 { if (it == 1) "414646" else "NO DATA" }
        val outro = Coletor(ClienteElm(mudo), ix35, { 0L })
        repeat(6) { assertEquals(30.0, outro.ler().externaC!!, 0.0) }
        repeat(6) { assertNull(outro.ler().externaC) }
        assertEquals(3, mudo.pedidos.count { it == "0146" })
    }

    @Test fun `RF23 sensor externo desligado vira traco`() {
        // Sem o sensor, a central do motor costuma responder o começo ou o fim da escala: -40 ou 215 °C.
        for (r in listOf("414600", "4146FF")) assertNull(r, Coletor(ClienteElm(CanalIx35 { r }), ix35, { 0L }).ler().externaC)
        for ((r, c) in listOf("41461E" to -10.0, "41465A" to 50.0)) assertEquals(c, Pid.AMBIENTE.valor(r)!!, 0.0)
    }

    @Test fun `RF23 as duas temperaturas tem nomes que nao se confundem`() =
        assertEquals(listOf("Ar de admissão", "Temperatura externa"), listOf(Pid.AR, Pid.AMBIENTE).map { it.nome })

    @Test fun `RF23 carro que nao declara a temperatura externa nao recebe a consulta`() {
        val canal = CanalIx35(); val coletor = Coletor(ClienteElm(canal), ix35 - 0x46, { 0L })
        repeat(40) { assertNull(coletor.ler().externaC) }
        assertFalse("0146" in canal.pedidos)
    }

    @Test fun `detecta PIDs declarados e VIN`() {
        val c = ClienteElm(CanalSimulado({ 0L }))
        assertTrue(c.declarados().containsAll(listOf(0x0C, 0x0D, 0x10, 0x44, 0x46)))
        assertFalse(0x5E in c.declarados())
        assertEquals(17, c.vin()!!.length)
        assertEquals(14.1, c.tensao()!!, 0.0)
    }

    @Test fun `PB01 PB02 relatorio escolhe MAF e separa ausentes`() {
        var t = 0L
        val rel = { t += 20; t }
        val r = TesteSensores(ClienteElm(CanalSimulado(rel)), rel).executar("x", 60_000)
        fun s(p: Pid) = r.sensores.first { it.pid == p }.situacao
        assertEquals(Formula.MAF, r.formula)
        assertEquals(Situacao.UTILIZAVEL, s(Pid.MAF))
        assertEquals(Situacao.AUSENTE, s(Pid.VAZAO))
        assertNull(r.etanolPct)
        assertTrue(r.leiturasPorSegundo > 1)
        assertTrue(r.csv.lines().size > 100)
    }
}

class CalculoTest {
    private fun leitura(maf: Double? = null, vel: Double = 60.0, vazao: Double? = null, map: Double? = null, inj: Int? = 2, carga: Double? = 40.0, rpm: Double = 2000.0) =
        Leitura(0, vel, rpm, maf, map, 25.0, 1.0, vazao, carga, inj)

    private fun calc(l: Leitura, e: Double = 0.0, k: Double = 1.0) = CalculadoraConsumo.vazao(l, e, 2.0, k)

    @Test fun `RF05 MAF com gasolina pura confere com a conta manual`() {
        // 10 g/s x 3600 / (14,7 x 745) = 3,287 L/h
        assertEquals(3.287, calc(leitura(10.0)).litrosHora!!, 0.001)
    }

    @Test fun `RF15 etanol gasta mais para o mesmo ar`() {
        assertEquals(10 * 3600 / (9.0 * 789), calc(leitura(10.0), 1.0).litrosHora!!, 0.001)
        assertTrue(calc(leitura(10.0), 0.32).litrosHora!! > calc(leitura(10.0), 0.30).litrosHora!!)
    }

    @Test fun `RF03 prefere vazao, depois MAF, depois MAP`() {
        assertEquals(Formula.VAZAO, calc(leitura(10.0, vazao = 5.0, map = 50.0)).formula)
        assertEquals(Formula.MAF, calc(leitura(10.0, vazao = 0.0, map = 50.0)).formula)
        val m = calc(leitura(null, map = 50.0))
        assertEquals(Formula.MAP, m.formula)
        // ar = 2000 x 50 x 2 x 0,85 x 28,97 / (120 x 8,314 x 298,15) = 16,56 g/s
        assertEquals(5.443, m.litrosHora!!, 0.01)
        assertNull(calc(leitura(null)).litrosHora)
    }

    @Test fun `RF23 a temperatura externa nao entra na conta do consumo`() {
        val l = leitura(null, map = 50.0)
        assertEquals(calc(l), calc(l.copy(externaC = -10.0)))
        // Sem o ar de admissão, a fórmula MAP não serve: a externa não o substitui.
        assertNull(calc(l.copy(arC = null, externaC = 30.0)).litrosHora)
    }

    @Test fun `RF05 corte zera o consumo mas carga alta nao`() {
        assertEquals(EstadoMotor.CORTE, calc(leitura(5.0, inj = 4, carga = 10.0)).estado)
        assertEquals(0.0, calc(leitura(5.0, inj = 4, carga = 10.0)).litrosHora!!, 0.0)
        assertTrue(calc(leitura(60.0, inj = 4, carga = 90.0)).litrosHora!! > 0)
    }

    @Test fun `RF05 parado mostra litros por hora`() = assertEquals(EstadoMotor.PARADO, calc(leitura(3.0, vel = 0.0)).estado)

    @Test fun `RF20 sobra mantem o percentual antigo`() {
        val t = Tanque(10.0, 0.30, 6.0).abastecer(Abastecimento(0, 40.0, Combustivel.GASOLINA, 7.0, false, 32.0), 58.0)
        assertEquals(31.6, t.etanolFracao * 100, 0.001)
        assertEquals(6.8, t.precoL, 0.001)
        assertEquals(50.0, t.litros!!, 0.0)
    }

    @Test fun `RF18 sem capacidade nao inventa volume`() =
        assertNull(Tanque().abastecer(Abastecimento(0, 40.0, Combustivel.ETANOL, 4.0, true, 100.0), null).litros)

    @Test fun `RF15 confia no carro so se acompanhar a troca`() {
        val i = ConfiancaEtanol.A_CONFIRMAR
        assertEquals(ConfiancaEtanol.CONFIAVEL, AvaliadorEtanol.avaliar(i, 32.0, 80.0, 32.0, 86.0))
        assertEquals(ConfiancaEtanol.DESCARTADO, AvaliadorEtanol.avaliar(i, 0.0, 0.0, 32.0, 86.0))
        assertEquals(i, AvaliadorEtanol.avaliar(i, 32.0, 32.0, 32.0, 34.0))
    }
}

class MotorTest {
    private val carro = Carro(1, "ix35", 58.0)
    private fun l(t: Long, v: Double = 60.0, maf: Double = 10.0, rpm: Double = 2000.0, e: Double? = null) =
        Leitura(t, v, rpm, maf, lambda = 1.0, estadoInjecao = 2, cargaPct = 40.0, etanolPct = e)
    private fun MotorConsumo.rodar(de: Long, segundos: Int, e: Double? = null) = (0..segundos).mapNotNull { processar(l(de + it * 1000L, e = e)).viagem }
    private fun abast(l: Double, encheu: Boolean = true, c: Combustivel = Combustivel.GASOLINA, pct: Double = 32.0) = Abastecimento(5, l, c, 6.0, encheu, pct)
    private val min = 60_000L

    @Test fun `RF06 uma hora a 60 km por hora soma 60 km nos tres trips`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.0, 6.0)))
        m.rodar(1000, 3600)
        for (t in TipoTrip.entries) {
            assertEquals(60.0, m.painel.trip(t).km, 0.01)
            assertEquals(3.287, m.painel.trip(t).litros, 0.001)
        }
        assertEquals(60 / 3.287, m.painel.a.mediaKmL!!, 0.01)
        assertEquals(3.287 * 6, m.painel.a.custo, 0.01)
        assertEquals(50 - 3.287, m.painel.litrosTanque!!, 0.001)
        assertEquals(60 / 3.287, m.painel.kmL!!, 0.05)
    }

    @Test fun `RF07 parada de 29 min continua a viagem`() {
        val m = MotorConsumo(carro)
        m.rodar(1000, 60)
        assertTrue(m.rodar(61_000 + 29 * min, 60).isEmpty())
        assertEquals(2.0, m.painel.a.km, 0.01)
    }

    @Test fun `RF07 parada de 31 min inicia outra`() {
        val m = MotorConsumo(carro)
        m.rodar(1000, 60)
        val v = m.rodar(61_000 + 31 * min, 30).single()
        assertEquals(1.0, v.trip.km, 0.01)
        assertEquals(61_000, v.fimMs)
        assertEquals(0.5, m.painel.a.km, 0.01)
        assertEquals(1.5, m.painel.geral.km, 0.02)
    }

    @Test fun `RF07 leitor ligado com motor desligado nao prolonga a viagem`() {
        val m = MotorConsumo(carro)
        m.rodar(1000, 60)
        for (i in 1..31) m.processar(l(61_000 + i * min, 0.0, 0.0, 0.0))
        assertEquals(1, m.rodar(61_000 + 32 * min, 5).size)
    }

    @Test fun `RF02 falha maior que 5 s nao gera distancia`() {
        val m = MotorConsumo(carro)
        m.processar(l(1000)); m.processar(l(9000))
        assertEquals(0.0, m.painel.a.km, 0.0)
        m.processar(l(10_000))
        assertTrue(m.painel.a.km > 0)
    }

    @Test fun `RF02 uma resposta perdida nao tira km nem litros`() {
        val inteiro = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0)))
        val falho = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0)))
        for (i in 0..1800) {
            val x = l(i * 650L, v = 60 + 20 * kotlin.math.sin(i / 40.0), maf = 12 + 4 * kotlin.math.sin(i / 40.0))
            inteiro.processar(x)
            falho.processar(when { i % 41 == 7 -> x.copy(mafGs = null); i % 53 == 9 -> x.copy(velocidadeKmH = null); i % 67 == 11 -> x.copy(rpm = null); i % 200 in 50..53 -> Leitura(x.tMs); else -> x })
        }
        assertTrue(inteiro.painel.a.km > 15)
        for (t in TipoTrip.entries) {
            assertEquals(inteiro.painel.trip(t).km, falho.painel.trip(t).km, inteiro.painel.trip(t).km * 0.001)
            assertEquals(inteiro.painel.trip(t).litros, falho.painel.trip(t).litros, inteiro.painel.trip(t).litros * 0.001)
        }
        assertEquals(inteiro.painel.litrosTanque!!, falho.painel.litrosTanque!!, 0.005)
        assertEquals(inteiro.estado.medido!!.brutoL, falho.estado.medido!!.brutoL, 0.005)
    }

    @Test fun `RF06 km e litros usam a media entre as duas leituras`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.0, 6.0)))
        m.processar(l(0, v = 40.0, maf = 10.0)); m.processar(l(2000, v = 80.0, maf = 30.0))
        assertEquals(60.0 * 2 / 3600, m.painel.a.km, 1e-9)
        assertEquals(20.0 * 3600 / (14.7 * 745) * 2 / 3600, m.painel.a.litros, 1e-9)
        // Com uma resposta perdida no meio, as pontas são as mesmas.
        val n = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.0, 6.0)))
        n.processar(l(0, v = 40.0, maf = 10.0)); n.processar(l(1000, v = 70.0).copy(mafGs = null)); n.processar(l(2000, v = 80.0, maf = 30.0))
        assertEquals(m.painel.a, n.painel.a)
    }

    @Test fun `RF02 mais de 5 s sem uma leitura completa nao vira km nem litros`() {
        // Chega uma resposta ou outra, mas nunca as que a conta precisa.
        for (falta in listOf<(Leitura) -> Leitura>({ it.copy(mafGs = null) }, { it.copy(velocidadeKmH = null) }, { it.copy(rpm = null) })) {
            val m = MotorConsumo(carro)
            m.processar(l(0)); m.processar(l(1000)); val antes = m.painel.a
            for (i in 2..6) m.processar(falta(l(i * 1000L)))
            m.processar(l(7000)) // 6 s depois da última completa
            assertEquals(antes, m.painel.a)
            m.processar(l(8000)); assertEquals(antes.km + 60 / 3600.0, m.painel.a.km, 1e-9)
        }
        // Em 5 s ainda é a mesma leitura.
        val m = MotorConsumo(carro); m.processar(l(0))
        for (i in 1..4) m.processar(l(i * 1000L).copy(mafGs = null))
        m.processar(l(5000)); assertEquals(60 * 5 / 3600.0, m.painel.a.km, 1e-9)
    }

    @Test fun `RF08 tanque cheio encerra o B e parcial nao`() {
        val m = MotorConsumo(carro); m.rodar(1000, 600)
        assertNull(m.abastecer(abast(10.0, false)).tanqueEncerrado)
        assertEquals(10.0, m.painel.b.km, 0.01)
        assertEquals(10.0, m.abastecer(abast(10.0)).tanqueEncerrado!!.km, 0.01)
        assertEquals(0.0, m.painel.b.km, 0.0)
        assertEquals(10.0, m.painel.a.km, 0.01)
    }

    @Test fun `RF16 calibracao soma parciais e exige dois tanques cheios`() {
        val m = MotorConsumo(carro)
        assertNull(m.abastecer(abast(40.0)).calibracaoProposta)
        m.rodar(1000, 3 * 3600)
        val medido = m.painel.b.litros
        m.abastecer(abast(medido * 0.3, false))
        val r = m.abastecer(abast(medido * 0.8))
        assertEquals(1.1, r.calibracaoProposta!!, 0.001)
        assertEquals(1.0, m.carro.calibracao, 0.0)
    }

    @Test fun `RF09 zerar e desfazer mantem o que rodou no meio`() {
        val m = MotorConsumo(carro); m.rodar(1000, 60)
        val era = m.zerar(TipoTrip.A, 61_000)
        m.rodar(62_000, 60)
        m.desfazerZerar(TipoTrip.A, era, false)
        assertEquals(2.0, m.painel.a.km, 0.03)
    }

    @Test fun `RF14 excluir o ultimo abastecimento preserva o que rodou depois`() {
        val m = MotorConsumo(carro, EstadoCarro(b = Trip(100.0, 10.0), geral = Trip(500.0, 50.0), tanque = Tanque(20.0, 0.32, 6.0)))
        val antes = m.estado
        m.abastecer(abast(38.0, c = Combustivel.ETANOL, pct = 100.0))
        m.rodar(1000, 600)
        m.corrigirAbastecimento(antes, null, 5)
        assertEquals(110.0, m.painel.b.km, 0.01)
        assertEquals(510.0, m.painel.geral.km, 0.01)
        assertEquals(0.32, m.estado.tanque.etanolFracao, 0.0)
        assertTrue(m.estado.tanque.litros!! < 20)
    }

    /** Abastece, roda 10 km, zera os [trips] e roda mais 10 km. Devolve o estado de antes de abastecer. */
    private fun MotorConsumo.abastecerRodarZerar(a: Abastecimento, vararg trips: TipoTrip): EstadoCarro {
        val antes = estado
        abastecer(a); rodar(1000, 600)
        trips.forEach { zerar(it, 601_500) }
        rodar(602_000, 600)
        return antes
    }
    private fun comHistorico() = MotorConsumo(carro, EstadoCarro(b = Trip(100.0, 10.0), geral = Trip(500.0, 50.0), tanque = Tanque(20.0, 0.32, 6.0)))

    @Test fun `RF14 corrigir depois de zerar o geral nao perde o que rodou`() {
        for (zerados in listOf(listOf(TipoTrip.GERAL), listOf(TipoTrip.GERAL, TipoTrip.A))) {
            val m = comHistorico()
            val antes = m.abastecerRodarZerar(abast(38.0), *zerados.toTypedArray())
            m.corrigirAbastecimento(antes, abast(38.0).copy(precoL = 5.5), 5)
            assertEquals("$zerados", 20.0, m.painel.b.km, 0.03)
            assertEquals("$zerados", 58 - m.painel.b.litros, m.painel.litrosTanque!!, 0.001)
            assertTrue(m.painel.b.litros > 1)
            assertEquals("o geral continua zerado", 10.0, m.painel.geral.km, 0.03)
        }
    }

    @Test fun `RF14 excluir depois de zerar o geral volta ao tanque anterior com o que rodou`() {
        for (encheu in listOf(true, false)) {
            val m = comHistorico()
            val antes = m.abastecerRodarZerar(abast(30.0, encheu), TipoTrip.GERAL)
            m.corrigirAbastecimento(antes, null, 5)
            assertEquals("$encheu", 120.0, m.painel.b.km, 0.03)
            assertEquals("$encheu", 20 - (m.painel.b.litros - 10), m.painel.litrosTanque!!, 0.001)
        }
    }

    @Test fun `RF14 corrige tambem quem zerou o geral em uma versao antiga do app`() {
        for (encheu in listOf(true, false)) {
            val m = comHistorico()
            val antes = m.abastecerRodarZerar(abast(30.0, encheu), TipoTrip.GERAL)
            m.estado = m.estado.copy(rodado = m.estado.geral) // como um estado gravado sem o contador
            m.corrigirAbastecimento(antes, null, 5)
            assertEquals("$encheu", 120.0, m.painel.b.km, 0.03)
        }
    }

    @Test fun `RF15 zerar o geral nao trava a conferencia do etanol`() {
        val m = MotorConsumo(carro, EstadoCarro(geral = Trip(500.0, 50.0), tanque = Tanque(10.0, 0.32, 6.0)))
        m.rodar(1000, 5, 32.0)
        m.abastecer(abast(48.0, c = Combustivel.ETANOL, pct = 100.0))
        m.zerar(TipoTrip.GERAL, 9_000)
        m.rodar(10_000, 620, 85.0)
        assertEquals(OrigemMistura.CARRO, m.painel.origemMistura)
    }

    /** Abastece no meio de uma viagem, termina, faz outra inteira e deixa uma terceira em aberto. Devolve o motor e o histórico. */
    private fun MotorConsumo.semana(a: Abastecimento, zerar: TipoTrip? = null): List<ViagemSalva> {
        val v = mutableListOf<ViagemSalva>()
        fun rodarE(de: Long, s: Int) = (0..s).forEach { i -> processar(l(de + i * 1000L)).viagem?.let { v += ViagemSalva(v.size + 1L, it.fimMs, it.trip) } }
        rodarE(1000, 600); abastecer(a); rodarE(20 * min, 900)
        rodarE(120 * min, 1200); zerar?.let { zerar(it, 141 * min) }; rodarE(142 * min, 300)
        rodarE(300 * min, 400)
        return v
    }
    private fun iguais(oque: String, a: Trip, b: Trip) {
        assertEquals("$oque sem preco", a.kmSemPreco, b.kmSemPreco, 1e-6)
        assertEquals("$oque km", a.km, b.km, 1e-6); assertEquals("$oque litros", a.litros, b.litros, 1e-6); assertEquals("$oque custo", a.custo, b.custo, 1e-6)
    }

    @Test fun `RF14 corrigir depois da no mesmo que registrar certo desde o inicio`() {
        val certo = Abastecimento(15 * min, 40.0, Combustivel.ETANOL, 3.99, true, 100.0)
        val erros = mapOf(
            "preco" to certo.copy(precoL = 39.9),
            "combustivel" to certo.copy(combustivel = Combustivel.GASOLINA, etanolPct = 32.0),
            "tudo" to Abastecimento(15 * min, 30.0, Combustivel.GASOLINA, 6.19, false, 32.0),
        )
        for ((nome, errado) in erros) for (zerado in listOf(null) + TipoTrip.entries) {
            fun novo() = MotorConsumo(carro, EstadoCarro(b = Trip(300.0, 35.0, 200.0), geral = Trip(900.0, 100.0, 600.0), tanque = Tanque(20.0, 0.32, 6.0)))
            val x = novo(); val esperado = x.semana(certo, zerado)
            val z = novo(); for (i in 0..600) z.processar(l(1000 + i * 1000L)); val antes = z.estado // o que o banco guarda ao abastecer
            val m = novo(); val gravadas = m.semana(errado, zerado)
            val c = m.corrigirAbastecimento(antes, certo, certo.tMs, gravadas)
            val finais = gravadas.map { g -> c.viagens.firstOrNull { it.id == g.id } ?: g }
            val caso = "$nome, zerado=$zerado"
            iguais("$caso A", x.painel.a, m.painel.a); iguais("$caso B", x.painel.b, m.painel.b); iguais("$caso geral", x.painel.geral, m.painel.geral)
            iguais("$caso rodado", x.estado.rodado, m.estado.rodado)
            assertEquals(caso, x.painel.litrosTanque!!, m.painel.litrosTanque!!, 1e-6)
            assertEquals(caso, x.estado.medido!!.brutoL, m.estado.medido!!.brutoL, 1e-6)
            assertEquals(caso, esperado.size, finais.size)
            esperado.zip(finais).forEach { (e, f) -> iguais("$caso viagem ${e.id}", e.trip, f.trip) }
        }
    }

    @Test fun `RF17 custo por km nao conta o que rodou antes do primeiro preco`() {
        val m = MotorConsumo(carro)
        m.rodar(1000, 1800) // 30 km sem saber o preço
        assertNull(m.painel.geral.custoPorKm)
        val antes = m.estado; val a = Abastecimento(2_000_000, 40.0, Combustivel.GASOLINA, 6.0, true, 32.0)
        m.abastecer(a); m.rodar(2_001_000, 600)
        val g = m.painel.geral
        assertEquals(40.0, g.km, 0.05); assertEquals(m.painel.b.custoPorKm!!, g.custoPorKm!!, 0.005)
        assertEquals(g.custo / 10, g.custoPorKm!!, 0.005)
        // Zerar e desfazer não perde a conta, e zerar de vez recomeça limpo.
        val era = m.zerar(TipoTrip.GERAL, 3_000_000); m.desfazerZerar(TipoTrip.GERAL, era, true)
        assertEquals(g, m.painel.geral)
        // Sem o abastecimento, nada tem preço.
        m.corrigirAbastecimento(antes, null, a.tMs)
        assertNull(m.painel.geral.custoPorKm); assertNull(m.painel.b.custoPorKm)
        assertEquals(40.0, m.painel.geral.kmSemPreco, 0.05)
    }

    private fun ar(m: MotorConsumo) = m.painel.ar

    @Test fun `RF23 temperatura externa com minima maxima e media no tempo`() {
        val m = MotorConsumo(carro)
        m.processar(l(0).copy(externaC = 30.0)); m.processar(l(1000).copy(externaC = 30.0)); m.processar(l(4000).copy(externaC = 50.0))
        assertEquals(ArExterno(50.0, 30.0, 50.0, (30.0 * 1 + 50.0 * 3) / 4), ar(m))
        m.processar(l(5000)) // sem o sensor nesta volta: mostra que não sabe, mas não esquece a viagem
        assertEquals(ArExterno(null, 30.0, 50.0, 45.0), ar(m))
    }

    @Test fun `RF23 intervalo sem leitura nao pesa na media`() {
        val m = MotorConsumo(carro)
        m.processar(l(0).copy(externaC = 30.0)); m.processar(l(1000).copy(externaC = 30.0)); m.processar(l(60_000).copy(externaC = 60.0))
        assertEquals(ArExterno(60.0, 30.0, 60.0, 30.0), ar(m))
    }

    @Test fun `RF23 a faixa e da viagem e nao conta com o motor desligado`() {
        val m = MotorConsumo(carro)
        for (i in 0..20) m.processar(l(i * 1000L).copy(externaC = 58.0))
        m.processar(l(21_000, 0.0, 0.0, 0.0).copy(externaC = 80.0)) // carro parado ao sol, motor desligado
        assertEquals(58.0, ar(m).maxC!!, 0.0); assertEquals(80.0, ar(m).agoraC!!, 0.0)
        m.atualizarPainel(semDados = true)
        assertNull(ar(m).agoraC); assertEquals(58.0, ar(m).maxC!!, 0.0)
        m.processar(l(40 * min).copy(externaC = 29.0)) // outra viagem
        assertEquals(29.0, ar(m).maxC!!, 0.0); assertEquals(29.0, ar(m).minC!!, 0.0)
    }

    @Test fun `RF23 a temperatura nao some quando outro sensor falha`() {
        val m = MotorConsumo(carro)
        m.processar(l(0).copy(externaC = 30.0))
        m.processar(l(1000).copy(rpm = null, externaC = 30.0)) // uma resposta do motor se perdeu
        assertEquals(EstadoMotor.SEM_DADOS, m.painel.estado); assertEquals(30.0, ar(m).agoraC!!, 0.0)
        // Com o carro todo calado ela some na hora, mesmo que a última leitura dela ainda esteja guardada.
        m.processar(Leitura(2000, externaC = 30.0)); assertNull(ar(m).agoraC)
        // Sem o leitor também, e mexer nos trips não a traz de volta.
        m.processar(l(3000).copy(externaC = 30.0)); assertEquals(30.0, ar(m).agoraC!!, 0.0)
        m.atualizarPainel(semDados = true); assertNull(ar(m).agoraC)
        m.zerar(TipoTrip.A, 4000); assertNull(ar(m).agoraC)
    }

    @Test fun `RF23 abastecer corrigir e zerar nao mexem na temperatura`() {
        val m = MotorConsumo(carro); val antes = m.estado
        val a = abast(38.0); m.abastecer(a)
        for (i in 0..20) m.processar(l(1000 + i * 1000L).copy(externaC = 41.0))
        val era = ar(m)
        m.corrigirAbastecimento(antes, a.copy(precoL = 5.0), 5); assertEquals(era, ar(m))
        TipoTrip.entries.forEach { m.zerar(it, 30_000) }; assertEquals(era, ar(m))
    }

    @Test fun `RF23 carro sem o sensor fica sem temperatura`() {
        val m = MotorConsumo(carro)
        for (i in 0..60) m.processar(l(i * 1000L).copy(arC = 58.0)) // o ar de admissão não entra no lugar
        assertEquals(ArExterno(), ar(m))
    }

    /** Um roteiro sorteado depois do abastecimento. A mesma semente dá sempre os mesmos passos. */
    private fun MotorConsumo.sortear(semente: Int, inicio: Long): List<ViagemSalva> {
        val z = kotlin.random.Random(semente); val v = mutableListOf<ViagemSalva>(); var t = inicio
        fun ler(x: Leitura) { processar(x).viagem?.let { v += ViagemSalva(v.size + 1L, it.fimMs, it.trip) } }
        repeat(z.nextInt(1, 9)) {
            t += 7_000
            when (z.nextInt(8)) {
                0, 1, 2 -> repeat(z.nextInt(10, 200)) { t += 4_000; ler(l(t, 70.0, 12.0)) }
                3 -> repeat(z.nextInt(10, 300)) { t += 4_000; ler(l(t, 0.0, 3.0, 750.0)) } // parado com motor ligado
                4 -> t += z.nextLong(5, 29) * min
                5 -> t += z.nextLong(31, 600) * min
                6 -> TipoTrip.entries[z.nextInt(3)].let { x ->
                    val tinha = estado.temReferencia; val era = zerar(x, t); val desfaz = z.nextBoolean()
                    if (desfaz) desfazerZerar(x, era, tinha)
                }
                7 -> ajustarEtanol(z.nextInt(20, 100).toDouble())
            }
        }
        return v
    }
    private fun iguais(caso: String, x: MotorConsumo, y: MotorConsumo, vx: List<ViagemSalva>, vy: List<ViagemSalva>) {
        // Com a mistura ajustada no meio, o total é exato e a divisão entre os trips é proporcional.
        val exato = !x.estado.etanolManual
        if (exato) for (t in TipoTrip.entries) iguais("$caso $t", x.painel.trip(t), y.painel.trip(t))
        iguais("$caso rodado", x.estado.rodado, y.estado.rodado)
        assertEquals("$caso nivel", x.painel.litrosTanque!!, y.painel.litrosTanque!!, 1e-6)
        assertEquals("$caso mistura", x.painel.etanolPct, y.painel.etanolPct, 1e-6)
        assertEquals("$caso preco", x.estado.tanque.precoL, y.estado.tanque.precoL, 1e-9)
        assertEquals("$caso bruto", x.estado.medido!!.brutoL, y.estado.medido!!.brutoL, 1e-6)
        assertEquals("$caso referencia", x.estado.temReferencia, y.estado.temReferencia)
        assertEquals("$caso viagens", vx.size, vy.size)
        if (exato) vx.zip(vy).forEach { (a, b) -> iguais("$caso viagem ${a.id}", a.trip, b.trip) }
        for (v in vy.map { it.trip } + TipoTrip.entries.map { y.painel.trip(it) }) assertTrue(caso, v.litros >= 0 && v.custo >= 0)
    }

    @Test fun `RF14 em centenas de roteiros corrigir ou excluir da no mesmo que ter feito certo`() {
        val combustiveis = Combustivel.entries
        for (semente in 1..600) {
            val z = kotlin.random.Random(semente * 31)
            val quando = 9_000_000L
            fun abastecimento() = combustiveis[z.nextInt(3)].let { Abastecimento(quando, z.nextDouble(5.0, 50.0), it, z.nextDouble(3.0, 60.0), z.nextBoolean(), if (it == Combustivel.ETANOL) 100.0 else 32.0) }
            val certo = abastecimento().takeIf { semente % 4 != 0 } // um em cada quatro termina excluído
            val erros = List(z.nextInt(1, 3)) { abastecimento() }
            fun ate(): MotorConsumo = MotorConsumo(carro, EstadoCarro(a = Trip(), b = Trip(300.0, 35.0, 200.0, 1), geral = Trip(900.0, 100.0, 600.0), tanque = Tanque(20.0, 0.32, 6.0)))
                .also { m -> for (i in 0..200) m.processar(l(quando - 900_000 + i * 4_000L)) }
            val x = ate(); certo?.let { x.abastecer(it) }; val vx = x.sortear(semente, quando)
            val y = ate(); val antes = y.estado; y.abastecer(erros[0]); var vy = y.sortear(semente, quando)
            for (novo in erros.drop(1) + certo) {
                val c = y.corrigirAbastecimento(antes, novo, quando, vy)
                vy = vy.map { g -> c.viagens.firstOrNull { it.id == g.id } ?: g }
            }
            iguais("semente $semente", x, y, vx, vy)
        }
    }

    @Test fun `RF14 parar ligado e zerar o B antes de rodar nao impede refazer os litros`() {
        val certo = Abastecimento(700_000, 40.0, Combustivel.ETANOL, 3.99, true, 100.0)
        for (km in 1..60) {
            fun dirigir(a: Abastecimento): Pair<EstadoCarro, MotorConsumo> {
                val m = MotorConsumo(carro, EstadoCarro(b = Trip(300.0, 35.0, 200.0, 1), geral = Trip(900.0, 100.0, 600.0), tanque = Tanque(20.0, 0.32, 6.0)))
                m.rodar(1000, 300); val antes = m.estado; m.abastecer(a)
                for (i in 0..60) m.processar(l(800_000 + i * 1000L, 0.0, 3.0, 750.0))
                m.zerar(TipoTrip.B, 861_000); m.rodar(870_000, km * 60)
                return antes to m
            }
            val x = dirigir(certo).second
            val (antes, y) = dirigir(certo.copy(combustivel = Combustivel.GASOLINA, etanolPct = 32.0))
            y.corrigirAbastecimento(antes, certo, certo.tMs)
            iguais("$km km B", x.painel.b, y.painel.b)
        }
    }

    @Test fun `RF14 contadores perdidos por uma versao antiga nao estragam os litros`() {
        // Instalou um APK sem os contadores depois de abastecer: eles recomeçam do zero no estado atual.
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0))); m.rodar(1000, 3600)
        val antes = m.estado; val a = Abastecimento(3_700_000, 5.0, Combustivel.GASOLINA, 59.9, true, 32.0)
        m.abastecer(a)
        for (perda in listOf(300, 3000)) {
            m.rodar(4_000_000, perda)
            val y = MotorConsumo(carro, m.estado.copy(medido = null, referenciaBrutoL = null)); y.rodar(9_000_000, perda)
            val era = y.painel.b.litros
            val c = y.corrigirAbastecimento(antes, a.copy(precoL = 5.99), a.tMs)
            assertEquals(1.0, c.fatorLitros, 0.0); assertEquals(era, y.painel.b.litros, 1e-9)
            assertNull(y.estado.referenciaBrutoL)
        }
    }

    @Test fun `RF15 corrigir o combustivel refaz a conferencia do etanol lido`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(10.0, 0.32, 6.0)))
        m.rodar(1000, 5, 32.0); val antes = m.estado
        m.abastecer(abast(48.0, c = Combustivel.ETANOL, pct = 100.0)) // era gasolina
        m.rodar(10_000, 1200, 32.0)
        assertEquals(ConfiancaEtanol.DESCARTADO, m.estado.confiancaEtanol)
        m.corrigirAbastecimento(antes, abast(48.0), 5); m.rodar(1_300_000, 5, 32.0)
        assertEquals(ConfiancaEtanol.A_CONFIRMAR, m.estado.confiancaEtanol)
    }

    @Test fun `RF16 corrigir o primeiro tanque cheio mantem a referencia da calibracao`() {
        val m = MotorConsumo(carro); m.rodar(1000, 600); val antes = m.estado; val a = Abastecimento(700_000, 40.0, Combustivel.GASOLINA, 6.0, true, 32.0)
        m.abastecer(a); m.corrigirAbastecimento(antes, a.copy(precoL = 5.0), a.tMs)
        m.rodar(1_000_000, 2 * 3600); val meio = m.painel.b.litros
        m.carro = m.carro.copy(calibracao = 1.3); m.rodar(10_000_000, 2 * 3600)
        assertEquals(1.1, m.abastecer(abast(meio * 2 * 1.1)).calibracaoProposta!!, 1e-6)
    }

    @Test fun `RF14 excluir devolve o preco e a mistura de antes`() {
        fun novo() = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0)))
        val z = novo(); for (i in 0..600) z.processar(l(1000 + i * 1000L)); val antes = z.estado
        val m = novo(); val v = m.semana(Abastecimento(15 * min, 5.0, Combustivel.ETANOL, 3.99, false, 100.0))
        m.corrigirAbastecimento(antes, null, 15 * min, v)
        assertEquals(m.painel.geral.litros * 6, m.painel.geral.custo, 1e-6)
        assertEquals(m.painel.geral.litros * 6, m.painel.b.custo, 1e-6)
    }

    @Test fun `RF20 corrigir so o preco nao mexe nos litros`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0)))
        val a = Abastecimento(15 * min, 5.0, Combustivel.ETANOL, 3.99, false, 100.0)
        val antes = m.estado
        m.abastecer(a); m.rodar(20 * min, 600); val era = m.painel.b
        m.ajustarEtanol(80.0); m.rodar(40 * min, 600) // o ajuste do motorista vale mais que a estimativa
        val total = m.painel.b.litros
        val c = m.corrigirAbastecimento(antes, a.copy(precoL = 4.99), a.tMs)
        assertEquals(1.0, c.fatorLitros, 0.0)
        assertTrue(total > era.litros); assertEquals(total, m.painel.b.litros, 1e-9); assertEquals(80.0, m.painel.etanolPct, 1e-9)
    }

    @Test fun `RF14 vazao direta ja e certa e nao depende do combustivel`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(20.0, 0.32, 6.0)))
        val a = Abastecimento(5, 38.0, Combustivel.GASOLINA, 6.0, true, 32.0); val antes = m.estado
        m.abastecer(a)
        for (i in 0..600) m.processar(l(1000 + i * 1000L).copy(vazaoLh = 5.0))
        val era = m.painel.b.litros
        m.corrigirAbastecimento(antes, a.copy(combustivel = Combustivel.ETANOL, etanolPct = 100.0), 5)
        assertEquals(era, m.painel.b.litros, 1e-9)
    }

    @Test fun `RF16 corrigir depois de aceitar a calibracao nao calibra duas vezes`() {
        val m = MotorConsumo(carro); m.abastecer(abast(40.0)); m.rodar(1000, 3 * 3600)
        val medido = m.painel.b.litros; val antes = m.estado
        val a = abast(medido * 1.1)
        m.carro = m.carro.copy(calibracao = m.abastecer(a).calibracaoProposta!!)
        m.rodar(4 * 60 * min, 600)
        assertEquals(1.1, m.corrigirAbastecimento(antes, a.copy(precoL = 5.0), a.tMs).processado!!.calibracaoProposta!!, 1e-6)
    }

    @Test fun `RF16 mudar a calibracao no meio do tanque nao distorce a proposta`() {
        val m = MotorConsumo(carro); m.abastecer(abast(40.0)); m.rodar(1000, 2 * 3600)
        val meio = m.painel.b.litros
        m.carro = m.carro.copy(calibracao = 1.3); m.rodar(3 * 60 * min, 2 * 3600)
        assertEquals(1.1, m.abastecer(abast(meio * 2 * 1.1)).calibracaoProposta!!, 1e-6)
    }

    @Test fun `RF16 estado gravado por versao antiga nao propoe calibracao ao corrigir`() {
        val antigo = EstadoCarro(b = Trip(400.0, 40.0, 240.0), geral = Trip(900.0, 90.0, 500.0), tanque = Tanque(10.0, 0.32, 6.0), temReferencia = true)
        val m = MotorConsumo(carro, antigo)
        assertEquals(1.1, m.abastecer(abast(44.0)).calibracaoProposta!!, 1e-9) // o abastecimento normal continua como antes
        m.rodar(1000, 600)
        val c = m.corrigirAbastecimento(antigo, abast(44.0, c = Combustivel.ETANOL, pct = 100.0), 5)
        assertNull(c.processado!!.calibracaoProposta)
        assertEquals(1.0, c.fatorLitros, 0.0)
    }

    @Test fun `RF15 leitura do carro vira confiavel apos trocar combustivel`() {
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(10.0, 0.32, 6.0)))
        m.rodar(1000, 5, 32.0)
        assertEquals(OrigemMistura.ESTIMATIVA, m.painel.origemMistura)
        m.abastecer(abast(48.0, c = Combustivel.ETANOL, pct = 100.0))
        m.rodar(10_000, 620, 85.0)
        assertEquals(OrigemMistura.CARRO, m.painel.origemMistura)
        assertEquals(85.0, m.painel.etanolPct, 0.0)
    }

    @Test fun `RF21 carros separados nao se misturam`() {
        val x = MotorConsumo(carro); val y = MotorConsumo(Carro(2, "outro", 45.0, 1.6))
        x.rodar(1000, 60)
        assertEquals(0.0, y.painel.geral.km, 0.0)
    }

    @Test fun `RNF10 viagem simulada completa pelo leitor`() {
        var t = 0L
        val canal = CanalSimulado({ t })
        val cliente = ClienteElm(canal); cliente.iniciar()
        val coletor = Coletor(cliente, cliente.declarados(), { t })
        val m = MotorConsumo(carro, EstadoCarro(tanque = Tanque(50.0, 0.32, 6.0)))
        val estados = mutableSetOf<EstadoMotor>()
        repeat(1800) { t += 500; estados += m.processar(coletor.ler()).painel.estado }
        assertTrue(estados.containsAll(listOf(EstadoMotor.PARADO, EstadoMotor.ANDANDO, EstadoMotor.CORTE)))
        assertTrue("km ${m.painel.a.km}", m.painel.a.km in 9.0..12.0)
        assertTrue("media ${m.painel.a.mediaKmL}", m.painel.a.mediaKmL!! in 7.0..18.0)
        assertEquals(m.painel.a.km / m.painel.a.litros, m.painel.a.mediaKmL!!, 1e-9)
        m.painel.ar.let { assertTrue("$it", it.minC!! in 27.0..28.0 && it.maxC!! in 32.0..33.0 && it.agoraC!! in 27.0..33.0) }
    }
}
