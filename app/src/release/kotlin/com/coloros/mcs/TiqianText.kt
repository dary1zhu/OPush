package com.coloros.mcs

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import org.tiqian.android.rendering.AndroidParagraphMeasurementSession
import org.tiqian.android.view.CjkTextView
import org.tiqian.core.Ic
import org.tiqian.core.LastLineAlignment
import org.tiqian.font.FontRole
import org.tiqian.shaping.ShapingInput
import org.tiqian.shaping.android.AndroidTypefaceResolver
import org.tiqian.shaping.android.SystemAndroidTypefaceResolver

internal class TiqianText(private val regular: Typeface) {
    private val session by lazy {
        val system = SystemAndroidTypefaceResolver()
        AndroidParagraphMeasurementSession(typefaceResolver = object : AndroidTypefaceResolver {
            override fun resolve(role: FontRole, fontFamilies: List<String>, fontWeight: Int, italic: Boolean) =
                if (role == FontRole.LatinText) regular else system.resolve(role, fontFamilies, fontWeight, italic)

            override fun resolve(input: ShapingInput) =
                if (input.fontDecision.role == FontRole.LatinText) regular else system.resolve(input)
        })
    }

    fun body(context: Context, value: String, sizeSp: Int, color: Int, extraPx: Int): CjkTextView =
        CjkTextView(context).apply {
            setMeasurementSession(session)
            textIsSelectable = false
            isFocusable = false
            isClickable = false
            val size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat(), resources.displayMetrics)
            val height = if (extraPx == 0) size * 1.3f else size + extraPx
            content = content.copy(
                content = content.content.copy(text = value),
                textStyle = content.textStyle.copy(fontSize = size),
                paragraphStyle = content.paragraphStyle.copy(firstLineIndent = Ic.Zero, lineHeight = height),
                textColor = color,
            )
        }
}

fun centerBody(view: CjkTextView) {
    val current = view.content
    view.content = current.copy(paragraphStyle = current.paragraphStyle.copy(lastLineAlignment = LastLineAlignment.Center))
}

fun updateBody(view: CjkTextView, value: String) {
    val current = view.content
    if (current.content.text != value) view.content = current.copy(content = current.content.copy(text = value))
}
