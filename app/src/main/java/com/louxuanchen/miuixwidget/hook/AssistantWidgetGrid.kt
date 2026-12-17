package com.louxuanchen.miuixwidget.hook

internal class AssistantWidgetGrid(
    private val cellWidth: Int,
    private val cellHeight: Int,
    private val padding: Int,
    compact: Boolean,
) {
    private val sizes = if (compact) compactSizes else regularSizes

    fun choose(minWidth: Int, minHeight: Int, targetColumns: Int, targetRows: Int, requiredStyle: Int?): Size? {
        val available = sizes.map { (style, columns, rows) ->
            Size(style, columns, rows, (columns * cellWidth - 2 * padding).coerceAtLeast(1),
                (rows * cellHeight - 2 * padding).coerceAtLeast(1))
        }.filter { it.width >= minWidth && it.height >= minHeight }
        if (requiredStyle != null) return available.firstOrNull { it.style == requiredStyle }
        return available.firstOrNull { it.columns >= targetColumns && it.rows >= targetRows }
            ?: available.firstOrNull()
    }

    data class Size(val style: Int, val columns: Int, val rows: Int, val width: Int, val height: Int)

    private data class Span(val style: Int, val columns: Int, val rows: Int)

    companion object {
        private val regularSizes = listOf(Span(9, 1, 1), Span(6, 2, 1), Span(5, 1, 2),
            Span(1, 2, 2), Span(3, 4, 1), Span(7, 2, 3), Span(2, 4, 2), Span(4, 4, 4))
        private val compactSizes = listOf(Span(1, 1, 1), Span(9, 1, 1), Span(2, 2, 1), Span(6, 2, 1),
            Span(7, 1, 2), Span(5, 1, 2), Span(4, 2, 2), Span(3, 4, 1), Span(8, 4, 2))
    }
}
