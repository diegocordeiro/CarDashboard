package com.cardashboard.nucleo

import com.cardashboard.nucleo.calculo.CalculadoraConsumo
import com.cardashboard.nucleo.calculo.Tanque
import com.cardashboard.nucleo.contratos.*
import com.cardashboard.nucleo.obd.*
import com.cardashboard.nucleo.trips.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import kotlin.math.roundToInt
import kotlin.math.sin

private const val S = 1_000L
private const val MIN = 60 * S
private val FABRICANTE = PerguntasMotor.fabricante.toSet()

/** Uma ix35 em um trajeto de 2 min que se repete (40 s parada, depois anda) e um ELM327 com o defeito que o teste escolher. */
private class CarroELeitor(
    val responde: Set<String> = setOf("2101", "2102", "2118"),
    /** Responde "?" ao endereço do motor. */
    val recusa: Boolean = false,
    /** Diz OK para voltar ao endereço padrão, mas continua preso no motor e só um ATZ resolve. */
    val prende: Boolean = false,
    /** Para de responder nesta pergunta e a conexão cai. */
    val trava: (String) -> Boolean = { false },
    /** Não termina a tempo, mas aceita ser interrompido. */
    val demora: (String) -> Boolean = { false },
    /** Se a leitura normal de número n se perde, e quantas perguntas da busca já foram feitas. */
    val perde: (Int, Int) -> Boolean = { _, _ -> false },
    /** Perde a primeira leitura normal depois de cada pergunta da busca. */
    val perdeDepois: Boolean = false,
    /** Responde à pergunta e trava na leitura normal seguinte. */
    val travaDepois: Boolean = false,
    /** A tomada do leitor desliga junto com a ignição, e a conexão cai. */
    val semEnergia: Boolean = false,
    val rede: String = "A6",
    /** Quando a ignição está ligada. */
    val ignicao: (Long) -> Boolean = { true },
) : Canal {
    class Pedido(val t: Long, val comando: String, val real: Double, val soMotor: Boolean)

    var t = 0L
    val pedidos = mutableListOf<Pedido>()
    private var soMotor = false
    private var preso = false
    private var normais = 0
    private var procurando = false
    /** Quantas vezes o leitor foi reiniciado. */
    var reinicios = 0
    private var feitas = 0
    private var acabouDePerguntar = false
    val busca get() = pedidos.filter { it.comando in FABRICANTE }

    fun real(em: Long): Leitura {
        val s = em / 1000.0 % 120
        val v = when { s < 40 -> 0.0; s < 50 -> (s - 40) * 5; s < 105 -> 50 + 4 * sin(s / 4); else -> (50 * (120 - s) / 15).coerceIn(0.0, 50.0) }
        return Leitura(em, v, if (v == 0.0) 850.0 else 1500 + v * 8, mapKpa = if (v == 0.0) 31.0 else 45 + 5 * sin(s / 3), arC = 42.0, lambda = 1.0, cargaPct = 40.0, estadoInjecao = 2)
    }

    override fun perguntar(comando: String): String = perguntar(comando, 5_000) ?: throw IOException("sem resposta")

    override fun perguntar(comando: String, limiteMs: Long): String? {
        pedidos += Pedido(t, comando, real(t).velocidadeKmH!!, soMotor)
        if (semEnergia && !ignicao(t)) { t += limiteMs; throw IOException("o leitor desligou") }
        if (comando.startsWith("AT")) {
            t += 40
            return when (comando) {
                "ATZ" -> { t += 900; soMotor = false; preso = false; procurando = true; reinicios++; "ELM327 v2.1" }
                "ATI" -> "ELM327 v2.1"
                "ATDPN" -> rede
                "ATRV" -> "14.1V"
                "ATSH7E0" -> if (recusa) "?" else { soMotor = true; if (prende) preso = true; "OK" }
                "ATSH7DF" -> if (recusa) "?" else { soMotor = false; "OK" }
                else -> "OK"
            } + "\r\r>"
        }
        if (comando in FABRICANTE) {
            feitas++; acabouDePerguntar = true
            if (trava(comando)) { t += limiteMs + 1_000; throw IOException("o leitor travou") }
            if (demora(comando)) { t += limiteMs + 200; return null }
            t += 320
            return when {
                !ignicao(t) -> "NO DATA"
                !soMotor -> "NO DATA"
                comando in responde -> "01A\r0:" + "%02X".format(comando.take(2).toInt(16) + 0x40) + comando.drop(2) + "AABBCC\r1:0102030405\r2:A1A2A3A4A5A6A7"
                else -> "7F${comando.take(2)}12"
            } + "\r\r>"
        }
        if (procurando) { procurando = false; t += 1_500 } // depois de um reinício, procura a rede do carro
        t += 62; val l = real(t); t += 63
        if (!ignicao(t)) { t += 400; return "UNABLE TO CONNECT\r\r>" }
        val depois = acabouDePerguntar && !soMotor
        if (!soMotor) acabouDePerguntar = false
        if (depois && travaDepois) { t += limiteMs; throw IOException("o leitor travou") }
        if (preso && !soMotor) { t += 200; return "NO DATA\r\r>" }
        if (depois && perdeDepois || !soMotor && perde(normais++, feitas)) return "NO DATA\r\r>"
        fun b(v: Double) = "%02X".format(v.roundToInt())
        val r = when (comando) {
            "0100" -> if (soMotor) "4100BE3EA813" else "4100BE3EA813\r410080000000"
            "0120" -> "412080000001"; "0140" -> "414014000000"
            "0103" -> "41030200"; "0104" -> "4104" + b(l.cargaPct!! * 2.55); "010B" -> "410B" + b(l.mapKpa!!)
            "010C" -> "410C%04X".format((l.rpm!! * 4).roundToInt()); "010D" -> "410D" + b(l.velocidadeKmH!!)
            "010F" -> "410F52"; "0144" -> "41448000"; "0146" -> "414646"; "0105" -> "410582"; "0106" -> "410680"; "0107" -> "41077A"; "0142" -> "414236B0"
            else -> "NO DATA"
        }
        return "$r\r\r>"
    }
}

/** O app em volta: lê, calcula e faz a busca, como no celular. Sem [guardado], a busca está desligada. */
private class AppFalso(val carro: CarroELeitor, var guardado: EstadoBusca?, val ate: Long, val calculo: MotorConsumo = novoMotor()) : AmbienteColeta {
    val linhas = mutableListOf<String>()
    val leituras = mutableListOf<Leitura>()
    var quedas = 0
    /** O maior intervalo entre duas leituras que servem para a conta, sem contar quedas da conexão nem reinícios do leitor. */
    var maiorVao = 0L
    private var reinicios = 0
    private var ultimaBoa: Long? = null
    private var busca: BuscaMistura? = null
    private var ultima: Leitura? = null

    override val ativo get() = carro.t < ate
    override fun agora() = carro.t
    override fun relogio() = INICIO + carro.t
    override fun dormir(ms: Long) { carro.t += ms }
    override fun conectar(): Canal {
        if (carro.semEnergia && !carro.ignicao(carro.t)) { carro.t += 10_000; throw IOException("fora de alcance") }
        carro.t += 1_500; busca = guardado?.let { e -> BuscaMistura(e, ::relogio) { n, l -> guardado = EstadoBusca.ler(n.texto()); l?.let { linhas += it } } }
        return carro
    }
    override fun desconectar() { if (ativo) quedas++ else busca?.encerrar(); busca = null; ultimaBoa = null; ultima = null }
    override fun centralLigada() = true
    override fun desdeMotorMs() = calculo.estado.ultimoMotorMs?.let { relogio() - it }
    override fun mudou(fase: Fase, erro: IOException?) = Unit
    override fun leitura(l: Leitura): Boolean {
        leituras += l; ultima = l
        if (carro.reinicios != reinicios) { reinicios = carro.reinicios; ultimaBoa = null }
        if (l.velocidadeKmH != null && l.rpm != null && l.mapKpa != null) { ultimaBoa?.let { maiorVao = maxOf(maiorVao, l.tMs - it) }; ultimaBoa = l.tMs }
        return calculo.processar(l).painel.estado !in setOf(EstadoMotor.DESLIGADO, EstadoMotor.SEM_DADOS)
    }
    override fun entreLeituras(cliente: ClienteElm, leitor: String) { val l = ultima ?: return; ultima = null; busca?.passo(l, cliente) { "etanol=34.0" } }
    fun rodar() = apply { CicloColeta(this).executar() }

    companion object {
        const val INICIO = 1_800_000_000_000L
        fun novoMotor() = MotorConsumo(Carro(1, "x", 58.0), EstadoCarro(tanque = Tanque(40.0, 0.34, 6.0)))
    }
}

class BuscaMisturaTest {
    private fun app(c: CarroELeitor, min: Int = 20, e: EstadoBusca? = EstadoBusca()) = AppFalso(c, e, min * MIN).rodar()

    /** O que o carro realmente rodou e gastou até o fim do teste. */
    private fun verdade(c: CarroELeitor, ate: Long): Pair<Double, Double> {
        var km = 0.0; var litros = 0.0
        for (t in 0 until ate step 20) c.real(t).let { km += it.velocidadeKmH!! * 20 / 3.6e6; litros += CalculadoraConsumo.vazao(it, 0.34, 2.0, 1.0).litrosHora!! * 20 / 3.6e6 }
        return km to litros
    }

    private val defeitos = mapOf<String, () -> CarroELeitor>(
        "bom" to { CarroELeitor() },
        "motor recusa tudo" to { CarroELeitor(responde = emptySet()) },
        "leitor recusa o endereco" to { CarroELeitor(recusa = true) },
        "leitor fica preso no motor" to { CarroELeitor(prende = true) },
        "leitor trava em uma pergunta" to { CarroELeitor(trava = { it == "2103" }) },
        "leitor trava em todas" to { CarroELeitor(trava = { true }) },
        "leitor trava na leitura seguinte" to { CarroELeitor(travaDepois = true) },
        "leitor demora em uma pergunta" to { CarroELeitor(demora = { it == "2102" }) },
        "leitor demora em todas" to { CarroELeitor(demora = { true }) },
        "leitor perde respostas soltas" to { CarroELeitor(perde = { n, _ -> n % 83 == 5 }) },
        "leitor perde respostas por causa da busca" to { CarroELeitor(perde = { n, b -> b > 0 && n % 9 == 0 }) },
        "leitor perde a leitura depois de cada pergunta" to { CarroELeitor(perdeDepois = true) },
        "outra rede" to { CarroELeitor(rede = "5") },
    )

    @Test fun `RF15 BM01 com as mesmas leituras o resultado nao depende da busca`() {
        for ((nome, carro) in defeitos) {
            val com = app(carro())
            val sem = AppFalso.novoMotor().also { m -> com.leituras.forEach { m.processar(it) } }
            assertEquals(nome, sem.painel, com.calculo.painel); assertEquals(nome, sem.estado, com.calculo.estado)
            // Nada do que o motor responde à busca vira leitura.
            assertTrue(nome, com.leituras.all { it.etanolPct == null }); assertEquals(nome, OrigemMistura.ESTIMATIVA, com.calculo.painel.origemMistura)
            assertEquals(nome, 34.0, com.calculo.painel.etanolPct, 1e-9)
        }
    }

    @Test fun `RF15 BM01 BM04 com qualquer leitor o consumo continua certo`() {
        for ((nome, carro) in defeitos) {
            val c = carro(); val a = app(c); val (km, litros) = verdade(c, 20 * MIN); val p = a.calculo.painel.a
            // Cada queda da conexão custa até 15 s, como já custava sem a busca.
            val folga = 0.004 + 0.02 * a.quedas
            assertEquals("$nome: km", km, p.km, km * folga); assertEquals("$nome: litros", litros, p.litros, litros * (folga + 0.006))
            assertEquals("$nome: km/L", km / litros, p.mediaKmL!!, km / litros * 0.015)
            assertTrue("$nome: a leitura parou", 20 * MIN - (a.leituras.last().tMs - AppFalso.INICIO) < 3 * S)
        }
    }

    @Test fun `RNF05 BM02 so pergunta o que esta na lista e com o carro parado`() {
        assertEquals(66, FABRICANTE.size)
        assertTrue(FABRICANTE.all { Regex("21[0-9A-F]{2}|22[0-9A-F]{4}").matches(it) })
        for (c in FABRICANTE + "ATSH7E0") { assertTrue(c, PoliticaComandos.permitido(c, true)); assertFalse(c, PoliticaComandos.permitido(c, false)) }
        // Nem parado: sessão, reinício, apagar falhas, senha, gravação, testes, outros endereços e leituras fora da lista.
        for (c in listOf("1003", "1101", "04", "14FFFFFF", "2701", "2E0052FF", "3B01", "2F0001", "3001", "3101", "3400", "85", "2109", "22F190", "2100FF", "ATSH7E1", "ATSH7C6", "ATMA", "ATCRA7E8"))
            assertFalse(c, PoliticaComandos.permitido(c, true))
        assertTrue(PoliticaComandos.permitido("ATSH7DF", false)) // voltar ao padrão pode sempre
        for ((nome, carro) in defeitos) {
            val c = carro(); app(c, 40)
            // A velocidade é conferida logo antes. O carro pode sair nesse décimo de segundo, mas ainda quase parado.
            c.busca.forEach { assertTrue("$nome: ${it.comando} a ${it.real} km/h", it.real < 1.5) }
            // As leituras do consumo nunca saem com o endereço do motor.
            c.pedidos.filter { it.comando in setOf("010D", "010C", "010B", "0103") }.forEach { assertFalse(nome, it.soMotor) }
        }
    }

    @Test fun `RF15 BM03 nunca fica mais de 5 s sem uma leitura normal`() {
        for ((nome, carro) in defeitos) app(carro(), 60).let { assertTrue("$nome: ${it.maiorVao} ms", it.maiorVao <= 5 * S) }
    }

    @Test fun `RF15 as duas primeiras rodadas perguntam tudo e as outras so o que o motor responde`() {
        val c = CarroELeitor(); val a = app(c, 120)
        val e = a.guardado!!
        assertNull(e.fim); assertEquals(0, e.falhas); assertEquals(setOf("2101", "2102", "2118"), e.aceitas.filter { it in FABRICANTE }.toSet())
        assertTrue("${e.rodadas} rodadas", e.rodadas >= 4)
        val porRodada = a.linhas.map { it.split(";") }.groupBy({ it[1].toInt() }, { it[2] })
        for (r in 1..2) assertEquals("rodada $r", PerguntasMotor.fabricante, porRodada[r]!!.filter { it in FABRICANTE })
        for (r in 3..e.rodadas) assertEquals("rodada $r", listOf("2101", "2102", "2118"), porRodada[r]!!.filter { it in FABRICANTE })
        // Cada rodada começa com a situação do tanque, e uma linha basta para achar a hora, a pergunta e a resposta.
        assertTrue(porRodada.values.all { it.first() == "contexto" })
        val l = a.linhas.first { ";2101;" in it }.split(";")
        assertEquals("01A 0:6101AABBCC 1:0102030405 2:A1A2A3A4A5A6A7", l[6]); assertEquals("850.0", l[3]); assertEquals("31.0", l[4]); assertEquals("42.0", l[5])
        // Entre o fim de uma rodada e a seguinte passam 20 min.
        val t = a.linhas.map { it.split(";") }.groupBy({ it[1].toInt() }, { it[0].toLong() })
        for (r in 2..e.rodadas) assertTrue("rodada $r", t[r]!!.first() - t[r - 1]!!.last() >= 20 * MIN)
    }

    @Test fun `RF15 BM05 continua de onde parou depois de fechar o app`() {
        val c = CarroELeitor(); var e = EstadoBusca(); val feitas = mutableListOf<String>()
        // O app fecha e abre a cada 50 s, no meio das paradas. O estado passa por texto, como no arquivo.
        for (i in 1..40) {
            val a = AppFalso(c, EstadoBusca.ler(e.texto()), c.t + 50 * S).rodar()
            e = a.guardado!!; feitas += a.linhas.map { it.split(";") }.filter { it[1] == "1" && it[2] in FABRICANTE }.map { it[2] }
            if (e.rodadas > 0) break
        }
        assertEquals(1, e.rodadas); assertEquals(PerguntasMotor.fabricante, feitas)
    }

    @Test fun `RF15 desligar e ligar a busca pergunta tudo de novo se algo deu errado`() {
        val bom = EstadoBusca("2104", 3, 9, setOf("2101")); assertEquals(bom, bom.recomecado())
        for (e in listOf(bom.copy(fim = FimBusca.SEM_RESPOSTA), bom.copy(falhas = 1), bom.copy(puladas = setOf("2102")))) assertEquals(EstadoBusca(aceitas = setOf("2101")), e.recomecado())
    }

    @Test fun `RNF10 o simulador responde a busca, e so quando a pergunta vai ao motor`() {
        var t = 0L; val canal = CanalSimulado({ t += 50; t }, 61.0); val cliente = ClienteElm(canal)
        var e = EstadoBusca(); val linhas = mutableListOf<String>()
        val b = BuscaMistura(e, { t }) { n, l -> e = n; l?.let { linhas += it } }
        assertFalse(RespostaElm.aceitou("2101", canal.perguntar("2101")))
        val coletor = Coletor(cliente, cliente.declarados()) { t }
        while (e.rodadas == 0 && t < 30 * MIN) { val l = coletor.ler(); b.passo(l, cliente) { "" } }
        assertEquals(setOf("2101", "22E005"), e.aceitas.filter { it in FABRICANTE }.toSet())
        assertTrue(linhas.any { it.endsWith(";62E0059C00") }) // 61% de 255 = 156 = 9C
    }

    @Test fun `RF15 o estado guardado sobrevive a um arquivo estragado`() {
        val e = EstadoBusca("2104", 3, 1_800_000_000_000, setOf("0105", "2101"), setOf("2103"), "2105", 1_800_000_000_001, 1, FimBusca.TRAVOU)
        assertEquals(e, EstadoBusca.ler(e.texto())); assertEquals(EstadoBusca(), EstadoBusca.ler(EstadoBusca().texto()))
        for (s in listOf(null, "", "lixo", "rodadas=x", "fim=NAO_EXISTE", e.texto().take(20))) EstadoBusca.ler(s)
        assertEquals(EstadoBusca(), EstadoBusca.ler("rodadas=x;falhas=;fim=NAO_EXISTE"))
    }

    /** Uma viagem de 20 min que começa 50 min depois da anterior. */
    private fun outraViagem(c: CarroELeitor, e: EstadoBusca?) = AppFalso(c, e, (c.t + 50 * MIN).also { c.t = it } + 20 * MIN).rodar()

    @Test fun `RF15 BM04 leitor que recusa ou trava desliga a busca na segunda falha, uma por viagem`() {
        for ((nome, carro, fim) in listOf(
            Triple("recusa", { CarroELeitor(recusa = true) }, FimBusca.RECUSADA),
            Triple("preso", { CarroELeitor(prende = true) }, FimBusca.TRAVOU),
            Triple("trava", { CarroELeitor(trava = { true }) }, FimBusca.TRAVOU),
            Triple("trava depois", { CarroELeitor(travaDepois = true) }, FimBusca.TRAVOU),
        )) {
            val c = carro(); val um = app(c, 20)
            assertEquals(nome, 1, um.guardado!!.falhas); assertNull(nome, um.guardado!!.fim); assertNull(nome, um.guardado!!.suspeita)
            assertTrue("$nome: ${um.quedas} quedas", um.quedas <= 1); assertTrue(nome, c.busca.size <= 1)
            // Nem outra conexão na mesma hora faz a busca insistir.
            val antes = c.busca.size; assertEquals(nome, um.guardado, AppFalso(c, um.guardado, c.t + 5 * MIN).rodar().guardado); assertEquals(nome, antes, c.busca.size)
            val dois = outraViagem(c, um.guardado)
            assertEquals(nome, 2, dois.guardado!!.falhas); assertEquals(nome, fim, dois.guardado!!.fim); assertTrue(nome, dois.quedas <= 1)
            // A pergunta que travou não se repete.
            assertEquals(nome, c.busca.map { it.comando }.distinct().size, c.busca.size)
            // Desligada, não pergunta mais nada.
            val feitas = c.busca.size; outraViagem(c, dois.guardado); assertEquals(nome, feitas, c.busca.size)
        }
    }

    @Test fun `RF15 BM04 uma pergunta que demora e pulada e a busca espera a proxima viagem`() {
        val c = CarroELeitor(demora = { it == "2102" })
        val um = app(c, 20)
        assertEquals("2102", c.busca.last().comando); assertEquals(setOf("2102"), um.guardado!!.puladas); assertEquals(0, um.guardado!!.falhas)
        val dois = AppFalso(c, um.guardado, c.t + 90 * MIN).rodar()
        assertEquals(1, c.busca.count { it.comando == "2102" }); assertTrue(dois.guardado!!.rodadas >= 2); assertNull(dois.guardado!!.fim)
    }

    @Test fun `RF15 BM04 para na terceira leitura que a busca faz perder`() {
        val c = CarroELeitor(perdeDepois = true); val a = app(c, 60)
        assertEquals(3, c.busca.size); assertEquals(0, a.guardado!!.falhas)
        // Na viagem seguinte tenta de novo, a partir da próxima pergunta.
        outraViagem(c, a.guardado)
        assertEquals(listOf("2100", "2101", "2102", "2103", "2104", "2105"), c.busca.map { it.comando })
        // Perdas soltas, que já acontecem sem a busca, não a impedem de terminar.
        val solto = CarroELeitor(perde = { n, _ -> n % 400 == 5 }); assertTrue(app(solto, 60).guardado!!.rodadas >= 1)
    }

    @Test fun `RF15 pergunta so com 10 leituras boas seguidas e 3 com o carro parado`() {
        val c = CarroELeitor(); val cliente = ClienteElm(c)
        val b = BuscaMistura(EstadoBusca(), { 0L }) { _, _ -> }
        /** Quantas vezes a busca falou com o leitor ao receber estas leituras, todas com a velocidade [v]. */
        fun falou(n: Int, v: Double?, mapa: Double? = 31.0): Int {
            val antes = c.pedidos.size
            repeat(n) { b.passo(Leitura(0, v, 850.0, mapKpa = mapa), cliente) { "" } }
            return c.pedidos.drop(antes).count { it.comando == "ATDPN" || it.comando == "ATSH7E0" }
        }
        assertEquals(0, falou(30, 0.0)) // o leitor ainda não leu a velocidade: não há prova de que está parado
        cliente.ler(Pid.VELOCIDADE)
        falou(1, 0.0, null)
        assertEquals(0, falou(9, 0.0)); assertEquals(1, falou(1, 0.0)) // primeiro confere a rede
        assertEquals(4, falou(4, 0.0)) // uma pergunta por leitura
        for (perdida in listOf<() -> Int>({ falou(1, 0.0, null) }, { falou(1, null) })) { assertEquals(0, perdida()); assertEquals(0, falou(9, 0.0)); assertEquals(2, falou(2, 0.0)) }
        // O carro saiu depois da última leitura, que ainda dizia zero: a velocidade é conferida de novo, e a pergunta não sai.
        c.t = 41 * S; assertEquals(0, falou(1, 0.0)); assertFalse(cliente.carroParado)
        c.t = 120 * S; cliente.ler(Pid.VELOCIDADE)
        // Andou e parou: as leituras são boas, mas espera 3 com o carro parado.
        assertEquals(0, falou(20, 30.0)); assertEquals(0, falou(2, 0.0)); assertEquals(1, falou(1, 0.0))
    }

    @Test fun `RF15 descansa entre rodadas mas um relogio acertado nao prende a busca`() {
        val agora = AppFalso.INICIO
        for ((espera, pergunta) in listOf(0L to true, agora - 1 to true, agora + 30 * MIN to false, agora + 10 * 24 * 60 * MIN to true)) {
            val c = CarroELeitor(); app(c, 2, EstadoBusca(rodadas = 1, esperaAteMs = espera, aceitas = setOf("2101")))
            assertEquals("espera ate $espera", pergunta, c.busca.isNotEmpty())
        }
    }

    @Test fun `RF15 desligar a ignicao no meio da busca nao e falha do leitor`() {
        // Cada viagem termina com a busca em andamento. Em alguns carros, o leitor desliga junto.
        for (semEnergia in listOf(false, true)) for (ms in 15 * S..18 * S step 130) {
            val c = CarroELeitor(semEnergia = semEnergia, ignicao = { it % (10 * MIN) !in 4 * MIN + ms..8 * MIN })
            val e = app(c, 60).guardado!!; val caso = "ignicao cortada aos $ms ms, semEnergia=$semEnergia"
            assertEquals(caso, 0, e.falhas); assertNull(caso, e.fim); assertEquals(caso, emptySet<String>(), e.puladas); assertTrue(caso, e.rodadas >= 1)
        }
    }

    @Test fun `RF15 desiste quando o motor nao responde a nada ou a rede e outra`() {
        val c = CarroELeitor(responde = emptySet()); val a = app(c, 120)
        assertEquals(FimBusca.SEM_RESPOSTA, a.guardado!!.fim); assertEquals(2 * 66, c.busca.size)
        for (rede in listOf("5", "A3", "7", "A9")) { val o = CarroELeitor(rede = rede); assertEquals(rede, FimBusca.OUTRA_REDE, app(o).guardado!!.fim); assertTrue(o.pedidos.none { it.comando.startsWith("ATSH") }) }
        for (rede in listOf("6", "A6", "8", "A8")) assertNull(rede, app(CarroELeitor(rede = rede)).guardado!!.fim)
        // Um leitor que não sabe dizer a rede conta como recusa, não como outra rede.
        assertEquals(1, app(CarroELeitor(rede = "?")).guardado!!.falhas)
    }

    @Test fun `RF15 com a busca desligada o carro nao recebe nada novo`() {
        val c = CarroELeitor(); app(c, 20, null)
        assertTrue(c.pedidos.none { it.comando in FABRICANTE || it.comando.startsWith("ATSH") || it.comando == "ATDPN" })
    }

    @Test fun `RF15 o motorista sabe em que ponto esta a busca`() {
        assertEquals("O app ainda não perguntou ao motor. Ele tenta sozinho quando o carro para.", EstadoBusca().resumo())
        assertEquals("Primeira rodada: 2 de 66 perguntas.", EstadoBusca("2101").resumo())
        assertEquals("Primeira rodada: 0 de 66 perguntas.", EstadoBusca("0105").resumo())
        assertEquals("O motor não respondeu a nenhuma das 66 perguntas. O app vai tentar mais uma vez.", EstadoBusca(rodadas = 1, aceitas = setOf("0105")).resumo())
        val boa = EstadoBusca(rodadas = 1, aceitas = setOf("0105", "2101", "2118"))
        assertEquals("O motor respondeu a 2 de 66 perguntas. 1 rodada guardada.\nEnvie as respostas depois de 2 ou 3 abastecimentos com misturas bem diferentes.", boa.resumo())
        assertTrue("5 rodadas guardadas." in boa.copy(rodadas = 5).resumo())
        for (f in FimBusca.entries) assertTrue(EstadoBusca(fim = f).resumo().endsWith("O app continua com a estimativa pelos abastecimentos."))
    }
}
