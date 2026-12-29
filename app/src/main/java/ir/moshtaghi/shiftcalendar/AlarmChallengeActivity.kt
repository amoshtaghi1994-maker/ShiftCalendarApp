package ir.moshtaghi.shiftcalendar

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.random.Random

class AlarmChallengeActivity : Activity() {
    private val number = (10000000 + Random.nextInt(90000000)).toString()
    private val letters = (1..5).map { ('A'.code + Random.nextInt(26)).toChar() }.joinToString("")
    private lateinit var prompt: TextView
    private lateinit var challenge: TextView
    private lateinit var answer: EditText
    private lateinit var submit: Button
    private var stage = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildScreen()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 40, 32, 40)
            setBackgroundColor(Color.WHITE)
        }
        prompt = TextView(this).apply {
            textSize = 22f
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            text = "برای خاموش کردن آلارم، عدد زیر را وارد کن."
        }
        challenge = TextView(this).apply {
            textSize = 30f
            setTextColor(Color.rgb(36, 91, 128))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 28)
            text = number
        }
        answer = EditText(this).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            hint = "پاسخ"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        submit = Button(this).apply {
            text = "تأیید"
            setOnClickListener { checkAnswer() }
        }
        root.addView(prompt, LinearLayout.LayoutParams(-1, -2))
        root.addView(challenge, LinearLayout.LayoutParams(-1, -2))
        root.addView(answer, LinearLayout.LayoutParams(-1, -2))
        root.addView(submit, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
    }

    private fun checkAnswer() {
        if (stage == 0) {
            if (answer.text.toString().trim() != number) {
                answer.text.clear()
                Toast.makeText(this, "عدد صحیح نیست؛ آلارم همچنان فعال است.", Toast.LENGTH_SHORT).show()
                return
            }
            stage = 1
            prompt.text = "حالا حروف انگلیسی زیر را وارد کن."
            challenge.text = letters
            answer.text.clear()
            answer.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            answer.hint = "حروف انگلیسی"
            return
        }
        if (!answer.text.toString().trim().equals(letters, ignoreCase = true)) {
            answer.text.clear()
            Toast.makeText(this, "حروف صحیح نیست؛ آلارم همچنان فعال است.", Toast.LENGTH_SHORT).show()
            return
        }
        getSharedPreferences(WorkAlarm.PREFS, MODE_PRIVATE).edit().putBoolean("alarm_enabled", false).apply()
        WorkAlarm.cancel(this)
        finish()
    }
}
