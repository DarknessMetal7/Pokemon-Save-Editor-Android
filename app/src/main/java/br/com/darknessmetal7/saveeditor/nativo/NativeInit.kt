package br.com.darknessmetal7.saveeditor.nativo

import android.content.Context
import java.io.File

/**
 * Inicializacao do motor nativo:
 *  1. Extrai os arquivos de assets/personal/ (tabelas do PKSM-Core,
 *     copiadas para o APK pelo CI) para filesDir/personal/, de forma
 *     idempotente (so copia o que falta ou mudou de tamanho).
 *  2. Cria filesDir/strings/ (o core espera a pasta; nao usamos as
 *     strings dele).
 *  3. nativeInit faz chdir(filesDir): o core le "personal/..."
 *     relativo, conforme cpp/include/PKSMCORE_CONFIG.h.
 *
 * Retorna null em sucesso, ou a mensagem de erro em pt-BR. Sem as
 * tabelas Personal o app NAO abre save nenhum (honestidade: clone e
 * nivel 100 dependem delas).
 */
object NativeInit {

    @Volatile
    private var done = false

    @Synchronized
    fun ensure(context: Context): String? {
        if (done) return null
        val filesDir = context.filesDir
        val personalDir = File(filesDir, "personal").apply { mkdirs() }
        File(filesDir, "strings").mkdirs()

        val assets = context.assets.list("personal")
            ?.filter { it.startsWith("personal") }
            .orEmpty()
        if (assets.size < 12) {
            return "Tabelas do motor (Personal) não estão neste APK " +
                "(${assets.size} arquivos). Este build provavelmente " +
                "não passou pelo passo do CI que copia as tabelas do " +
                "PKSM-Core. Nenhum save será aberto."
        }
        try {
            for (name in assets) {
                val target = File(personalDir, name)
                val assetSize = context.assets.open("personal/$name").use {
                    it.available().toLong()
                }
                if (target.exists() && target.length() == assetSize && assetSize > 0) {
                    continue
                }
                context.assets.open("personal/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                if (target.length() != assetSize) {
                    return "Falha ao extrair a tabela $name do motor."
                }
            }
        } catch (e: Exception) {
            return "Falha ao preparar as tabelas do motor: ${e.message}"
        }

        return when (NativeBridge.nativeInit(filesDir.absolutePath)) {
            0 -> {
                done = true
                null
            }
            2 -> "Tabelas do motor incompletas em ${personalDir.absolutePath}."
            else -> "Não consegui inicializar o motor nativo."
        }
    }
}
