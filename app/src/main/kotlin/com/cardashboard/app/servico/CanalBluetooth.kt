package com.cardashboard.app.servico

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.os.SystemClock
import com.cardashboard.nucleo.obd.Canal
import java.io.Closeable
import java.io.IOException
import java.util.UUID

/** Bluetooth clássico (SPP), usado pelos ELM327 comuns. */
class CanalBluetooth private constructor(private val socket: BluetoothSocket) : Canal, Closeable {
    private val entrada = socket.inputStream
    private val saida = socket.outputStream

    override fun perguntar(comando: String): String {
        while (entrada.available() > 0) entrada.read() // descarta sobra da resposta anterior
        saida.write("$comando\r".toByteArray(Charsets.US_ASCII)); saida.flush()
        // A primeira consulta procura o protocolo do carro e demora mais.
        val limite = SystemClock.elapsedRealtime() + if (comando == "0100") 15_000 else 5_000
        val sb = StringBuilder()
        while (SystemClock.elapsedRealtime() < limite) {
            if (entrada.available() == 0) { Thread.sleep(4); continue }
            val b = entrada.read()
            if (b < 0) throw IOException("O leitor encerrou a conexão")
            if (b == '>'.code) return sb.toString()
            sb.append(b.toChar())
        }
        throw IOException("O leitor não respondeu")
    }

    override fun close() { try { socket.close() } catch (_: IOException) { } }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        /** Tenta a conexão segura e depois a simples, exigida por alguns leitores baratos. */
        @SuppressLint("MissingPermission")
        fun conectar(d: BluetoothDevice): CanalBluetooth {
            var erro: IOException? = null
            for (abrir in listOf<() -> BluetoothSocket>({ d.createRfcommSocketToServiceRecord(SPP) }, { d.createInsecureRfcommSocketToServiceRecord(SPP) })) {
                val s = abrir()
                try { s.connect(); return CanalBluetooth(s) } catch (e: IOException) { erro = e; try { s.close() } catch (_: IOException) { } }
            }
            throw erro!!
        }
    }
}
