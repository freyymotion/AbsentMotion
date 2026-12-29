package app.absentmotion.assistant

enum class AssistantStyle(val id: String, val prompt: String) {
    Pop(
        "pop",
        "Estilo pronto POP: entrada com impacto e pouso limpo, escala estourando um pouco e assentando, " +
            "stagger curto entre camadas, tipografia grande como herói, um acento de cor dominante, " +
            "efeito de brilho leve se combinar. Ritmo rápido, batida de 1 a 1,5s por ideia.",
    ),
    Clean(
        "clean",
        "Estilo pronto LIMPO: fundo escuro ou claro chapado, texto branco ou preto, hierarquia clara, " +
            "fade e subida suave, muito respiro, nada de efeito chamativo, paleta mínima com um acento só. " +
            "Leitura instantânea, pouso calmo.",
    ),
    Editorial(
        "editorial",
        "Estilo pronto EDITORIAL: tipografia como imagem, um elemento herói e muito vazio, alinhamento " +
            "assimétrico pensado, contraste forte de tamanho entre título e apoio, entrada seca ou por " +
            "palavra, cor contida. Pôster, não anúncio genérico.",
    ),
    Neon(
        "neon",
        "Estilo pronto NEON: fundo escuro, cores vivas saturadas, brilho (lightglow) na cor da camada, " +
            "blend screen onde couber, entrada pop ou glitch curto, loop de pulso discreto. " +
            "Brilho serve a leitura, nunca apaga o texto.",
    );

    companion object {
        fun fromId(id: String?): AssistantStyle? = entries.firstOrNull { it.id == id }
    }
}

data class AssistantHistoryEntry(val request: String, val styleId: String?)

object AssistantHistory {
    const val MAX = 12

    fun add(entries: List<AssistantHistoryEntry>, request: String, styleId: String?): List<AssistantHistoryEntry> {
        val clean = request.trim().take(1000)
        if (clean.isBlank()) return entries
        val rest = entries.filterNot { it.request.equals(clean, ignoreCase = true) }
        return (listOf(AssistantHistoryEntry(clean, styleId)) + rest).take(MAX)
    }
}
