package com.privagpt.mobile.features.scisolver

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cbrt
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class QuadraticSolution(val summaryAr: String, val roots: List<Double>)
data class Linear2x2Solution(val summaryAr: String, val x: Double?, val y: Double?)

/**
 * Pure Kotlin recursive-descent Scientific Calculator + Quadratic & 2x2 Linear Equation Solver.
 */
object ScientificSolverEngine {

    private fun normalizeExpression(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.trim()) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                '×', '✕' -> sb.append('*')
                '÷' -> sb.append('/')
                '−' -> sb.append('-')
                'π' -> sb.append("pi")
                else -> if (!ch.isWhitespace()) sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
    }

    fun evaluate(expression: String, useDegrees: Boolean = true): Result<Double> = runCatching {
        val src = normalizeExpression(expression)
        require(src.isNotEmpty()) { "أدخل معادلة حسابية" }
        val parser = Parser(src, useDegrees)
        val res = parser.parseExpr()
        require(parser.pos == src.length) { "صيغة غير مفهومة عند: '${src.substring(parser.pos)}'" }
        require(!res.isNaN() && !res.isInfinite()) { "نتيجة غير معرّفة حسابياً" }
        roundPrecision(res)
    }

    fun formatValue(v: Double): String {
        val r = roundPrecision(v)
        return if (r % 1.0 == 0.0 && abs(r) < 1e14) r.toLong().toString()
        else "%.8f".format(java.util.Locale.US, r).trimEnd('0').trimEnd('.')
    }

    private fun roundPrecision(v: Double): Double =
        if (abs(v) < 1e-12) 0.0 else round(v * 1_000_000_000.0) / 1_000_000_000.0

    private class Parser(private val s: String, private val useDeg: Boolean) {
        var pos = 0

        private fun peek(): Char? = if (pos < s.length) s[pos] else null

        fun parseExpr(): Double {
            var x = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                val c = peek()
                when {
                    c == '*' -> { pos++; x *= parsePower() }
                    c == '/' -> {
                        pos++
                        val d = parsePower()
                        require(d != 0.0) { "لا يمكن القسمة على صفر" }
                        x /= d
                    }
                    c == '%' -> {
                        pos++
                        val d = parsePower()
                        require(d != 0.0) { "لا يمكن باقي القسمة على صفر" }
                        x %= d
                    }
                    // Implicit multiplication e.g. 2pi, 3(4+1)
                    c == '(' || (c != null && c.isLetter()) -> x *= parsePower()
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseUnary()
            return if (peek() == '^') {
                pos++
                base.pow(parsePower())
            } else {
                base
            }
        }

        private fun parseUnary(): Double = when (peek()) {
            '+' -> { pos++; parseUnary() }
            '-' -> { pos++; -parseUnary() }
            else -> parsePostfix()
        }

        private fun parsePostfix(): Double {
            var x = parsePrimary()
            while (peek() == '!') {
                pos++
                val n = x.toInt()
                require(x >= 0.0 && abs(x - n) < 1e-9 && n <= 20) { "المضروب يدعم أعداداً صحيحة 0..20 فقط" }
                var f = 1.0
                for (k in 2..n) f *= k
                x = f
            }
            return x
        }

        private fun parsePrimary(): Double {
            val c = peek() ?: error("نهاية غير متوقعة للمعادلة")
            if (c == '(') {
                pos++
                val inside = parseExpr()
                require(peek() == ')') { "قوس مغلق ')' مفقود" }
                pos++
                return inside
            }
            if (c.isDigit() || c == '.') {
                val start = pos
                while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
                return s.substring(start, pos).toDouble()
            }
            if (c.isLetter()) {
                val start = pos
                while (peek()?.isLetterOrDigit() == true) pos++
                val name = s.substring(start, pos)
                if (name == "pi") return PI
                if (name == "e") return kotlin.math.E

                val arg = if (peek() == '(') {
                    pos++
                    val inside = parseExpr()
                    require(peek() == ')') { "قوس الدالة '$name' غير مغلق" }
                    pos++
                    inside
                } else {
                    parseUnary()
                }
                val radArg = if (useDeg) Math.toRadians(arg) else arg
                return when (name) {
                    "sin" -> sin(radArg)
                    "cos" -> cos(radArg)
                    "tan" -> tan(radArg)
                    "asin" -> acosAsinDeg(asin(arg))
                    "acos" -> acosAsinDeg(acos(arg))
                    "atan" -> acosAsinDeg(atan(arg))
                    "sqrt" -> sqrt(arg)
                    "cbrt" -> cbrt(arg)
                    "ln" -> ln(arg)
                    "log", "log10" -> log10(arg)
                    "abs" -> abs(arg)
                    "exp" -> exp(arg)
                    "floor" -> floor(arg)
                    "ceil" -> ceil(arg)
                    else -> error("دالة غير معروفة: $name")
                }
            }
            error("رمز غير مدعوم: '$c'")
        }

        private fun acosAsinDeg(rad: Double): Double = if (useDeg) Math.toDegrees(rad) else rad
    }

    fun solveQuadratic(a: Double, b: Double, c: Double): QuadraticSolution {
        if (abs(a) < 1e-12) {
            if (abs(b) < 1e-12) {
                return QuadraticSolution(if (abs(c) < 1e-12) "عدد لانهائي من الحلول" else "لا يوجد حل للمعادلة", emptyList())
            }
            val x = -c / b
            return QuadraticSolution("معادلة خطية: x = ${formatValue(x)}", listOf(roundPrecision(x)))
        }
        val disc = b * b - 4.0 * a * c
        return when {
            disc > 1e-12 -> {
                val r1 = roundPrecision((-b + sqrt(disc)) / (2.0 * a))
                val r2 = roundPrecision((-b - sqrt(disc)) / (2.0 * a))
                QuadraticSolution("المميز Δ = ${formatValue(disc)} > 0\nx₁ = ${formatValue(r1)}\nx₂ = ${formatValue(r2)}", listOf(r1, r2))
            }
            abs(disc) <= 1e-12 -> {
                val r = roundPrecision(-b / (2.0 * a))
                QuadraticSolution("جذر مزدوج وحيد (Δ = 0):\nx = ${formatValue(r)}", listOf(r))
            }
            else -> {
                val re = -b / (2.0 * a)
                val im = abs(sqrt(-disc) / (2.0 * a))
                QuadraticSolution(
                    "جذور تخيلية (Δ = ${formatValue(disc)} < 0):\nx₁ = ${formatValue(re)} + ${formatValue(im)}i\nx₂ = ${formatValue(re)} - ${formatValue(im)}i",
                    emptyList()
                )
            }
        }
    }

    fun solveLinear2x2(a1: Double, b1: Double, c1: Double, a2: Double, b2: Double, c2: Double): Linear2x2Solution {
        val det = a1 * b2 - a2 * b1
        if (abs(det) < 1e-12) {
            return Linear2x2Solution("المحدد = 0 (النظام متوازي أو متطابق)", null, null)
        }
        val x = roundPrecision((c1 * b2 - c2 * b1) / det)
        val y = roundPrecision((a1 * c2 - a2 * c1) / det)
        return Linear2x2Solution("x = ${formatValue(x)}\ny = ${formatValue(y)}", x, y)
    }
}
