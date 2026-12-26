package io.github.edward0626.todaynotes

import android.content.Context
import android.content.SharedPreferences
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 與網頁版共用同一個檔案：使用者自己 Google 雲端硬碟 appDataFolder 裡的 daily-notes-data.json。
 * 所有函式都會連網，必須在背景執行緒呼叫。
 */
object DriveSync {
    const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    private const val FILE_NAME = "daily-notes-data.json"
    private const val PREFS = "sync"
    private const val KEY_SIGNED_IN = "signedIn"
    private const val KEY_FILE_ID = "fileId"
    private const val KEY_STATUS = "status"

    enum class Outcome { OK, NOT_SIGNED_IN, ERROR }

    private class HttpError(val code: Int, message: String) : Exception(message)

    fun authRequest(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSignedIn(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_SIGNED_IN, false)

    fun setSignedIn(ctx: Context, signedIn: Boolean) {
        val e = prefs(ctx).edit().putBoolean(KEY_SIGNED_IN, signedIn)
        if (!signedIn) e.remove(KEY_FILE_ID).putString(KEY_STATUS, "尚未登入")
        e.apply()
    }

    /** 顯示在畫面與小工具上的同步狀態文字。 */
    fun status(ctx: Context): String =
        prefs(ctx).getString(KEY_STATUS, null) ?: if (isSignedIn(ctx)) "" else "尚未登入"

    private fun setStatus(ctx: Context, s: String) = prefs(ctx).edit().putString(KEY_STATUS, s).apply()

    /** 已授權過就直接拿到 token；還需要使用者按同意時回傳 null。 */
    private fun token(ctx: Context): String? {
        val result = Tasks.await(
            Identity.getAuthorizationClient(ctx).authorize(authRequest()), 30, TimeUnit.SECONDS
        )
        return if (result.hasResolution()) null else result.accessToken
    }

    @Synchronized
    fun sync(ctx: Context): Outcome {
        val app = ctx.applicationContext
        if (!isSignedIn(app)) return Outcome.NOT_SIGNED_IN
        return try {
            var tk = token(app)
            if (tk == null) {
                setStatus(app, "需要重新登入")
                return Outcome.NOT_SIGNED_IN
            }
            try {
                syncWith(app, tk)
            } catch (e: HttpError) {
                if (e.code != 401) throw e
                // token 過期：清掉快取重拿一次
                runCatching { GoogleAuthUtil.clearToken(app, tk) }
                tk = token(app) ?: throw e
                syncWith(app, tk)
            }
            val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
            setStatus(app, "已同步 $time")
            Outcome.OK
        } catch (e: Exception) {
            setStatus(app, "同步失敗（" + (e.message ?: e.javaClass.simpleName) + "）")
            Outcome.ERROR
        }
    }

    private fun syncWith(ctx: Context, tk: String) {
        val p = prefs(ctx)
        var fileId = p.getString(KEY_FILE_ID, null) ?: findFileId(tk)
        var remote: String? = null
        if (fileId != null) {
            try {
                remote = http("GET", "https://www.googleapis.com/drive/v3/files/$fileId?alt=media", tk)
            } catch (e: HttpError) {
                if (e.code != 404) throw e
                // 記住的檔案不見了（例如在別處被重建）：重新找
                fileId = findFileId(tk)
                if (fileId != null) {
                    remote = http("GET", "https://www.googleapis.com/drive/v3/files/$fileId?alt=media", tk)
                }
            }
        }
        val (merged, needUpload) = Store.mergeRemote(ctx, remote)
        if (fileId == null) {
            fileId = createFile(tk, merged)
        } else if (needUpload) {
            http(
                "PATCH", "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media",
                tk, "application/json", merged
            )
        }
        p.edit().putString(KEY_FILE_ID, fileId).apply()
    }

    private fun findFileId(tk: String): String? {
        val q = URLEncoder.encode("name='$FILE_NAME' and trashed=false", "UTF-8")
        val body = http(
            "GET",
            "https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id)&q=$q", tk
        )
        val files = JSONObject(body).optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private fun createFile(tk: String, content: String): String {
        val boundary = "daily-notes-boundary"
        val metadata = JSONObject().put("name", FILE_NAME)
            .put("parents", org.json.JSONArray().put("appDataFolder"))
        val body = "--$boundary\r\nContent-Type: application/json\r\n\r\n$metadata" +
                "\r\n--$boundary\r\nContent-Type: application/json\r\n\r\n$content" +
                "\r\n--$boundary--"
        val res = http(
            "POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
            tk, "multipart/related; boundary=\"$boundary\"", body
        )
        return JSONObject(res).getString("id")
    }

    private fun http(
        method: String, url: String, tk: String,
        contentType: String? = null, body: String? = null
    ): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            try {
                conn.requestMethod = method
            } catch (e: ProtocolException) {
                // 少數實作不認得 PATCH：改用 Google API 支援的覆寫標頭
                conn.requestMethod = "POST"
                conn.setRequestProperty("X-HTTP-Method-Override", method)
            }
            conn.setRequestProperty("Authorization", "Bearer $tk")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", contentType ?: "application/json")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching {
                    JSONObject(text).getJSONObject("error").getString("message")
                }.getOrNull() ?: "HTTP $code"
                throw HttpError(code, msg)
            }
            return text
        } finally {
            conn.disconnect()
        }
    }
}
