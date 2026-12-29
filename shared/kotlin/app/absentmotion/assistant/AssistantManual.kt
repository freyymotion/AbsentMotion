package app.absentmotion.assistant

import app.absentmotion.model.Animations
import app.absentmotion.model.MotionCategory

data class AssistantEffect(
    val id: String,
    val category: String,
    val param: String,
    val lo: Float,
    val hi: Float,
    val use: String,
    val fixed: Map<String, String> = emptyMap(),
    val colorParam: Boolean = false,
) {
    fun value(amount: Float): Float = lo + (hi - lo) * amount
}

object AssistantManual {
    val effects: List<AssistantEffect> = listOf(
        AssistantEffect("blur", "blur", "strength", 0f, 60f, "desfoque suave; foco, fundo, transição"),
        AssistantEffect("directionalblur", "blur", "blurLength", 0f, 200f, "desfoque na direção do movimento"),
        AssistantEffect("radialblur", "blur", "zoom", 0f, 0.6f, "zoom borrado a partir do centro; impacto"),
        AssistantEffect("spinblur", "blur", "sweep", 0f, 90f, "desfoque circular de giro"),
        AssistantEffect("motionblur", "blur", "tune", 0f, 2.5f, "borra conforme a camada se move; use em entrada rápida"),
        AssistantEffect("smear", "blur", "length", 0f, 200f, "arrasto fixo numa direção, velocidade"),
        AssistantEffect("lightglow", "color", "intensity", 0f, 6f, "brilho neon ao redor do claro; color define a cor",
            mapOf("threshold" to "0.3", "blur" to "90"), colorParam = true),
        AssistantEffect("exposure", "color", "stops", -2f, 2.5f, "exposição; amount 0.4 é neutro, maior clareia, menor escurece"),
        AssistantEffect("rgbsplit", "color", "strength", 0f, 0.35f, "canais RGB separados; glitch, impacto"),
        AssistantEffect("posterize", "color", "levels", 12f, 3f, "poucos tons chapados, pôster"),
        AssistantEffect("invert", "color", "amount", 0f, 1f, "inverte as cores"),
        AssistantEffect("threshold", "color", "level", 0.2f, 0.7f, "preto e branco puro"),
        AssistantEffect("duotone", "color", "amount", 0f, 1f, "duas cores pela luminosidade"),
        AssistantEffect("solid", "color", "amount", 0f, 1f, "cor chapada por cima mantendo a forma; color define a cor", colorParam = true),
        AssistantEffect("outline", "drawing", "radius", 0f, 24f, "contorno ao redor da forma; color define a cor", colorParam = true),
        AssistantEffect("halftone", "drawing", "cell", 4f, 30f, "pontos de impressão, retrô"),
        AssistantEffect("scanlines", "procedural", "darkness", 0f, 0.8f, "linhas de CRT/TV antiga"),
        AssistantEffect("vignette", "key", "strength", 0f, 1f, "escurece as bordas, foco no centro"),
        AssistantEffect("flicker", "opacity", "intensity", 0f, 1f, "opacidade piscando aleatória; terror, neon falhando"),
        AssistantEffect("autoshake", "move", "magnitude", 0f, 60f, "treme aleatório; impacto, câmera na mão", mapOf("frequency" to "8")),
        AssistantEffect("oscillate", "move", "magnitude", 0f, 80f, "vai e volta contínuo; flutuar", mapOf("angle" to "90", "frequency" to "1")),
        AssistantEffect("pulsesize", "move", "grow", 1f, 1.25f, "cresce e encolhe em loop; batida, destaque", mapOf("shrink" to "0.92", "frequency" to "1.5")),
        AssistantEffect("swing", "move", "angle2", 4f, 30f, "balança entre dois ângulos; pendurado, placa", mapOf("freq" to "1")),
        AssistantEffect("spin", "move", "rpm", 0f, 120f, "gira sem parar"),
        AssistantEffect("bulge", "distort", "amount", 0f, 0.9f, "incha como lente; pop exagerado", mapOf("radius" to "1.5")),
        AssistantEffect("wavewarp", "distort", "magnitude", 0f, 24f, "onda senoidal entorta a camada", mapOf("spacing" to "40")),
        AssistantEffect("tiles", "distort", "zoom", 1f, 4f, "repete a camada em mosaico espelhado", mapOf("mirror" to "true")),
        AssistantEffect("pixelate", "distort", "blockSize", 2f, 60f, "blocos de pixel, retrô/game"),
        AssistantEffect("glitch", "distort", "intensity", 0f, 1f, "blocos deslocados e canais fora do lugar"),
    )

    private val effectAliases = mapOf(
        "glow" to "lightglow", "neon" to "lightglow", "rgb" to "rgbsplit",
        "shake" to "autoshake", "pulse" to "pulsesize", "crt" to "scanlines",
    )

    fun effect(id: String?): AssistantEffect? {
        val raw = id?.trim()?.lowercase().orEmpty()
        if (raw.isBlank()) return null
        val squashed = raw.replace(Regex("[-_\\s]+"), "")
        val wanted = effectAliases[raw] ?: effectAliases[squashed] ?: squashed
        return effects.firstOrNull { it.id == wanted }
    }

    val blends = listOf(
        "normal", "multiply", "darken", "darker-color", "color-burn", "linear-burn",
        "screen", "lighten", "lighter-color", "color-dodge", "linear-dodge",
        "overlay", "soft-light", "hard-light", "soft-overlay", "vivid-light", "linear-light", "pin-light",
        "diff", "exclusion", "subtract", "divide", "hue", "saturation", "color", "luminance",
    )

    fun manual(): String {
        val presets = MotionCategory.entries.joinToString("\n") { category ->
            val ids = Animations.InOut.filter { it.category == category }.joinToString(", ") { it.id }
            "- ${category.name.lowercase()}: $ids"
        }
        val loops = Animations.Loops.joinToString(", ") { it.first }
        val fx = effects.groupBy { it.category }.entries.joinToString("\n") { (category, list) ->
            "- $category: " + list.joinToString("; ") { "${it.id} (${it.use})" }
        }
        return """
        MANUAL DO EDITOR (só existe o que está aqui; não invente preset, efeito ou opção):
        Presets de entrada/saída por categoria, id exato em motionIn/motionOut/set_motion:
        $presets
        Uso: fade/slide/zoom são limpos e seguros; pop/elastic-bounce/bounce são alegres, texto pop pede pop 300-500ms;
        shake/twitch/rgb-shake/jitter são impacto e glitch, curtos; blur/focus/whip-zoom são transição suave;
        flash-pop/glow-burst/dark-flash são luz; spin/swing giram. Entrada 300-700ms, saída 200-500ms.
        Presets de loop, id exato em motionLoop: $loops. Loop 800-2000ms, só em elemento que fica em cena.
        Efeitos aplicáveis com add_effect, id exato em motionId, força em opacity de 0 a 1 (0.5 é o padrão bom):
        $fx
        Efeito é tempero: no máximo 2 por camada, e só quando o pedido ou o clima pede. Glow pede fundo escuro.
        add_effect em camada criada nesta proposta: use name igual ao nome da camada criada, sem layerId.
        Efeito não tem startMs nem durationMs: dura o tempo da camada. Em add_effect só vão type, name ou
        layerId, motionId, opacity (força 0 a 1) e color quando o efeito usa cor.
        remove_effect {layerId, motionId} tira efeito aplicado. Camada em layers lista os efeitos dela em effects.
        Blending com set_blend {layerId, name}: ${blends.joinToString(", ")}.
        screen/lighten clareiam sobre fundo escuro; multiply/darken escurecem; overlay/soft-light dão contraste suave.
        Camadas: texto tem text/size/color; forma tem shape/width/height/color; ambas têm posição (centro),
        rotação, opacidade, startMs/durationMs, presets e efeitos. Propriedade animada muda com keyframe no playhead.
        COMPOSIÇÃO: uma ideia e um herói por cena; hierarquia forte, apoio menor; paleta uma vez, um acento dominante;
        stagger curto entre elementos (80-150ms), pouso limpo e leitura parada; batida de 1 a 1,5s;
        centro é o palco com respiro e margem segura de 8% do canvas; repetição cria sistema, enfeite repetido não conta.
        ESPAÇAMENTO DE LETRAS E PALAVRAS (obrigatório, letra sobreposta é erro):
        largura aproximada de uma letra = 0.62 * size (i, l, j, ponto e espaço = 0.3 * size; m, w = 0.9 * size; maiúscula = 0.72 * size).
        Avanço entre centros vizinhos = (larguraA + larguraB) / 2 + 0.08 * size. Some os avanços, centralize o total
        em canvas.width/2 e posicione cada centro em sequência. Confira: nenhum centro a menos de um avanço do vizinho.
        Palavra inteira numa camada só é o padrão; letra por camada só quando cada letra anima ou tem cor própria.
        Linha de palavras: largura da palavra = soma das letras; mesmo cálculo entre palavras, respiro de 0.35 * size.
        EXEMPLOS:
        Pop: {"type":"create_text","name":"FREY","text":"FREY","size":160,"motionIn":"pop","motionInMs":400}
        + {"type":"add_effect","name":"FREY","motionId":"lightglow","opacity":0.5} se fundo escuro; pouso legível.
        Fade em sequência: 3 create_text, motionIn fade 500ms, startMs 0/150/300, mesmo y, x pelo espaçamento acima.
        Título com forma: create_shape rounded-rectangle atrás (startMs 0, motionIn slide-up), create_text por cima
        (startMs 120, motionIn pop), forma maior que o texto com respiro de 0.6 * size de cada lado.
        Palavra por palavra: uma create_text por palavra, motionIn slide-up ou pop, stagger 120ms, cores da paleta.
        Marca conhecida: monte a palavra com as cores e formas simples da marca, sem fingir logo oficial,
        letras espaçadas pela regra acima.
        """.trimIndent()
    }
}
