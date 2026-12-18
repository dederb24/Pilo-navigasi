package id.pilo.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.TextView

/** Gaya Pilo: hijau lime, hitam, putih, kartu membulat, huruf besar tebal. */
object Ui {
    val LIME: Int = Color.parseColor("#C6FF2E")
    val BLACK: Int = Color.parseColor("#0B0B0B")
    val GREY: Int = Color.parseColor("#EDEDED")
    val BG: Int = Color.parseColor("#F6F6F4")
    val MUTED: Int = Color.parseColor("#6B6B6B")

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun round(color: Int, radiusDp: Int, ctx: Context): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(ctx, radiusDp).toFloat()
        }

    fun text(ctx: Context, s: String, sizeSp: Float, color: Int = BLACK, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            text = s
            textSize = sizeSp
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    fun button(ctx: Context, label: String, bg: Int, fg: Int): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            setTextColor(fg)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            background = round(bg, 30, ctx)
            stateListAnimator = null
            minimumHeight = dp(ctx, 58)
        }
}
