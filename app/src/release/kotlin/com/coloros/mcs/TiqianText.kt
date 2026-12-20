package com.coloros.mcs

import org.tiqian.android.view.CjkTextContent
import org.tiqian.core.Ic

fun flushCjkText(template: CjkTextContent, text: String): CjkTextContent =
    template.copy(
        content = template.content.copy(text = text),
        paragraphStyle = template.paragraphStyle.copy(firstLineIndent = Ic.Zero),
    )
