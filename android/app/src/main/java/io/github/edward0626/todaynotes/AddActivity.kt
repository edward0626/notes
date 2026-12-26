package io.github.edward0626.todaynotes

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText

/**
 * 從桌面小工具點「今天」或「＋」跳出的「新增事項」對話框：
 * 輸入文字，可勾「已完成」，按「確定」（或鍵盤的完成鍵）新增，「取消」關閉。
 */
class AddActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add)
        val input = findViewById<EditText>(R.id.input)
        val doneCheck = findViewById<CheckBox>(R.id.done_check)
        input.requestFocus()

        fun confirm() {
            val text = input.text.toString().trim()
            // 實體 Enter 鍵會連續觸發兩次，第二次進來時已在關閉中
            if (text.isNotEmpty() && !isFinishing) {
                Store.add(this, text, doneCheck.isChecked)
                NotesWidgetProvider.refresh(this)
                Sync.request(this)
            }
            finish()
        }

        findViewById<View>(R.id.ok_btn).setOnClickListener { confirm() }
        findViewById<View>(R.id.cancel_btn).setOnClickListener { finish() }
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                confirm()
                true
            } else false
        }
    }
}
