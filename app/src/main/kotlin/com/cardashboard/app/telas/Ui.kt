package com.cardashboard.app.telas

import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.MediaStore
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Fontes
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.painel.NOITE
import com.cardashboard.nucleo.contratos.Painel

/** Peças visuais do app, sem bibliotecas externas. Medidas em dp e sp. */
object Tema {
    val fundo = NOITE.fundo; val texto = NOITE.texto; val suave = NOITE.suave; val azul = NOITE.barra; val laranja = NOITE.media; val verde = NOITE.corte; val quente = NOITE.quente
    const val CLARO = 0xFFD3DCE4.toInt()
    const val CORAL = 0xFFFF9B8A.toInt(); const val ABAIXO = 0xFF4A6E8C.toInt()
    const val CARTAO = 0xFF1A2128.toInt(); const val BOTAO = 0xFF33404B.toInt(); const val BORDA = 0xFF5C6A77.toInt(); const val LINHA = 0xFF26313B.toInt(); const val SELECAO = 0xFF12344D.toInt()
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun forma(ctx: Context, cor: Int, raio: Int = 14, borda: Int? = null) = GradientDrawable().apply {
    setColor(cor); cornerRadius = ctx.dp(raio).toFloat(); borda?.let { setStroke(ctx.dp(2), it) }
}

fun Context.texto(s: String, tam: Float = 18f, cor: Int = Tema.texto, forte: Boolean = false) = TextView(this).apply {
    text = s; textSize = tam; setTextColor(cor); typeface = if (forte) Fontes.forte(context) else Fontes.media(context); includeFontPadding = false
}

/** Ícone decorativo: o texto ao lado já diz o que é. */
fun Context.icone(id: Int, cor: Int, tam: Int = 30) = ImageView(this).apply {
    setImageResource(id); imageTintList = ColorStateList.valueOf(cor); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    layoutParams = LinearLayout.LayoutParams(dp(tam), dp(tam))
}

fun Context.titulo(s: String) = texto(s, 30f, forte = true).apply { isAccessibilityHeading = true }

fun Context.coluna(espaco: Int = 0, f: LinearLayout.() -> Unit) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; espacar(espaco); f() }
fun Context.linha(espaco: Int = 0, f: LinearLayout.() -> Unit) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; espacar(espaco); f() }

private fun LinearLayout.espacar(e: Int) {
    if (e == 0) return
    showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    dividerDrawable = GradientDrawable().apply { setSize(context.dp(e), context.dp(e)); setColor(0) }
}

fun Context.cartao(espaco: Int = 12, f: LinearLayout.() -> Unit) = coluna(espaco) { background = forma(context, Tema.CARTAO, 16); setPadding(dp(18), dp(18), dp(18), dp(18)); f() }

fun LinearLayout.peso(v: View, p: Float = 1f, altura: Int = WRAP_CONTENT) = addView(v, LinearLayout.LayoutParams(0, altura, p))
fun LinearLayout.cheio(v: View, altura: Int = WRAP_CONTENT) = addView(v, LinearLayout.LayoutParams(MATCH_PARENT, altura))

fun Context.botao(s: String, principal: Boolean = false, altura: Int = 56, acao: () -> Unit) = Button(this).apply {
    text = s; textSize = 18f; isAllCaps = false; typeface = Fontes.forte(context); stateListAnimator = null
    setTextColor(if (principal) Tema.fundo else Tema.texto)
    background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), forma(context, if (principal) Tema.azul else Tema.BOTAO), null)
    minHeight = dp(altura); minimumHeight = dp(altura); minWidth = 0; minimumWidth = 0
    setPadding(dp(12), 0, dp(12), 0)
    setOnClickListener { acao() }
}

fun Context.campo(rotulo: String, valor: String, numero: Boolean = true): Pair<View, EditText> {
    val e = EditText(this).apply {
        setText(valor); textSize = 26f; setTextColor(Tema.texto); typeface = Fontes.forte(context); id = View.generateViewId()
        background = forma(context, Tema.fundo, 14, Tema.BORDA); setPadding(dp(16), dp(14), dp(16), dp(14)); isSingleLine = true
        inputType = if (numero) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        if (numero) keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789,.")
    }
    return coluna(8) { addView(texto(rotulo, 16f, Tema.suave).apply { labelFor = e.id }); cheio(e) } to e
}

/** Aceita "46", "46,5" e "46.5". */
fun EditText.numero(): Double? = text.toString().trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

fun Context.chave(rotulo: String, ligada: Boolean, acao: (Boolean) -> Unit) = Switch(this).apply {
    text = rotulo; textSize = 18f; setTextColor(Tema.texto); typeface = Fontes.forte(context); isChecked = ligada; minHeight = dp(56)
    thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(Tema.azul, Tema.suave))
    setOnCheckedChangeListener { _, v -> acao(v) }
}

fun Context.opcao(rotulo: String, valor: String, acao: () -> Unit) = linha(12) {
    minimumHeight = dp(60); isClickable = true; isFocusable = true
    background = RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), null, forma(context, -1, 8))
    peso(texto(rotulo, 18f, forte = true)); addView(texto(valor, 17f, Tema.suave).apply { maxWidth = dp(190); gravity = Gravity.END })
    setOnClickListener { acao() }
}

/** Resposta ao toque por cima de [fundo]. */
fun Context.tocavel(fundo: GradientDrawable?) = RippleDrawable(ColorStateList.valueOf(0x30FFFFFF), fundo, forma(this, -1, 16))

fun Context.divisoria(cor: Int, margem: Int): View = coluna { setPadding(dp(margem), 0, dp(margem), 0); cheio(View(context).apply { setBackgroundColor(cor) }, dp(1)) }

fun Context.link(s: String, acao: () -> Unit) = texto(s, 16f, Tema.azul, true).apply { minHeight = dp(48); gravity = Gravity.CENTER_VERTICAL; isClickable = true; isFocusable = true; setOnClickListener { acao() } }

fun Context.botaoSeta(s: String, descricao: String, cor: Int, acao: () -> Unit) = texto(s, 32f, forte = true).apply {
    background = RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), forma(context, cor, 12), null); gravity = Gravity.CENTER; contentDescription = descricao
    minWidth = dp(48); minHeight = dp(48); isClickable = true; isFocusable = true; setOnClickListener { acao() }
}

/** Número grande com a unidade menor ao lado. */
fun comUnidade(valor: String, unidade: String, cor: Int = Tema.suave, tam: Float = 0.62f): CharSequence {
    if (unidade.isEmpty()) return valor
    return SpannableString("$valor $unidade").apply {
        setSpan(RelativeSizeSpan(tam), valor.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); setSpan(ForegroundColorSpan(cor), valor.length, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

fun Context.numero(valor: String, legenda: String, cor: Int = Tema.texto, tam: Float = 36f) = coluna(2) { addView(texto(valor, tam, cor, true)); addView(texto(legenda, 15f, Tema.suave)) }

fun Context.escolher(tituloS: String, itens: List<String>, acao: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(tituloS).setItems(itens.toTypedArray()) { _, i -> acao(i) }.setNegativeButton("Cancelar", null).show()
}

fun Context.avisar(tituloS: String, mensagem: String, sim: String = "OK", nao: String? = null, acao: () -> Unit = {}) {
    AlertDialog.Builder(this).setTitle(tituloS).setMessage(mensagem).setPositiveButton(sim) { _, _ -> acao() }.apply { nao?.let { setNegativeButton(it, null) } }.show()
}

/** Salva em Downloads e abre a tela de compartilhar. */
fun MainActivity.compartilharArquivo(nome: String, tipo: String, conteudo: String) {
    val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, nome); put(MediaStore.Downloads.MIME_TYPE, tipo) }
    try {
        val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("sem acesso a Downloads")
        contentResolver.openOutputStream(uri)!!.use { it.write(conteudo.toByteArray()) }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartilhar"))
    } catch (e: Exception) { avisar("Não foi possível salvar", e.message ?: "Tente de novo.") }
}

class BarraView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var d = Destaque(Painel()); private var media: Double? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun mostrar(painel: Painel, m: Double?) { d = Destaque(painel); media = m; invalidate() }
    override fun onDraw(c: Canvas) = Desenho.barra(c, RectF(0f, height * 0.18f, width.toFloat(), height * 0.82f), d, media, NOITE, p)
}

class ProporcaoView(ctx: Context, private val cor: Int, private val resto: Int) : View(ctx) {
    var fracao = 0.0; set(v) { field = v.coerceIn(0.0, 1.0); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        val x = (width * fracao).toFloat()
        p.color = resto; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.color = cor; c.drawRect(0f, 0f, x, height.toFloat(), p)
    }
}

/** Uma barra entre duas frações da largura. Nulo é um trecho sem dados e fica vazio. */
class Barra(val de: Double, val ate: Double, val kmL: Double?)

/** Consumo em barras, com a média tracejada. [rotulos] vão no eixo de baixo, na fração indicada. */
class BarrasView(ctx: Context, private val barras: List<Barra>, private val media: Double?, private val rotulos: List<Pair<Double, String>>, descricao: String) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val valores = barras.mapNotNull { it.kmL }
    private val pico = maxOf(valores.maxOrNull() ?: 0.0, media ?: 0.0)
    init { contentDescription = "$descricao, de ${Formato.n(valores.minOrNull())} a ${Formato.n(valores.maxOrNull())} km por litro, com média de ${Formato.n(media)}" }

    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        p.style = Paint.Style.FILL; p.typeface = Fontes.media(context)
        p.textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        val letra = p.textSize
        val esq = p.measureText("30") + 10 * d; val larg = width - esq; val topo = letra + 8 * d; val base = height - letra - 10 * d
        val (teto, passo) = when { pico <= 10 -> 10 to 5; pico <= 15 -> 15 to 5; pico <= 20 -> 20 to 10; else -> 30 to 10 }
        fun x(f: Double) = (esq + larg * f).toFloat()
        fun y(v: Double) = (base - (base - topo) * (v.coerceAtMost(teto.toDouble()) / teto)).toFloat()
        for (v in 0..teto step passo) {
            p.color = Tema.suave; c.drawText("$v", 0f, y(v.toDouble()) + letra * 0.35f, p)
            p.color = Tema.BOTAO; c.drawRect(esq, y(v.toDouble()), width.toFloat(), y(v.toDouble()) + d, p)
        }
        p.color = Tema.suave
        for ((f, s) in rotulos) { val w = p.measureText(s); c.drawText(s, (x(f) - w / 2).coerceIn(esq, maxOf(esq, width - w)), height - 2 * d, p) }
        for (b in barras) b.kmL?.let { v ->
            val folga = minOf(2 * d, (x(b.ate) - x(b.de)) * 0.15f)
            p.color = if (v >= (media ?: 0.0)) Tema.azul else Tema.ABAIXO
            c.drawRoundRect(x(b.de) + folga, minOf(y(v), base - 2 * d), x(b.ate) - folga, base, 3 * d, 3 * d, p)
        }
        media?.let {
            p.color = Tema.laranja; p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.pathEffect = DashPathEffect(floatArrayOf(7 * d, 5 * d), 0f)
            c.drawLine(esq, y(it), width.toFloat(), y(it), p); p.pathEffect = null; p.style = Paint.Style.FILL
        }
        barras.filter { it.kmL != null }.maxByOrNull { it.kmL!! }?.takeIf { it.kmL!! > (media ?: 0.0) }?.let { b ->
            val s = Formato.n(b.kmL); p.color = Tema.texto; p.typeface = Fontes.forte(context); val w = p.measureText(s)
            c.drawText(s, ((x(b.de) + x(b.ate)) / 2 - w / 2).coerceIn(esq, maxOf(esq, width - w)), y(b.kmL!!) - 5 * d, p)
        }
    }
}

/** Leituras em linha, com a média tracejada. Usado nas viagens gravadas antes das barras. */
class GraficoView(ctx: Context, private val pontos: List<Pair<Long, Double>>, private val media: Double?) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fontes.media(ctx) }
    init { contentDescription = "Gráfico de consumo, média ${Formato.n(media)} km por litro" }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        val esq = 30 * d; val topo = 8 * d; val base = height - 10 * d; val larg = width - esq
        val maximo = if (pontos.any { it.second > 20 }) 30.0 else 20.0
        fun y(v: Double) = (base - (base - topo) * (v / maximo)).toFloat()
        p.textSize = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics); p.strokeWidth = d
        for (v in listOf(0.0, maximo / 2, maximo)) {
            p.style = Paint.Style.FILL; p.color = Tema.suave; c.drawText(Formato.n(v, 0), 0f, y(v) + 5 * d, p)
            p.color = Tema.BOTAO; c.drawLine(esq, y(v), width.toFloat(), y(v), p)
        }
        p.style = Paint.Style.STROKE
        if (pontos.size >= 2) {
            val t0 = pontos.first().first; val dur = (pontos.last().first - t0).coerceAtLeast(1)
            val linha = Path(); var ant = 0L
            pontos.forEachIndexed { i, (t, v) ->
                val x = esq + larg * (t - t0) / dur
                // Buraco sem dados não vira linha contínua (RF-02).
                if (i == 0 || t - ant > 60_000) linha.moveTo(x, y(v)) else linha.lineTo(x, y(v))
                ant = t
            }
            p.color = Tema.azul; p.strokeWidth = 2.5f * d; c.drawPath(linha, p)
        }
        media?.let { p.color = Tema.laranja; p.strokeWidth = 2 * d; p.pathEffect = DashPathEffect(floatArrayOf(7 * d, 5 * d), 0f); c.drawLine(esq, y(it.coerceAtMost(maximo)), width.toFloat(), y(it.coerceAtMost(maximo)), p); p.pathEffect = null }
    }
}
