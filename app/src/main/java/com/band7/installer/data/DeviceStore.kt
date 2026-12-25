package com.band7.installer.data

import android.content.Context
import com.band7.installer.model.SavedDevice
import org.json.JSONArray
import org.json.JSONObject

class DeviceStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadDevices(): List<SavedDevice> {
        val raw = prefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SavedDevice>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    SavedDevice(
                        name = obj.optString("name", "小米手环 7"),
                        mac = obj.getString("mac"),
                        authKey = obj.optString("authKey", ""),
                        lastUsedAt = obj.optLong("lastUsedAt", 0L)
                    )
                )
            }
            list.sortedByDescending { it.lastUsedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDevice(device: SavedDevice): List<SavedDevice> {
        val current = loadDevices().filterNot { it.mac.equals(device.mac, ignoreCase = true) }.toMutableList()
        current.add(0, device)
        persist(current)
        return current
    }

    fun removeDevice(mac: String): List<SavedDevice> {
        val current = loadDevices().filterNot { it.mac.equals(mac, ignoreCase = true) }
        persist(current)
        return current
    }

    fun getHighMtuEnabled(): Boolean = prefs.getBoolean(KEY_HIGH_MTU, true)

    fun setHighMtuEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HIGH_MTU, enabled).apply()
    }

    fun getStandaloneAuthEnabled(): Boolean = prefs.getBoolean(KEY_STANDALONE_AUTH, false)

    fun setStandaloneAuthEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_STANDALONE_AUTH, enabled).apply()
    }

    private fun persist(devices: List<SavedDevice>) {
        val arr = JSONArray()
        for (d in devices) {
            arr.put(
                JSONObject().apply {
                    put("name", d.name)
                    put("mac", d.mac)
                    put("authKey", d.authKey)
                    put("lastUsedAt", d.lastUsedAt)
                }
            )
        }
        prefs.edit().putString(KEY_DEVICES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "band7_installer_prefs"
        private const val KEY_DEVICES = "saved_devices"
        private const val KEY_HIGH_MTU = "high_mtu_enabled"
        private const val KEY_STANDALONE_AUTH = "standalone_auth_enabled"
    }
}
