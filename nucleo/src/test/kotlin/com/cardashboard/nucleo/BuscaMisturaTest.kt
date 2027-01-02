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
private const val INICIO = 1_800_000_000_000L
private val FABRICANTE = PerguntasMotor.fabricante.toSet()

/** Uma ix35 em um trajeto de 2 min que se repete (40 s parada, depois anda) e um ELM327 com o defeito que o teste escolher. */
private class CarroELeitor(
    val responde: Set<String> = setOf("2101", "2102", "2118"),
    /** Responde "?" ao endereço do motor. */
    val recusa: Boolean = false,
    /** Aceita o endereço do motor, mas não confirma a volta ao padrão. */
    val semVolta: Boolean = false,
    /** Diz OK para voltar ao endereço padrão, mas continua preso no motor e só um ATZ resolve. */
    val prende: Boolean = false,
    /** Trava neste comando. A conexão cai, e ele fica mudo por [mudoMs]. */
    val trava: (String) -> Boolean = { false },
    /** Responde à pergunta e trava na leitura normal seguinte. */
    val travaDepois: Boolean = false,
    val mudoMs: Long = 0,
    /** Mudo, mas ainda aceitando a conexão Bluetooth. */
    val mudoConecta: Boolean = false,
    /** Não termina a tempo, mas aceita ser interrompido. */
    val demora: (String) -> Boolean = { false },
    /** Se a leitura normal de número n se perde, e quantas perguntas da busca já foram feitas. */
    val perde: (Int, Int) -> Boolean = { _, _ -> false },
    /** Perde a primeira leitura normal depois de cada pergunta da busca. */
    val perdeDepois: Boolean = false,
    /** A tomada do leitor desliga junto com a ignição, e a conexão cai. */
    val semEnergia: Boolean = false,
    val rede: String = "A6",
    /** Quando a ignição está ligada. */
    val ignicao: (Long) -> Boolean = { true },
    /** O carro diz há quanto tempo o motor está ligado. */
    val dizTempo: Boolean = true,
) : Canal {
    /** [noMotor]: pergunta da busca, feita só ao motor. */
    class Pedido(val t: Long, val comando: String, val real: Double, val noMotor: Boolean)

    var t = 0L
    /** Tudo que não é leitura normal. */
    val pedidos = mutableListOf<Pedido>()
    val busca get() = pedidos.filter { it.noMotor }
    /** Há quantos segundos o motor está ligado, quando não segue [ignicao]. */
    var motorHaS: Long? = null
    var travas = 0
    var reinicios = 0
    /** Leituras normais que saíram com o endereço do motor. Tem que ser sempre zero. */
    var normaisNoMotor = 0
    private var mudoAte = 0L
    private var soMotor = false
    private var preso = false
    private var procurando = false
    private var normais = 0
    private var feitas = 0
    private var acabouDePerguntar = false

    val fora get() = semEnergia && !ignicao(t) || t < mudoAte && !mudoConecta

    fun real(em: Long): Leitura {
        val s = em / 1000.0 % 120
        val v = when { s < 40 -> 0.0; s < 50 -> (s - 40) * 5; s < 105 -> 50 + 4 * sin(s / 4); else -> (50 * (120 - s) / 15).coerceIn(0.0, 50.0) }
        return Leitura(em, v, if (v == 0.0) 850.0 else 1500 + v * 8, mapKpa = if (v == 0.0) 31.0 else 45 + 5 * sin(s / 3), arC = 42.0, lambda = 1.0, cargaPct = 40.0, estadoInjecao = 2)
    }

    private fun ligadoHaS(): Long { var x = t; while (x > 0 && ignicao(x)) x -= 100; return (t - x) / 1000 }

    private fun travar(limiteMs: Long): Nothing { travas++; t += limiteMs + 1_000; mudoAte = t + mudoMs; throw IOException("o leitor travou") }

    override fun perguntar(comando: String): String = perguntar(comando, 5_000) ?: throw IOException("sem resposta")

    override fun perguntar(comando: String, limiteMs: Long): String? {
        val normal = comando in NORMAIS
        val daBusca = soMotor && !comando.startsWith("AT")
        if (normal) { if (soMotor) normaisNoMotor++ } else pedidos += Pedido(t, comando, real(t).velocidadeKmH!!, daBusca)
        if (t < mudoAte || semEnergia && !ignicao(t)) { t += limiteMs; throw IOException("mudo") }
        if (trava(comando)) travar(limiteMs)
        if (comando.startsWith("AT")) {
            t += 40
            return when (comando) {
                "ATZ" -> { t += 900; soMotor = false; preso = false; procurando = true; reinicios++; "ELM327 v2.1" }
                "ATI" -> "ELM327 v2.1"
                "ATDPN" -> rede
                "ATRV" -> "14.1V"
                "ATSH7E0" -> if (recusa) "?" else { soMotor = true; if (prende) preso = true; "OK" }
                "ATSH7DF" -> if (recusa || semVolta) "?" else { soMotor = false; "OK" }
                else -> "OK"
            } + "\r\r>"
        }
        if (daBusca) { feitas++; acabouDePerguntar = true }
        if (comando in FABRICANTE) {
            if (demora(comando)) { t += limiteMs + 200; return null }
            t += 320
            return when {
                !ignicao(t) || !soMotor -> "NO DATA"
                comando in responde -> "01A\r0:" + "%02X".format(comando.take(2).toInt(16) + 0x40) + comando.drop(2) + "AABBCC\r1:0102030405\r2:A1A2A3A4A5A6A7"
                else -> "7F${comando.take(2)}12"
            } + "\r\r>"
        }
        if (procurando && ignicao(t)) { procurando = false; t += 1_500 } // depois de um reinício, procura a rede do carro
        t += 62; val l = real(t); t += 63
        if (!ignicao(t)) { t += if (procurando) 6_000 else 400; return "UNABLE TO CONNECT\r\r>" }
        val depois = acabouDePerguntar && normal
        if (normal) acabouDePerguntar = false
        if (depois && travaDepois) travar(limiteMs)
        if (preso && !soMotor) { t += 200; return "NO DATA\r\r>" }
        if (depois && perdeDepois || normal && perde(normais++, feitas)) return "NO DATA\r\r>"
        fun b(v: Double) = "%02X".format(v.roundToInt())
        val r = when (comando) {
            "0100" -> if (soMotor) "4100BE3EA813" else "4100BE3EA813\r410080000000"
            "0120" -> "412080000001"; "0140" -> "414014000000"
            "0103" -> "41030200"; "0104" -> "4104" + b(l.cargaPct!! * 2.55); "010B" -> "410B" + b(l.mapKpa!!)
            "010C" -> "410C%04X".format((l.rpm!! * 4).roundToInt()); "010D" -> "410D" + b(l.velocidadeKmH!!)
            "011F" -> if (dizTempo) "411F%04X".format(motorHaS ?: ligadoHaS()) else "NO DATA"
            "010F" -> "410F52"; "0144" -> "41448000"; "0146" -> "414646"; "0105" -> "410582"; "0106" -> "410680"; "0107" -> "41077A"; "0142" -> "414236B0"
            else -> "NO DATA"
        }
        return "$r\r\r>"
    }

    private companion object { val NORMAIS = setOf("0103", "0104", "010B", "010C", "010D", "010F", "0144", "0146") }
}

/** O app em volta: lê, calcula e faz a busca, com as mesmas chamadas do serviço de coleta. */
private class AppFalso(
    val carro: CarroELeitor, inicial: EstadoBusca, val ate: Long, val calculo: MotorConsumo = novoMotor(),
    val ligada: (Long) -> Boolean = { true },
    /** Qual carro está em uso no app. */
    val emUso: (Long) -> Int = { 1 },
    /** Instantes em que o cálculo estoura, o Android mata o app ou o teste de sensores começa e perde a conexão. */
    val estouraEm: Long = Long.MAX_VALUE, val morreEm: Long = Long.MAX_VALUE, val testaEm: Long = Long.MAX_VALUE,
) : AmbienteColeta {
    val estados = hashMapOf(1 to inicial, 2 to EstadoBusca())
    val guardado get() = estados[1]!!
    val linhas = mutableListOf<String>()
    val leituras = mutableListOf<Leitura>()
    var quedas = 0
    /** O maior intervalo entre duas leituras que servem para a conta. O segundo não conta quedas da conexão nem reinícios do leitor. */
    var maiorVao = 0L; var maiorVaoNormal = 0L
    private var ultimaBoa: Long? = null
    private var interrompida = false
    private var reinicios = 0
    private var estourou = false
    private var testou = false
    private var busca: BuscaMistura? = null
    private var de = 0

    override val ativo get() = carro.t < ate
    override fun agora() = carro.t
    override fun relogio() = INICIO + carro.t
    override fun dormir(ms: Long) { carro.t += ms }
    override fun conectar(): Canal { if (carro.fora) { carro.t += 10_000; throw IOException("fora de alcance") }; carro.t += 1_500; return carro }
    override fun desconectar() {
        if (carro.t >= morreEm) return // o processo morto não avisa ninguém
        if (ativo) quedas++
        busca?.desconectou(porVontade = !ativo); busca = null; interrompida = true
    }
    override fun centralLigada() = true
    override fun desdeMotorMs() = calculo.estado.ultimoMotorMs?.let { relogio() - it }
    override fun mudou(fase: Fase, erro: IOException?) = Unit

    override fun leitura(l: Leitura): Boolean {
        if (carro.t >= morreEm) throw OutOfMemoryError("o Android fechou o app")
        busca?.leitura(l)
        if (!estourou && carro.t >= estouraEm) { estourou = true; throw IllegalStateException("erro no cálculo") }
        leituras += l
        if (carro.reinicios != reinicios) { reinicios = carro.reinicios; interrompida = true }
        if (l.velocidadeKmH != null && CalculadoraConsumo.vazao(l, 0.34, 2.0, 1.0).litrosHora != null) {
            ultimaBoa?.let { maiorVao = maxOf(maiorVao, l.tMs - it); if (!interrompida) maiorVaoNormal = maxOf(maiorVaoNormal, l.tMs - it) }
            ultimaBoa = l.tMs; interrompida = false
        }
        return calculo.processar(l).painel.estado !in setOf(EstadoMotor.DESLIGADO, EstadoMotor.SEM_DADOS)
    }

    override fun entreLeituras(cliente: ClienteElm, leitor: String) {
        val testar = !testou && carro.t >= testaEm
        val id = emUso(carro.t); val outra = busca == null || de != id
        if (outra && busca?.livre != false) { busca = BuscaMistura(estados[id]!!, ::relogio) { n, l -> estados[id] = n; if (l != null && id == 1) linhas += l }; de = id }
        busca!!.passo(cliente, ligada(carro.t) && !testar && !outra) { "etanol=34.0" }
        if (testar) { if (busca!!.livre) busca = null; testou = true; repeat(40) { cliente.ler(Pid.RPM) }; throw IOException("o Bluetooth caiu no teste") }
    }

    fun rodar(): AppFalso {
        while (ativo) try { CicloColeta(this).executar(); break } catch (_: IllegalStateException) { carro.t += 5_000 } catch (_: OutOfMemoryError) { break }
        return this
    }

    companion object { fun novoMotor() = MotorConsumo(Carro(1, "x", 58.0), EstadoCarro(tanque = Tanque(40.0, 0.34, 6.0))) }
}

class BuscaMisturaTest {
    private fun app(c: CarroELeitor, min: Int = 20, e: EstadoBusca = EstadoBusca()) = AppFalso(c, e, c.t + min * MIN).rodar()

    /** Uma viagem que começa [pausa] min depois da anterior, no começo de uma parada. */
    private fun outraViagem(c: CarroELeitor, e: EstadoBusca, min: Int = 20, pausa: Int = 62): AppFalso { c.t = (c.t / (2 * MIN) + 1) * 2 * MIN + pausa * MIN; return app(c, min, e) }

    /** O que o carro realmente rodou e gastou. */
    private fun verdade(c: CarroELeitor, ate: Long): Pair<Double, Double> {
        var km = 0.0; var litros = 0.0
        for (t in 0 until ate step 20) c.real(t).let { km += it.velocidadeKmH!! * 20 / 3.6e6; litros += CalculadoraConsumo.vazao(it, 0.34, 2.0, 1.0).litrosHora!! * 20 / 3.6e6 }
        return km to litros
    }

    private val defeitos = mapOf<String, () -> CarroELeitor>(
        "bom" to { CarroELeitor() },
        "motor recusa tudo" to { CarroELeitor(responde = emptySet()) },
        "leitor recusa o endereco" to { CarroELeitor(recusa = true) },
        "leitor nao confirma a volta" to { CarroELeitor(semVolta = true) },
        "leitor fica preso no motor" to { CarroELeitor(prende = true) },
        "leitor trava em uma pergunta" to { CarroELeitor(trava = { it == "2103" }) },
        "leitor trava em todas" to { CarroELeitor(trava = { it in FABRICANTE }) },
        "leitor trava na leitura seguinte" to { CarroELeitor(travaDepois = true) },
        "leitor trava ao dizer a rede" to { CarroELeitor(trava = { it == "ATDPN" }) },
        "leitor demora em uma pergunta" to { CarroELeitor(demora = { it == "2102" }) },
        "leitor demora em todas" to { CarroELeitor(demora = { true }) },
        "leitor perde respostas soltas" to { CarroELeitor(perde = { n, _ -> n % 83 == 5 }) },
        "leitor perde respostas por causa da busca" to { CarroELeitor(perde = { n, b -> b > 0 && n % 9 == 0 }) },
        "leitor perde a leitura depois de cada pergunta" to { CarroELeitor(perdeDepois = true) },
        "outra rede" to { CarroELeitor(rede = "5") },
    )

    // O consumo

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
            assertTrue("$nome: ${a.quedas} quedas", a.quedas <= 1)
            assertEquals("$nome: km", km, p.km, km * folga); assertEquals("$nome: litros", litros, p.litros, litros * (folga + 0.006))
            assertEquals("$nome: km/L", km / litros, p.mediaKmL!!, km / litros * 0.015)
            assertTrue("$nome: a leitura parou", 20 * MIN - (a.leituras.last().tMs - INICIO) < 3 * S)
        }
    }

    @Test fun `RF15 BM03 nunca fica mais de 5 s sem uma leitura que sirva, a nao ser nas falhas`() {
        for ((nome, carro) in defeitos) {
            val c = carro(); val a = app(c, 60)
            assertTrue("$nome: ${a.maiorVaoNormal} ms", a.maiorVaoNormal <= 5 * S)
            assertTrue("$nome: ${a.maiorVao} ms com ${c.travas} travas e ${c.reinicios} reinicios", a.maiorVao <= 20 * S && c.travas <= 1 && c.reinicios <= 2 + a.quedas)
        }
    }

    // Só leitura

    @Test fun `RNF05 BM02 so pergunta o que esta na lista e com o carro parado`() {
        assertEquals("2100 2101 2102 2103 2104 2105 2106 2107 2108 210A 210B 210D 210E 2113 2114 2115 2116 2117 2118 2119 211A 211B 211D 2120 2121 2122 2123 2127 21A0 21B3 " +
            "2221A0 22E001 22E002 22E003 22E004 22E005 22E006 22E007 22E009 22E00A 22E00D 22E00E 22E010 22E011 22E013 22E014 22E019 22E01D 22E020 22E021 22E023 22E0F1 22E0F2 " +
            "22ED01 22ED02 22ED03 22ED04 22ED05 22ED06 22ED07 22ED08 22ED13 22ED1D 22ED27 22ED29 22ED94", PerguntasMotor.fabricante.joinToString(" "))
        for (c in FABRICANTE + "ATSH7E0") { assertTrue(c, PoliticaComandos.permitido(c, true)); assertFalse(c, PoliticaComandos.permitido(c, false)) }
        assertTrue(PoliticaComandos.permitido("ATSH7DF", false)) // voltar ao padrão pode sempre
        // Nem parado: sessão, reinício, apagar falhas, senha, gravação, testes, outros endereços e leituras fora da lista.
        for (x in listOf("1003", "1101", "04", "14FFFFFF", "2701", "2E0052FF", "3B01", "2F0001", "3001", "3101", "3400", "85", "2109", "22F190", "2100FF", "ATSH7E1", "ATSH7C6", "ATMA", "ATCRA7E8")) {
            assertFalse(x, PoliticaComandos.permitido(x, true))
            val c = CarroELeitor(); assertThrows(x, ComandoBloqueado::class.java) { ClienteElm(c).perguntarAoMotor(x, 1_500) }
            assertTrue("$x: nem o endereço muda", c.pedidos.isEmpty())
        }
        for ((nome, carro) in defeitos) {
            val c = carro(); app(c, 40)
            // A velocidade é conferida logo antes. O carro pode sair nesse décimo de segundo, mas ainda quase parado.
            c.busca.forEach { assertTrue("$nome: ${it.comando} a ${it.real} km/h", it.real < 1.5) }
            assertEquals("$nome: leituras normais no endereço do motor", 0, c.normaisNoMotor)
        }
    }

    // O leitor faz mal

    @Test fun `RF15 BM04 leitor que trava e demora a voltar trava no maximo duas vezes`() {
        val onde = mapOf<String, (String) -> Boolean>("uma" to { it == "2103" }, "todas" to { it in FABRICANTE }, "rede" to { it == "ATDPN" }, "endereco" to { it == "ATSH7E0" })
        for ((nome, trava) in onde) for (mudo in listOf(0L, 50 * S, 70 * S, 10 * MIN)) for (conecta in listOf(false, true)) {
            val c = CarroELeitor(trava = trava, mudoMs = mudo, mudoConecta = conecta); val caso = "$nome, mudo por ${mudo / S} s, conecta=$conecta"
            var e = app(c, 14).guardado; repeat(6) { e = outraViagem(c, e, 14).guardado }
            if (nome == "uma") { assertEquals(caso, 1, c.travas); assertNull(caso, e.fim); assertEquals(caso, setOf("2103"), e.puladas); assertTrue("$caso: ${e.rodadas}", e.rodadas >= 2) }
            else { assertEquals(caso, 2, c.travas); assertEquals(caso, FimBusca.TRAVOU, e.fim) }
        }
        val c = CarroELeitor(travaDepois = true, mudoMs = 5 * MIN); var e = app(c, 14).guardado; repeat(6) { e = outraViagem(c, e, 14).guardado }
        assertEquals(2, c.travas); assertEquals(FimBusca.TRAVOU, e.fim)
    }

    @Test fun `RF15 BM04 leitor que recusa ou trava desliga a busca na segunda falha, uma por viagem`() {
        for ((nome, carro, fim) in listOf(
            Triple("recusa", { CarroELeitor(recusa = true) }, FimBusca.RECUSADA),
            Triple("sem volta", { CarroELeitor(semVolta = true) }, FimBusca.RECUSADA),
            Triple("preso", { CarroELeitor(prende = true) }, FimBusca.TRAVOU),
            Triple("trava", { CarroELeitor(trava = { it in FABRICANTE }) }, FimBusca.TRAVOU),
            Triple("trava depois", { CarroELeitor(travaDepois = true) }, FimBusca.TRAVOU),
        )) {
            fun mexeu(c: CarroELeitor) = c.pedidos.count { it.comando == "ATSH7E0" }
            val c = carro(); val um = app(c, 20)
            assertEquals(nome, 1, um.guardado.falhas); assertNull(nome, um.guardado.fim); assertNull(nome, um.guardado.suspeita)
            assertTrue("$nome: ${um.quedas} quedas", um.quedas <= 1); val feitas = mexeu(c)
            // Nem outra conexão na mesma hora faz a busca insistir.
            assertEquals(nome, um.guardado, app(c, 5, um.guardado).guardado); assertEquals(nome, feitas, mexeu(c))
            val dois = outraViagem(c, um.guardado)
            assertEquals(nome, fim, dois.guardado.fim); assertEquals(nome, 2, dois.guardado.falhas); assertTrue(nome, dois.quedas <= 1)
            // Desligada, não pergunta mais nada.
            val total = mexeu(c); outraViagem(c, dois.guardado); assertEquals(nome, total, mexeu(c))
        }
        // Sem o endereço do motor, a pergunta iria para o carro todo. Ela não sai.
        val c = CarroELeitor(recusa = true); app(c, 20, EstadoBusca("0142")); assertTrue(c.pedidos.any { it.comando == "ATSH7E0" } && c.pedidos.none { it.comando in FABRICANTE })
    }

    @Test fun `RF15 BM04 uma pergunta que demora e pulada e a busca espera a proxima conexao`() {
        val c = CarroELeitor(demora = { it == "2102" })
        val um = app(c, 20)
        assertEquals("2102", c.busca.last().comando); assertEquals(setOf("2102"), um.guardado.puladas); assertEquals(0, um.guardado.falhas)
        val dois = AppFalso(c, um.guardado, c.t + 90 * MIN).rodar()
        assertEquals(1, c.busca.count { it.comando == "2102" }); assertTrue(dois.guardado.rodadas >= 2); assertNull(dois.guardado.fim)
    }

    @Test fun `RF15 BM04 para na terceira leitura que a busca faz perder`() {
        val c = CarroELeitor(perdeDepois = true); val a = app(c, 60)
        assertEquals(3, c.busca.size); assertEquals(0, a.guardado.falhas)
        // Na conexão seguinte tenta de novo, a partir da próxima pergunta.
        outraViagem(c, a.guardado); assertEquals(PerguntasMotor.todas.take(6), c.busca.map { it.comando })
        // Perdas soltas, que já acontecem sem a busca, não a impedem de terminar.
        val solto = CarroELeitor(perde = { n, _ -> n % 400 == 5 }); assertTrue(app(solto, 60).guardado.rodadas >= 1)
    }

    /** A busca na mão: cada leitura e a hora são escolhidas pelo teste. */
    private class NaMao(val c: CarroELeitor = CarroELeitor(), var e: EstadoBusca = EstadoBusca()) {
        val cliente = ClienteElm(c).also { it.ler(Pid.VELOCIDADE) }
        var agora = INICIO
        private var b = nova()
        private fun nova() = BuscaMistura(e, { agora }) { n, _ -> e = n }
        fun le(v: Double? = 0.0, rpm: Double? = 850.0, map: Double? = 31.0, ar: Double? = 42.0) { c.t = 0; b.leitura(Leitura(agora, v, rpm, mapKpa = map, arC = ar)); b.passo(cliente, true) { "" } }
        fun calado() = le(null, null, null)
        /** Quantas vezes a busca falou com o leitor. */
        val falou get() = c.pedidos.count { it.comando == "ATDPN" || it.comando == "ATSH7E0" }
        /** Lê até sair mais uma pergunta, que fica sem uma leitura depois. */
        fun atePerguntar() { val n = c.busca.size; repeat(20) { if (c.busca.size == n) le() }; assertEquals(n + 1, c.busca.size) }
        fun cair(porVontade: Boolean = false) { b.desconectou(porVontade); b = nova() }
    }

    @Test fun `RF15 BM04 queda na pergunta, ou ate 30 s depois dela, conta como falha`() {
        // Ainda sem uma leitura depois: a culpa é desta pergunta, que não se repete.
        NaMao().run { atePerguntar(); cair(); assertEquals(1, e.falhas); assertEquals(setOf("0100"), e.puladas); assertEquals("0100", e.ultima); assertEquals(INICIO + 60 * MIN, e.esperaAteMs); assertNull(e.fim)
            // Espera 1 h e, na segunda falha, para de vez.
            agora += 60 * MIN - 1; val n = falou; repeat(20) { le() }; assertEquals(n, falou); agora += 1; atePerguntar(); cair(); assertEquals(FimBusca.TRAVOU, e.fim); assertEquals(setOf("0100", "0105"), e.puladas) }
        // Com leituras boas depois, não dá para saber qual pergunta foi.
        for ((ms, falhas) in listOf(0L to 1, 30_000L to 1, 30_001L to 0)) NaMao().run { atePerguntar(); val p = c.busca.size; c.t = 41 * S; agora += 0; e.let { }; repeat(1) { le(v = 30.0) }; assertEquals(p, c.busca.size); agora += ms; cair(); assertEquals("$ms ms", falhas, e.falhas); assertEquals(emptySet<String>(), e.puladas) }
        // O leitor também pode travar ao dizer a rede ou logo depois.
        NaMao().run { repeat(20) { if (falou == 0) le() }; cair(); assertEquals(1, e.falhas); assertEquals(emptySet<String>(), e.puladas) }
        // Uma falha conta uma vez só, mesmo que a conexão caia em seguida.
        for (c in listOf(CarroELeitor(recusa = true), CarroELeitor(semVolta = true))) NaMao(c).run { repeat(20) { if (e.falhas == 0) le() }; cair(); assertEquals(1, e.falhas) }
        // Não é culpa da busca: o app fechou a conexão, a leitura já tinha chegado, o carro já estava calado ou nada foi perguntado.
        NaMao().run { atePerguntar(); cair(porVontade = true); assertEquals(0, e.falhas) }
        NaMao().run { atePerguntar(); val antes = e; BuscaMistura(e, { agora }) { n, _ -> e = n }.desconectou(false); assertEquals(antes, e) }
        NaMao().run { atePerguntar(); le(v = 30.0); calado(); cair(); assertEquals(0, e.falhas) }
        NaMao().run { repeat(8) { le() }; cair(); assertEquals(EstadoBusca(), e) }
    }

    @Test fun `RF15 BM04 silencio depois de uma pergunta reinicia o leitor uma vez so`() {
        for (antes in listOf(0L, 30_000L)) NaMao().run {
            atePerguntar(); if (antes > 0) { le(v = 30.0); agora += antes }
            val z = c.reinicios; repeat(4) { calado() }; assertEquals(z + 1, c.reinicios); assertEquals(1, e.silencios); assertEquals(0, e.falhas)
        }
        // Perder quase tudo ainda não é silêncio.
        for (l in listOf<NaMao.() -> Unit>({ le(v = null, map = null) }, { le(rpm = null, map = null) }, { le(v = null, rpm = null) })) NaMao().run { atePerguntar(); val z = c.reinicios; l(); assertEquals(z, c.reinicios); assertEquals(0, e.silencios) }
        // Sem pergunta há mais de 30 s, um carro calado não é assunto da busca.
        NaMao().run { atePerguntar(); le(v = 30.0); agora += 30_001; val z = c.reinicios; calado(); assertEquals(z, c.reinicios); assertEquals(0, e.silencios) }
    }

    @Test fun `RF15 BM04 quem se calou foi o leitor se o motor nao chegou a ser desligado`() {
        // O carro diz há quanto tempo o motor está ligado. Se não disser, até 15 s é tempo de o leitor voltar, e não de ligar o carro de novo.
        for ((fazMs, motorHaS, falhas) in listOf(
            Triple(2 * S, 600L, 1), Triple(2 * S, 2L, 1), Triple(2 * S, 1L, 0), Triple(5 * MIN, 300L, 1), Triple(5 * MIN, 299L, 0), Triple(9 * 60 * MIN, 30L, 0),
            Triple(0L, null, 1), Triple(15_000L, null, 1), Triple(15_001L, null, 0), Triple(-5 * S, null, 0),
        )) NaMao(CarroELeitor(dizTempo = motorHaS != null)).run {
            val caso = "calado por $fazMs ms, motor ligado ha $motorHaS s"
            atePerguntar(); calado(); agora += fazMs; c.motorHaS = motorHaS; le()
            assertEquals(caso, falhas, e.falhas); assertEquals(caso, if (falhas == 1) setOf("0100") else emptySet(), e.puladas); assertNull(caso, e.suspeita); assertNull(caso, e.fim)
            // Se foi o leitor, espera 1 h. Se foi a ignição, a busca continua.
            val n = c.busca.size; repeat(12) { le() }; assertEquals(caso, falhas == 0, c.busca.size > n)
        }
    }

    @Test fun `RF15 BM04 tres silencios sem nenhuma pergunta boa no meio desligam a busca`() {
        fun NaMao.desligaECala() { atePerguntar(); calado(); agora += MIN; c.motorHaS = 0 }
        NaMao().run { repeat(3) { assertNull(e.fim); desligaECala() }; assertEquals(FimBusca.TRAVOU, e.fim) }
        // Uma viagem por vez, com perguntas boas antes de desligar a ignição, nunca chega lá.
        NaMao().run { repeat(20) { atePerguntar(); le(); desligaECala(); le() }; assertNull(e.fim); assertEquals(0, e.falhas); assertEquals(emptySet<String>(), e.puladas) }
    }

    // O leitor não tem culpa

    @Test fun `RF15 desligar a ignicao no meio da busca nao e falha do leitor`() {
        // Cada viagem termina com a busca em andamento, em um instante diferente.
        for (ms in 15 * S..18 * S step 130) for (diz in listOf(true, false)) {
            val c = CarroELeitor(dizTempo = diz, ignicao = { it % (70 * MIN) !in 4 * MIN + ms..68 * MIN })
            val e = app(c, 7 * 70).guardado; val caso = "ignicao cortada aos $ms ms, dizTempo=$diz"
            assertEquals(caso, 0, e.falhas); assertNull(caso, e.fim); assertEquals(caso, emptySet<String>(), e.puladas); assertTrue("$caso: ${e.rodadas} rodadas", e.rodadas >= 2)
        }
    }

    @Test fun `RF15 se a tomada desliga com a ignicao, a busca pode parar mas o consumo nao muda`() {
        // A norma da tomada pede energia permanente. Fora dela, desligar o carro no meio da busca parece uma trava.
        // Em viagens de 2 min, para na segunda. Nas de 6 min, costuma terminar as rodadas grandes antes.
        val fins = ((16 * S..36 * S step 2_900) + (241 * S..279 * S step 5_800)).map { corte ->
            fun rodar(ligada: Boolean) = AppFalso(CarroELeitor(semEnergia = true, ignicao = { it % (70 * MIN) !in corte..68 * MIN }), EstadoBusca(), 5 * 70 * MIN, ligada = { ligada }).rodar()
            val com = rodar(true); val a = com.calculo.painel.b; val b = rodar(false).calculo.painel.b
            assertEquals("corte aos $corte ms", b.km, a.km, b.km * 0.005); assertEquals("corte aos $corte ms", b.litros, a.litros, b.litros * 0.005)
            com.guardado.fim
        }
        assertEquals(setOf(null, FimBusca.TRAVOU), fins.toSet())
    }

    @Test fun `RF15 o que acontece no proprio app nao conta como falha do leitor`() {
        fun conferir(caso: String, a: AppFalso) = a.guardado.run { assertEquals(caso, 0 to 0, falhas to silencios); assertNull(caso, fim); assertEquals(caso, emptySet<String>(), puladas); assertTrue(caso, ultima != null || rodadas > 0) }
        for (ms in 12 * S..36 * S step 290) for (volta in listOf(1 * S, 20 * S, 55 * S)) {
            val caso = "aos $ms ms, volta em $volta ms"; val ate = 3 * MIN
            conferir("chave desligada e ligada $caso", AppFalso(CarroELeitor(), EstadoBusca(), ate, ligada = { t -> t !in ms..ms + volta }).rodar())
            conferir("troca de carro $caso", AppFalso(CarroELeitor(), EstadoBusca(), ate, emUso = { t -> if (t in ms..ms + volta) 2 else 1 }).rodar())
            if (volta == 1 * S) {
                conferir("erro no calculo $caso", AppFalso(CarroELeitor(), EstadoBusca(), ate, estouraEm = ms).rodar())
                conferir("queda no teste de sensores $caso", AppFalso(CarroELeitor(), EstadoBusca(), ate, testaEm = ms).rodar())
            }
            // Trocar de carro logo depois de uma pergunta não impede de soltar um leitor que ficou preso.
            val preso = AppFalso(CarroELeitor(prende = true), EstadoBusca(), ate, emUso = { t -> if (t >= ms) 2 else 1 }).rodar()
            assertTrue("preso $caso: ${preso.maiorVao}", preso.maiorVao < 10 * S && ate - (preso.leituras.last { it.velocidadeKmH != null }.tMs - INICIO) < 3 * S)
            val c = CarroELeitor(); val morto = AppFalso(c, EstadoBusca(), ate, morreEm = ms).rodar(); c.t += volta
            conferir("app morto $caso", app(c, 3, EstadoBusca.ler(morto.guardado.texto())))
        }
    }

    // Rodadas

    @Test fun `RF15 as duas primeiras rodadas perguntam tudo e as outras so o que o motor responde`() {
        val c = CarroELeitor(); val a = app(c, 120)
        val e = a.guardado
        assertNull(e.fim); assertEquals(0, e.falhas); assertEquals(setOf("2101", "2102", "2118"), e.aceitas.filter { it in FABRICANTE }.toSet())
        assertTrue("${e.rodadas} rodadas", e.rodadas >= 4)
        val porRodada = a.linhas.map { it.split(";") }.groupBy({ it[1].toInt() }, { it[2] })
        for (r in 1..2) assertEquals("rodada $r", PerguntasMotor.fabricante, porRodada[r]!!.filter { it in FABRICANTE })
        for (r in 3..e.rodadas) assertEquals("rodada $r", listOf("2101", "2102", "2118"), porRodada[r]!!.filter { it in FABRICANTE })
        for (r in 1..e.rodadas) assertEquals("rodada $r", PerguntasMotor.contexto, porRodada[r]!!.filter { it in PerguntasMotor.contexto })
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
            e = a.guardado; feitas += a.linhas.map { it.split(";") }.filter { it[1] == "1" && it[2] in FABRICANTE }.map { it[2] }
            if (e.rodadas > 0) break
        }
        assertEquals(1, e.rodadas); assertEquals(PerguntasMotor.fabricante, feitas)
    }

    @Test fun `RF15 pergunta so com 10 leituras boas seguidas e 3 com o carro parado`() = NaMao().run {
        fun quantas(n: Int, f: NaMao.() -> Unit): Int { val antes = falou; repeat(n) { f() }; return falou - antes }
        le(map = null)
        assertEquals(0, quantas(9) { le() }); assertEquals(1, quantas(1) { le() }) // primeiro confere a rede
        assertEquals(4, quantas(4) { le() }) // uma pergunta por leitura
        // Perder qualquer coisa de que a conta precisa, até o ar de admissão, faz esperar de novo.
        le(v = 30.0) // tira a última pergunta do caminho, para as perdas não contarem contra a busca
        for (perdida in listOf<NaMao.() -> Unit>({ le(map = null) }, { le(v = null) }, { le(rpm = null) }, { le(ar = null) })) {
            assertEquals(0, quantas(1, perdida)); assertEquals(0, quantas(9) { le() }); assertEquals(1, quantas(1) { le() }); le(v = 30.0)
        }
    }

    @Test fun `RF15 a velocidade e conferida de novo antes de cada pergunta`() {
        val c = CarroELeitor(); val cliente = ClienteElm(c); val b = BuscaMistura(EstadoBusca(), { INICIO }) { _, _ -> }
        fun falou(n: Int, v: Double): Int { val antes = c.pedidos.size; repeat(n) { b.leitura(Leitura(0, v, 850.0, mapKpa = 31.0, arC = 42.0)); b.passo(cliente, true) { "" } }; return c.pedidos.drop(antes).count { it.comando == "ATDPN" || it.comando == "ATSH7E0" } }
        assertEquals(0, falou(30, 0.0)) // o leitor ainda não leu a velocidade: não há prova de que está parado
        cliente.ler(Pid.VELOCIDADE); assertEquals(2, falou(2, 0.0))
        // O carro saiu depois da última leitura, que ainda dizia zero.
        c.t = 41 * S; assertEquals(0, falou(1, 0.0)); assertFalse(cliente.carroParado); assertTrue(b.livre)
        c.t = 120 * S; cliente.ler(Pid.VELOCIDADE)
        // Andou e parou: as leituras são boas, mas espera 3 com o carro parado.
        assertEquals(0, falou(20, 30.0)); assertEquals(0, falou(2, 0.0)); assertEquals(1, falou(1, 0.0))
    }

    @Test fun `RF15 descansa entre rodadas mas um relogio acertado nao prende a busca`() {
        for ((espera, pergunta) in listOf(0L to true, INICIO - 1 to true, INICIO + 30 * MIN to false, INICIO + 10 * 24 * 60 * MIN to true)) {
            val c = CarroELeitor(); app(c, 2, EstadoBusca(rodadas = 1, esperaAteMs = espera, aceitas = setOf("2101")))
            assertEquals("espera ate $espera", pergunta, c.busca.isNotEmpty())
        }
    }

    @Test fun `RF15 desiste quando o motor nao responde a nada ou a rede e outra`() {
        val c = CarroELeitor(responde = emptySet()); val a = app(c, 120)
        assertEquals(FimBusca.SEM_RESPOSTA, a.guardado.fim); assertEquals(2 * PerguntasMotor.todas.size, c.busca.size)
        for (rede in listOf("5", "A3", "7", "A9")) { val o = CarroELeitor(rede = rede); assertEquals(rede, FimBusca.OUTRA_REDE, app(o).guardado.fim); assertTrue(o.pedidos.none { it.comando.startsWith("ATSH") }) }
        for (rede in listOf("6", "A6", "8", "A8")) assertNull(rede, app(CarroELeitor(rede = rede)).guardado.fim)
        // Um leitor que não sabe dizer a rede conta como recusa, não como outra rede.
        assertEquals(1, app(CarroELeitor(rede = "?")).guardado.falhas)
    }

    @Test fun `RF15 com a busca desligada o carro nao recebe nada novo`() {
        val c = CarroELeitor(); AppFalso(c, EstadoBusca(), 20 * MIN, ligada = { false }).rodar()
        assertTrue(c.pedidos.none { it.comando in FABRICANTE || it.comando.startsWith("ATSH") || it.comando == "ATDPN" })
    }

    // O que fica guardado e o que a tela diz

    @Test fun `RF15 o estado guardado sobrevive a um arquivo estragado`() {
        val e = EstadoBusca("2104", 3, INICIO, setOf("0105", "2101"), setOf("2103"), 1, 2, FimBusca.TRAVOU)
        // Uma queda em julgamento não vai para o arquivo: se o app fechou no meio, o leitor não tem culpa.
        for (x in listOf(e, e.copy(suspeita = "2105", suspeitaMs = 7))) assertEquals(e, EstadoBusca.ler(x.texto()))
        assertEquals(EstadoBusca(), EstadoBusca.ler(EstadoBusca().texto()))
        for (s in listOf(null, "", "lixo", "rodadas=x;falhas=;fim=NAO_EXISTE", "ultima=04;aceitas=04,2E01")) assertEquals(EstadoBusca(), EstadoBusca.ler(s))
        for (n in 0..e.texto().length) EstadoBusca.ler(e.texto().take(n))
    }

    @Test fun `RF15 desligar e ligar a busca pergunta tudo de novo se algo deu errado`() {
        val bom = EstadoBusca("2104", 3, 9, setOf("2101")); assertEquals(bom, bom.recomecado())
        for (e in listOf(bom.copy(fim = FimBusca.SEM_RESPOSTA), bom.copy(falhas = 1), bom.copy(silencios = 1), bom.copy(puladas = setOf("2102")))) assertEquals(EstadoBusca(aceitas = setOf("2101")), e.recomecado())
    }

    @Test fun `RF15 o motorista sabe em que ponto esta a busca`() {
        fun EstadoBusca.diz() = resumo(INICIO)
        assertEquals("O app ainda não perguntou ao motor. Ele tenta sozinho quando o carro para.", EstadoBusca().diz())
        assertEquals("Primeira rodada: 2 de 66 perguntas.", EstadoBusca("2101").diz())
        assertEquals("Primeira rodada: 0 de 66 perguntas.", EstadoBusca("0105").diz())
        assertEquals("O motor não respondeu a nenhuma das 66 perguntas. O app vai tentar mais uma vez.", EstadoBusca(rodadas = 1, aceitas = setOf("0105")).diz())
        val boa = EstadoBusca(rodadas = 1, aceitas = setOf("0105", "2101", "2118"))
        assertEquals("O motor respondeu a 2 de 66 perguntas. 1 rodada guardada.\nEnvie as respostas depois de 2 ou 3 abastecimentos com misturas bem diferentes.", boa.diz())
        assertTrue("5 rodadas guardadas." in boa.copy(rodadas = 5).diz())
        assertEquals("O motor já respondeu a 2 de 66 perguntas. O app vai perguntar tudo de novo quando o carro parar.", boa.copy(falhas = 2, fim = FimBusca.TRAVOU).recomecado().diz())
        // Enquanto espera por causa do leitor, a tela explica por quê. O descanso normal entre rodadas não é assunto do motorista.
        val espera = EstadoBusca("2101", esperaAteMs = INICIO + MIN)
        assertEquals("Primeira rodada: 2 de 66 perguntas.\nO leitor falhou em uma das perguntas. O app espera 1 h para tentar de novo.", espera.copy(falhas = 1).diz())
        assertEquals(boa.diz(), boa.copy(falhas = 1, esperaAteMs = INICIO + MIN).diz())
        for (e in listOf(espera, espera.copy(falhas = 1, esperaAteMs = INICIO))) assertEquals("Primeira rodada: 2 de 66 perguntas.", e.diz())
        for (f in FimBusca.entries) assertTrue(EstadoBusca(fim = f).diz().endsWith("A busca parou, e o app continua com a estimativa pelos abastecimentos."))
    }

    @Test fun `RNF10 o simulador responde a busca, e so quando a pergunta vai ao motor`() {
        var t = 0L; val canal = CanalSimulado({ t += 50; t }, 61.0); val cliente = ClienteElm(canal)
        var e = EstadoBusca(); val linhas = mutableListOf<String>()
        val b = BuscaMistura(e, { t }) { n, l -> e = n; l?.let { linhas += it } }
        assertFalse(RespostaElm.aceitou("2101", canal.perguntar("2101")))
        val coletor = Coletor(cliente, cliente.declarados()) { t }
        while (e.rodadas == 0 && t < 30 * MIN) { b.leitura(coletor.ler()); b.passo(cliente, true) { "" } }
        assertEquals(setOf("2101", "22E005"), e.aceitas.filter { it in FABRICANTE }.toSet())
        assertTrue(linhas.any { it.endsWith(";62E0059C00") }) // 61% de 255 = 156 = 9C
    }
}
