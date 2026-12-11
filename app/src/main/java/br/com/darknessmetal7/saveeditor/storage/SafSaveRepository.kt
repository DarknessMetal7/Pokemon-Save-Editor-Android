package br.com.darknessmetal7.saveeditor.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Acesso ao arquivo de save via SAF (Storage Access Framework).
 * O app nao assume pasta de emulador nenhuma e nao pede permissao
 * ampla de armazenamento: o usuario escolhe o arquivo, e so esse
 * arquivo pode ser lido/gravado.
 */
class SafSaveRepository(private val context: Context) {

    data class PickedSave(
        val uri: Uri,
        val displayName: String,
        val size: Long,
        val writable: Boolean,
    )

    /**
     * Registra a permissao persistente (quando concedida) e descobre
     * nome/tamanho/gravavel. Pede leitura+escrita; se o provedor so
     * conceder leitura, o save abre em modo "salvar copia editada".
     */
    fun registerPicked(uri: Uri): PickedSave {
        val resolver = context.contentResolver
        var writable = false
        try {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            writable = resolver.persistedUriPermissions.any {
                it.uri == uri && it.isWritePermission
            }
        } catch (e: SecurityException) {
            // Provedor nao concedeu escrita (ou nao permite persistir):
            // tenta persistir so a leitura e segue sem escrita direta.
            runCatching {
                resolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            writable = false
        }

        var name = "save"
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return PickedSave(uri, name, size, writable)
    }

    /** Le todos os bytes (com teto de seguranca). */
    fun readAll(uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Não consegui abrir o arquivo escolhido.")
        return input.use { stream ->
            val buffer = ByteArray(MAX_SAVE_BYTES + 1)
            var total = 0
            while (true) {
                val read = stream.read(buffer, total, buffer.size - total)
                if (read < 0) break
                total += read
                if (total > MAX_SAVE_BYTES) {
                    throw IllegalStateException(
                        "Arquivo grande demais para ser um save " +
                            "(limite de ${MAX_SAVE_BYTES / (1024 * 1024)} MB).",
                    )
                }
            }
            buffer.copyOf(total)
        }
    }

    /** Gravador do arquivo original (so usado se gravavel). */
    fun writerFor(uri: Uri): SaveWriter = object : SaveWriter {
        override fun write(bytes: ByteArray) {
            // "wt" = escrita truncando o conteudo anterior.
            val output = context.contentResolver.openOutputStream(uri, "wt")
                ?: throw IllegalStateException("Não consegui abrir o arquivo para gravar.")
            output.use { it.write(bytes) }
        }

        override fun readBack(): ByteArray = readAll(uri)
    }

    /** Grava bytes num URI novo (CreateDocument) e verifica por hash. */
    fun writeCopyAndVerify(uri: Uri, bytes: ByteArray): Boolean {
        val output = context.contentResolver.openOutputStream(uri, "wt")
            ?: return false
        output.use { it.write(bytes) }
        return sha256Hex(readAll(uri)) == sha256Hex(bytes)
    }

    companion object {
        /** Saves Gen 1-7 tem no maximo ~1 MB; 16 MB e folga segura. */
        const val MAX_SAVE_BYTES = 16 * 1024 * 1024
    }
}

/**
 * Backups em armazenamento privado do app (filesDir/backups),
 * com timestamp no nome. O usuario pode exportar qualquer backup
 * via SAF ("Exportar backup") para guardar onde quiser.
 */
class FileBackupStore(private val context: Context) : BackupStore {

    private val dir: File
        get() = File(context.filesDir, "backups").apply { mkdirs() }

    override fun createBackup(bytes: ByteArray, label: String): BackupRecord {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val safeLabel = label.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "save" }
        var file = File(dir, "backup-$stamp-$safeLabel.bin")
        var suffix = 1
        while (file.exists()) {
            file = File(dir, "backup-$stamp-$safeLabel-$suffix.bin")
            suffix++
        }
        file.writeBytes(bytes)
        val written = file.readBytes()
        return BackupRecord(
            id = file.name,
            sha256 = sha256Hex(written),
            size = written.size,
        )
    }

    override fun readBackup(id: String): ByteArray {
        // id e sempre o nome simples gerado acima; sem caminho.
        val file = File(dir, File(id).name)
        return file.readBytes()
    }

    fun backupFile(id: String): File = File(dir, File(id).name)
}
