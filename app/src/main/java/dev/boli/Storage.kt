package dev.boli

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class Vault {
    private val secret by lazy {
        // Keep the original alias so existing encrypted settings and history remain readable.
        val name = "boli_private_v1"
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(name, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
    }

    fun seal(plain: String, scope: String): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, secret)
        updateAAD(scope.toByteArray())
        iv + doFinal(plain.toByteArray())
    }

    fun open(blob: ByteArray, scope: String): String = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, blob, 0, 12))
        updateAAD(scope.toByteArray())
        doFinal(blob, 12, blob.size - 12).decodeToString()
    }
}

@Entity
data class Entry(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val sealed: ByteArray)

@Dao
interface Entries {
    @Insert suspend fun add(row: Entry)
    @Query("SELECT * FROM Entry ORDER BY time DESC") fun rows(): Flow<List<Entry>>
    @Query("DELETE FROM Entry WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Entry WHERE time <= :before") suspend fun purge(before: Long)
}

@Database(entities = [Entry::class], version = 1)
abstract class History : RoomDatabase() { abstract fun entries(): Entries }

class Chupi : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val vault = Vault()
    private val settings by lazy { AtomicFile(File(noBackupFilesDir, "preferences.bin")) }
    val prefs = MutableStateFlow(Config())
    val ready = MutableStateFlow(false)
    val problem = MutableStateFlow("")
    val connected = MutableStateFlow(false)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    val entries by lazy { Room.databaseBuilder(this, History::class.java, "history.db").build().entries() }
    val models by lazy { Models(this) }
    val session by lazy { Session(this) }
    val history by lazy {
        entries.rows().map { rows -> rows.mapNotNull { row ->
            runCatching { row to Dictation.decode(vault.open(row.sealed, "entry/${row.time}")) }.getOrNull()
        } }.flowOn(Dispatchers.IO)
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            try {
                prefs.value = withContext(writer) {
                    if (settings.baseFile.exists()) Config.decode(vault.open(settings.readFully(), "settings")) else Config()
                }
                ready.value = true
                while (isActive) {
                    expire()
                    delay(600_000)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                problem.value = "Could not open private storage. Unlock your device and restart Chupi."
            }
        }
    }

    fun update(change: (Config) -> Config) {
        if (!ready.value) return
        val old = prefs.value
        val value = change(old)
        prefs.value = value
        scope.launch(writer) {
            runCatching {
                val bytes = vault.seal(value.encode(), "settings")
                val stream = settings.startWrite()
                try {
                    stream.write(bytes)
                    settings.finishWrite(stream)
                } catch (e: Exception) {
                    settings.failWrite(stream)
                    throw e
                }
            }.onFailure { problem.value = "Settings could not be saved. Check device storage." }
            if (old.days != value.days) expire()
        }
    }

    suspend fun expire() {
        val days = prefs.value.days
        entries.purge(if (days == 0) Long.MAX_VALUE else System.currentTimeMillis() - days * 86_400_000L)
    }

    fun save(d: Dictation) {
        scope.launch(writer) {
            if (prefs.value.days == 0) return@launch
            val time = System.currentTimeMillis()
            runCatching { entries.add(Entry(time = time, sealed = vault.seal(d.encode(), "entry/$time"))) }
                .onFailure { problem.value = "Couldn't save this dictation to history." }
        }
    }
}

val Context.chupi: Chupi get() = applicationContext as Chupi
