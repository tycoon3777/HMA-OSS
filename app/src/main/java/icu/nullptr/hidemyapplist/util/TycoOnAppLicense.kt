package icu.nullptr.hidemyapplist.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import icu.nullptr.hidemyapplist.common.TycoOnLicense
import icu.nullptr.hidemyapplist.service.ConfigManager
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient

object TycoOnAppLicense {
    @SuppressLint("HardwareIds")
    fun getDeviceHwid(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return TycoOnLicense.computeHwid(
            androidId = androidId,
            brand = Build.BRAND.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            model = Build.MODEL.orEmpty(),
        )
    }

    fun isUnlocked(context: Context): Boolean {
        val hwid = getDeviceHwid(context)
        if (PrefManager.tycoonHwid == hwid && TycoOnLicense.verifyKey(hwid, PrefManager.tycoonKey)) {
            return true
        }
        val (cfgHwid, cfgKey) = ConfigManager.getTycoonLicense()
        if (cfgHwid == hwid && TycoOnLicense.verifyKey(hwid, cfgKey)) {
            PrefManager.tycoonHwid = cfgHwid
            PrefManager.tycoonKey = cfgKey
            return true
        }
        return false
    }

    fun tryActivate(context: Context, key: String): Boolean {
        val hwid = getDeviceHwid(context)
        val trimmed = key.trim()
        if (!TycoOnLicense.verifyKey(hwid, trimmed)) {
            return false
        }
        PrefManager.tycoonHwid = hwid
        PrefManager.tycoonKey = trimmed
        syncToService(context)
        return true
    }

    fun syncToService(context: Context) {
        if (ServiceClient.serviceVersion <= 0) return
        val hwid = getDeviceHwid(context)
        if (PrefManager.tycoonHwid == hwid && TycoOnLicense.verifyKey(hwid, PrefManager.tycoonKey)) {
            ConfigManager.setTycoonLicense(hwid, PrefManager.tycoonKey)
        }
    }
}
