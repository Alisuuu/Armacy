package com.rk.terminal

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.view.Surface
import com.rk.file.sandboxDir
import com.termux.x11.CmdEntryPoint
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val TX_START = IBinder.FIRST_CALL_TRANSACTION + 0
private const val TX_GET_CONN = IBinder.FIRST_CALL_TRANSACTION + 1
private const val TX_WIN_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 2
private const val TX_CURSOR_CHANGED = IBinder.FIRST_CALL_TRANSACTION + 3
private const val TX_SHUTDOWN = IBinder.FIRST_CALL_TRANSACTION + 4
private const val X11_DESCRIPTOR = "com.rk.terminal.IX11Server"

class X11ServerProxy(private val remote: IBinder) {
    fun startDisplay(displayNum: Int): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(X11_DESCRIPTOR)
            data.writeInt(displayNum)
            remote.transact(TX_START, data, reply, 0)
            reply.readException()
            reply.readInt() != 0
        } catch (_: Throwable) {
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun getXConnection(): ParcelFileDescriptor? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(X11_DESCRIPTOR)
            remote.transact(TX_GET_CONN, data, reply, 0)
            reply.readException()
            if (reply.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(reply) else null
        } catch (_: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun windowChanged(surface: Surface?) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(X11_DESCRIPTOR)
            if (surface != null) {
                data.writeInt(1)
                surface.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            remote.transact(TX_WIN_CHANGED, data, reply, 0)
            reply.readException()
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun cursorWindowChanged(surface: Surface?) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(X11_DESCRIPTOR)
            if (surface != null) {
                data.writeInt(1)
                surface.writeToParcel(data, 0)
            } else {
                data.writeInt(0)
            }
            remote.transact(TX_CURSOR_CHANGED, data, reply, 0)
            reply.readException()
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun shutdown() {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(X11_DESCRIPTOR)
            remote.transact(TX_SHUTDOWN, data, reply, IBinder.FLAG_ONEWAY)
        } catch (_: Throwable) {
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}

open class X11ServerService : Service() {
    private var entryPoint: CmdEntryPoint? = null
    private var currentDisplay: Int = 1

    private val binder =
        object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                when (code) {
                    TX_START -> {
                        data.enforceInterface(X11_DESCRIPTOR)
                        val displayNum = data.readInt()
                        val ok = startX11(displayNum)
                        reply?.writeNoException()
                        reply?.writeInt(if (ok) 1 else 0)
                        return true
                    }
                    TX_GET_CONN -> {
                        data.enforceInterface(X11_DESCRIPTOR)
                        val pfd = entryPoint?.getXConnection()
                        reply?.writeNoException()
                        if (pfd != null && reply != null) {
                            reply.writeInt(1)
                            pfd.writeToParcel(reply, ParcelFileDescriptor.PARCELABLE_WRITE_RETURN_VALUE)
                        } else {
                            reply?.writeInt(0)
                        }
                        return true
                    }
                    TX_WIN_CHANGED -> {
                        data.enforceInterface(X11_DESCRIPTOR)
                        val sfc = if (data.readInt() != 0) Surface.CREATOR.createFromParcel(data) else null
                        entryPoint?.windowChanged(sfc)
                        reply?.writeNoException()
                        return true
                    }
                    TX_CURSOR_CHANGED -> {
                        data.enforceInterface(X11_DESCRIPTOR)
                        val sfc = if (data.readInt() != 0) Surface.CREATOR.createFromParcel(data) else null
                        entryPoint?.cursorWindowChanged(sfc)
                        reply?.writeNoException()
                        return true
                    }
                    TX_SHUTDOWN -> {
                        data.enforceInterface(X11_DESCRIPTOR)
                        cleanupAndExit()
                        return true
                    }
                }
                return super.onTransact(code, data, reply, flags)
            }
        }

    @Synchronized
    private fun startX11(displayNum: Int): Boolean {
        if (entryPoint != null && currentDisplay == displayNum) return true
        currentDisplay = displayNum
        return runCatching {
            val tmpDir = File(sandboxDir(), "tmp").apply { mkdirs() }
            Os.setenv("TMPDIR", tmpDir.absolutePath, true)
            File(tmpDir, ".X$displayNum-lock").delete()
            File(tmpDir, ".X11-unix/X$displayNum").delete()
            val xkbDir = File(sandboxDir(), "usr/share/X11/xkb")
            if (xkbDir.isDirectory) {
                Os.setenv("XKB_CONFIG_ROOT", xkbDir.absolutePath, false)
            }
            CmdEntryPoint.ctx = applicationContext
            val ht = HandlerThread("XlorieServer-$displayNum").apply { start() }
            val latch = CountDownLatch(1)
            var startedOk = false
            Handler(ht.looper).post {
                runCatching {
                    val ep = CmdEntryPoint()
                    if (ep.start(arrayOf(":$displayNum", "-ac", "-listen", "tcp"))) {
                        entryPoint = ep
                        startedOk = true
                    }
                }
                latch.countDown()
            }
            latch.await(6, TimeUnit.SECONDS)
            startedOk
        }.getOrDefault(false)
    }

    private fun cleanupAndExit() {
        runCatching {
            val tmpDir = File(sandboxDir(), "tmp")
            File(tmpDir, ".X$currentDisplay-lock").delete()
            File(tmpDir, ".X11-unix/X$currentDisplay").delete()
        }
        stopSelf()
        Process.killProcess(Process.myPid())
    }

    override fun onBind(intent: Intent?): IBinder = binder
}

class X11ServerService1 : X11ServerService()
class X11ServerService2 : X11ServerService()
class X11ServerService3 : X11ServerService()
class X11ServerService4 : X11ServerService()
class X11ServerService5 : X11ServerService()
class X11ServerService6 : X11ServerService()

object X11ProcessPool {
    private val serviceClasses =
        listOf(
            X11ServerService1::class.java,
            X11ServerService2::class.java,
            X11ServerService3::class.java,
            X11ServerService4::class.java,
            X11ServerService5::class.java,
            X11ServerService6::class.java,
        )

    private val proxies = ConcurrentHashMap<Int, X11ServerProxy>()
    private val connections = ConcurrentHashMap<Int, ServiceConnection>()
    private val mutexes = ConcurrentHashMap<Int, Mutex>()

    suspend fun ensureStarted(context: Context, displayNum: Int): X11ServerProxy? {
        val mutex = mutexes.getOrPut(displayNum) { Mutex() }
        return mutex.withLock {
            proxies[displayNum]?.let { existing ->
                val ok = withContext(Dispatchers.IO) { runCatching { existing.startDisplay(displayNum) }.getOrDefault(false) }
                if (ok) return@withLock existing
                stopDisplay(context, displayNum)
            }
            val slotIdx = (displayNum - 1).coerceIn(0, serviceClasses.lastIndex)
            val appCtx = context.applicationContext
            val deferred = CompletableDeferred<X11ServerProxy?>()
            val conn =
                object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                        if (service != null) {
                            val proxy = X11ServerProxy(service)
                            proxies[displayNum] = proxy
                            connections[displayNum] = this
                            if (!deferred.isCompleted) deferred.complete(proxy)
                        } else if (!deferred.isCompleted) {
                            deferred.complete(null)
                        }
                    }

                    override fun onServiceDisconnected(name: ComponentName?) {
                        proxies.remove(displayNum)
                        connections.remove(displayNum)
                    }
                }
            val intent = Intent(appCtx, serviceClasses[slotIdx])
            val bound = appCtx.bindService(intent, conn, Context.BIND_AUTO_CREATE)
            if (!bound) return@withLock null
            val proxy = withTimeoutOrNull(6_000L) { deferred.await() }
            if (proxy == null) {
                runCatching { appCtx.unbindService(conn) }
                proxies.remove(displayNum)
                connections.remove(displayNum)
                return@withLock null
            }
            val ok = withContext(Dispatchers.IO) { runCatching { proxy.startDisplay(displayNum) }.getOrDefault(false) }
            if (!ok) {
                stopDisplay(context, displayNum)
                return@withLock null
            }
            proxy
        }
    }

    fun getProxy(displayNum: Int): X11ServerProxy? = proxies[displayNum]

    fun stopDisplay(context: Context, displayNum: Int) {
        val proxy = proxies.remove(displayNum)
        val conn = connections.remove(displayNum)
        runCatching { proxy?.shutdown() }
        if (conn != null) {
            runCatching { context.applicationContext.unbindService(conn) }
        }
    }
}
