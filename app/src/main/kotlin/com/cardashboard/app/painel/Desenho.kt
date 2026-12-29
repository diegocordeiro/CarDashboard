package com.cardashboard.app.painel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.Painel
import com.cardashboard.nucleo.contratos.TipoTrip
import java.util.Locale

class Cores(val fundo: Int, val texto: Int, val suave: Int, val trilho: Int, val barra: Int, val media: Int, val corte: Int)

val NOITE = Cores(0xFF0A0E12.toInt(), 0xFFF2F5F7.toInt(), 0xFFB7C2CC.toInt(), 0xFF26313B.toInt(), 0xFF4FB3FF.toInt(), 0xFFFFB454.toInt(), 0xFF5FD6B4.toInt())
val DIA = Cores(0xFFFFFFFF.toInt(), 0xFF10161B.toInt(), 0xFF4A5661.toInt(), 0xFFD5DCE2.toInt(), 0xFF0B6BB8.toInt(), 0xFFA34E00.toInt(), 0xFF0B7A5B.toInt())

/** Tons claros: no cartão da tela inicial, o Android Auto reduz a imagem a cerca de um terço da força. */
val CARTAO = Cores(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF36424D.toInt(), 0xFFB8ECFF.toInt(), 0xFFFFD21F.toInt(), 0xFF8DFFD9.toInt())

object Fontes {
    private var media: Typeface? = null
    private var forte: Typeface? = null
    fun media(c: Context): Typeface = media ?: Typeface.createFromAsset(c.assets, "Barlow-Medium.ttf").also { media = it }
    fun forte(c: Context): Typeface = forte ?: Typeface.createFromAsset(c.assets, "Barlow-SemiBold.ttf").also { forte = it }
}

object Formato {
    val BR: Locale = Locale.forLanguageTag("pt-BR")
    fun n(v: Double?, casas: Int = 1): String = if (v == null) "–" else "%,.${casas}f".format(BR, v)
    /** Uma casa enquanto cabe: 42,1 / 263 / 4.079. */
    fun curto(v: Double?): String = n(v, if ((v ?: 0.0) >= 99.95) 0 else 1)
    /** Arredonda para 10 km, porque é uma estimativa. Nulo sem tanque cheio de referência. */
    fun autonomia(p: Painel): String? = p.autonomiaKm?.let { n(Math.round(it / 10) * 10.0, 0) }
    fun reais(v: Double?, casas: Int = 2): String = "R$ " + n(v, casas)
}

/** O que o número grande e a barra mostram em cada estado do motor. */
class Destaque(p: Painel, semDados: String = "Sem dados do carro") {
    val porHora = p.estado == EstadoMotor.PARADO || p.estado == EstadoMotor.CORTE
    val numero = when (p.estado) {
        EstadoMotor.ANDANDO -> Formato.n(p.kmL)
        EstadoMotor.PARADO, EstadoMotor.CORTE -> Formato.n(p.litrosHora)
        else -> "–"
    }
    val unidade = if (porHora) "L/h" else "km/L"
    val maximo = if (p.estado == EstadoMotor.PARADO) 3.0 else 20.0
    val nivel = when (p.estado) {
        EstadoMotor.ANDANDO -> (p.kmL ?: 0.0) / maximo
        EstadoMotor.PARADO -> (p.litrosHora ?: 0.0) / maximo
        EstadoMotor.CORTE -> 1.0
        else -> 0.0
    }.coerceIn(0.0, 1.0).toFloat()
    val corte = p.estado == EstadoMotor.CORTE
    val mostraMedia = p.estado != EstadoMotor.PARADO
    val situacao: String? = when (p.estado) {
        EstadoMotor.PARADO -> "Parado"; EstadoMotor.CORTE -> "Corte de combustível"
        EstadoMotor.DESLIGADO -> "Motor desligado"; EstadoMotor.SEM_DADOS -> semDados; else -> null
    }
}

object Desenho {
    /** Barra com a marca da média. Usada no carro, no widget e no celular. */
    fun barra(c: Canvas, r: RectF, d: Destaque, media: Double?, cores: Cores, p: Paint) {
        val raio = r.height() * 0.18f
        p.style = Paint.Style.FILL
        p.color = cores.trilho; c.drawRoundRect(r, raio, raio, p)
        if (d.nivel > 0) {
            c.save(); c.clipRect(r.left, r.top, r.left + r.width() * d.nivel, r.bottom)
            p.color = if (d.corte) cores.corte else cores.barra; c.drawRoundRect(r, raio, raio, p)
            c.restore()
        }
        if (d.mostraMedia && media != null) {
            val x = r.left + r.width() * (media / d.maximo).coerceIn(0.0, 1.0).toFloat()
            val w = r.height() * 0.1f; val f = r.height() * 0.25f
            p.color = cores.fundo; c.drawRect(x - 2 * w, r.top - f, x + 2 * w, r.bottom + f, p)
            p.color = cores.media; c.drawRoundRect(x - w, r.top - f, x + w, r.bottom + f, w, w, p)
        }
    }

    /**
     * Imagem do cartão de mídia. O Android Auto corta as laterais e escreve na metade de baixo;
     * por isso a barra e o nome do trip ficam só no centro da metade de cima. Os números vão no texto. Medidas tiradas da central da ix35.
     */
    fun cartao(ctx: Context, dados: Painel, tipo: TipoTrip, lado: Int = 512): Bitmap {
        val cores = CARTAO
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(cores.fundo); scale(lado / 512f, lado / 512f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        barra(c, RectF(82f, 98f, 430f, 184f), Destaque(dados), dados.trip(tipo).mediaKmL, cores, p)
        p.color = cores.texto; p.typeface = Fontes.forte(ctx); p.textSize = 42f
        val s = Formato.autonomia(dados)?.let { "${tipo.sigla} · resta $it km" } ?: tipo.nome
        val w = p.measureText(s); if (w > 348f) p.textSize *= 348f / w
        c.drawText(s, 82f, 254f, p)
        return bmp
    }

    /** Bloco da tela interna da central: um número que ocupa toda a largura. Com [destaque], desenha a barra embaixo. */
    fun bloco(ctx: Context, numero: String, cor: Int, destaque: Destaque? = null, media: Double? = null, lado: Int = 320): Bitmap {
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(NOITE.fundo); scale(lado / 320f, lado / 320f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fontes.forte(ctx); color = cor; textAlign = Paint.Align.CENTER; textSize = 170f }
        val w = p.measureText(numero); if (w > 280f) p.textSize *= 280f / w
        val meio = if (destaque == null) 160f else 130f
        c.drawText(numero, 160f, meio - (p.ascent() + p.descent()) / 2, p)
        destaque?.let { barra(c, RectF(24f, 236f, 296f, 280f), it, media, NOITE, p) }
        return bmp
    }

    /** Bloco com dois valores empilhados, cada um com sua cor e a unidade ao lado. */
    fun blocoDuplo(ctx: Context, cima: Pair<String, String>, corCima: Int, baixo: Pair<String, String>, corBaixo: Int, lado: Int = 320): Bitmap {
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(NOITE.fundo); scale(lado / 320f, lado / 320f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fontes.forte(ctx) }
        for ((par, cor, base) in listOf(Triple(cima, corCima, 142f), Triple(baixo, corBaixo, 268f))) {
            val (numero, unidade) = par
            var tam = 118f
            fun largura(): Float { p.textSize = tam; val n = p.measureText(numero); p.textSize = tam * 0.5f; return n + tam * 0.1f + p.measureText(unidade) }
            val w = largura(); if (w > 284f) tam *= 284f / w
            val x = (320f - largura()) / 2
            p.textSize = tam; p.color = cor; c.drawText(numero, x, base, p)
            val fim = x + p.measureText(numero) + tam * 0.1f
            p.textSize = tam * 0.5f; c.drawText(unidade, fim, base, p)
        }
        return bmp
    }

    /** Painel quadrado para o cartão do Android Auto e o widget. Uma barra e três números (RNF-03). */
    fun painel(ctx: Context, dados: Painel, tipo: TipoTrip, claro: Boolean, lado: Int = 512): Bitmap {
        val cores = if (claro) DIA else NOITE
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(cores.fundo); scale(lado / 400f, lado / 400f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val d = Destaque(dados)
        val t = dados.trip(tipo)
        fun texto(s: String, x: Float, y: Float, tam: Float, cor: Int, forte: Boolean = false, larguraMax: Float = 400f, alinhar: Paint.Align = Paint.Align.LEFT) {
            p.typeface = if (forte) Fontes.forte(ctx) else Fontes.media(ctx); p.textSize = tam; p.color = cor; p.textAlign = alinhar
            val w = p.measureText(s); if (w > larguraMax) p.textSize = tam * larguraMax / w
            c.drawText(s, x, y, p)
        }
        // Etiqueta do trip
        p.typeface = Fontes.forte(ctx); p.textSize = 24f
        val larg = maxOf(40f, p.measureText(tipo.sigla) + 20)
        p.color = cores.texto; c.drawRoundRect(24f, 22f, 24 + larg, 62f, 8f, 8f, p)
        texto(tipo.sigla, 24 + larg / 2, 51f, 24f, cores.fundo, true, alinhar = Paint.Align.CENTER)
        texto(d.situacao ?: tipo.nome, 36 + larg, 50f, 22f, cores.suave, larguraMax = 340 - larg)
        // Número grande
        p.typeface = Fontes.forte(ctx); p.textSize = 124f
        val fim = 22 + p.measureText(d.numero)
        texto(d.numero, 22f, 180f, 124f, cores.texto, true)
        texto(d.unidade, fim + 12, 180f, 30f, cores.suave)
        // Barra e escala
        barra(c, RectF(24f, 216f, 376f, 250f), d, t.mediaKmL, cores, p)
        val escala = if (d.maximo == 3.0) listOf("0", "1", "2", "3") else listOf("0", "5", "10", "15", "20")
        escala.forEachIndexed { i, s ->
            val al = when (i) { 0 -> Paint.Align.LEFT; escala.lastIndex -> Paint.Align.RIGHT; else -> Paint.Align.CENTER }
            texto(s, 24 + 352f * i / escala.lastIndex, 280f, 17f, cores.suave, alinhar = al)
        }
        // Três números
        listOf(Triple(Formato.n(t.mediaKmL), "média", cores.media), Triple(Formato.curto(t.litros), "litros", cores.texto), Triple(Formato.curto(t.km), "km", cores.texto))
            .forEachIndexed { i, (v, r, cor) ->
                val x = 24 + i * 120f
                texto(v, x, 344f, 36f, cor, true, 110f); texto(r, x, 372f, 19f, cores.suave)
            }
        return bmp
    }
}
