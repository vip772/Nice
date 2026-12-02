package com.nice.mm.runtime.host.realtail

import android.app.Application
import android.util.AtomicFile
import com.nice.mm.core.realtail.GroupRealNameTailStore
import com.nice.mm.runtime.host.HostEnvironment
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** One bounded active-account snapshot, separate from user settings and never backed up as config. */
internal class RealNameTailPersistence(application: Application, private val account: String) {
    private val file = AtomicFile(File(application.filesDir, "Nice_real_name_tail.bin"))
    fun restore(store: GroupRealNameTailStore) {
        HostEnvironment.requireWorker()
        if (!file.baseFile.exists()) return
        require(file.baseFile.length() <= GroupRealNameTailStore.MAX_SERIALIZED_BYTES + 1024L) { "Real-name cache file capacity" }
        DataInputStream(file.openRead()).use { input ->
            require(input.readInt() == MAGIC) { "Real-name cache version" }
            val savedAccount = input.readUTF()
            val size = input.readInt()
            require(size in 0..GroupRealNameTailStore.MAX_SERIALIZED_BYTES) { "Real-name cache payload capacity" }
            if (savedAccount != account) return
            val bytes = ByteArray(size)
            input.readFully(bytes)
            require(input.read() == -1) { "Real-name cache trailing data" }
            require(store.restore(bytes)) { "Real-name cache payload invalid" }
        }
    }
    fun save(store: GroupRealNameTailStore) {
        HostEnvironment.requireWorker()
        val bytes = store.serialize()
        val stream = file.startWrite()
        try {
            val out = DataOutputStream(stream)
            out.writeInt(MAGIC); out.writeUTF(account); out.writeInt(bytes.size); out.write(bytes)
            out.flush()
            file.finishWrite(stream)
        } catch (failure: Throwable) { file.failWrite(stream); throw failure }
    }
    private companion object { const val MAGIC = 0x4E525431 }
}
