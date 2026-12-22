package com.bcw.classeviva.data.smart.engine

/**
 * Il modello di significato con LiteRT-LM. La libreria si usa per nome perché è compilata con un Kotlin e un Java più
 * nuovi di quelli di BCW, che i compilatori di BCW rifiutano; sul telefono funziona. Quando BCW passa a Kotlin 2.4
 * si può chiamare in modo normale. Le classi non vengono rinominate (`proguard-rules.pro`).
 */
internal class EmbeddingBridge(modelPath: String, cacheDir: String?) : AutoCloseable {
    private fun type(name: String): Class<*> = Class.forName("com.google.ai.edge.litertlm.$name")

    private val inputType = type("InputData\$Text")
    private val newInput = inputType.getConstructor(String::class.java)
    private val options = type("EmbeddingOptions").getConstructor().newInstance()
    private val engineType = type("EmbeddingEngine")
    private val compute = engineType.getMethod("computeEmbedding", List::class.java, options.javaClass)
    private val vector = type("EmbeddingResponse").getMethod("getEmbedding")
    private val engine: Any

    /** Carica il modello: ci mette qualche secondo, mai sul thread principale. */
    init {
        val backend = type("Backend")
        val cpu = type("Backend\$CPU").getConstructor().newInstance()
        val config = type("EmbeddingEngineConfig").getConstructor(String::class.java, backend, backend, backend, String::class.java).newInstance(modelPath, cpu, null, null, cacheDir)
        engine = engineType.getConstructor(config.javaClass).newInstance(config)
        engineType.getMethod("initialize").invoke(engine)
    }

    /** I numeri del testo (768). */
    fun embed(text: String): FloatArray = vector.invoke(compute.invoke(engine, listOf(newInput.newInstance(text)), options)) as FloatArray

    override fun close() {
        engineType.getMethod("close").invoke(engine)
    }
}
