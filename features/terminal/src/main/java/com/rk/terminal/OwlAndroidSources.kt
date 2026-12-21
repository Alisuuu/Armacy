package com.rk.terminal

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.Settings
import android.provider.Telephony
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.rk.file.sandboxHomeDir
import dev.omalauncher.widgets.lang.Bool
import dev.omalauncher.widgets.lang.Lst
import dev.omalauncher.widgets.lang.Null
import dev.omalauncher.widgets.lang.Num
import dev.omalauncher.widgets.lang.Obj
import dev.omalauncher.widgets.lang.Str
import dev.omalauncher.widgets.lang.Value
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun readBatteryValue(context: Context): Value {
    val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) (level * 100.0 / scale) else 0.0
    val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    val temp = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    val voltage = (intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000.0
    val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
    return Obj(
        mapOf(
            "level" to Num(pct),
            "pct" to Num(pct),
            "charging" to Bool(charging),
            "full" to Bool(status == BatteryManager.BATTERY_STATUS_FULL),
            "temp" to Num(temp),
            "voltage" to Num(voltage),
            "plugged" to Bool(plugged != 0),
        ),
    )
}

internal fun readStorageValue(): Value {
    val stat = StatFs(sandboxHomeDir().absolutePath)
    val total = stat.totalBytes.toDouble()
    val avail = stat.availableBytes.toDouble()
    val used = (total - avail).coerceAtLeast(0.0)
    val pct = if (total > 0) (used * 100.0 / total) else 0.0
    return Obj(mapOf("total" to Num(total), "used" to Num(used), "free" to Num(avail), "pct" to Num(pct)))
}

internal fun readDeviceValue(): Value =
    Obj(
        mapOf(
            "model" to Str(Build.MODEL.orEmpty()),
            "manufacturer" to Str(Build.MANUFACTURER.orEmpty()),
            "brand" to Str(Build.BRAND.orEmpty()),
            "device" to Str(Build.DEVICE.orEmpty()),
            "hardware" to Str(Build.HARDWARE.orEmpty()),
            "sdk" to Num(Build.VERSION.SDK_INT.toDouble()),
            "release" to Str(Build.VERSION.RELEASE.orEmpty()),
            "abi" to Str(Build.SUPPORTED_ABIS.firstOrNull().orEmpty()),
        ),
    )

internal fun readSystemValue(context: Context): Value {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)
    val total = memInfo.totalMem.toDouble()
    val avail = memInfo.availMem.toDouble()
    val used = (total - avail).coerceAtLeast(0.0)
    val uptimeSec = SystemClock.elapsedRealtime() / 1000.0
    val cores = Runtime.getRuntime().availableProcessors().toDouble()
    return Obj(
        mapOf(
            "uptime" to Num(uptimeSec),
            "memTotal" to Num(total),
            "memFree" to Num(avail),
            "memUsed" to Num(used),
            "memPct" to Num(if (total > 0) used * 100.0 / total else 0.0),
            "cores" to Num(cores),
            "arch" to Str(System.getProperty("os.arch").orEmpty()),
        ),
    )
}

internal fun readPowerValue(context: Context): Value {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val saver = pm?.isPowerSaveMode == true
    val interactive = pm?.isInteractive == true
    val thermal = if (Build.VERSION.SDK_INT >= 29) pm?.currentThermalStatus ?: 0 else 0
    return Obj(
        mapOf(
            "saver" to Bool(saver),
            "batterySaver" to Bool(saver),
            "screenOn" to Bool(interactive),
            "interactive" to Bool(interactive),
            "thermal" to Num(thermal.toDouble()),
        ),
    )
}

internal fun readAlarmValue(context: Context): Value {
    val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
    val next = am?.nextAlarmClock
    val triggerMs = next?.triggerTime ?: 0L
    val formatted =
        if (triggerMs > 0L) SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date(triggerMs))
        else ""
    return Obj(
        mapOf(
            "set" to Bool(triggerMs > 0L),
            "time" to Num(triggerMs / 1000.0),
            "text" to Str(formatted),
            "label" to Str(formatted),
        ),
    )
}

internal fun readModesValue(context: Context): Value {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    val saver = pm?.isPowerSaveMode == true
    val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
    val dnd = filter != NotificationManager.INTERRUPTION_FILTER_ALL
    val dndAllows =
        when (filter) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "none"
            else -> "all"
        }
    val airplane = Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
    val bluetooth = runCatching { bm?.adapter?.isEnabled == true }.getOrDefault(false)
    return Obj(
        mapOf(
            "dark" to Bool(dark),
            "saver" to Bool(saver),
            "dnd" to Bool(dnd),
            "dndAllows" to Str(dndAllows),
            "airplane" to Bool(airplane),
            "bluetooth" to Bool(bluetooth),
            "torch" to Bool(owlTorchEnabled),
        ),
    )
}

internal fun readNetworkValue(context: Context): Value {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val net = cm?.activeNetwork
    val caps = cm?.getNetworkCapabilities(net)
    val connected = caps != null
    val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    val cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
    val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    val metered = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false
    val downMbps = (caps?.linkDownstreamBandwidthKbps ?: 0) / 1000.0
    val upMbps = (caps?.linkUpstreamBandwidthKbps ?: 0) / 1000.0
    val type = if (wifi) "wifi" else if (cellular) "cellular" else if (connected) "other" else "offline"
    return Obj(
        mapOf(
            "connected" to Bool(connected),
            "wifi" to Bool(wifi),
            "cellular" to Bool(cellular),
            "vpn" to Bool(vpn),
            "metered" to Bool(metered),
            "downMbps" to Num(downMbps),
            "upMbps" to Num(upMbps),
            "type" to Str(type),
        ),
    )
}

internal fun readVolumeValue(context: Context): Value {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val cur = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
    val max = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15).coerceAtLeast(1)
    val ring = am?.getStreamVolume(AudioManager.STREAM_RING) ?: 0
    val alarm = am?.getStreamVolume(AudioManager.STREAM_ALARM) ?: 0
    val notif = am?.getStreamVolume(AudioManager.STREAM_NOTIFICATION) ?: 0
    return Obj(
        mapOf(
            "media" to Num(cur.toDouble()),
            "max" to Num(max.toDouble()),
            "pct" to Num(cur * 100.0 / max),
            "ring" to Num(ring.toDouble()),
            "alarm" to Num(alarm.toDouble()),
            "notification" to Num(notif.toDouble()),
            "muted" to Bool(cur == 0),
        ),
    )
}

internal fun readInstalledAppsValue(context: Context): Value {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val list =
        pm.queryIntentActivities(intent, 0).take(120).map { ri ->
            val name = ri.loadLabel(pm).toString()
            val pkg = ri.activityInfo.packageName
            Obj(mapOf("name" to Str(name), "label" to Str(name), "package" to Str(pkg), "pkg" to Str(pkg), "key" to Str(pkg)))
        }
    return Lst(list)
}

internal fun readSimValue(context: Context): Value {
    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    val carrier = tm?.networkOperatorName.orEmpty()
    val country = tm?.networkCountryIso.orEmpty()
    val state = tm?.simState ?: TelephonyManager.SIM_STATE_UNKNOWN
    return Obj(
        mapOf(
            "carrier" to Str(carrier),
            "country" to Str(country),
            "ready" to Bool(state == TelephonyManager.SIM_STATE_READY),
        ),
    )
}

internal fun readRecentAppsValue(context: Context): Value {
    val pm = context.packageManager
    val pkgs = synchronized(owlRecentPackages) { owlRecentPackages.toList() }
    val list =
        pkgs.mapNotNull { pkg ->
            runCatching {
                val info = pm.getApplicationInfo(pkg, 0)
                val name = pm.getApplicationLabel(info).toString()
                Obj(mapOf("name" to Str(name), "label" to Str(name), "package" to Str(pkg), "pkg" to Str(pkg), "key" to Str(pkg)))
            }.getOrNull()
        }
    return Lst(list)
}

internal fun readModifiersValue(): Value =
    Obj(
        mapOf(
            "shift" to Bool(owlLatchedModifiers["shift"] == true),
            "ctrl" to Bool(owlLatchedModifiers["ctrl"] == true),
            "alt" to Bool(owlLatchedModifiers["alt"] == true),
            "meta" to Bool(owlLatchedModifiers["meta"] == true),
            "fn" to Bool(owlLatchedModifiers["fn"] == true),
        ),
    )

internal fun readMediaValue(context: Context): Value = readRichMediaValue(context)

@SuppressLint("MissingPermission")
internal fun readLocationValue(context: Context): Value {
    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val granted = hasFine || hasCoarse
    if (!granted) {
        return Obj(mapOf("granted" to Bool(false), "available" to Bool(false)))
    }
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    val loc =
        runCatching {
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm?.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
        }.getOrNull()
    return if (loc != null) {
        Obj(
            mapOf(
                "granted" to Bool(true),
                "available" to Bool(true),
                "lat" to Num(loc.latitude),
                "lon" to Num(loc.longitude),
                "lng" to Num(loc.longitude),
                "alt" to Num(loc.altitude),
                "accuracy" to Num(loc.accuracy.toDouble()),
                "speed" to Num(loc.speed.toDouble()),
            ),
        )
    } else {
        Obj(mapOf("granted" to Bool(true), "available" to Bool(false)))
    }
}

internal fun readCalendarValue(context: Context): Value {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    if (!granted) return Obj(mapOf("granted" to Bool(false), "events" to Lst(emptyList())))
    val now = System.currentTimeMillis()
    val end = now + 7L * 24L * 3600L * 1000L
    val list = mutableListOf<Value>()
    runCatching {
        context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            arrayOf(CalendarContract.Events._ID, CalendarContract.Events.TITLE, CalendarContract.Events.DTSTART, CalendarContract.Events.DTEND, CalendarContract.Events.EVENT_LOCATION),
            "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
            arrayOf(now.toString(), end.toString()),
            "${CalendarContract.Events.DTSTART} ASC",
        )?.use { c ->
            while (c.moveToNext() && list.size < 30) {
                list +=
                    Obj(
                        mapOf(
                            "id" to Str(c.getString(0).orEmpty()),
                            "title" to Str(c.getString(1).orEmpty()),
                            "start" to Num(c.getLong(2) / 1000.0),
                            "end" to Num(c.getLong(3) / 1000.0),
                            "location" to Str(c.getString(4).orEmpty()),
                        ),
                    )
            }
        }
    }
    return Obj(mapOf("granted" to Bool(true), "events" to Lst(list)))
}

@SuppressLint("MissingPermission")
internal fun readCallsValue(context: Context): Value {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
    if (!granted) return Obj(mapOf("granted" to Bool(false), "calls" to Lst(emptyList())))
    val list = mutableListOf<Value>()
    runCatching {
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION),
            null,
            null,
            "${CallLog.Calls.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext() && list.size < 30) {
                val number = c.getString(0).orEmpty()
                val name = c.getString(1).orEmpty().ifBlank { number }
                list +=
                    Obj(
                        mapOf(
                            "number" to Str(number),
                            "name" to Str(name),
                            "type" to Num(c.getInt(2).toDouble()),
                            "date" to Num(c.getLong(3) / 1000.0),
                            "duration" to Num(c.getLong(4).toDouble()),
                        ),
                    )
            }
        }
    }
    return Obj(mapOf("granted" to Bool(true), "calls" to Lst(list)))
}

internal fun readSmsValue(context: Context): Value {
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    if (!granted) return Obj(mapOf("granted" to Bool(false), "messages" to Lst(emptyList())))
    val list = mutableListOf<Value>()
    runCatching {
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE),
            null,
            null,
            "${Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext() && list.size < 30) {
                list +=
                    Obj(
                        mapOf(
                            "address" to Str(c.getString(0).orEmpty()),
                            "number" to Str(c.getString(0).orEmpty()),
                            "body" to Str(c.getString(1).orEmpty()),
                            "date" to Num(c.getLong(2) / 1000.0),
                            "type" to Num(c.getInt(3).toDouble()),
                        ),
                    )
            }
        }
    }
    return Obj(mapOf("granted" to Bool(true), "messages" to Lst(list)))
}
