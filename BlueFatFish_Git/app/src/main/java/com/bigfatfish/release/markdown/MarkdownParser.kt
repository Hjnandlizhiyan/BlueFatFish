package com.bigfatfish.release.markdown

/**
 * 轻量 Markdown 的块级解析（纯 Kotlin，无 Compose/Android 依赖）。
 *
 * 供聊天渲染与文档导出共用。
 */
internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class ListItem(val marker: String, val text: String) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Code(val language: String, val code: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

private val headingRegex = Regex("""^#{1,6}\s+.*""")
private val bulletRegex = Regex("""^[-*+]\s+.*""")
private val orderedRegex = Regex("""^\d+[.)]\s+.*""")

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = StringBuilder()

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraph.toString().trim()))
            paragraph.setLength(0)
        }
    }

    val lines = markdown.lines()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        when {
            trimmed.startsWith("```") -> {
                flushParagraph()
                val language = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                blocks.add(MarkdownBlock.Code(language, code.toString().trimEnd()))
            }

            headingRegex.matches(trimmed) -> {
                flushParagraph()
                val level = trimmed.takeWhile { it == '#' }.length
                blocks.add(MarkdownBlock.Heading(level, trimmed.dropWhile { it == '#' }.trim()))
            }

            bulletRegex.matches(trimmed) -> {
                flushParagraph()
                blocks.add(MarkdownBlock.ListItem("•", trimmed.substring(1).trim()))
            }

            orderedRegex.matches(trimmed) -> {
                flushParagraph()
                val number = trimmed.takeWhile { it.isDigit() }
                blocks.add(MarkdownBlock.ListItem("$number.", trimmed.dropWhile { it.isDigit() }.drop(1).trim()))
            }

            trimmed.startsWith(">") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Quote(trimmed.removePrefix(">").trim()))
            }

            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Divider)
            }

            trimmed.isEmpty() -> flushParagraph()

            else -> {
                if (paragraph.isNotEmpty()) paragraph.append(' ')
                paragraph.append(trimmed)
            }
        }
        i++
    }
    flushParagraph()
    return blocks
}

// ===================== 行内分词 =====================

internal enum class InlineKind { TEXT, BOLD, ITALIC, CODE, MATH, LINK }

internal data class InlineToken(
    val kind: InlineKind,
    val text: String,
    val href: String? = null
)

private val inlineRegex = Regex(
    """(\*\*[^*\n]+\*\*)|(__[^_\n]+__)|(\*[^*\n]+\*)|(`[^`\n]+`)|(\$\$[^$\n]+\$\$)|(\$[^$\n]+\$)|(\[[^\]\n]+\]\([^)\n]+\))"""
)
private val linkRegex = Regex("""\[([^\]]+)]\(([^)]+)\)""")

internal fun tokenizeInline(markdown: String): List<InlineToken> {
    val tokens = mutableListOf<InlineToken>()
    var cursor = 0

    fun addText(text: String) {
        if (text.isNotEmpty()) tokens.add(InlineToken(InlineKind.TEXT, text))
    }

    for (match in inlineRegex.findAll(markdown)) {
        addText(markdown.substring(cursor, match.range.first))
        val token = match.value
        tokens.add(
            when {
                token.startsWith("**") -> InlineToken(InlineKind.BOLD, token.removeSurrounding("**"))
                token.startsWith("__") -> InlineToken(InlineKind.BOLD, token.removeSurrounding("__"))
                token.startsWith("`") -> InlineToken(InlineKind.CODE, token.removeSurrounding("`"))
                token.startsWith("$$") ->
                    InlineToken(InlineKind.MATH, token.removeSurrounding("$$").trim())
                token.startsWith("$") ->
                    InlineToken(InlineKind.MATH, token.removeSurrounding("$").trim())
                token.startsWith("[") -> linkRegex.find(token)?.let {
                    InlineToken(InlineKind.LINK, it.groupValues[1], it.groupValues[2])
                } ?: InlineToken(InlineKind.TEXT, token)
                token.startsWith("*") -> InlineToken(InlineKind.ITALIC, token.removeSurrounding("*"))
                else -> InlineToken(InlineKind.TEXT, token)
            }
        )
        cursor = match.range.last + 1
    }
    addText(markdown.substring(cursor))
    return tokens
}

/** 去掉 Markdown 标记，得到便于放进 .txt 的纯文本 */
internal fun markdownToPlainText(markdown: String): String {
    val out = StringBuilder()
    parseMarkdownBlocks(markdown).forEach { block ->
        when (block) {
            is MarkdownBlock.Heading -> out.append(plain(block.text)).append('\n')
            is MarkdownBlock.Paragraph -> out.append(plain(block.text)).append('\n')
            is MarkdownBlock.ListItem -> out.append(block.marker).append(' ').append(plain(block.text)).append('\n')
            is MarkdownBlock.Quote -> out.append("> ").append(plain(block.text)).append('\n')
            is MarkdownBlock.Code -> out.append(block.code).append('\n')
            MarkdownBlock.Divider -> out.append("---\n")
        }
        out.append('\n')
    }
    return out.toString().trimEnd() + "\n"
}

private fun plain(text: String): String =
    tokenizeInline(text).joinToString("") { it.text }
