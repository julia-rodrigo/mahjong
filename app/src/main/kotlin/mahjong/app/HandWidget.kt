package mahjong.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.RemoteViews
import mahjong.engine.Examples
import mahjong.engine.Tiles

/** Home-screen widget showing the "hand of the hour" with its yaku and value. */
class HandWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        /** Refreshes every placed widget, e.g. when the app is opened. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, HandWidget::class.java))
            if (ids.isNotEmpty()) for (id in ids) manager.updateAppWidget(id, views(context))
        }

        fun views(context: Context): RemoteViews {
            val e = Examples.ofHour()
            val s = e.score()
            val v = RemoteViews(context.packageName, R.layout.widget_hand)
            v.setTextViewText(R.id.widget_title, e.title)
            val tiles = e.concealed + listOf(-1, e.winTile) + e.meldList.flatMap { listOf(-1) + it.tiles }
            v.setImageViewBitmap(R.id.widget_tiles, TileBitmap.render(tiles, 56, e.concealed.size + 1))
            val value = if (s == null) "" else
                s.yaku.joinToString(", ") { it.yaku.english } + " · " +
                    (if (s.yakumanCount > 0) "yakuman" else "${s.han} han ${s.fu} fu") + " = " + "%,d".format(e.points()) + " points"
            v.setTextViewText(R.id.widget_value, value)
            v.setTextViewText(R.id.widget_how, e.how)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }
    }
}

/** Draws simple tiles into a bitmap for places where Compose is not available (the widget). */
object TileBitmap {
    private val MAN = "一二三四五六七八九"
    private val HONOR = "東南西北白發中"

    private fun color(k: Int): Int = when {
        k < 9 -> 0xFFC62828.toInt()
        k < 18 -> 0xFF1F4FA3.toInt()
        k < 27 -> 0xFF1B7A3A.toInt()
        k == Tiles.GREEN -> 0xFF1B7A3A.toInt()
        k == Tiles.RED -> 0xFFC62828.toInt()
        k == Tiles.WHITE -> 0xFF1F4FA3.toInt()
        else -> 0xFF1E1E1E.toInt()
    }

    /** [tiles] with -1 as a small gap; [winIndex] gets a gold outline. */
    fun render(tiles: List<Int>, w: Int, winIndex: Int): Bitmap {
        val h = (w * 1.36f).toInt()
        val gap = w / 3
        val width = tiles.sumOf { if (it < 0) gap else w } + 4
        val bmp = Bitmap.createBitmap(width, h + 4, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        var x = 2f
        tiles.forEachIndexed { i, k ->
            if (k < 0) { x += gap; return@forEachIndexed }
            val r = RectF(x + 1, 1f, x + w - 1, h.toFloat())
            p.style = Paint.Style.FILL; p.color = 0xFFD9C79A.toInt(); c.drawRoundRect(r, w * .14f, w * .14f, p)
            val face = RectF(r.left, r.top, r.right, r.bottom - w * .07f)
            p.color = 0xFFFBF7EA.toInt(); c.drawRoundRect(face, w * .14f, w * .14f, p)
            if (i == winIndex) { p.style = Paint.Style.STROKE; p.strokeWidth = w * .08f; p.color = 0xFFF2C14E.toInt(); c.drawRoundRect(face, w * .14f, w * .14f, p); p.style = Paint.Style.FILL }
            p.textAlign = Paint.Align.CENTER
            p.typeface = Typeface.DEFAULT_BOLD
            val cx = (face.left + face.right) / 2
            when {
                k < 9 -> {
                    p.color = 0xFF1E1E1E.toInt(); p.textSize = w * .48f; c.drawText(MAN[Tiles.num(k) - 1].toString(), cx, face.top + h * .42f, p)
                    p.color = color(k); p.textSize = w * .5f; c.drawText("萬", cx, face.top + h * .86f, p)
                }
                k < 27 -> {
                    p.color = color(k); p.textSize = w * .7f; c.drawText(Tiles.num(k).toString(), cx, face.top + h * .55f, p)
                    p.textSize = w * .34f; c.drawText(if (k < 18) "●" else "‖", cx, face.top + h * .88f, p)
                }
                else -> { p.color = color(k); p.textSize = w * .66f; c.drawText(HONOR[k - 27].toString(), cx, face.top + h * .66f, p) }
            }
            // corner index, as on the in-game tiles (number tiles of circles and bamboo already show their number)
            if (k in 9 until 27) { x += w; return@forEachIndexed }
            p.textAlign = Paint.Align.RIGHT; p.textSize = w * .26f; p.color = color(k)
            c.drawText(if (k < 27) Tiles.num(k).toString() else arrayOf("E", "S", "W", "N", "Wh", "G", "R")[k - 27], face.right - w * .06f, face.top + w * .28f, p)
            x += w
        }
        return bmp
    }
}
