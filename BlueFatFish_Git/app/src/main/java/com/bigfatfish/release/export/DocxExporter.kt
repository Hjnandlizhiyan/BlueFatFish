package com.bigfatfish.release.export

import com.bigfatfish.release.markdown.InlineKind
import com.bigfatfish.release.markdown.MarkdownBlock
import com.bigfatfish.release.markdown.parseMarkdownBlocks
import com.bigfatfish.release.markdown.tokenizeInline
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 把 Markdown 回答转成 .docx（Office Open XML）字节流。
 *
 * 为什么不引三方库：docx 本质是「一组 XML 的 zip 包」，这里只需要段落、标题、
 * 列表、引用、代码块和少量行内样式，手写二十来行 XML 比拖进 Apache POI（几 MB）划算。
 *
 * 生成的包结构：
 * ```
 * [Content_Types].xml
 * _rels/.rels
 * word/document.xml
 * word/styles.xml
 * word/_rels/document.xml.rels
 * ```
 */
object DocxExporter {

    private const val W_NS = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
    private const val REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships"
    private const val OFFICE_DOC_REL =
        "http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument"
    private const val STYLES_REL =
        "http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles"

    /** 固定时间戳，保证同样的输入产出同样的字节（便于测试与缓存） */
    private const val FIXED_TIME = 1_700_000_000_000L

    fun build(markdown: String): ByteArray {
        val body = buildString {
            parseMarkdownBlocks(markdown).forEach { append(blockXml(it)) }
        }
        val documentXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("<w:document xmlns:w=\"$W_NS\"><w:body>")
            append(body)
            append("<w:sectPr>")
            append("<w:pgSz w:w=\"11906\" w:h=\"16838\"/>")
            append("<w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\"/>")
            append("</w:sectPr>")
            append("</w:body></w:document>")
        }

        return zip(
            "[Content_Types].xml" to CONTENT_TYPES,
            "_rels/.rels" to ROOT_RELS,
            "word/document.xml" to documentXml,
            "word/styles.xml" to STYLES,
            "word/_rels/document.xml.rels" to DOC_RELS
        )
    }

    // ===================== 块级 =====================

    private fun blockXml(block: MarkdownBlock): String = when (block) {
        is MarkdownBlock.Heading -> paragraph(
            runs = inlineRuns(block.text, forceBold = true),
            style = "Heading${block.level.coerceIn(1, 3)}"
        )

        is MarkdownBlock.Paragraph -> paragraph(runs = inlineRuns(block.text))

        is MarkdownBlock.ListItem -> paragraph(
            runs = run(block.marker) + run(" ") + inlineRuns(block.text),
            indentLeft = 360,
            hanging = 220
        )

        is MarkdownBlock.Quote -> paragraph(
            runs = inlineRuns(block.text),
            indentLeft = 360,
            leftBorder = true
        )

        is MarkdownBlock.Code -> block.code
            .split('\n')
            .joinToString("") { line ->
                paragraph(
                    runs = run(if (line.isEmpty()) " " else line, mono = true),
                    shadeFill = "F2F2F2",
                    spacingAfter = 0
                )
            }

        MarkdownBlock.Divider -> "<w:p><w:pPr><w:pBdr>" +
            "<w:bottom w:val=\"single\" w:sz=\"6\" w:space=\"1\" w:color=\"C0C0C0\"/>" +
            "</w:pBdr></w:pPr></w:p>"
    }

    private fun paragraph(
        runs: String,
        style: String? = null,
        indentLeft: Int = 0,
        hanging: Int = 0,
        shadeFill: String? = null,
        leftBorder: Boolean = false,
        spacingAfter: Int = 120
    ): String {
        val props = buildString {
            append("<w:pPr>")
            if (style != null) append("<w:pStyle w:val=\"$style\"/>")
            if (leftBorder) {
                append("<w:pBdr><w:left w:val=\"single\" w:sz=\"18\" w:space=\"8\" w:color=\"C0C0C0\"/></w:pBdr>")
            }
            if (shadeFill != null) append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"$shadeFill\"/>")
            if (indentLeft > 0) {
                if (hanging > 0) {
                    append("<w:ind w:left=\"$indentLeft\" w:hanging=\"$hanging\"/>")
                } else {
                    append("<w:ind w:left=\"$indentLeft\"/>")
                }
            }
            append("<w:spacing w:after=\"$spacingAfter\"/>")
            append("</w:pPr>")
        }
        return "<w:p>$props$runs</w:p>"
    }

    // ===================== 行内 =====================

    private fun inlineRuns(text: String, forceBold: Boolean = false): String = buildString {
        tokenizeInline(text).forEach { token ->
            append(
                when (token.kind) {
                    InlineKind.TEXT -> run(token.text, bold = forceBold)
                    InlineKind.BOLD -> run(token.text, bold = true)
                    InlineKind.ITALIC -> run(token.text, italic = true)
                    InlineKind.CODE, InlineKind.MATH -> run(token.text, mono = true)
                    InlineKind.LINK -> run(token.text, link = true)
                }
            )
        }
    }

    private fun run(
        text: String,
        bold: Boolean = false,
        italic: Boolean = false,
        mono: Boolean = false,
        link: Boolean = false
    ): String {
        if (text.isEmpty()) return ""
        val props = buildString {
            if (mono) append("<w:rFonts w:ascii=\"Consolas\" w:hAnsi=\"Consolas\"/>")
            if (bold) append("<w:b/>")
            if (italic) append("<w:i/>")
            if (link) append("<w:color w:val=\"0563C1\"/><w:u w:val=\"single\"/>")
            if (mono) append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F2F2F2\"/>")
        }
        val rPr = if (props.isEmpty()) "" else "<w:rPr>$props</w:rPr>"
        return "<w:r>$rPr<w:t xml:space=\"preserve\">${escape(text)}</w:t></w:r>"
    }

    private fun escape(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    // ===================== 打包 =====================

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            entries.forEach { (name, content) ->
                val entry = ZipEntry(name)
                entry.time = FIXED_TIME
                zip.putNextEntry(entry)
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return buffer.toByteArray()
    }

    // ===================== 固定部件 =====================

    private val CONTENT_TYPES = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
        append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
        append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
        append(
            "<Override PartName=\"/word/document.xml\" " +
                "ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
        )
        append(
            "<Override PartName=\"/word/styles.xml\" " +
                "ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
        )
        append("</Types>")
    }

    private val ROOT_RELS = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("<Relationships xmlns=\"$REL_NS\">")
        append("<Relationship Id=\"rId1\" Type=\"$OFFICE_DOC_REL\" Target=\"word/document.xml\"/>")
        append("</Relationships>")
    }

    private val DOC_RELS = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("<Relationships xmlns=\"$REL_NS\">")
        append("<Relationship Id=\"rId1\" Type=\"$STYLES_REL\" Target=\"styles.xml\"/>")
        append("</Relationships>")
    }

    private val STYLES = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("<w:styles xmlns:w=\"$W_NS\">")
        append("<w:docDefaults>")
        append("<w:rPrDefault><w:rPr>")
        append("<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:eastAsia=\"Microsoft YaHei\"/>")
        append("<w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/>")
        append("</w:rPr></w:rPrDefault>")
        append("<w:pPrDefault><w:pPr>")
        append("<w:spacing w:after=\"120\" w:line=\"300\" w:lineRule=\"auto\"/>")
        append("</w:pPr></w:pPrDefault>")
        append("</w:docDefaults>")
        // 必须显式定义 Normal：否则未指定 pStyle 的段落没有默认样式，
        // python-docx / 部分阅读器会把段落样式解析成 None
        append("<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\">")
        append("<w:name w:val=\"Normal\"/>")
        append("<w:qFormat/>")
        append("</w:style>")
        append(headingStyle(1, 36, 320))
        append(headingStyle(2, 30, 260))
        append(headingStyle(3, 26, 220))
        append("</w:styles>")
    }

    private fun headingStyle(level: Int, halfPointSize: Int, before: Int): String = buildString {
        append("<w:style w:type=\"paragraph\" w:styleId=\"Heading$level\">")
        append("<w:name w:val=\"heading $level\"/>")
        append("<w:basedOn w:val=\"Normal\"/>")
        append("<w:pPr><w:spacing w:before=\"$before\" w:after=\"120\"/><w:outlineLvl w:val=\"${level - 1}\"/></w:pPr>")
        append("<w:rPr><w:b/><w:sz w:val=\"$halfPointSize\"/><w:szCs w:val=\"$halfPointSize\"/></w:rPr>")
        append("</w:style>")
    }
}
