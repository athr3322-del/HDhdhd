package com.cliche.keyboard

import android.content.Context

object ClicheStore {
    const val COUNT = 15
    const val AR = "ar"
    const val EN = "en"
    const val DEFAULT_SPEED = 80   // ميلي ثانية لكل حرف
    const val MIN_SPEED = 10
    const val MAX_SPEED = 2000

    private const val PREFS = "cliches"
    private const val SETTINGS = "ui_settings"

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun s(ctx: Context) = ctx.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)

    // العربي يستخدم نفس المفاتيح القديمة (c0, c1...) حتى ما تضيع كلايشك القديمة
    private fun textKey(lang: String, i: Int) = if (lang == EN) "e$i" else "c$i"
    private fun speedKey(lang: String, i: Int) = "sp_${lang}_$i"

    fun get(ctx: Context, lang: String, i: Int): String =
        p(ctx).getString(textKey(lang, i), "") ?: ""

    fun set(ctx: Context, lang: String, i: Int, value: String) {
        p(ctx).edit().putString(textKey(lang, i), value).apply()
    }

    fun getSpeed(ctx: Context, lang: String, i: Int): Int =
        p(ctx).getInt(speedKey(lang, i), DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED)

    fun setSpeed(ctx: Context, lang: String, i: Int, ms: Int) {
        p(ctx).edit().putInt(speedKey(lang, i), ms.coerceIn(MIN_SPEED, MAX_SPEED)).apply()
    }

    // ---------------- إعدادات الكيبورد (الحجم، الألوان، الخط) ----------------

    fun getInt(ctx: Context, key: String, def: Int): Int = s(ctx).getInt(key, def)
    fun setInt(ctx: Context, key: String, v: Int) {
        s(ctx).edit().putInt(key, v).apply()
    }

    fun getLang(ctx: Context): String = s(ctx).getString("lang", AR) ?: AR
    fun setLang(ctx: Context, lang: String) {
        s(ctx).edit().putString("lang", lang).apply()
    }
}
