package com.v2ray.ang.handler

import com.v2ray.ang.AngApplication
import java.io.File
import java.io.RandomAccessFile

// Only protect local subscription commits, never hold the lock during HTTP.
internal object ShieldSubscriptionMutation {
    @Synchronized
    fun <T> locked(block: () -> T): T {
        val file = File(AngApplication.application.noBackupFilesDir, "shield-subscription-mutation.lock")
        RandomAccessFile(file, "rw").use { handle ->
            handle.channel.lock().use { return block() }
        }
    }
}
