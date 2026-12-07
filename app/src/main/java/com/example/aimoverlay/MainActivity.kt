package com.example.aimoverlay

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.MotionEvent
import android.widget.Toast

class MainActivity : Activity() {
    private var config = CrosshairConfig()
    private var pendingStartAfterNotificationPermission = false
    private lateinit var preview: CrosshairView
    private lateinit var statusLabel: TextView
    private lateinit var startButton: TextView
    private lateinit var sizeSeek: SeekBar
    private lateinit var thicknessSeek: SeekBar
    private lateinit var gapSeek: SeekBar
    private lateinit var opacitySeek: SeekBar
    private lateinit var sizeValue: TextView
    private lateinit var thicknessValue: TextView
    private lateinit var gapValue: TextView
    private lateinit var opacityValue: TextView
    private lateinit var offsetXValue: EditText
    private lateinit var offsetYValue: EditText
    private var positionStepDp = 1
    private val positionSteps = listOf(1, 5, 10, 50)
    private val positionStepButtons = mutableListOf<TextView>()
    private val positionHandler = Handler(Looper.getMainLooper())
    private lateinit var positionStatus: TextView
    private lateinit var outlineCheck: CheckBox
    private lateinit var centerDotCheck: CheckBox
    private lateinit var circleCheck: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(11, 15, 21)
        window.navigationBarColor = Color.rgb(11, 15, 21)
        config = CrosshairConfig.load(this)
        setContentView(createContent())
        refreshUiState()
    }

    override fun onResume() {
        super.onResume()
        // Always refresh from durable preferences when returning to the editor.
        // This also keeps sliders and preview aligned after Android recreates the activity.
        config = CrosshairConfig.load(this)
        if (::preview.isInitialized) syncEditorControls()
        if (::startButton.isInitialized) refreshUiState()
    }

    override fun onPause() {
        // Flush the last calibrated coordinates before the user switches to the game or
        // Android moves this activity to the background.
        if (::offsetXValue.isInitialized && ::offsetYValue.isInitialized) {
            CrosshairConfig.savePosition(this, config.offsetXDp, config.offsetYDp)
        }
        super.onPause()
    }

    private fun createContent(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(C_BG)
            isFillViewport = true
        }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        scroll.addView(page)

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = label("✳  AIM OVERLAY", 14f, C_MINT, true)
        brand.letterSpacing = 0.08f
        brandRow.addView(brand, LinearLayout.LayoutParams(0, dp(36), 1f))
        val version = label("ANDROID  /  FPS", 10f, C_MUTED, true).apply {
            background = rounded(C_PANEL_2, 30f)
            setPadding(dp(11), dp(7), dp(11), dp(7))
        }
        brandRow.addView(version)
        page.addView(brandRow)

        page.addView(label("把准星，放在\n你想要的位置。", 29f, C_TEXT, true).apply {
            setPadding(0, dp(18), 0, dp(5))
        })
        page.addView(label("轻量悬浮 · 自定义样式 · 不修改游戏文件", 13f, C_MUTED, false))

        val previewPanel = panel()
        val previewHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        previewHeader.addView(label("实时预览", 15f, C_TEXT, true), LinearLayout.LayoutParams(0, dp(28), 1f))
        previewHeader.addView(label("POSITION PREVIEW", 10f, C_MINT, true))
        previewPanel.addView(previewHeader)
        preview = CrosshairView(this, previewMode = true).apply {
            config = this@MainActivity.config
        }
        previewPanel.addView(preview, LinearLayout.LayoutParams(-1, dp(188)).apply {
            topMargin = dp(10)
        })
        previewPanel.addView(label("预览会显示 X/Y 偏移效果；启动后同步到游戏悬浮准星。", 11f, C_MUTED, false).apply {
            setPadding(0, dp(10), 0, 0)
        })
        page.addView(previewPanel, marginParams(top = 20))

        val statusPanel = panel()
        val statusRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            orientation = LinearLayout.HORIZONTAL
        }
        val statusDot = View(this).apply {
            background = rounded(C_MINT, 50f)
        }
        statusRow.addView(statusDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(10) })
        statusLabel = label("悬浮准星未启动", 13f, C_TEXT, true)
        statusRow.addView(statusLabel, LinearLayout.LayoutParams(0, dp(26), 1f))
        statusPanel.addView(statusRow)
        startButton = label("启动准星悬浮", 15f, C_BG, true).apply {
            gravity = Gravity.CENTER
            background = rounded(C_MINT, 14f)
            setPadding(dp(14), dp(15), dp(14), dp(15))
            isClickable = true
            isFocusable = true
            setOnClickListener { toggleOverlay() }
        }
        statusPanel.addView(startButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        page.addView(statusPanel, marginParams(top = 12))

        val presetPanel = panel()
        presetPanel.addView(sectionTitle("准星预设", "快速切换常用 FPS 风格"))
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val presets = listOf("经典十字" to "CLASSIC", "极简点" to "DOT", "圆环" to "CIRCLE", "战术型" to "TACTICAL")
        presets.forEachIndexed { index, item ->
            val chip = actionChip(item.first) { applyPreset(item.second) }
            presetRow.addView(chip, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                if (index > 0) leftMargin = dp(6)
            })
        }
        presetPanel.addView(presetRow)
        page.addView(presetPanel, marginParams(top = 12))

        val positionPanel = panel()
        positionPanel.addView(sectionTitle("位置调节", "自动记忆上次位置，下次启动悬浮准星时恢复"))
        positionPanel.addView(label("X 轴：左右移动（负数向左，正数向右）", 11f, C_MUTED, false))
        offsetXValue = addPositionAdjuster(positionPanel, "水平偏移 X", config.offsetXDp, true)
        positionPanel.addView(label("Y 轴：上下移动（负数向上，正数向下）", 11f, C_MUTED, false).apply {
            setPadding(0, dp(10), 0, 0)
        })
        offsetYValue = addPositionAdjuster(positionPanel, "垂直偏移 Y", config.offsetYDp, false)
        positionPanel.addView(label("调节步长", 11f, C_MUTED, true).apply {
            setPadding(0, dp(12), 0, dp(6))
        })
        val stepRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        positionSteps.forEachIndexed { index, step ->
            val chip = actionChip(step.toString() + " dp") { setPositionStep(step) }
            positionStepButtons.add(chip)
            stepRow.addView(chip, LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                if (index > 0) leftMargin = dp(7)
            })
        }
        positionPanel.addView(stepRow)
        offsetYValue = yPair.second
        positionStatus = label("已记忆位置：X ${config.offsetXDp} dp · Y ${config.offsetYDp} dp", 11f, C_MINT, true).apply {
            setPadding(0, dp(9), 0, dp(2))
        }
        positionPanel.addView(positionStatus)
        positionPanel.addView(actionChip("保存为默认位置") {
            val saved = CrosshairConfig.savePosition(this, config.offsetXDp, config.offsetYDp)
            positionStatus.text = "已保存默认位置：X ${config.offsetXDp} dp · Y ${config.offsetYDp} dp"
            Toast.makeText(this, if (saved) "位置已保存，下次启动自动恢复" else "保存失败，请重试", Toast.LENGTH_SHORT).show()
        }.apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        positionPanel.addView(actionChip("恢复屏幕中心") {
            updateConfig(config.copy(offsetXDp = 0, offsetYDp = 0))
            CrosshairConfig.savePosition(this, 0, 0)
            syncEditorControls()
        }.apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        page.addView(positionPanel, marginParams(top = 12))

        val editorPanel = panel()
        editorPanel.addView(sectionTitle("外观调节", "修改后实时同步到悬浮准星"))
        editorPanel.addView(label("准星颜色", 12f, C_MUTED, true).apply {
            setPadding(0, dp(7), 0, dp(10))
        })
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val colors = listOf(
            Color.rgb(105, 255, 145), Color.rgb(42, 220, 255),
            Color.rgb(255, 82, 91), Color.WHITE, Color.rgb(255, 220, 75),
            Color.rgb(210, 120, 255)
        )
        colors.forEachIndexed { index, color ->
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(if (config.color == color) 3 else 1), if (config.color == color) C_TEXT else 0x557F8C99)
                }
                isClickable = true
                isFocusable = true
                contentDescription = "选择准星颜色 ${index + 1}"
                setOnClickListener { updateConfig(config.copy(color = color)) }
            }
            colorRow.addView(swatch, LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                rightMargin = dp(13)
            })
        }
        editorPanel.addView(colorRow)

        val sizePair = addSlider(editorPanel, "长度", 6, 42, config.sizeDp, " dp") {
            updateConfig(config.copy(sizeDp = it))
        }
        sizeSeek = sizePair.first
        sizeValue = sizePair.second
        val thickPair = addSlider(editorPanel, "粗细", 1, 8, config.thicknessDp, " dp") {
            updateConfig(config.copy(thicknessDp = it))
        }
        thicknessSeek = thickPair.first
        thicknessValue = thickPair.second
        val gapPair = addSlider(editorPanel, "中心间距", 0, 24, config.gapDp, " dp") {
            updateConfig(config.copy(gapDp = it))
        }
        gapSeek = gapPair.first
        gapValue = gapPair.second
        val opacityPair = addSlider(editorPanel, "不透明度", 20, 100, config.opacity, "%") {
            updateConfig(config.copy(opacity = it))
        }
        opacitySeek = opacityPair.first
        opacityValue = opacityPair.second

        editorPanel.addView(label("图层选项", 12f, C_MUTED, true).apply {
            setPadding(0, dp(12), 0, dp(4))
        })
        outlineCheck = checkOption("黑色描边", config.outline) {
            updateConfig(config.copy(outline = it))
        }
        centerDotCheck = checkOption("中心圆点", config.centerDot) {
            updateConfig(config.copy(centerDot = it))
        }
        circleCheck = checkOption("外圈圆环", config.circle) {
            updateConfig(config.copy(circle = it))
        }
        editorPanel.addView(outlineCheck)
        editorPanel.addView(centerDotCheck)
        editorPanel.addView(circleCheck)
        page.addView(editorPanel, marginParams(top = 12))

        val notePanel = panel()
        notePanel.addView(label("使用说明", 14f, C_TEXT, true))
        notePanel.addView(label(
            "1. 先授予“显示在其他应用上层”权限。\n2. 点击启动，再切换到 FPS 游戏。\n3. 可通过通知栏中的“停止准星”快速关闭。\n\n提示：部分游戏或手机系统会主动隐藏第三方悬浮层；是否显示取决于游戏及设备兼容性。",
            12f, C_MUTED, false
        ).apply { setPadding(0, dp(9), 0, 0) })
        page.addView(notePanel, marginParams(top = 12))

        page.addView(label("AIM OVERLAY  ·  LOCAL SETTINGS ONLY", 10f, C_MUTED, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(6))
            letterSpacing = 0.05f
        })
        syncEditorControls()
        return scroll
    }

    private fun toggleOverlay() {
        if (CrosshairConfig.isEnabled(this)) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            refreshUiState(forceOff = true)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "请在系统设置中允许 Aim Overlay 显示在其他应用上层", Toast.LENGTH_LONG).show()
            val permissionIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(permissionIntent)
            return
        }
        startOverlayWithNotificationPermission()
    }

    private fun startOverlayWithNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartAfterNotificationPermission = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
            return
        }
        launchOverlayService()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_NOTIFICATIONS && pendingStartAfterNotificationPermission) {
            pendingStartAfterNotificationPermission = false
            // Notification permission is optional for drawing; start even when the user declines it.
            launchOverlayService()
        }
    }

    private fun launchOverlayService() {
        val intent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
        statusLabel.text = "正在启动悬浮准星…"
        startButton.text = "正在启动…"
        startButton.isEnabled = false
        startButton.alpha = 0.7f
        startButton.postDelayed({
            startButton.isEnabled = true
            startButton.alpha = 1f
            refreshUiState()
        }, 450)
    }

    private fun updateConfig(next: CrosshairConfig) {
        config = next
        config.save(this)
        if (::preview.isInitialized) preview.config = config
        if (::positionStatus.isInitialized) {
            positionStatus.text = "已记忆位置：X ${config.offsetXDp} dp · Y ${config.offsetYDp} dp"
        }
        if (CrosshairConfig.isEnabled(this)) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_UPDATE))
        }
    }

    private fun applyPreset(name: String) {
        updateConfig(CrosshairConfig.preset(name, config))
        syncEditorControls()
    }

    private fun syncEditorControls() {
        if (!::sizeSeek.isInitialized) return
        sizeSeek.progress = config.sizeDp - 6
        thicknessSeek.progress = config.thicknessDp - 1
        gapSeek.progress = config.gapDp
        opacitySeek.progress = config.opacity - 20
        setEditTextValue(offsetXValue, config.offsetXDp)
        setEditTextValue(offsetYValue, config.offsetYDp)
        refreshPositionStepButtons()
        if (::positionStatus.isInitialized) {
            positionStatus.text = "已记忆位置：X ${config.offsetXDp} dp · Y ${config.offsetYDp} dp"
        }
        sizeValue.text = "${config.sizeDp} dp"
        thicknessValue.text = "${config.thicknessDp} dp"
        gapValue.text = "${config.gapDp} dp"
        opacityValue.text = "${config.opacity}%"
        outlineCheck.isChecked = config.outline
        centerDotCheck.isChecked = config.centerDot
        circleCheck.isChecked = config.circle
        preview.config = config
    }

    private fun refreshUiState(forceOff: Boolean = false) {
        val enabled = !forceOff && CrosshairConfig.isEnabled(this)
        val permitted = Settings.canDrawOverlays(this)
        if (enabled) {
            statusLabel.text = "准星正在其他应用上层显示"
            statusLabel.setTextColor(C_MINT)
            startButton.text = "停止悬浮准星"
            startButton.setTextColor(Color.WHITE)
            startButton.background = rounded(C_RED, 14f)
        } else {
            statusLabel.text = if (permitted) "权限已就绪 · 准备启动" else "尚未授予悬浮窗权限"
            statusLabel.setTextColor(C_TEXT)
            startButton.text = if (permitted) "启动准星悬浮" else "授予悬浮窗权限并启动"
            startButton.setTextColor(C_BG)
            startButton.background = rounded(C_MINT, 14f)
        }
    }

    private fun addSlider(
        parent: LinearLayout,
        title: String,
        min: Int,
        max: Int,
        current: Int,
        suffix: String,
        onTrackingFinished: (() -> Unit)? = null,
        onChanged: (Int) -> Unit
    ): Pair<SeekBar, TextView> {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label(title, 13f, C_TEXT, false), LinearLayout.LayoutParams(0, dp(28), 1f))
        val value = label("$current$suffix", 12f, C_MINT, true)
        header.addView(value)
        parent.addView(header, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin = dp(6) })
        val seek = SeekBar(this).apply {
            this.max = max - min
            progress = (current - min).coerceIn(0, this.max)
            progressTintList = ColorStateList.valueOf(C_MINT)
            thumbTintList = ColorStateList.valueOf(C_MINT)
            progressBackgroundTintList = ColorStateList.valueOf(0xFF34404C.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress + min
                    value.text = "$v$suffix"
                    if (fromUser) onChanged(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    onTrackingFinished?.invoke()
                }
            })
        }
        parent.addView(seek, LinearLayout.LayoutParams(-1, dp(34)))
        return seek to value
    }

    private fun addPositionAdjuster(parent: LinearLayout, title: String, current: Int, isX: Boolean): EditText {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(5), 0, dp(5)) }
        row.addView(label(title, 12f, C_TEXT, true), LinearLayout.LayoutParams(0, dp(42), 1f))
        val minus = positionAdjustButton("−")
        val value = EditText(this).apply {
            setTextColor(C_MINT); setHintTextColor(C_MUTED); textSize = 17f; gravity = Gravity.CENTER
            setSingleLine(true); inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
            setText(current.toString()); background = rounded(C_PANEL_2, 9f); setPadding(dp(5), 0, dp(5), 0)
            setSelectAllOnFocus(true); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            filters = arrayOf(android.text.InputFilter.LengthFilter(5))
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) { commitPositionInput(this, isX); clearFocus(); true } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val parsed = s?.toString()?.toIntOrNull() ?: return
                    val bounded = parsed.coerceIn(-500, 500)
                    if (isX) updateConfig(config.copy(offsetXDp = bounded)) else updateConfig(config.copy(offsetYDp = bounded))
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
            setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) commitPositionInput(this, isX) }
        }
        row.addView(minus, LinearLayout.LayoutParams(dp(44), dp(42)).apply { rightMargin = dp(6) })
        row.addView(value, LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(6) })
        val plus = positionAdjustButton("+")
        row.addView(plus, LinearLayout.LayoutParams(dp(44), dp(42)))
        attachRepeatAdjust(minus, -1, isX); attachRepeatAdjust(plus, 1, isX)
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        return value
    }

    private fun positionAdjustButton(symbol: String): TextView = label(symbol, 23f, C_MINT, true).apply {
        gravity = Gravity.CENTER; background = rounded(C_PANEL_2, 10f); isClickable = true; isFocusable = true
        contentDescription = if (symbol == "+") "增加位置偏移" else "减少位置偏移"
    }

    private fun attachRepeatAdjust(button: TextView, direction: Int, isX: Boolean) {
        var repeated = false
        val task = object : Runnable {
            override fun run() { repeated = true; changePosition(isX, direction * positionStepDp); positionHandler.postDelayed(this, 85L) }
        }
        button.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { repeated = false; positionHandler.postDelayed(task, 380L); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    positionHandler.removeCallbacks(task)
                    if (!repeated && event.action == MotionEvent.ACTION_UP) changePosition(isX, direction * positionStepDp)
                    view.performClick(); true
                }
                else -> true
            }
        }
    }

    private fun changePosition(isX: Boolean, delta: Int) {
        val next = if (isX) (config.offsetXDp + delta).coerceIn(-500, 500) else (config.offsetYDp + delta).coerceIn(-500, 500)
        if (isX) updateConfig(config.copy(offsetXDp = next)) else updateConfig(config.copy(offsetYDp = next))
        CrosshairConfig.savePosition(this, config.offsetXDp, config.offsetYDp, commitImmediately = false)
        if (isX) setEditTextValue(offsetXValue, next) else setEditTextValue(offsetYValue, next)
    }

    private fun commitPositionInput(input: EditText, isX: Boolean) {
        val fallback = if (isX) config.offsetXDp else config.offsetYDp
        val bounded = (input.text.toString().toIntOrNull() ?: fallback).coerceIn(-500, 500)
        if (isX) updateConfig(config.copy(offsetXDp = bounded)) else updateConfig(config.copy(offsetYDp = bounded))
        CrosshairConfig.savePosition(this, config.offsetXDp, config.offsetYDp)
        setEditTextValue(input, bounded)
    }

    private fun setEditTextValue(input: EditText, value: Int) {
        val text = value.toString(); if (input.text.toString() != text) input.setText(text)
        input.setSelection(input.text.length)
    }

    private fun setPositionStep(step: Int) { positionStepDp = step; refreshPositionStepButtons() }

    private fun refreshPositionStepButtons() {
        positionStepButtons.forEachIndexed { index, button ->
            val selected = positionSteps[index] == positionStepDp
            button.background = rounded(if (selected) C_MINT else C_PANEL_2, 10f)
            button.setTextColor(if (selected) C_BG else C_TEXT)
        }
    }
    private fun checkOption(title: String, checked: Boolean, changed: (Boolean) -> Unit): CheckBox {
        return CheckBox(this).apply {
            text = title
            textSize = 13f
            setTextColor(C_TEXT)
            buttonTintList = ColorStateList.valueOf(C_MINT)
            isChecked = checked
            setOnCheckedChangeListener { _, value -> changed(value) }
            setPadding(0, dp(1), 0, dp(1))
        }
    }

    private fun actionChip(title: String, action: () -> Unit): TextView = label(title, 12f, C_TEXT, true).apply {
        gravity = Gravity.CENTER
        background = rounded(C_PANEL_2, 11f)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun sectionTitle(title: String, subtitle: String): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(11))
        }
        layout.addView(label(title, 15f, C_TEXT, true))
        layout.addView(label(subtitle, 11f, C_MUTED, false).apply { setPadding(0, dp(3), 0, 0) })
        return layout
    }

    private fun panel(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(15), dp(16), dp(16))
        background = rounded(C_PANEL, 18f)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun rounded(color: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp.toInt()).toFloat()
    }

    private fun marginParams(top: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val REQUEST_NOTIFICATIONS = 701
        private val C_BG = Color.rgb(11, 15, 21)
        private val C_PANEL = Color.rgb(20, 27, 36)
        private val C_PANEL_2 = Color.rgb(31, 41, 52)
        private val C_TEXT = Color.rgb(238, 243, 247)
        private val C_MUTED = Color.rgb(143, 157, 171)
        private val C_MINT = Color.rgb(130, 247, 166)
        private val C_RED = Color.rgb(181, 59, 70)
    }
}
