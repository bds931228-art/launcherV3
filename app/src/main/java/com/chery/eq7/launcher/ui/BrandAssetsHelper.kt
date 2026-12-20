package com.chery.eq7.launcher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.chery.eq7.launcher.R
import com.chery.eq7.launcher.model.AppTheme
import com.chery.eq7.launcher.model.Palette
import com.chery.eq7.launcher.model.TpmsUnit
import com.chery.eq7.launcher.model.UiScale
import com.chery.eq7.launcher.model.VehicleSnapshot

object BrandAssetsHelper {

    fun createTopBarBrand(ctx: Context, pal: Palette, scale: UiScale = UiScale.NORMAL): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chery_emblem)
                    setColorFilter(pal.textPrimary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                },
                LinearLayout.LayoutParams(
                    ctx.dp((34f * scale.iconScale).toInt()),
                    ctx.dp((20f * scale.iconScale).toInt())
                ).apply {
                    marginEnd = ctx.dp((8f * scale.padScale).toInt())
                }
            )
            addView(TextView(ctx).apply {
                text = "CHERY"
                textSize = (16f * scale.textScale).coerceAtMost(22f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                letterSpacing = 0.12f
                maxLines = 1
                setTextColor(pal.textPrimary)
            })
            addView(
                TextView(ctx).apply {
                    text = "eQ7"
                    textSize = (11f * scale.textScale).coerceAtMost(15f)
                    typeface = Typeface.DEFAULT_BOLD
                    maxLines = 1
                    setTextColor(pal.modeAccent)
                    setPadding(
                        ctx.dp((7f * scale.padScale).toInt()),
                        ctx.dp((2f * scale.padScale).toInt()),
                        ctx.dp((7f * scale.padScale).toInt()),
                        ctx.dp((2f * scale.padScale).toInt())
                    )
                    background = cardBg(
                        ctx,
                        Color.argb(35, Color.red(pal.modeAccent), Color.green(pal.modeAccent), Color.blue(pal.modeAccent)),
                        pal.modeAccent,
                        6f
                    )
                },
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = ctx.dp((8f * scale.padScale).toInt())
                }
            )
        }

    fun createBackdropHeaderCard(
        ctx: Context,
        pal: Palette,
        drawableRes: Int,
        title: String,
        subtitle: String? = null,
        scale: UiScale = UiScale.NORMAL,
        heightDp: Int = 112
    ): FrameLayout {
        val card = FrameLayout(ctx).apply {
            background = cardBg(ctx, pal.cardBg, pal.cardBorder, 12f)
            outlineProvider = roundedOutline(ctx, 12f)
            clipToOutline = true
        }
        card.addView(
            ImageView(ctx).apply {
                setImageResource(drawableRes)
                scaleType = ImageView.ScaleType.CENTER_CROP
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        card.addView(
            View(ctx).apply {
                background = GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(Color.argb(35, 5, 8, 13), Color.argb(205, 5, 8, 13))
                )
            },
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM
            val p = ctx.dp((12f * scale.padScale).toInt())
            setPadding(p, p, p, p)
        }
        texts.addView(TextView(ctx).apply {
            text = title
            textSize = (15f * scale.textScale).coerceAtMost(21f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(Color.WHITE)
        })
        if (!subtitle.isNullOrBlank()) {
            texts.addView(TextView(ctx).apply {
                text = subtitle
                textSize = (11.5f * scale.textScale).coerceAtMost(15.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.parseColor("#C7D6E8"))
            })
        }
        card.addView(
            texts,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        card.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ctx.dp((heightDp * scale.barHeightScale).toInt())
        ).apply {
            bottomMargin = ctx.dp((8f * scale.padScale).toInt())
        }
        return card
    }

    fun buildTpmsCarView(
        ctx: Context,
        pal: Palette,
        theme: AppTheme,
        snapshot: VehicleSnapshot,
        scale: UiScale = UiScale.NORMAL,
        unit: TpmsUnit = TpmsUnit.KPA,
        minKpa: Int = 200,
        maxKpa: Int = 290
    ): View {
        val hostBg = if (theme == AppTheme.NIGHT) Color.parseColor("#070A0F") else Color.parseColor("#111926")
        val root = FrameLayout(ctx).apply {
            background = cardBg(ctx, hostBg, pal.cardBorder, 14f)
            outlineProvider = roundedOutline(ctx, 14f)
            clipToOutline = true
            val p = ctx.dp((10f * scale.padScale).toInt())
            setPadding(p, p, p, p)
        }
        root.addView(
            ImageView(ctx).apply {
                setImageResource(R.drawable.car_tpms_top)
                scaleType = ImageView.ScaleType.FIT_CENTER
            },
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER
            )
        )
        val marginH = ctx.dp((6f * scale.padScale).toInt())
        val marginV = ctx.dp((12f * scale.padScale).toInt())
        fun addBadge(label: String, kpa: Float?, gravity: Int) {
            root.addView(
                tirePill(ctx, pal, label, kpa, scale, unit, minKpa, maxKpa),
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    gravity
                ).apply {
                    setMargins(marginH, marginV, marginH, marginV)
                }
            )
        }
        addBadge("FL", snapshot.tireFlKpa, Gravity.TOP or Gravity.START)
        addBadge("FR", snapshot.tireFrKpa, Gravity.TOP or Gravity.END)
        addBadge("RL", snapshot.tireRlKpa, Gravity.BOTTOM or Gravity.START)
        addBadge("RR", snapshot.tireRrKpa, Gravity.BOTTOM or Gravity.END)
        return root
    }

    private fun tirePill(
        ctx: Context,
        pal: Palette,
        label: String,
        kpa: Float?,
        scale: UiScale,
        unit: TpmsUnit,
        minKpa: Int,
        maxKpa: Int
    ): LinearLayout {
        val valueTxt = Strings.formatTpms(kpa, unit)
        val border = when {
            kpa == null -> pal.cardBorder
            kpa < minKpa || kpa > maxKpa -> pal.alertRed
            else -> pal.regenGreen
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                ctx.dp((10f * scale.padScale).toInt()),
                ctx.dp((5f * scale.padScale).toInt()),
                ctx.dp((10f * scale.padScale).toInt()),
                ctx.dp((5f * scale.padScale).toInt())
            )
            background = cardBg(ctx, Color.argb(220, 10, 16, 25), border, 10f)
            addView(TextView(ctx).apply {
                text = label
                textSize = (10f * scale.textScale).coerceAtMost(14f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#8CA0B8"))
            })
            addView(TextView(ctx).apply {
                text = valueTxt
                textSize = (13.5f * scale.textScale).coerceAtMost(18.5f)
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(if (kpa == null) Color.parseColor("#C7D6E8") else Color.WHITE)
            })
        }
    }

    private fun cardBg(ctx: Context, fill: Int, border: Int, radiusDp: Float): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = ctx.dp(radiusDp.toInt()).toFloat()
            setStroke(ctx.dp(1), border)
        }

    private fun roundedOutline(ctx: Context, radiusDp: Float): ViewOutlineProvider =
        object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, ctx.dp(radiusDp.toInt()).toFloat())
            }
        }

    private fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
