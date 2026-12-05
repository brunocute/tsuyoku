import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import com.tsuyoku.ai.ReplyRules
import com.tsuyoku.ai.ReplyText
import java.io.File

/** args: modelPath promptsTsv outFile. Same system words, sampler and checks as the phone. */
fun main(args: Array<String>) {
    val (modelPath, promptsPath, outPath) = args
    Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
    val rows = File(promptsPath).readLines().filter { it.isNotBlank() }.map { it.split('\t').let { p -> p[0] to p[1].replace("\n", "\n") } }
    val out = StringBuilder()
    var kept = 0
    var totalMs = 0L
    val t0 = System.currentTimeMillis()
    Engine(EngineConfig(modelPath = modelPath, backend = Backend.CPU(), cacheDir = File(outPath).parent)).use { engine ->
        engine.initialize()
        val loadMs = System.currentTimeMillis() - t0
        out.append("model\t${File(modelPath).name}\nload_ms\t$loadMs\n")
        rows.forEachIndexed { i, (facts, prompt) ->
            val s = System.currentTimeMillis()
            val raw = runCatching {
                engine.createConversation(ConversationConfig(systemInstruction = Contents.of(ReplyRules.STYLE), samplerConfig = SamplerConfig(topK = 40, topP = 0.9, temperature = 0.6)))
                    .use { it.sendMessage(prompt).toString() }
            }.getOrElse { "ERROR: ${it.message}" }
            val ms = System.currentTimeMillis() - s
            totalMs += ms
            val shown = ReplyRules.clean(ReplyText.tidy(raw), facts)
            if (shown != null) kept++
            out.append("#$i\t${ms}ms\t${if (shown != null) "KEPT" else "DROPPED"}\t${raw.replace("\n", " ")}\n")
            println("#$i ${ms}ms ${if (shown != null) "KEPT" else "DROPPED"}: ${raw.replace("\n", " ").take(160)}")
        }
    }
    out.append("kept\t$kept/${rows.size}\navg_ms\t${totalMs / rows.size}\n")
    File(outPath).writeText(out.toString())
    println("kept $kept/${rows.size}, average ${totalMs / rows.size} ms")
}
