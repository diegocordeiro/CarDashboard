package com.cardashboard.nucleo.contratos

enum class TipoTrip(val sigla: String, val nome: String) {
    A("A", "Viagem"), B("B", "Tanque"), GERAL("Geral", "Total");

    fun proximo() = entries[(ordinal + 1) % entries.size]
}

enum class Combustivel(val nome: String) { GASOLINA("Gasolina"), PREMIUM("Premium"), ETANOL("Etanol") }

enum class Formula(val nome: String) {
    VAZAO("Vazão de combustível"), MAF("Fluxo de ar (MAF)"), MAP("Pressão do coletor (MAP)"), NENHUMA("Nenhuma")
}

enum class EstadoMotor { ANDANDO, PARADO, CORTE, DESLIGADO, SEM_DADOS }

/** De onde veio o percentual de etanol usado no cálculo. */
enum class OrigemMistura(val nome: String) { CARRO("lida do carro"), ESTIMATIVA("estimativa") }

/** Uma leitura dos sensores. Nulo significa que o carro não informou. */
data class Leitura(
    val tMs: Long,
    val velocidadeKmH: Double? = null,
    val rpm: Double? = null,
    val mafGs: Double? = null,
    val mapKpa: Double? = null,
    /** Ar de admissão, esquentado pelo motor. Só serve para a fórmula MAP. */
    val arC: Double? = null,
    val lambda: Double? = null,
    val vazaoLh: Double? = null,
    val cargaPct: Double? = null,
    val estadoInjecao: Int? = null,
    val nivelTanquePct: Double? = null,
    val etanolPct: Double? = null,
    /** Temperatura fora do carro (RF-23). */
    val externaC: Double? = null,
)

data class Carro(
    val id: Long = 0,
    val nome: String,
    /** Nulo até o motorista informar. Sem ele não há autonomia nem mistura exata. */
    val tanqueL: Double? = null,
    val cilindradaL: Double = 2.0,
    /** Correção dos litros calculados, obtida entre dois tanques cheios (RF-16). */
    val calibracao: Double = 1.0,
    val fatorDistancia: Double = 1.0,
    /** Endereço do Bluetooth da central, usado para reconhecer o carro. */
    val bluetoothCentral: String? = null,
)

data class Trip(
    val km: Double = 0.0,
    val litros: Double = 0.0,
    val custo: Double = 0.0,
    val inicioMs: Long = 0,
    /** Km rodados antes de o app conhecer o preço. Ficam fora do custo por km. */
    val kmSemPreco: Double = 0.0,
) {
    /** km totais / litros totais, nunca a média das leituras (RF-06). */
    val mediaKmL: Double? get() = if (litros >= 0.01 && km >= 0.05) km / litros else null
    val custoPorKm: Double? get() = (km - kmSemPreco).let { if (it >= 0.1) custo / it else null }

    operator fun plus(o: Trip) = copy(km = km + o.km, litros = litros + o.litros, custo = custo + o.custo, kmSemPreco = kmSemPreco + o.kmSemPreco)
    operator fun minus(o: Trip) = copy(
        km = (km - o.km).coerceAtLeast(0.0),
        litros = (litros - o.litros).coerceAtLeast(0.0),
        custo = (custo - o.custo).coerceAtLeast(0.0),
        kmSemPreco = (kmSemPreco - o.kmSemPreco).coerceAtLeast(0.0),
    )
}

/** Temperatura fora do carro, em °C, com a faixa da viagem atual (RF-23). Só informa, sem alerta. */
data class ArExterno(val agoraC: Double? = null, val minC: Double? = null, val maxC: Double? = null, val mediaC: Double? = null)

data class Abastecimento(
    val tMs: Long,
    val litros: Double,
    val combustivel: Combustivel,
    val precoL: Double,
    val encheu: Boolean,
    /** Cópia do percentual vigente no dia. Nunca é recalculada (RF-20). */
    val etanolPct: Double,
)

/** Tudo que as telas precisam em um instante. */
data class Painel(
    val estado: EstadoMotor = EstadoMotor.SEM_DADOS,
    val kmL: Double? = null,
    val litrosHora: Double? = null,
    val formula: Formula = Formula.NENHUMA,
    val a: Trip = Trip(),
    val b: Trip = Trip(),
    val geral: Trip = Trip(),
    val etanolPct: Double = 0.0,
    val origemMistura: OrigemMistura = OrigemMistura.ESTIMATIVA,
    val etanolLidoPct: Double? = null,
    val misturaDivergente: Boolean = false,
    val autonomiaKm: Double? = null,
    val litrosTanque: Double? = null,
    val ar: ArExterno = ArExterno(),
) {
    fun trip(t: TipoTrip) = when (t) { TipoTrip.A -> a; TipoTrip.B -> b; TipoTrip.GERAL -> geral }
}
