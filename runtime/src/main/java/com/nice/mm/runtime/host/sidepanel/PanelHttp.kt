package com.nice.mm.runtime.host.sidepanel
internal object PanelHttp {
    fun readText(input: java.io.InputStream, maximum: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            require(out.size() + size <= maximum)
            out.write(buffer, 0, size)
        }
        return out.toString("UTF-8")
    }
}
