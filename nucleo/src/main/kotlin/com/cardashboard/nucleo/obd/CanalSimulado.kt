package com.cardashboard.nucleo.obd

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** ELM327 falso com um trajeto que se repete: parado, anda, desce em corte e para. */
class CanalSimulado(private val relogio: () -> Long, private val etanolPct: Double? = null) : Canal {
    private val inicio = relogio()
    val comandos = mutableListOf<String>()

    var velocidade = 0.0; private set
    var rpm = 0.0; private set
    var maf = 0.0; private set
    private var corte = false
    private var soMotor = false

    private fun atualizar() {
        val s = ((relogio() - inicio) / 1000.0) % 180
        corte = false
        when {
            s < 15 -> { velocidade = 0.0; rpm = 750.0; maf = 3.0 + 0.2 * sin(s) }
            s < 45 -> { velocidade = (s - 15) * 2; rpm = 2200.0; maf = 22.0 }
            s < 130 -> { velocidade = 60 + 8 * sin((s - 45) * PI / 20); rpm = 1800.0; maf = 12 + 5 * sin((s - 45) * PI / 15) }
            s < 150 -> { velocidade = 60 - (s - 130) * 1.5; rpm = 1700.0; maf = 5.0; corte = true }
            else -> { velocidade = (30 - (s - 150) * 1.5).coerceAtLeast(0.0); rpm = 1000.0; maf = 4.0 }
        }
    }

    override fun perguntar(comando: String): String {
        if (comandos.size < 5000) comandos += comando
        atualizar()
        fun b(v: Double) = "%02X".format(v.roundToInt().coerceIn(0, 255))
        fun w(v: Double) = "%04X".format(v.roundToInt().coerceIn(0, 65535))
        val r = when (comando) {
            "ATZ", "ATI" -> "ELM327 v1.5"
            "ATRV" -> "14.1V"
            "ATDPN" -> "A6"
            PoliticaComandos.SO_MOTOR -> { soMotor = true; "OK" }
            PoliticaComandos.TODOS_OS_MODULOS -> { soMotor = false; "OK" }
            "0100" -> "4100" + mapa(0x00)
            "0120" -> "4120" + mapa(0x20)
            "0140" -> "4140" + mapa(0x40)
            "0103" -> "4103" + (if (corte) "0400" else "0200")
            "0104" -> "4104" + b(if (corte) 20.0 else 100.0)
            "010C" -> "410C" + w(rpm * 4)
            "010D" -> "410D" + b(velocidade)
            "010F" -> "410F" + b(76.0 + 12 * sin((relogio() - inicio) / 1000.0 * PI / 60)) // 24 a 48 °C
            "0110" -> "4110" + w(maf * 100)
            "0144" -> "4144" + w(32768.0)
            "0146" -> "4146" + b(70.0 + 3 * sin((relogio() - inicio) / 1000.0 * PI / 300)) // 27 a 33 °C
            "0152" -> if (etanolPct == null) "NO DATA" else "4152" + b(etanolPct * 2.55)
            // Uma central inventada, para a busca da mistura ter o que achar: o etanol está no primeiro byte do 22E005.
            "2101" -> if (soMotor) "00E\r0:6101D9ED7000\r1:" + b(rpm / 40) + b(velocidade) + "000C168D00" else "NO DATA"
            "22E005" -> if (soMotor) "62E005" + b((etanolPct ?: 34.0) * 2.55) + "00" else "NO DATA"
            "0902" -> "014\r0:490201394248\r1:53553030303030\r2:30303030303030"
            else -> if (comando.startsWith("AT")) "OK" else "NO DATA"
        }
        return "$r\r\r>"
    }

    private fun mapa(base: Int): String {
        val pids = setOf(0x03, 0x04, 0x0C, 0x0D, 0x0F, 0x10, 0x20, 0x40, 0x44, 0x46) + (if (etanolPct != null) setOf(0x52) else emptySet())
        var bits = 0L
        for (i in 0 until 32) if (base + i + 1 in pids) bits = bits or (1L shl (31 - i))
        return "%08X".format(bits)
    }
}
