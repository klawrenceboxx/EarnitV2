package com.kaleel.earnitv2

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Base64
import java.io.File

/** Reads and writes saved settings in the benchmark build, which `run-as` can't open. Only adb holds DUMP. */
class BenchmarkDataReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra("name")?.takeIf { it.matches(Regex("[a-z_0-9]+")) } ?: return
        val file = File(context.dataDir, "shared_prefs/$name.xml")
        val body = intent.getStringExtra("body")
        if (body == null) {
            setResult(0, if (file.exists()) Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) else "", null)
            return
        }
        file.parentFile?.mkdirs()
        file.writeBytes(Base64.decode(body, Base64.DEFAULT))
        // The old values are cached in memory, so start again with the new ones.
        Process.killProcess(Process.myPid())
    }
}
