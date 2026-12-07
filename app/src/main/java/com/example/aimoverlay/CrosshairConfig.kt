package com.example.aimoverlay

import android.content.Context
import android.graphics.Color

data class CrosshairConfig(
    val color: Int = Color.rgb(105, 255, 145),
    val sizeDp: Int = 18,
    val thicknessDp: Int = 3,
    val gapDp: Int = 7,
    val opacity: Int = 100,
    val outline: Boolean = true,
    val centerDot: Boolean = false,
    val circle: Boolean = false,
    val dotOnly: Boolean = false,
    val offsetXDp: Int = 0,
    val offsetYDp: Int = 0,
) {
    fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_COLOR, color).putInt(KEY_SIZE, sizeDp)
            .putInt(KEY_THICKNESS, thicknessDp).putInt(KEY_GAP, gapDp)
            .putInt(KEY_OPACITY, opacity).putBoolean(KEY_OUTLINE, outline)
            .putBoolean(KEY_CENTER_DOT, centerDot).putBoolean(KEY_CIRCLE, circle)
            .putBoolean(KEY_DOT_ONLY, dotOnly)
            .apply()
        // Position is queued during slider movement and synchronously flushed when the user
        // releases the position slider (or taps "save as default").
        savePosition(context, offsetXDp, offsetYDp, commitImmediately = false)
    }

    companion object {
        const val PREFS = "aim_overlay_settings"
        const val KEY_ENABLED = "overlay_enabled"
        private const val KEY_COLOR = "crosshair_color"
        private const val KEY_SIZE = "crosshair_size"
        private const val KEY_THICKNESS = "crosshair_thickness"
        private const val KEY_GAP = "crosshair_gap"
        private const val KEY_OPACITY = "crosshair_opacity"
        private const val KEY_OUTLINE = "crosshair_outline"
        private const val KEY_CENTER_DOT = "crosshair_center_dot"
        private const val KEY_CIRCLE = "crosshair_circle"
        private const val KEY_DOT_ONLY = "crosshair_dot_only"
        private const val KEY_OFFSET_X = "crosshair_offset_x_dp"
        private const val KEY_OFFSET_Y = "crosshair_offset_y_dp"
        private const val POSITION_PREFS = "aim_overlay_saved_position"
        private const val KEY_POSITION_X = "saved_offset_x_dp"
        private const val KEY_POSITION_Y = "saved_offset_y_dp"

        fun savePosition(
            context: Context,
            xDp: Int,
            yDp: Int,
            commitImmediately: Boolean = true
        ): Boolean {
            val editor = context.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE).edit()
                .putInt(KEY_POSITION_X, xDp.coerceIn(-500, 500))
                .putInt(KEY_POSITION_Y, yDp.coerceIn(-500, 500))
            if (commitImmediately) return editor.commit()
            editor.apply()
            return true
        }

        private fun loadPosition(context: Context, legacy: android.content.SharedPreferences): Pair<Int, Int> {
            val saved = context.getSharedPreferences(POSITION_PREFS, Context.MODE_PRIVATE)
            if (saved.contains(KEY_POSITION_X) && saved.contains(KEY_POSITION_Y)) {
                return saved.getInt(KEY_POSITION_X, 0) to saved.getInt(KEY_POSITION_Y, 0)
            }

            val oldX = legacy.getInt(KEY_OFFSET_X, 0)
            val oldY = legacy.getInt(KEY_OFFSET_Y, 0)
            savePosition(context, oldX, oldY)
            return oldX to oldY
        }

        fun load(context: Context): CrosshairConfig {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val savedPosition = loadPosition(context, p)
            return CrosshairConfig(
                color = p.getInt(KEY_COLOR, Color.rgb(105, 255, 145)),
                sizeDp = p.getInt(KEY_SIZE, 18),
                thicknessDp = p.getInt(KEY_THICKNESS, 3),
                gapDp = p.getInt(KEY_GAP, 7),
                opacity = p.getInt(KEY_OPACITY, 100),
                outline = p.getBoolean(KEY_OUTLINE, true),
                centerDot = p.getBoolean(KEY_CENTER_DOT, false),
                circle = p.getBoolean(KEY_CIRCLE, false),
                dotOnly = p.getBoolean(KEY_DOT_ONLY, false),
                offsetXDp = savedPosition.first,
                offsetYDp = savedPosition.second,
            )
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ENABLED, enabled).apply()
        }

        fun isEnabled(context: Context): Boolean = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

        fun preset(name: String, current: CrosshairConfig): CrosshairConfig = when (name) {
            "DOT" -> current.copy(sizeDp = 4, thicknessDp = 5, gapDp = 0, dotOnly = true, centerDot = false, circle = false)
            "CIRCLE" -> current.copy(sizeDp = 17, thicknessDp = 2, gapDp = 8, dotOnly = false, centerDot = true, circle = true)
            "TACTICAL" -> current.copy(sizeDp = 21, thicknessDp = 2, gapDp = 10, dotOnly = false, centerDot = true, circle = false, outline = true)
            else -> current.copy(sizeDp = 18, thicknessDp = 3, gapDp = 7, dotOnly = false, centerDot = false, circle = false)
        }
    }
}
