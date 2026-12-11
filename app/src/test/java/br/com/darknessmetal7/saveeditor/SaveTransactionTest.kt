package br.com.darknessmetal7.saveeditor

import br.com.darknessmetal7.saveeditor.storage.BackupRecord
import br.com.darknessmetal7.saveeditor.storage.BackupStore
import br.com.darknessmetal7.saveeditor.storage.EditApplier
import br.com.darknessmetal7.saveeditor.storage.EditResult
import br.com.darknessmetal7.saveeditor.storage.SaveTransaction
import br.com.darknessmetal7.saveeditor.storage.SaveWriter
import br.com.darknessmetal7.saveeditor.storage.TransactionOutcome
import br.com.darknessmetal7.saveeditor.storage.sha256Hex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Transacao segura com gateways falsos (sem Android, sem nativo). */
class SaveTransactionTest {

    private class FakeBackupStore(
        private val events: MutableList<String>,
        private val corruptHash: Boolean = false,
    ) : BackupStore {
        private val files = mutableMapOf<String, ByteArray>()

        override fun createBackup(bytes: ByteArray, label: String): BackupRecord {
            events += "backup"
            files["backup-1"] = bytes.copyOf()
            return BackupRecord(
                id = "backup-1",
                sha256 = if (corruptHash) "0".repeat(64) else sha256Hex(bytes),
                size = bytes.size,
            )
        }

        override fun readBackup(id: String): ByteArray = files.getValue(id)
    }

    private class FakeWriter(
        private val events: MutableList<String>,
        initial: ByteArray,
        private val failWrites: Int = 0,
        private val corruptReadBackOnce: Boolean = false,
    ) : SaveWriter {
        var content: ByteArray = initial.copyOf()
        private var writes = 0
        private var corrupted = false

        override fun write(bytes: ByteArray) {
            events += "write"
            writes++
            if (writes <= failWrites) throw IllegalStateException("disco cheio")
            content = bytes.copyOf()
        }

        override fun readBack(): ByteArray {
            events += "readBack"
            if (corruptReadBackOnce && !corrupted) {
                corrupted = true
                return ByteArray(content.size) { 9 }
            }
            return content.copyOf()
        }
    }

    private val original = byteArrayOf(1, 2, 3, 4)
    private val modified = byteArrayOf(5, 6, 7, 8)

    @Test
    fun `backup e criado antes de gravar e sucesso verifica releitura`() {
        val events = mutableListOf<String>()
        val writer = FakeWriter(events, original)
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Success(modified, "ok") },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.Written)
        assertArrayEquals(modified, writer.content)
        assertEquals(listOf("backup", "write", "readBack"), events)
    }

    @Test
    fun `formato desconhecido recusa sem escrever`() {
        val events = mutableListOf<String>()
        val writer = FakeWriter(events, original)
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Refused("não reconhecido") },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.Refused)
        assertArrayEquals(original, writer.content)
        assertTrue("write" !in events)
    }

    @Test
    fun `falha ao gravar restaura o original`() {
        val events = mutableListOf<String>()
        // Primeira escrita falha; a de restauracao funciona.
        val writer = FakeWriter(events, original, failWrites = 1)
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Success(modified, "ok") },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.FailedRestored)
        assertArrayEquals(original, writer.content)
    }

    @Test
    fun `releitura divergente restaura o original`() {
        val events = mutableListOf<String>()
        val writer = FakeWriter(events, original, corruptReadBackOnce = true)
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Success(modified, "ok") },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.FailedRestored)
        assertArrayEquals(original, writer.content)
    }

    @Test
    fun `sem escrita direta devolve copia pronta sem tocar no original`() {
        val events = mutableListOf<String>()
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Success(modified, "ok") },
            writer = null,
        )
        assertTrue(outcome is TransactionOutcome.CopyReady)
        assertEquals(listOf("backup"), events)
    }

    @Test
    fun `backup com hash errado aborta antes de tudo`() {
        val events = mutableListOf<String>()
        val writer = FakeWriter(events, original)
        var applied = false
        val outcome = SaveTransaction(
            FakeBackupStore(events, corruptHash = true),
        ).execute(
            original, "teste",
            EditApplier {
                applied = true
                EditResult.Success(modified, "ok")
            },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.Refused)
        assertTrue(!applied)
        assertTrue("write" !in events)
    }

    @Test
    fun `copia com tamanho diferente e recusada`() {
        val events = mutableListOf<String>()
        val writer = FakeWriter(events, original)
        val outcome = SaveTransaction(FakeBackupStore(events)).execute(
            original, "teste",
            EditApplier { EditResult.Success(byteArrayOf(1, 2, 3), "ok") },
            writer,
        )
        assertTrue(outcome is TransactionOutcome.Refused)
        assertArrayEquals(original, writer.content)
    }
}
