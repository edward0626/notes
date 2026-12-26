package io.github.edward0626.todaynotes

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Paint
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException

/** App 主畫面：操作邏輯與網頁版相同（點「今天」新增、點項目切換完成、長按刪除）。 */
class MainActivity : Activity() {
    private lateinit var input: EditText
    private lateinit var empty: TextView
    private lateinit var status: TextView
    private lateinit var accountBtn: TextView
    private val adapter = NotesAdapter()
    private var items: List<Note> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        input = findViewById(R.id.input)
        empty = findViewById(R.id.empty)
        status = findViewById(R.id.status)
        accountBtn = findViewById(R.id.account_btn)
        findViewById<ListView>(R.id.list).adapter = adapter

        findViewById<View>(R.id.title).setOnClickListener {
            input.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(input, 0)
        }
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                val text = input.text.toString().trim()
                if (text.isNotEmpty()) {
                    Store.add(this, text)
                    input.setText("")
                    changed()
                }
                true
            } else false
        }
        findViewById<View>(R.id.sync_btn).setOnClickListener { syncNow() }
        accountBtn.setOnClickListener { if (DriveSync.isSignedIn(this)) signOut() else signIn() }
    }

    override fun onResume() {
        super.onResume()
        reload()
        if (DriveSync.isSignedIn(this)) {
            Sync.ensurePeriodic(this)
            syncNow()
        }
    }

    private fun reload() {
        items = Store.visible(this)
        adapter.notifyDataSetChanged()
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        status.text = statusText()
        accountBtn.setText(if (DriveSync.isSignedIn(this)) R.string.sign_out else R.string.sign_in)
    }

    private fun statusText(): String {
        val detail = DriveSync.detail(this)
        return if (detail.isEmpty()) DriveSync.status(this) else DriveSync.status(this) + "\n" + detail
    }

    /** 本機資料有變動：重畫畫面與小工具，並排背景同步。 */
    private fun changed() {
        reload()
        NotesWidgetProvider.refresh(this)
        Sync.request(this)
    }

    private fun syncNow() {
        if (!DriveSync.isSignedIn(this)) {
            status.text = statusText()
            return
        }
        status.text = "同步中…"
        Sync.runNow(this) { if (!isDestroyed) reload() }
    }

    // ── Google 登入 ─────────────────────────

    private fun signIn() {
        status.text = "登入中…"
        Identity.getAuthorizationClient(this).authorize(DriveSync.authRequest())
            .addOnSuccessListener { result ->
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    // 第一次使用：跳出 Google 的帳號選擇與同意畫面
                    startIntentSenderForResult(pending.intentSender, RC_AUTH, null, 0, 0, 0)
                } else {
                    onSignedIn()
                }
            }
            .addOnFailureListener { e -> status.text = "登入失敗（" + (e.message ?: "") + "）" }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != RC_AUTH) return
        try {
            Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)
            onSignedIn()
        } catch (e: ApiException) {
            status.text = "登入失敗（代碼 " + e.statusCode + "）"
        }
    }

    private fun onSignedIn() {
        DriveSync.setSignedIn(this, true)
        Sync.ensurePeriodic(this)
        reload()
        syncNow()
    }

    private fun signOut() {
        AlertDialog.Builder(this)
            .setMessage("停止與 Google 雲端硬碟同步？這台手機上的記事會保留。")
            .setPositiveButton(R.string.sign_out) { _, _ ->
                DriveSync.setSignedIn(this, false)
                reload()
                NotesWidgetProvider.refresh(this)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // ── 清單 ─────────────────────────

    private inner class NotesAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = convertView ?: layoutInflater.inflate(R.layout.row_note, parent, false)
            val note = items[position]
            val text = v.findViewById<TextView>(R.id.row_text)
            val dot = v.findViewById<View>(R.id.row_dot)
            val del = v.findViewById<View>(R.id.row_delete)
            text.text = note.text
            text.setTextColor(getColor(if (note.done) R.color.text_done else R.color.text))
            text.paintFlags = if (note.done) text.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            else text.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            dot.backgroundTintList =
                ColorStateList.valueOf(getColor(if (note.done) R.color.dot_done else R.color.dot))
            del.visibility = if (note.done) View.VISIBLE else View.INVISIBLE
            del.setOnClickListener {
                Store.delete(this@MainActivity, note.id)
                changed()
            }
            v.setOnClickListener {
                Store.toggle(this@MainActivity, note.id)
                changed()
            }
            v.setOnLongClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setMessage("刪除「" + note.text + "」？")
                    .setPositiveButton(R.string.delete) { _, _ ->
                        Store.delete(this@MainActivity, note.id)
                        changed()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            }
            return v
        }
    }

    companion object {
        private const val RC_AUTH = 1001
    }
}
