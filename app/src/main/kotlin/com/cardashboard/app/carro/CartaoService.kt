package com.cardashboard.app.carro

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.service.media.MediaBrowserService
import com.cardashboard.app.Central
import com.cardashboard.app.Conexao
import com.cardashboard.app.dados.ModoCartao
import com.cardashboard.app.painel.Desenho
import com.cardashboard.app.painel.Destaque
import com.cardashboard.app.painel.Formato
import com.cardashboard.app.painel.NOITE
import com.cardashboard.app.servico.AndroidAuto
import com.cardashboard.app.servico.ColetaService
import com.cardashboard.app.servico.Diario
import com.cardashboard.nucleo.contratos.EstadoMotor
import com.cardashboard.nucleo.contratos.TipoTrip
import java.util.concurrent.Executors

/**
 * Mostra o painel no cartão de mídia do Android Auto, no lugar da capa do álbum.
 * Uso fora da finalidade da categoria de mídia: serve só para instalação pessoal.
 */
class CartaoService : MediaBrowserService() {
    private val relogio = Handler(Looper.getMainLooper())
    private lateinit var sessao: MediaSession
    private var faixa: AudioTrack? = null
    private var foco: AudioFocusRequest? = null
    private var modoAplicado: ModoCartao? = null
    /** Pausa feita na central ou pelo Android. Vale só até a próxima partida; desligar de vez é em Ajustes (RF-12). */
    private var pausado = false
    private var semMotorMs = 0L
    private var vigiaMs = 0L
    private val consultas = Executors.newSingleThreadExecutor()
    private var blocosMs = 0L
    private var blocosVistos = emptyMap<TipoTrip, String>()

    private val ciclo = object : Runnable {
        override fun run() {
            retomar()
            publicar()
            atualizarBlocos()
            vigiarColeta()
            relogio.postDelayed(this, Central.config.intervaloCartaoS * 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        sessao = MediaSession(this, "consumo").apply {
            setCallback(object : MediaSession.Callback() {
                /** Só desfaz a pausa. O Android Auto toca sozinho ao conectar, e isso não pode religar o que foi desligado em Ajustes (RF-12). */
                override fun onPlay() { pausado = false; publicar() }
                override fun onPause() { pausar("comando de pausa") }
                override fun onStop() = onPause()
                override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                    pausado = false
                    Central.config.cartaoAtivo = true
                    trocar(TipoTrip.entries.firstOrNull { it.name == mediaId?.substringBefore('/') } ?: TipoTrip.A)
                }
            })
        }
        sessionToken = sessao.sessionToken
        relogio.post(ciclo)
    }

    override fun onDestroy() {
        relogio.removeCallbacks(ciclo)
        consultas.shutdown()
        aplicarModo(null)
        sessao.release()
        super.onDestroy()
    }

    private fun trocar(t: TipoTrip) { Central.config.tripCartao = t; publicar() }

    private fun pausar(motivo: String) {
        if (!pausado) Diario.anotar("Cartão pausado: $motivo")
        pausado = true
        publicar()
    }

    /** O Android Auto pode pausar o cartão ao desligar o carro. Sem isto, ele continuaria parado na partida seguinte. */
    private fun retomar() {
        val agora = SystemClock.elapsedRealtime()
        val estado = Central.painel.estado
        if (estado == EstadoMotor.DESLIGADO || estado == EstadoMotor.SEM_DADOS) {
            if (semMotorMs == 0L) semMotorMs = agora
            return
        }
        if (pausado && semMotorMs != 0L && agora - semMotorMs > 30_000) { pausado = false; Diario.anotar("Cartão retomado na partida") }
        semMotorMs = 0
    }

    /** Última garantia: com o Android Auto na tela, a leitura precisa estar rodando (RF-01). */
    private fun vigiarColeta() {
        val agora = SystemClock.elapsedRealtime()
        if (ColetaService.rodando || !Central.config.conectarSozinho || agora - vigiaMs < 20_000) return
        vigiaMs = agora
        consultas.execute { if (AndroidAuto.conectado(this)) relogio.post { ColetaService.iniciar(this, "vigia do cartão") } }
    }

    private fun publicar() {
        val ligado = Central.config.cartaoAtivo
        val ativo = ligado && !pausado
        aplicarModo(if (ativo) Central.config.modoCartao else null)
        val painel = Central.painel
        val d = Destaque(painel, Central.conexao.semDados)
        sessao.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                    PlaybackState.ACTION_PLAY_FROM_MEDIA_ID)
                .setState(if (ativo) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f, SystemClock.elapsedRealtime())
                .build()
        )
        if (ligado) { // mesmo pausado, para nunca mostrar um número velho
            val t = Central.config.tripCartao
            sessao.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, t.name)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, if (d.numero == "–") d.situacao else "${d.numero} ${d.unidade}")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, if (d.numero == "–") orientacao(t) else resumo(t))
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Desenho.cartao(this, painel, t))
                    .build()
            )
        }
        if (sessao.isActive != ativo) sessao.isActive = ativo
    }

    /** O mais importante vem primeiro, porque o cartão corta textos longos. */
    private fun resumo(t: TipoTrip): String {
        val x = Central.painel.trip(t)
        return "média ${Formato.n(x.mediaKmL)} · ${Formato.curto(x.km)} km · ${Formato.curto(x.litros)} L"
    }

    /** Sem número para mostrar, diz o que falta em vez de deixar traços. */
    private fun orientacao(t: TipoTrip): String = when {
        Central.config.leitor == null && !Central.simulando -> "Escolha o leitor no celular"
        else -> resumo(t)
    }

    /** M1 não toca nada, M2 toca silêncio sem pedir foco, M3 pede foco e pode pausar a música. */
    private fun aplicarModo(m: ModoCartao?) {
        if (m == modoAplicado) return
        modoAplicado = m
        val audio = getSystemService(AudioManager::class.java)
        faixa?.release(); faixa = null
        foco?.let { audio.abandonAudioFocusRequest(it) }; foco = null
        if (m == null || m == ModoCartao.M1) return
        val atributos = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        if (m == ModoCartao.M3) foco = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(atributos)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) pausar("outro app assumiu o áudio") }
            .build().also { audio.requestAudioFocus(it) }
        val amostras = 8000
        faixa = AudioTrack.Builder().setAudioAttributes(atributos)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(8000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(amostras * 2).build().apply {
                write(ShortArray(amostras), 0, amostras); setLoopPoints(0, amostras, -1); play()
            }
    }

    override fun onGetRoot(pacote: String, uid: Int, dicas: Bundle?): BrowserRoot? {
        val permitido = uid == Process.myUid() || uid == Process.SYSTEM_UID || pacote == ANDROID_AUTO
        if (!permitido) return null
        // O Android Auto acabou de abrir: é a segunda chance de iniciar a gravação sozinho.
        if (pacote == ANDROID_AUTO) {
            pausado = false
            if (Central.config.conectarSozinho) ColetaService.iniciar(this, "Android Auto aberto")
        }
        return BrowserRoot(RAIZ, Bundle().apply {
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1) // lista
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 2) // grade de blocos
        })
    }

    /** Uma aba por trip e, dentro dela, quatro blocos grandes, que o Android Auto mostra sem escurecer. */
    override fun onLoadChildren(id: String, resultado: Result<MutableList<MediaItem>>) {
        val t = TipoTrip.entries.firstOrNull { ABA + it.name == id }
        resultado.sendResult(when {
            id == RAIZ -> TipoTrip.entries.map {
                MediaItem(MediaDescription.Builder().setMediaId(ABA + it.name).setTitle(if (it == TipoTrip.GERAL) "Geral" else "Trip ${it.sigla}").build(), MediaItem.FLAG_BROWSABLE)
            }
            t != null -> blocos(t)
            else -> emptyList()
        }.toMutableList())
    }

    private fun blocos(t: TipoTrip): List<MediaItem> {
        val d = Destaque(Central.painel, Central.conexao.semDados)
        val x = Central.painel.trip(t)
        fun item(id: String, titulo: String, imagem: Bitmap) =
            MediaItem(MediaDescription.Builder().setMediaId("${t.name}/$id").setTitle(titulo).setIconBitmap(imagem).build(), MediaItem.FLAG_PLAYABLE)
        return listOf(
            item("agora", d.situacao ?: "km/L agora", Desenho.bloco(this, d.numero, NOITE.texto, d, x.mediaKmL)),
            item("media", "km/L de média", Desenho.bloco(this, Formato.n(x.mediaKmL), NOITE.media)),
            item("km", "km", Desenho.bloco(this, Formato.curto(x.km), NOITE.texto)),
            // Dois valores em um bloco: a central da ix35 mostra quatro por linha, e um quinto exigiria rolar.
            // A autonomia é do tanque, então é igual em todas as abas; os litros são do trip.
            Formato.autonomia(Central.painel).let {
                item("tanque", if (it == null) "litros gastos" else "resta / gastou",
                    Desenho.blocoDuplo(this, (it ?: "–") to "km", NOITE.corte, Formato.curto(x.litros) to "L", NOITE.barra))
            },
        )
    }

    /** Redesenha os blocos só quando algum número mudou e no máximo a cada 5 s, para a tela não piscar. */
    private fun atualizarBlocos() {
        val agora = SystemClock.elapsedRealtime()
        if (agora - blocosMs < 5_000) return
        val p = Central.painel; val d = Destaque(p, Central.conexao.semDados)
        val atual = TipoTrip.entries.associateWith { t ->
            val x = p.trip(t); "${d.numero}${d.situacao}|${Formato.n(x.mediaKmL)}|${Formato.curto(x.litros)}|${Formato.curto(x.km)}|${Formato.autonomia(p)}"
        }
        atual.filter { (t, v) -> blocosVistos[t] != v }.keys.forEach { notifyChildrenChanged(ABA + it.name) }
        blocosVistos = atual; blocosMs = agora
    }

    private companion object {
        const val RAIZ = "raiz"
        const val ABA = "aba/"
        const val ANDROID_AUTO = "com.google.android.projection.gearhead"
    }
}
