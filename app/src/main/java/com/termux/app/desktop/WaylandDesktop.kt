package com.termux.app.desktop

import android.content.Context
import android.os.Build
import android.system.Os
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import me.phie.tawc.compositor.NativeBridge

/**
 * Sesi desktop tanpa VNC: compositor Wayland berjalan di dalam aplikasi, XWayland (mode rootful,
 * satu jendela untuk seluruh layar X) menjadi kliennya, lalu XFCE/Openbox tersambung ke DISPLAY=:1.
 * Sesi tetap hidup saat layar ditinggalkan, sampai [stop] dipanggil.
 */
internal object WaylandDesktop {

    /** Pilihan skala. Makin kecil, layar X makin luas sehingga jendela lebih muat. */
    private val SCALES = floatArrayOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    private const val DEFAULT_SCALE = 1.5f
    private const val PREFS = "wayland_desktop"
    private const val PREF_SCALE = "scale"

    /** tawc PointerEmulation.NONE: hanya sentuhan asli, tanpa tiruan mouse. */
    private const val POINTER_EMULATION_NONE = 0
    private val X_SOCKET = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/tmp/.X11-unix/X1"

    fun interface Callback {
        fun onError(message: String)
    }

    /** Skala sesi yang sedang berjalan. */
    private var sScale = DEFAULT_SCALE
    private var sXwayland: Process? = null
    private var sSession: Process? = null
    private var sStarting = false

    @JvmStatic
    fun scale(context: Context): Float =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(PREF_SCALE, DEFAULT_SCALE)

    /** Memilih skala berikutnya; berlaku saat sesi dimulai lagi. */
    @JvmStatic
    fun nextScale(context: Context): Float {
        val current = scale(context)
        val next = SCALES.firstOrNull { it > current } ?: SCALES[0]
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(PREF_SCALE, next).apply()
        return next
    }

    /** APK ini membawa library display untuk arsitektur HP, dan Android-nya cukup baru. */
    @JvmStatic
    fun isSupported(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val dir = context.applicationInfo.nativeLibraryDir
        return File(dir, "libcompositor.so").exists() && File(dir, "libxwayland.so").exists() &&
            File(dir, "libxkbcomp.so").exists()
    }

    @JvmStatic
    @Synchronized
    fun isRunning(): Boolean = sStarting || sXwayland?.let { alive(it) } == true

    private fun alive(process: Process): Boolean = try {
        process.exitValue()
        false
    } catch (e: IllegalThreadStateException) {
        true
    }

    private fun logFile() = File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/wayland.log")

    /** Dipanggil di main thread setelah ukuran layar diketahui. */
    @JvmStatic
    @Synchronized
    fun start(context: Context, width: Int, height: Int, listener: NativeBridge.Listener, callback: Callback) {
        val app = context.applicationContext
        try {
            NativeBridge.load(app, listener)
        } catch (e: UnsatisfiedLinkError) {
            callback.onError(e.message.toString())
            return
        }
        if (isRunning()) return
        sStarting = true
        sScale = scale(app)

        Thread({
            try {
                val xwaylandDir = prepareFiles(app)
                setEnvironment(app, xwaylandDir)

                val prefs = TermuxAppSharedPreferences.build(app, false)
                val profile = DesktopProfile.fromId(prefs?.desktopProfile)
                TermuxDesktopManager.writeAllScripts(
                    profile,
                    TermuxDesktopManager.resolveResolution(profile, prefs?.desktopResolution)
                )
                // Matikan sesi lama di DISPLAY=:1.
                runScript(File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/stop-desktop.sh")).waitFor()
                File(X_SOCKET).delete()

                NativeBridge.nativeStartActivation(false)
                // Compositor bisa saja masih hidup dari sesi sebelumnya dengan skala lama.
                NativeBridge.nativeSetOutputScale(sScale)
                val xwayland = startXwayland(app, xwaylandDir, (width / sScale).toInt(), (height / sScale).toInt())
                synchronized(WaylandDesktop) { sXwayland = xwayland }

                var tries = 0
                while (tries < 100 && !File(X_SOCKET).exists() && alive(xwayland)) {
                    Thread.sleep(150)
                    tries++
                }
                if (!alive(xwayland) || !File(X_SOCKET).exists()) {
                    throw IOException("XWayland tidak jalan.\n" + logTail())
                }

                val session = runScript(File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".vnc/xstartup"))
                synchronized(WaylandDesktop) { sSession = session }
            } catch (e: Exception) {
                stop()
                callback.onError(e.message ?: e.toString())
            } finally {
                synchronized(WaylandDesktop) { sStarting = false }
            }
        }, "wayland-desktop").start()
    }

    /** Dipanggil compositor saat ada klien yang menunggu (compositor berhenti sendiri kalau kosong). */
    @JvmStatic
    fun startCompositor(width: Int, height: Int) {
        NativeBridge.nativeStartCompositor(sScale, width, height, false, POINTER_EMULATION_NONE)
        NativeBridge.nativeSetOutputScale(sScale)
        NativeBridge.nativeSetPointerEmulation(POINTER_EMULATION_NONE)
    }

    @JvmStatic
    @Synchronized
    fun stop() {
        sSession?.destroy()
        sXwayland?.destroy()
        sSession = null
        sXwayland = null
        try {
            runScript(File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/stop-desktop.sh"))
        } catch (ignored: IOException) {
        }
    }

    /** Membongkar data keyboard dan menautkan program XWayland ke lokasi yang diharapkannya. */
    private fun prepareFiles(context: Context): File {
        val dir = File(context.filesDir, "xwayland")
        val bin = File(dir, "bin")
        val updated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val stamp = File(dir, ".stamp-$updated")
        if (!bin.isDirectory && !bin.mkdirs()) throw IOException("Tidak bisa membuat $bin")

        if (!stamp.exists()) {
            val tar = File(context.cacheDir, "xwayland-share.tar")
            context.assets.open("xwayland/share.tar").use { input ->
                tar.outputStream().use { output -> input.copyTo(output) }
            }
            val process = ProcessBuilder("/system/bin/tar", "-xf", tar.absolutePath, "-C", dir.absolutePath)
                .redirectErrorStream(true)
                .redirectOutput(File(context.cacheDir, "xwayland-tar.log"))
                .start()
            val status = process.waitFor()
            tar.delete()
            if (status != 0) throw IOException("Gagal membongkar data XWayland (tar $status)")
            if (!stamp.createNewFile()) throw IOException("Tidak bisa menulis $stamp")
        }

        val libs = context.applicationInfo.nativeLibraryDir
        link(File(libs, "libxwayland.so"), File(bin, "Xwayland"))
        link(File(libs, "libxkbcomp.so"), File(bin, "xkbcomp"))
        return dir
    }

    private fun link(target: File, link: File) {
        // delete() pada symlink hanya menghapus tautannya.
        link.delete()
        Os.symlink(target.absolutePath, link.absolutePath)
    }

    // Di luar $PREFIX/tmp: soket compositor hanya dibuat sekali selama aplikasi hidup,
    // jadi tidak boleh ikut terhapus saat tmp dibersihkan.
    private fun shareDir() = File(TermuxConstants.TERMUX_FILES_DIR_PATH, "cyberorg-wl")

    private fun setEnvironment(context: Context, xwaylandDir: File) {
        val share = shareDir()
        val tmp = File(TermuxConstants.TERMUX_PREFIX_DIR_PATH, "tmp")
        // XWayland bukan root, jadi tidak mau membuat .X11-unix sendiri.
        for (dir in listOf(share, File(tmp, "xkb"), File(tmp, ".X11-unix"), logFile().parentFile!!)) {
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Tidak bisa membuat $dir")
        }
        val env = mapOf(
            "TAWC_APP_DATA_DIR" to context.applicationInfo.dataDir,
            "TAWC_APP_FILES_DIR" to context.filesDir.absolutePath,
            "TAWC_APP_SHARE_DIR" to share.absolutePath,
            "TAWC_DISTROS_DIR" to File(context.filesDir, "distros").absolutePath,
            "TAWC_XWAYLAND_DIR" to xwaylandDir.absolutePath,
            "TAWC_XWAYLAND_RUNTIME_DIR" to tmp.absolutePath,
            "TAWC_XKB_CONFIG_ROOT" to File(xwaylandDir, "share/X11/xkb").absolutePath,
            "TAWC_NATIVE_LIB_DIR" to context.applicationInfo.nativeLibraryDir,
            "TAWC_XWAYLAND_ENABLED" to "0"
        )
        for ((name, value) in env) Os.setenv(name, value, true)
    }

    private fun startXwayland(context: Context, xwaylandDir: File, width: Int, height: Int): Process {
        val libs = context.applicationInfo.nativeLibraryDir
        val command = mutableListOf(
            File(xwaylandDir, "bin/Xwayland").absolutePath, ":1",
            "-geometry", "${width}x$height", "-nolisten", "local",
            // Layar sentuh: tidak perlu panah kursor.
            "-nocursor"
        )
        // Tanpa libandroid-shmem, MIT-SHM memanggil shmat SysV yang diblokir seccomp Android.
        if (!File(libs, "libandroid-shmem.so").exists()) {
            command.add("-extension")
            command.add("MIT-SHM")
        }
        val builder = ProcessBuilder(command)
        // Lokasi data XKB di dalam Xwayland ditulis relatif terhadap folder data aplikasi.
        builder.directory(File(context.applicationInfo.dataDir))
        val env = builder.environment()
        env["WAYLAND_DISPLAY"] = File(shareDir(), "wayland-0").absolutePath
        env["XDG_RUNTIME_DIR"] = TermuxConstants.TERMUX_PREFIX_DIR_PATH + "/tmp"
        env["LD_LIBRARY_PATH"] = libs
        builder.redirectErrorStream(true).redirectOutput(logFile())
        return builder.start()
    }

    private fun runScript(script: File): Process {
        val prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH
        val builder = ProcessBuilder("$prefix/bin/sh", script.absolutePath)
        builder.directory(File(TermuxConstants.TERMUX_HOME_DIR_PATH))
        val env = builder.environment()
        env["HOME"] = TermuxConstants.TERMUX_HOME_DIR_PATH
        env["PREFIX"] = prefix
        env["PATH"] = "$prefix/bin:" + env["PATH"]
        env["TMPDIR"] = "$prefix/tmp"
        env["DISPLAY"] = ":1"
        env.remove("LD_LIBRARY_PATH")
        env.remove("XDG_RUNTIME_DIR")
        val exec = File(prefix, "lib/libtermux-exec.so")
        if (exec.exists()) env["LD_PRELOAD"] = exec.absolutePath
        builder.redirectErrorStream(true)
            .redirectOutput(File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux-desktop/wayland-session.log"))
        return builder.start()
    }

    /** Beberapa ratus karakter terakhir log XWayland, untuk ditampilkan saat gagal. */
    @JvmStatic
    fun logTail(): String = try {
        RandomAccessFile(logFile(), "r").use { file ->
            val length = minOf(file.length(), 800L).toInt()
            val data = ByteArray(length)
            file.seek(file.length() - length)
            file.readFully(data)
            String(data, Charsets.UTF_8)
        }
    } catch (e: IOException) {
        ""
    }
}
