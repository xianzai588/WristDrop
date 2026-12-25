package com.band7.installer.data

import com.band7.installer.protocol.ByteUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

data class CloudBandDevice(
    val name: String,
    val mac: String,
    val authKey: String,
    val model: String? = null,
    val isBand7: Boolean = false
)

/**
 * Huami / Zepp Life cloud client matching the open-source Suiteki (sky130/Suiteki) flow.
 * Supports:
 * 1) Xiaomi Account OAuth (for Zepp Life bound via Xiaomi account)
 * 2) Zepp / Amazfit email + password login (for Zepp Life bound via email)
 *
 * NOTE: Devices bound exclusively to newer Mi Fitness (小米运动健康) live on Xiaomi Health servers
 * (hlth.io.mi.com) rather than Huami; for those users, importing the exported Mi Fitness `.zip`
 * or `.log` diagnostic file is the reliable non-root path.
 */
object HuamiCloudClient {
    const val XIAOMI_OAUTH_URL =
        "https://account.xiaomi.com/oauth2/authorize" +
            "?skip_confirm=false" +
            "&client_id=2882303761517383915" +
            "&pt=0" +
            "&scope=1+6000+16001+20000" +
            "&redirect_uri=https%3A%2F%2Fhm.xiaomi.com%2Fwatch.do" +
            "&_locale=zh_CN" +
            "&response_type=code"

    const val OAUTH_REDIRECT_PREFIX = "hm.xiaomi.com/watch.do"

    private val API_REGIONS = listOf(
        "https://api-mifit-cn2.huami.com",
        "https://api-mifit-cn2.zepp.com",
        "https://api-mifit-us2.huami.com",
        "https://api-mifit-de2.huami.com",
        "https://api-mifit-sg2.huami.com",
        "https://api-mifit-ru.huami.com"
    )

    fun extractOAuthCode(url: String): String? {
        if (!url.contains(OAUTH_REDIRECT_PREFIX)) return null
        val query = url.substringAfter('?', "")
        if (query.isEmpty()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx)
            val value = pair.substring(idx + 1)
            if (key == "code" && value.isNotBlank()) {
                return URLDecoder.decode(value, "UTF-8")
            }
        }
        return null
    }

    suspend fun fetchDevicesWithOAuthCode(code: String): Result<List<CloudBandDevice>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (appToken, userId) = exchangeToken(
                    code = code,
                    thirdName = "mi-watch",
                    grantType = "request_token"
                )
                val devices = fetchDevicesAcrossRegions(userId, appToken)
                if (devices.isEmpty()) {
                    error(
                        "未在 Zepp Life / 华米云端查到设备。\n\n" +
                            "如果你使用的是「小米运动健康 (Mi Fitness)」，请返回绑定页 →「小米运动健康日志」，导出并选择其日志 .zip / .log 文件导入密钥。"
                    )
                }
                devices
            }
        }

    suspend fun fetchDevicesWithZeppEmail(email: String, password: String): Result<List<CloudBandDevice>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanEmail = email.trim()
                if (cleanEmail.isBlank() || password.isBlank()) {
                    error("请输入 Zepp Life / Amazfit 邮箱与密码")
                }
                val encodedEmail = URLEncoder.encode(cleanEmail, "UTF-8")
                val form = mapOf(
                    "client_id" to "HuaMi",
                    "country_code" to "CN",
                    "password" to password,
                    "redirect_uri" to "https://s3-us-west-2.amazonaws.com/hm-registration/successsignin.html",
                    "token" to "access"
                ).toFormBody()

                val tokenUrl = URL("https://api-user.huami.com/registrations/$encodedEmail/tokens")
                val conn = (tokenUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                }
                val location = try {
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(form) }
                    conn.getHeaderField("Location").orEmpty()
                } finally {
                    conn.disconnect()
                }
                if (location.contains("error=401") || location.isBlank()) {
                    error("邮箱或密码不正确，请核对后重试")
                }
                val accessToken = extractQueryParam(location, "access")
                    ?: error("未能获取访问令牌，请稍后重试")

                val (appToken, userId) = exchangeToken(
                    code = accessToken,
                    thirdName = "huami",
                    grantType = "access_token"
                )
                val devices = fetchDevicesAcrossRegions(userId, appToken)
                if (devices.isEmpty()) {
                    error("该 Zepp 邮箱账号下未查到已绑定的手环")
                }
                devices
            }
        }

    private fun exchangeToken(
        code: String,
        thirdName: String,
        grantType: String
    ): Pair<String, String> {
        val deviceId = UUID.randomUUID().toString().replace("-", "").take(16)
        val form = mapOf(
            "dn" to "account.huami.com,api-user.huami.com,app-analytics.huami.com,api-watch.huami.com,api-mifit.huami.com",
            "app_version" to "6.9.2-play_100355",
            "source" to "com.huami.watch.hmwatchmanager",
            "country_code" to "CN",
            "device_id" to deviceId,
            "third_name" to thirdName,
            "lang" to "zh",
            "device_model" to "android_phone",
            "allow_registration" to "false",
            "app_name" to "com.huami.midong",
            "code" to code,
            "grant_type" to grantType
        ).toFormBody()

        val url = URL("https://account.huami.com/v2/client/login")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 10_000
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        val responseText = try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(form) }
            (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: error("登录服务无响应 (HTTP ${conn.responseCode})")
        } finally {
            conn.disconnect()
        }

        val json = JSONObject(responseText)
        if (json.optString("result") != "ok") {
            val errCode = json.optString("error_code", "未知")
            error("授权换取令牌失败 ($errCode)，请重试")
        }
        val tokenInfo = json.getJSONObject("token_info")
        val appToken = tokenInfo.getString("app_token")
        val userId = tokenInfo.getString("user_id")
        return appToken to userId
    }

    private fun fetchDevicesAcrossRegions(userId: String, appToken: String): List<CloudBandDevice> {
        val result = LinkedHashMap<String, CloudBandDevice>()
        for (base in API_REGIONS) {
            val body = runCatching {
                val url = URL("$base/users/$userId/devices?enableMultiDevice=true")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("apptoken", appToken)
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        conn.errorStream?.close()
                        return@runCatching null
                    }
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull() ?: continue

            val items = runCatching { JSONObject(body).optJSONArray("items") }.getOrNull() ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val macRaw = item.optNonBlank("macAddress") ?: item.optNonBlank("mac") ?: continue
                val mac = ByteUtils.normalizeMac(macRaw) ?: continue

                val additionalRaw = item.optNonBlank("additionalInfo").orEmpty()
                val additional = if (additionalRaw.isNotEmpty()) {
                    runCatching { JSONObject(additionalRaw) }.getOrNull()
                } else null
                val authKeyRaw = additional?.optNonBlank("auth_key")
                    ?: additional?.optNonBlank("authKey")
                    ?: item.optNonBlank("authKey")
                    ?: item.optNonBlank("auth_key")
                    ?: continue
                val authKey = ByteUtils.normalizeAuthKey(authKeyRaw) ?: continue

                val model = additional?.optNonBlank("productName")
                    ?: additional?.optNonBlank("model")
                    ?: item.optNonBlank("deviceSource")
                val friendlyName = humanDeviceName(model, item.optNonBlank("deviceName").orEmpty())
                val isPro = friendlyName.lowercase().contains("pro") || (model?.lowercase()?.contains("pro") == true)
                val isBand7 = !isPro && (
                    friendlyName.contains("7") ||
                        model in setOf("260", "261", "262", "263", "264") ||
                        (model?.lowercase()?.contains("l66") == true) ||
                        (model?.lowercase()?.contains("m2129") == true) ||
                        (model?.lowercase()?.contains("m2130") == true)
                    )

                result[mac] = CloudBandDevice(
                    name = friendlyName,
                    mac = mac,
                    authKey = authKey,
                    model = model,
                    isBand7 = isBand7
                )
            }
            if (result.isNotEmpty()) break
        }
        return result.values.sortedWith(
            compareByDescending<CloudBandDevice> { it.isBand7 }.thenBy { it.name }
        )
    }

    private fun extractQueryParam(url: String, keyWord: String): String? {
        val query = url.substringAfter('?', "")
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            if (pair.substring(0, idx) == keyWord) {
                return URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }
        }
        return null
    }

    private fun JSONObject.optNonBlank(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }

    private fun Map<String, String>.toFormBody(): String = entries.joinToString("&") { (k, v) ->
        "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
    }

    fun humanDeviceName(model: String?, deviceName: String): String {
        val m = model?.trim()?.lowercase().orEmpty()
        val d = deviceName.trim()
        return when {
            m == "260" || m.contains("m2130") -> "小米手环 7 NFC 版"
            m == "261" -> "小米手环 7 NFC 版（海外）"
            m == "262" || m.contains("m2129") -> "小米手环 7（标准版）"
            m == "263" -> "小米手环 7（海外标准版）"
            m == "264" -> "小米手环 7"
            m.contains("l66w") -> "小米手环 7"
            m.contains("l66") -> "小米手环 7"
            d == "260" -> "小米手环 7 NFC 版"
            d == "261" -> "小米手环 7 NFC 版（海外）"
            d == "262" -> "小米手环 7（标准版）"
            d == "263" -> "小米手环 7（海外标准版）"
            d == "264" -> "小米手环 7"
            d.isNotBlank() && !d.all { it.isDigit() } -> d
            !model.isNullOrBlank() && !model.all { it.isDigit() } -> model
            else -> "小米手环 7"
        }
    }
}
