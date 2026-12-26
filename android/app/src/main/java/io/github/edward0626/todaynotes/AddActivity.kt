package io.github.edward0626.todaynotes

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText

/** 從桌面小工具點「今天」或「＋」跳出的小對話框：打字、按 Enter 就新增並關閉。 */
class AddActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add)
        val input = findViewById<EditText>(R.id.input)
        input.requestFocus()
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_DONE || enter) {
                val text = input.text.toString().trim()
                // 實體 Enter 鍵會連續觸發兩次，第二次進來時已在關閉中
                if (text.isNotEmpty() && !isFinishing) {
                    Store.add(this, text)
                    NotesWidgetProvider.refresh(this)
                    Sync.request(this)
                }
                finish()
                true
            } else false
        }
    }
}
