package dev.dimension.flare.ui.component

import java.util.regex.Pattern

private val graphemePattern = Pattern.compile("\\X")

internal actual fun glassGraphemes(text: String): List<String> =
    buildList {
        val matcher = graphemePattern.matcher(text)
        while (matcher.find()) add(matcher.group())
    }
