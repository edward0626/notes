package io.github.edward0626.todaynotes

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService

/**
 * 桌面小工具：
 *  - 點「今天」或「＋」→ 跳出新增對話框
 *  - 點項目 → 切換完成（隔天自動清除）
 *  - 已完成的項目右邊出現「✕」→ 點一下立刻刪除
 *  - 點「⟳」→ 立刻與雲端同步
 */
class NotesWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) mgr.updateAppWidget(id, buildViews(ctx, id))
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        // 系統定期喚醒（約 30 分鐘）時順便抓其他裝置的變更
        Sync.request(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            ACTION_ITEM -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: return
                if (intent.getStringExtra(EXTRA_OP) == OP_DELETE) Store.delete(ctx, id) else Store.toggle(ctx, id)
                refresh(ctx)
                Sync.request(ctx)
            }
            // App 更新後桌面上的小工具有時不會被系統重畫（清單變空白），自己補畫一次
            Intent.ACTION_MY_PACKAGE_REPLACED -> refresh(ctx)
            ACTION_SYNC -> {
                refresh(ctx)
                Sync.request(ctx)
            }
            else -> super.onReceive(ctx, intent)
        }
    }

    companion object {
        const val ACTION_ITEM = "io.github.edward0626.todaynotes.ITEM"
        const val ACTION_SYNC = "io.github.edward0626.todaynotes.SYNC"
        const val EXTRA_ID = "id"
        const val EXTRA_OP = "op"
        const val OP_TOGGLE = "toggle"
        const val OP_DELETE = "delete"

        /** 資料或同步狀態變了：重畫所有已放到桌面的小工具。 */
        fun refresh(ctx: Context) {
            val app = ctx.applicationContext
            val mgr = AppWidgetManager.getInstance(app)
            val ids = mgr.getAppWidgetIds(ComponentName(app, NotesWidgetProvider::class.java))
            if (ids.isEmpty()) return
            for (id in ids) mgr.updateAppWidget(id, buildViews(app, id))
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private fun buildViews(ctx: Context, widgetId: Int): RemoteViews {
            val views = RemoteViews(ctx.packageName, R.layout.widget_notes)

            val service = Intent(ctx, NotesWidgetService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            service.data = Uri.parse(service.toUri(Intent.URI_INTENT_SCHEME))
            views.setRemoteAdapter(R.id.widget_list, service)
            views.setEmptyView(R.id.widget_list, R.id.widget_empty)
            views.setTextViewText(R.id.widget_status, DriveSync.status(ctx))
            // 尺寸也用程式再設一次：App 更新後，桌面上已經放好的小工具會沿用舊的版面物件，
            // 只改 XML 不會生效，要這樣才會立刻套用
            views.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_DIP, 18f)
            val d = ctx.resources.displayMetrics.density
            views.setViewPadding(
                R.id.widget_root,
                (14 * d + 0.5f).toInt(), (6 * d + 0.5f).toInt(), (4 * d + 0.5f).toInt(), (4 * d + 0.5f).toInt()
            )

            val add = PendingIntent.getActivity(
                ctx, 0,
                Intent(ctx, AddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, add)
            views.setOnClickPendingIntent(R.id.widget_add, add)
            views.setOnClickPendingIntent(R.id.widget_empty, add)

            val sync = PendingIntent.getBroadcast(
                ctx, 1,
                Intent(ctx, NotesWidgetProvider::class.java).setAction(ACTION_SYNC),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_sync, sync)

            // 清單每一列共用這個範本，各列再用 fill-in intent 帶入自己的 id 與動作
            val item = PendingIntent.getBroadcast(
                ctx, 2,
                Intent(ctx, NotesWidgetProvider::class.java).setAction(ACTION_ITEM),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            views.setPendingIntentTemplate(R.id.widget_list, item)
            return views
        }
    }
}

class NotesWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val ctx: Context) : RemoteViewsFactory {
        private var items: List<Note> = emptyList()

        override fun onCreate() {}
        override fun onDestroy() {}

        override fun onDataSetChanged() {
            items = Store.visible(ctx)
        }

        override fun getCount() = items.size

        override fun getViewAt(position: Int): RemoteViews? {
            val note = items.getOrNull(position) ?: return null
            val row = RemoteViews(ctx.packageName, R.layout.widget_row)
            row.setTextViewText(R.id.row_text, note.text)
            row.setTextViewTextSize(R.id.row_text, TypedValue.COMPLEX_UNIT_DIP, 15f)
            val pad = (5 * ctx.resources.displayMetrics.density + 0.5f).toInt()
            row.setViewPadding(R.id.row_main, 0, pad, 0, pad)
            row.setTextColor(R.id.row_text, ctx.getColor(if (note.done) R.color.text_done else R.color.text))
            row.setInt(
                R.id.row_text, "setPaintFlags",
                Paint.ANTI_ALIAS_FLAG or (if (note.done) Paint.STRIKE_THRU_TEXT_FLAG else 0)
            )
            row.setInt(
                R.id.row_dot, "setColorFilter",
                ctx.getColor(if (note.done) R.color.dot_done else R.color.dot)
            )
            row.setViewVisibility(R.id.row_delete, if (note.done) View.VISIBLE else View.GONE)
            row.setOnClickFillInIntent(
                R.id.row_main,
                Intent().putExtra(NotesWidgetProvider.EXTRA_ID, note.id)
                    .putExtra(NotesWidgetProvider.EXTRA_OP, NotesWidgetProvider.OP_TOGGLE)
            )
            row.setOnClickFillInIntent(
                R.id.row_delete,
                Intent().putExtra(NotesWidgetProvider.EXTRA_ID, note.id)
                    .putExtra(NotesWidgetProvider.EXTRA_OP, NotesWidgetProvider.OP_DELETE)
            )
            return row
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = items.getOrNull(position)?.id?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds() = true
    }
}
