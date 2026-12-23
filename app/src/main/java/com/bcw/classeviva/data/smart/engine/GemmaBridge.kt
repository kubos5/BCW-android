package com.bcw.classeviva.data.smart.engine

/**
 * Gemma con LiteRT-LM. La libreria si usa per nome perché è compilata con un Kotlin e un Java più nuovi di quelli di
 * BCW, che i compilatori di BCW rifiutano; sul telefono funziona. Quando BCW passa a Kotlin 2.4 si può chiamare in modo
 * normale. Le classi non vengono rinominate (`proguard-rules.pro`). Si usa `Session` e non `Conversation`, che vorrebbe
 * anche Gson; il formato delle domande del modello lo mette la libreria.
 */
internal class GemmaBridge(modelPath: String, cacheDir: String) : AutoCloseable {
    private fun type(name: String): Class<*> = Class.forName("com.google.ai.edge.litertlm.$name")

    private val newInput = type("InputData\$Text").getConstructor(String::class.java)
    private val samplerType = type("SamplerConfig")
    /** Sempre la parola più probabile: la stessa domanda ha sempre la stessa risposta. */
    private val sampler = samplerType.getConstructor(Int::class.java, Double::class.java, Double::class.java, Int::class.java).newInstance(1, 1.0, 0.0, 0)
    private val sessionConfig = type("SessionConfig")
        .getConstructor(samplerType, type("LoraConfig"), java.lang.Boolean::class.java, type("SpeculativeDecodingConfig"), Integer::class.java, java.lang.Boolean::class.java)
    private val engineType = type("Engine")
    private val sessionType = type("Session")
    private val createSession = engineType.getMethod("createSession", sessionConfig.declaringClass)
    private val generateContent = sessionType.getMethod("generateContent", List::class.java)
    private val cancelProcess = sessionType.getMethod("cancelProcess")
    private val closeSession = sessionType.getMethod("close")
    private val engine: Any
    private var session: Any? = null

    /** Carica il modello: ci mette qualche secondo (la prima volta di più), mai sul thread principale. */
    init {
        val backend = type("Backend")
        val cpu = type("Backend\$CPU").getConstructor().newInstance()
        val config = type("EngineConfig").getConstructor(String::class.java, backend, backend, backend, Integer::class.java, Integer::class.java, String::class.java)
            .newInstance(modelPath, cpu, null, null, MAX_TOKENS, null, cacheDir)
        engine = engineType.getConstructor(config.javaClass).newInstance(config)
        engineType.getMethod("initialize").invoke(engine)
    }

    fun generate(prompt: String, maxTokens: Int): String {
        val current = createSession.invoke(engine, sessionConfig.newInstance(sampler, null, null, null, maxTokens, true))!!
        synchronized(this) { session = current }
        try {
            return generateContent.invoke(current, listOf(newInput.newInstance(prompt))) as String
        } finally {
            synchronized(this) { session = null }
            closeSession.invoke(current)
        }
    }

    /** Ferma la risposta in corso, da un altro thread. */
    fun cancel() = synchronized(this) { session?.let { cancelProcess.invoke(it) }; Unit }

    override fun close() {
        engineType.getMethod("close").invoke(engine)
    }

    private companion object {
        /** Domanda e risposta insieme. Le domande di BCW stanno in circa 2.000. */
        const val MAX_TOKENS = 3072
    }
}
