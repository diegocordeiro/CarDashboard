package com.cardashboard.app.servico

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.SystemClock
import com.cardashboard.nucleo.obd.Canal
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Bluetooth clássico (SPP), usado pelos ELM327 comuns. */
class CanalBluetooth private constructor(private val socket: BluetoothSocket) : Canal, Closeable {
    private val entrada = socket.inputStream
    private val saida = socket.outputStream

    override fun perguntar(comando: String): String = comPrazo(socket, 25_000) {
        escrever(comando)
        // Ao procurar o protocolo do carro, na primeira consulta ou depois de uma pausa, o leitor demora mais.
        lerAtePronto(if (comando == "0100") LENTO_MS else 5_000, LENTO_MS) ?: throw IOException("O leitor não respondeu a $comando")
    }

    override fun perguntar(comando: String, limiteMs: Long): String? = comPrazo(socket, 25_000) {
        escrever(comando)
        lerAtePronto(limiteMs, limiteMs) ?: run {
            // Qualquer caractere interrompe o que o leitor estiver fazendo, e ele ignora o espaço se já estiver livre.
            saida.write(' '.code); saida.flush()
            lerAtePronto(1_000, 1_000) ?: throw IOException("O leitor travou em $comando")
            null
        }
    }

    private fun escrever(comando: String) {
        while (entrada.available() > 0) entrada.read() // descarta sobra da resposta anterior
        saida.write("$comando\r".toByteArray(Charsets.US_ASCII)); saida.flush()
    }

    /** O texto até o leitor ficar pronto, ou nulo se o prazo acabar antes. [procurandoMs] vale se ele avisar que procura a rede do carro. */
    private fun lerAtePronto(limiteMs: Long, procurandoMs: Long): String? {
        val inicio = SystemClock.elapsedRealtime()
        var limite = inicio + limiteMs
        val sb = StringBuilder()
        while (SystemClock.elapsedRealtime() < limite) {
            if (entrada.available() == 0) { Thread.sleep(4); continue }
            val b = entrada.read()
            if (b < 0) throw IOException("O leitor encerrou a conexão")
            if (b == '>'.code) return sb.toString()
            sb.append(b.toChar())
            if (sb.length == PROCURANDO.length && sb.startsWith(PROCURANDO)) limite = inicio + procurandoMs
        }
        return null
    }

    override fun close() = fechar(socket)

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val LENTO_MS = 15_000L
        private const val PROCURANDO = "SEARCHING"
        private val vigia = Executors.newSingleThreadScheduledExecutor { Thread(it, "vigia-bluetooth").apply { isDaemon = true } }

        /** Conectar e escrever podem ficar presos para sempre quando o leitor some. Fechar o socket os solta. */
        private fun <T> comPrazo(s: BluetoothSocket, ms: Long, f: () -> T): T {
            val alarme = vigia.schedule({ fechar(s) }, ms, TimeUnit.MILLISECONDS)
            try { return f() } finally { alarme.cancel(false) }
        }

        private fun fechar(s: BluetoothSocket) { try { s.close() } catch (_: IOException) { } }

        /**
         * Tenta a conexão segura e depois a simples, exigida por alguns leitores baratos.
         * [aoAbrir] recebe o que fechar para cancelar, inclusive no meio da conexão.
         */
        @SuppressLint("MissingPermission")
        fun conectar(d: BluetoothDevice, aoAbrir: (Closeable) -> Unit): CanalBluetooth {
            var erro: IOException? = null
            for (abrir in listOf<() -> BluetoothSocket>({ d.createRfcommSocketToServiceRecord(SPP) }, { d.createInsecureRfcommSocketToServiceRecord(SPP) })) {
                val s = abrir()
                aoAbrir(Closeable { fechar(s) })
                try { comPrazo(s, 15_000) { s.connect() }; return CanalBluetooth(s) } catch (e: IOException) { erro = e; fechar(s) }
            }
            throw erro!!
        }
    }
}
