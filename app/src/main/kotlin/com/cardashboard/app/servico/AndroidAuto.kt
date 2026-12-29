package com.cardashboard.app.servico

import android.content.Context
import android.net.Uri
import android.os.SystemClock

/** Estado oficial da conexão com o carro, informado pelo app Android Auto (mesma fonte do CarConnection do Google). */
object AndroidAuto {
    const val MUDANCA = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
    private const val COLUNA = "CarConnectionState"
    private const val PROJECAO = 2
    private val ENDERECO = Uri.parse("content://androidx.car.app.connection")

    @Volatile private var valor = false
    @Volatile private var vistoMs = 0L

    fun mudou() { vistoMs = 0 }

    /** Consulta outro app: não chamar na linha principal. */
    fun conectado(c: Context): Boolean {
        val agora = SystemClock.elapsedRealtime()
        if (vistoMs != 0L && agora - vistoMs < 8_000) return valor
        val antes = valor
        valor = try {
            c.contentResolver.query(ENDERECO, arrayOf(COLUNA), null, null, null)?.use {
                val i = it.getColumnIndex(COLUNA)
                i >= 0 && it.moveToFirst() && it.getInt(i) == PROJECAO
            } ?: false
        } catch (_: RuntimeException) { false }
        vistoMs = agora
        if (valor != antes) Diario.anotar(if (valor) "Android Auto conectado" else "Android Auto desconectado")
        return valor
    }
}
