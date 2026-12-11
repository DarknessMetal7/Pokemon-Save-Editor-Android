package br.com.darknessmetal7.saveeditor.storage

import java.security.MessageDigest

/**
 * Transacao segura de escrita do save — o coracao da seguranca do
 * app. Regras:
 *  1. Backup dos bytes originais criado e verificado (hash) ANTES
 *     de qualquer escrita no arquivo original.
 *  2. A edicao acontece numa copia em memoria (EditApplier, motor
 *     nativo), que reabre a copia e verifica checksum/destino.
 *     Formato desconhecido ou build de vitrine = recusa, sem escrita.
 *  3. So entao grava no URI original (se gravavel), relê e confere
 *     o hash. Qualquer falha tenta restaurar os bytes originais.
 *  4. Se o URI nao for gravavel, devolve a copia editada verificada
 *     para o usuario salvar via "Salvar copia editada" (CreateDocument)
 *     — nunca finge que gravou no original.
 *
 * As interfaces permitem testar tudo na JVM com gateways falsos.
 */

fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

data class BackupRecord(val id: String, val sha256: String, val size: Int)

interface BackupStore {
    /** Cria o backup e devolve o registro com o hash do conteudo. */
    fun createBackup(bytes: ByteArray, label: String): BackupRecord

    fun readBackup(id: String): ByteArray
}

interface SaveWriter {
    fun write(bytes: ByteArray)
    fun readBack(): ByteArray
}

sealed interface EditResult {
    /** Copia editada e verificada pelo motor (reaberta + checksum). */
    data class Success(val modified: ByteArray, val summary: String) : EditResult

    /** Recusa segura: nada deve ser escrito. */
    data class Refused(val reason: String) : EditResult
}

fun interface EditApplier {
    /** Aplica na copia; NAO pode alterar [original]. */
    fun apply(original: ByteArray): EditResult
}

sealed interface TransactionOutcome {
    val backup: BackupRecord?

    /** Gravado no arquivo original e verificado por releitura. */
    data class Written(
        val modified: ByteArray,
        val summary: String,
        override val backup: BackupRecord,
    ) : TransactionOutcome

    /** URI nao gravavel: copia pronta para "Salvar copia editada". */
    data class CopyReady(
        val modified: ByteArray,
        val summary: String,
        override val backup: BackupRecord,
    ) : TransactionOutcome

    /** Edicao recusada (desconhecido/vitrine/erro do motor). */
    data class Refused(
        val reason: String,
        override val backup: BackupRecord?,
    ) : TransactionOutcome

    /** Falha ao gravar; original restaurado e verificado. */
    data class FailedRestored(
        val reason: String,
        override val backup: BackupRecord,
    ) : TransactionOutcome

    /** Falha ao gravar E ao restaurar: orientar uso do backup. */
    data class FailedRestoreFailed(
        val reason: String,
        override val backup: BackupRecord,
    ) : TransactionOutcome
}

class SaveTransaction(private val backupStore: BackupStore) {

    fun execute(
        original: ByteArray,
        label: String,
        applier: EditApplier,
        writer: SaveWriter?,
    ): TransactionOutcome {
        val originalHash = sha256Hex(original)

        // 1) Backup verificado antes de qualquer escrita.
        val backup = try {
            backupStore.createBackup(original, label)
        } catch (e: Exception) {
            return TransactionOutcome.Refused(
                "Não consegui criar o backup (${e.message}). Nada foi escrito.",
                backup = null,
            )
        }
        val backupOk = backup.sha256 == originalHash && runCatching {
            sha256Hex(backupStore.readBackup(backup.id)) == originalHash
        }.getOrDefault(false)
        if (!backupOk) {
            return TransactionOutcome.Refused(
                "O backup não passou na verificação de hash. Nada foi escrito.",
                backup = backup,
            )
        }

        // 2) Edicao na copia (motor reabre e verifica por dentro).
        val result = try {
            applier.apply(original)
        } catch (e: Exception) {
            return TransactionOutcome.Refused(
                "Erro no motor de save: ${e.message}. Nada foi escrito.",
                backup = backup,
            )
        }
        val success = when (result) {
            is EditResult.Refused ->
                return TransactionOutcome.Refused(result.reason, backup)
            is EditResult.Success -> result
        }
        if (success.modified.size != original.size) {
            return TransactionOutcome.Refused(
                "A cópia editada mudou de tamanho " +
                    "(${original.size} → ${success.modified.size} bytes). " +
                    "Por segurança, nada foi escrito.",
                backup = backup,
            )
        }

        // 3) Sem permissao de escrita no original: copia para salvar.
        if (writer == null) {
            return TransactionOutcome.CopyReady(success.modified, success.summary, backup)
        }

        // 4) Grava, relê e confere o hash; falha = restaura.
        val modifiedHash = sha256Hex(success.modified)
        try {
            writer.write(success.modified)
            val readBack = writer.readBack()
            if (sha256Hex(readBack) != modifiedHash) {
                throw IllegalStateException(
                    "a releitura do arquivo não confere com a cópia editada",
                )
            }
        } catch (e: Exception) {
            val restored = runCatching {
                writer.write(original)
                sha256Hex(writer.readBack()) == originalHash
            }.getOrDefault(false)
            return if (restored) {
                TransactionOutcome.FailedRestored(
                    "Falha ao gravar (${e.message}). O arquivo original " +
                        "foi restaurado do backup em memória e verificado.",
                    backup,
                )
            } else {
                TransactionOutcome.FailedRestoreFailed(
                    "Falha ao gravar (${e.message}) e não consegui " +
                        "restaurar automaticamente. Use o backup " +
                        "exportável para recuperar o save original.",
                    backup,
                )
            }
        }

        return TransactionOutcome.Written(success.modified, success.summary, backup)
    }
}
