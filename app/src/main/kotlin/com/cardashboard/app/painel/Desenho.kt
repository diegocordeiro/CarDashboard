package com.cardashboard.app.painel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.Painel
import java.util.Locale

class Cores(val fundo: Int, val texto: Int, val suave: Int, val trilho: Int, val barra: Int, val media: Int, val corte: Int, val quente: Int) {
    fun de(x: Papel) = when (x) { Papel.NORMAL -> texto; Papel.AGORA -> barra; Papel.CORTE, Papel.RESTA -> corte; Papel.MEDIA -> media; Papel.AR -> quente }
}

val NOITE = Cores(0xFF0A0E12.toInt(), 0xFFF2F5F7.toInt(), 0xFFB7C2CC.toInt(), 0xFF26313B.toInt(), 0xFF4FB3FF.toInt(), 0xFFFFB454.toInt(), 0xFF5FD6B4.toInt(), 0xFFFF7A5C.toInt())

/** Tons claros: no cartão da tela inicial, o Android Auto reduz a imagem a cerca de um terço da força. */
val CARTAO = Cores(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF36424D.toInt(), 0xFFB8ECFF.toInt(), 0xFFFFD21F.toInt(), 0xFF8DFFD9.toInt(), 0xFFFFB3A3.toInt())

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
    /** Barra com a marca da média, na tela Agora do celular. */
    fun barra(c: Canvas, r: RectF, d: Destaque, media: Double?, cores: Cores, p: Paint) = medidor(
        c, r, Medidor(d.nivel, if (d.corte) Papel.CORTE else Papel.AGORA, media?.takeIf { d.mostraMedia }?.let { (it / d.maximo).coerceIn(0.0, 1.0).toFloat() }), cores, p,
    )

    fun medidor(c: Canvas, r: RectF, m: Medidor, cores: Cores, p: Paint, folga: Float = r.height() * 0.25f, marca: Float = r.height() * 0.1f) {
        val raio = r.height() * 0.18f
        p.style = Paint.Style.FILL
        p.color = cores.trilho; c.drawRoundRect(r, raio, raio, p)
        if (m.nivel > 0) {
            c.save(); c.clipRect(r.left, r.top, r.left + r.width() * m.nivel, r.bottom)
            p.color = cores.de(m.papel); c.drawRoundRect(r, raio, raio, p)
            c.restore()
        }
        m.marca?.let {
            val x = r.left + r.width() * it
            p.color = cores.fundo; c.drawRect(x - 2 * marca, r.top - folga, x + 2 * marca, r.bottom + folga, p)
            p.color = cores.media; c.drawRoundRect(x - marca, r.top - folga, x + marca, r.bottom + folga, marca, marca, p)
        }
    }

    /**
     * Imagem do cartão de mídia. O Android Auto corta as laterais, escurece tudo e escreve na metade de baixo;
     * por isso só o medidor e o nome da vista ficam aqui, no centro da metade de cima. Medidas tiradas da central da ix35.
     */
    fun cartao(ctx: Context, m: Medidor, nome: String, lado: Int = 512): Bitmap {
        val cores = CARTAO
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(cores.fundo); scale(lado / 512f, lado / 512f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        medidor(c, RectF(84f, 82f, 428f, 208f), m, cores, p, folga = 12f, marca = 7f)
        p.color = cores.texto; p.typeface = Fontes.forte(ctx); p.textSize = 42f
        c.drawText(nome, 84f, 266f, p)
        return bmp
    }

    /** Bloco do app aberto na central. O Android Auto arredonda os cantos e não escurece esta imagem. */
    fun bloco(ctx: Context, b: Bloco, lado: Int = 320): Bitmap {
        val cores = NOITE
        val cheio = b.papel == Papel.MEDIA
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp).apply { drawColor(if (cheio) cores.media else FUNDO_BLOCO); scale(lado / 320f, lado / 320f) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fontes.forte(ctx) }
        val apoio = if (cheio) cores.fundo else TEXTO_APOIO
        fun texto(s: String, base: Float, tam: Float, cor: Int, largura: Float) {
            p.textSize = tam; val w = p.measureText(s); if (w > largura) p.textSize = tam * largura / w
            p.color = cor; c.drawText(s, 22f, base, p)
        }
        val largura = if (b.medidor == null) 280f else 222f
        texto(b.rotulo, 56f, 43f, apoio, largura)
        p.textSize = 140f // a mesma linha de base para todos os números, pequenos ou grandes
        texto(b.numero, 160f - (p.ascent() + p.descent()) / 2, if (b.medidor == null) 140f else 118f, if (cheio) cores.fundo else cores.de(b.papel), largura)
        texto(b.unidade, 292f, 43f, apoio, largura)
        b.medidor?.let { m ->
            val r = RectF(258f, 20f, 300f, 300f)
            p.color = cores.trilho; c.drawRoundRect(r, 11f, 11f, p)
            c.save(); c.clipRect(r.left, r.bottom - r.height() * m.nivel, r.right, r.bottom)
            p.color = cores.de(m.papel); c.drawRoundRect(r, 11f, 11f, p); c.restore()
            m.marca?.let {
                val y = (r.bottom - r.height() * it).coerceIn(r.top + 7f, r.bottom - 7f)
                p.color = FUNDO_BLOCO; c.drawRect(r.left, y - 12f, r.right, y + 12f, p)
                p.color = cores.media; c.drawRect(r.left, y - 7f, r.right, y + 7f, p)
            }
        }
        return bmp
    }

    /** Conteúdo do widget, esticado para a proporção pedida: [largura] × [altura] em pixels, com fundo transparente. */
    fun resumo(ctx: Context, x: Resumo, largura: Int, altura: Int): Bitmap {
        val cores = NOITE
        val bmp = Bitmap.createBitmap(largura, altura, Bitmap.Config.ARGB_8888)
        // Desenha em uma área de pelo menos 394 × 330, na escala que couber.
        val u = minOf(largura / 394f, altura / 330f); val w = largura / u; val h = altura / u
        val c = Canvas(bmp).apply { scale(u, u) }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun texto(s: String, esq: Float, base: Float, tam: Float, cor: Int, forte: Boolean, max: Float) {
            p.typeface = if (forte) Fontes.forte(ctx) else Fontes.media(ctx); p.textSize = tam; p.color = cor
            val t = p.measureText(s); if (t > max) p.textSize = tam * max / t
            c.drawText(s, esq, base, p)
        }
        val vao = ((h - 330f) / 2).coerceAtMost(60f)
        // O sinal de grau sobe mais que os algarismos; o tamanho cede para nada ser cortado no topo.
        p.typeface = Fontes.forte(ctx); p.textSize = 160f
        val topo = Rect().also { p.getTextBounds(x.numero, 0, x.numero.length, it) }.top
        texto(x.numero, 0f, 118f, if (topo < -116) 160f * 116 / -topo else 160f, cores.de(x.papel), true, w)
        texto(x.unidade, 2f, 160f, 32f, cores.suave, false, w)
        x.medidor?.let { medidor(c, RectF(0f, 192f + vao, w, 236f + vao), it, cores, p, folga = 8f, marca = 5f) }
        val col = w / x.valores.size.coerceAtLeast(1)
        x.valores.forEachIndexed { i, (v, rotulo, papel) ->
            texto(v, i * col, 296f + 2 * vao, 52f, cores.de(papel), true, col - 12f); texto(rotulo, i * col, 324f + 2 * vao, 27f, cores.suave, false, col - 12f)
        }
        return bmp
    }

    private const val FUNDO_BLOCO = 0xFF101519.toInt()
    private const val TEXTO_APOIO = 0xFFD3DCE4.toInt()
}
